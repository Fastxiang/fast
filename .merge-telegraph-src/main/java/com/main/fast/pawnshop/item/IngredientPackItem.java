package com.main.fast.pawnshop.item;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import com.mojang.logging.LogUtils;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 一包食物原料：右键拆开，掉出一份「够做 5 道菜」的原料。
 *
 * <p>抽法：从炒锅的配方里随机抽 1 道菜，把该配方要的原料逐个随机挑一种发给玩家。
 * 汤锅不抽 —— 它除了食材还要汤底，只发食材做不成菜。
 * 森罗物语的锅配方大量产出原版熟食（炒锅煎牛肉 → 熟牛肉），所以只按<b>配方类型</b>筛，
 * 不看产物命名空间。</p>
 */
public class IngredientPackItem extends Item {

    private static final Logger logger = LogUtils.getLogger();
    /** 森罗物语的配方类包名。 */
    private static final String cookingPackage = "com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.";

    /**
     * 只认炒锅的两个实现类。
     *
     * <p>汤锅（{@code StockpotRecipe}）除了食材还要汤底（单独的 {@code soupBase} 字段，
     * 不在 {@code getIngredients()} 里），只发食材做不成菜，所以不抽它。磨、砧板、蒸笼、
     * 茶壶、晾晒架、米饭碗也都在同一个包里，用包名前缀匹配会把石墨这类配方一起收进来。</p>
     */
    private static final Set<String> potClasses = Set.of(
            cookingPackage + "PotRecipe",
            cookingPackage + "FlexPotRecipe"
    );

    /** 炒锅的配方类型（含 flex 变体），按注册表 key 兜底用。 */
    private static final Set<String> potRecipes = Set.of(
            "kaleidoscope_cookery:pot",
            "kaleidoscope_cookery:flex_pot"
    );

    /** 森罗物语自己取配方用的静态字段：炒锅两个（普通 + flex）。 */
    private static final String[] potFields = {
            "POT_RECIPE", "FLEX_POT_RECIPE"
    };

    /** 反射拿到的配方类型实例（和森罗物语内部用的是同一批对象）。 */
    private static Set<RecipeType<?>> potTypes;

    /** 一包拆出几道菜的原料。 */
    private static final int dishCount = 1;

    public IngredientPackItem() {
        super(new Properties().stacksTo(16).rarity(Rarity.UNCOMMON));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.pass(stack);
        }

        MinecraftServer server = serverPlayer.server;
        List<Recipe<?>> dishes = dishRecipes(server);
        if (dishes.isEmpty()) {
            serverPlayer.sendSystemMessage(Component.translatable(
                    "message.fast.ingredient_pack.empty", recipeCount(server)));
            return InteractionResultHolder.fail(stack);
        }

        RandomSource random = serverPlayer.getRandom();
        // 一包只抽 1 道菜；礼包里给 5 包，想多拿就多拆几包
        Recipe<?> recipe = dishes.get(random.nextInt(dishes.size()));

        List<ItemStack> picks = new ArrayList<>();
        Map<ItemStack, Integer> wanted = new LinkedHashMap<>();
        collect(recipe, random, picks, wanted);
        for (Map.Entry<ItemStack, Integer> entry : wanted.entrySet()) {
            give(serverPlayer, entry.getKey(), entry.getValue());
        }
        // 附带一份森罗菜谱：右键炒锅按记录一键投料
        give(serverPlayer, recipeBook(recipe, picks, server.registryAccess()), 1);

        stack.shrink(1);
        serverPlayer.sendSystemMessage(Component.translatable("message.fast.ingredient_pack.same"));
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    /** 服务端已加载的配方总数，配方为空时用来提示。 */
    private static int recipeCount(MinecraftServer server) {
        return server.getRecipeManager().getRecipes().size();
    }

    /**
     * 炒锅 / 汤锅的配方。
     *
     * <p>只看配方类型，不看产物：锅配方里 90 条产出的是原版熟食（煎牛肉 → 熟牛肉），
     * 还有一批菜是方块物品，{@code Item#isEdible()} 对它们返回 false，用产物做判据会把
     * 整张表筛空。能进炒锅/汤锅的东西本来就只有菜，不需要再验一遍。</p>
     */
    private static List<Recipe<?>> dishRecipes(MinecraftServer server) {
        List<Recipe<?>> result = new ArrayList<>();
        int total = 0;
        int cooking = 0;
        for (Recipe<?> recipe : server.getRecipeManager().getRecipes()) {
            total++;
            if (!isPotRecipe(recipe)) {
                continue;
            }
            cooking++;
            // 只要求「有原料」，不判产物：有些菜是方块物品，产物/可食用判断都可能为空
            if (recipe.getIngredients().isEmpty()) {
                continue;
            }
            result.add(recipe);
        }
        logger.info("[fast] 原料包：配方表 {} 条，炒锅配方 {} 条，可用 {} 条（反射类型 {} 个）",
                total, cooking, result.size(), potTypes().size());
        return result;
    }

    /**
     * 是不是炒锅 / 汤锅的配方。
     *
     * <p>判据和森罗物语自己做菜时完全一致：它 {@code PotBlockEntity#startCooking} 里直接读
     * {@code ModRecipes.POT_RECIPE} / {@code FLEX_POT_RECIPE}，再交给
     * {@code RecipeManager#getRecipeFor(type, ...)}。这里反射拿同一批 {@link RecipeType} 实例，
     * 直接比较引用 —— 不经过 {@code BuiltInRegistries.RECIPE_TYPE} 的 key 查找，也就不会因为
     * 注册表 key 取不到而把整张表筛空。类名和 key 只作为反射失败时的兜底。</p>
     */
    private static boolean isPotRecipe(Recipe<?> recipe) {
        if (potTypes().contains(recipe.getType())) {
            return true;
        }
        if (potClasses.contains(recipe.getClass().getName())) {
            return true;
        }
        ResourceLocation typeKey = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
        return typeKey != null && potRecipes.contains(typeKey.toString());
    }

    /** 反射 {@code ModRecipes} 里的锅配方类型；失败就返回空集合，靠类名兜底。 */
    private static Set<RecipeType<?>> potTypes() {
        if (potTypes != null) {
            return potTypes;
        }
        Set<RecipeType<?>> found = new HashSet<>();
        try {
            Class<?> modRecipes = Class.forName(
                    "com.github.ysbbbbbb.kaleidoscopecookery.init.ModRecipes");
            for (String name : potFields) {
                try {
                    java.lang.reflect.Field field = modRecipes.getDeclaredField(name);
                    field.setAccessible(true);
                    Object value = field.get(null);
                    if (value instanceof RecipeType<?> type) {
                        found.add(type);
                    }
                } catch (NoSuchFieldException ignored) {
                    // 换版本字段改名就跳过
                }
            }
        } catch (Throwable ignored) {
            // 没装森罗物语
        }
        potTypes = found;
        return found;
    }

    /** 把一份配方要的原料记进 picks（配方原样）和 wanted（同种合并计数）。 */
    private static void collect(Recipe<?> recipe, RandomSource random,
                                List<ItemStack> picks, Map<ItemStack, Integer> wanted) {
        for (Ingredient ingredient : recipe.getIngredients()) {
            ItemStack[] options = ingredient.getItems();
            if (options.length == 0) {
                continue;
            }
            ItemStack pick = options[random.nextInt(options.length)].copy();
            pick.setCount(1);
            picks.add(pick);
            wanted.merge(pick, 1, Integer::sum);
        }
    }

    /**
     * 这道菜的森罗菜谱：直接造一个记录好的 {@code kaleidoscope_cookery:recipe_item}。
     *
     * <p>森罗的菜谱本来就是这个用途 —— 空白菜谱右键锅会记录食材，记录过的菜谱再右键锅
     * 就按记录一键投料。这里跳过「手动记录」这一步，生成时就把配方写进去。</p>
     *
     * <p>{@code RecipeItem#setRecipe} 和 {@code RecipeRecord} 都是模组内部 API，
     * 用反射调用，免得为它加编译依赖；没装森罗物语时直接返回空。</p>
     */
    private static ItemStack recipeBook(Recipe<?> recipe, List<ItemStack> picks,
                                        RegistryAccess registries) {
        try {
            Item item = BuiltInRegistries.ITEM.get(
                    new ResourceLocation("kaleidoscope_cookery", "recipe_item"));
            if (item == Items.AIR) {
                return ItemStack.EMPTY;
            }
            ItemStack dish = recipe.getResultItem(registries);
            if (dish.isEmpty()) {
                return ItemStack.EMPTY;
            }

            Class<?> recordClass = Class.forName(
                    "com.github.ysbbbbbb.kaleidoscopecookery.item.RecipeItem$RecipeRecord");
            Constructor<?> ctor = recordClass.getDeclaredConstructor(
                    List.class, ItemStack.class, ResourceLocation.class, boolean.class);
            Object record = ctor.newInstance(picks, dish.copy(),
                    new ResourceLocation("kaleidoscope_cookery", "pot"), false);

            Class<?> recipeItemClass = Class.forName(
                    "com.github.ysbbbbbb.kaleidoscopecookery.item.RecipeItem");
            Method setRecipe = recipeItemClass.getMethod("setRecipe", ItemStack.class, recordClass);
            ItemStack book = new ItemStack(item);
            setRecipe.invoke(null, book, record);
            return book;
        } catch (Throwable e) {
            logger.warn("[fast] 生成森罗菜谱失败", e);
            return ItemStack.EMPTY;
        }
    }

    /** 发放若干份同种物品，超过一组就拆成多组。 */
    private static void give(ServerPlayer player, ItemStack stack, int count) {
        int max = Math.max(1, stack.getMaxStackSize());
        int left = count;
        while (left > 0) {
            int take = Math.min(max, left);
            ItemStack one = stack.copyWithCount(take);
            if (!player.getInventory().add(one)) {
                player.drop(one, false);
            }
            left -= take;
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.fast.ingredient_pack.desc"));
        tooltip.add(Component.translatable("tooltip.fast.ingredient_pack.desc2"));
    }
}
