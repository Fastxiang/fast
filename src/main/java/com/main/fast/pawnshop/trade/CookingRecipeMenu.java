package com.main.fast.pawnshop.trade;

import com.main.fast.pawnshop.network.PacketCookingRefresh;
import com.main.fast.pawnshop.network.PawnshopNetwork;
import com.main.fast.registry.FastMenus;
import com.mojang.logging.LogUtils;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.network.PacketDistributor;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 炒锅食谱界面。
 *
 * <p>左边是整个炒锅配方目录（按「背包里有没有料」排序，手上已有菜谱的顶到最前），
 * 右边一格放空白菜谱，点按钮就把选中的菜写进去。列表在<b>打开界面那一刻</b>按背包算好，
 * 服务端算完直接塞进 {@code openScreen} 的附加数据，客户端读同一份 —— 客户端拿不到
 * {@code RecipeManager} 的完整配方对象，也不该拿。</p>
 */
public class CookingRecipeMenu extends AbstractContainerMenu {

    private static final Logger logger = LogUtils.getLogger();

    /** 界面宽（原版箱子宽度）。 */
    public static final int imageWidth = 176;
    /** 界面高：标题 + 5 行列表 + 翻页 + 背包，贴着原版大箱子的 222 往下放 2 像素。 */
    public static final int imageHeight = 224;
    /** 列表区。 */
    public static final int listX = 8;
    public static final int listY = 18;
    public static final int listWidth = 108;
    public static final int rowHeight = 18;
    public static final int rowsPerPage = 5;
    /** 菜谱槽在界面里的位置。 */
    public static final int bookSlotX = 134;
    public static final int bookSlotY = 18;
    /** 写入按钮（原版按钮 20 高）。 */
    public static final int buttonX = 120;
    public static final int buttonY = 42;
    public static final int buttonWidth = 48;
    /** 背包第一行 y（原版箱子是 140）。 */
    public static final int bagTop = 144;

    /**
     * 一条候选。
     *
     * @param missing 还缺几种原料（0 = 现在就能做）
     * @param total   这条配方一共要几种（含锅的载体，比如碗）
     * @param owned   背包里已经有这道菜的菜谱了
     */
    public record Candidate(Recipe<?> recipe, ItemStack output, List<ItemStack> needs,
                            int missing, int total, boolean flex, boolean owned) {

        /** 一样料都对不上 —— 只是目录里的一条，现在做不了。 */
        public boolean untouched() {
            return missing >= total;
        }
    }

    private List<Candidate> candidates;
    private final Container container;
    /** 开这个界面的人。服务端用它重扫背包（{@link #scan(ServerPlayer)} 要 ServerPlayer）。 */
    private final Player owner;
    /** 上一次看到的菜谱格内容，用来判断「玩家换了菜谱」。 */
    private ItemStack lastSlotStack = ItemStack.EMPTY;

    public static CookingRecipeMenu fromNetwork(int id, Inventory inventory, FriendlyByteBuf buffer) {
        return new CookingRecipeMenu(id, inventory, readCandidates(buffer));
    }

    public CookingRecipeMenu(int id, Inventory inventory, List<Candidate> candidates) {
        super(FastMenus.COOKING_RECIPE.get(), id);
        this.candidates = candidates;
        this.owner = inventory.player;
        this.container = new SimpleContainer(1);
        addSlot(new RecipeSlot(container, 0, bookSlotX, bookSlotY));

        int bagX = 8;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, bagX + col * 18, bagTop + row * 18));
            }
        }
        for (int i = 0; i < 9; i++) {
            addSlot(new Slot(inventory, i, bagX + i * 18, bagTop + 58));
        }
    }

    public List<Candidate> candidates() {
        return candidates;
    }

    /** 客户端收到服务端重扫结果后换掉整张表（下标跟着一起换，和服务端保持一致）。 */
    public void updateCandidates(List<Candidate> fresh) {
        this.candidates = fresh;
    }

    /**
     * 菜谱格内容变了就重扫一遍目录。
     *
     * <p>目录是「打开那一刻按背包算的」，玩家把格子里的菜谱换成另一张时，背包多了一张、少了一张，
     * 「已有菜谱」的星标和缺料数都会变。这里每 tick 比一下槽内物品，变了就在服务端重扫、
     * 整张表推给客户端 —— 客户端不能自己算，序号一旦和服端错开，点按钮就会写错菜。</p>
     */
    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        this.refreshIfSlotChanged();
    }

    private void refreshIfSlotChanged() {
        ItemStack now = this.container.getItem(0);
        if (ItemStack.isSameItemSameTags(now, this.lastSlotStack)) {
            return;
        }
        this.lastSlotStack = now.copy();
        if (!(this.owner instanceof ServerPlayer serverPlayer)) {
            return;
        }
        List<Candidate> fresh = scan(serverPlayer);
        this.candidates = fresh;
        PawnshopNetwork.channel.send(PacketDistributor.PLAYER.with(() -> serverPlayer),
                new PacketCookingRefresh(fresh));
    }

    /**
     * 扫玩家背包，把整张炒锅配方目录排好序。
     *
     * <p>匹配用 {@link Ingredient#test(ItemStack)} 逐个比对，不用 {@code getItems()} 展开 ——
     * tag 型原料（{@code forge:crops/beetroot} 这类）在服务端展开成空数组时，拿甜菜根也认不出来。</p>
     *
     * <p>不过滤「一样料都用不上」的配方：目录要能当图鉴翻，缺料的排最后、灰着显示就行。</p>
     */
    public static List<Candidate> scan(ServerPlayer player) {
        RegistryAccess registries = player.server.registryAccess();
        List<ItemStack> bag = bagStacks(player);
        Map<Item, Integer> counts = new HashMap<>();
        for (ItemStack stack : bag) {
            counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
        }
        Set<Item> ownedOutputs = new HashSet<>();
        for (ItemStack stack : bag) {
            ItemStack written = RecipeBooks.outputOf(stack);
            if (!written.isEmpty()) {
                ownedOutputs.add(written.getItem());
            }
        }

        Map<Item, Candidate> best = new LinkedHashMap<>();
        int potRecipes = 0;
        int farmLeft = 0;
        for (Recipe<?> recipe : player.server.getRecipeManager().getRecipes()) {
            boolean pot = PotRecipes.isPot(recipe);
            if (!pot) {
                // 服务端没被 FarmCookingToPot 转过的话，农夫烹饪配方会原样躺在这里
                if (isFarmCooking(recipe)) {
                    farmLeft++;
                }
                continue;
            }
            potRecipes++;
            List<Ingredient> ingredients = recipeIngredients(recipe);
            if (ingredients.isEmpty()) {
                continue;
            }
            ItemStack output = recipe.getResultItem(registries);
            if (output.isEmpty()) {
                continue;
            }

            Map<Item, Integer> left = new HashMap<>(counts);
            List<ItemStack> needs = new ArrayList<>();
            int missing = 0;
            for (Ingredient ingredient : ingredients) {
                ItemStack pick = take(bag, left, ingredient);
                if (pick.isEmpty()) {
                    missing++;
                    pick = firstOption(ingredient);
                }
                if (!pick.isEmpty()) {
                    needs.add(pick);
                }
            }

            Candidate candidate = new Candidate(recipe, output.copy(), List.copyOf(needs), missing,
                    ingredients.size(), PotRecipes.isFlex(recipe), ownedOutputs.contains(output.getItem()));
            Candidate old = best.get(output.getItem());
            if (old == null || candidate.missing() < old.missing()) {
                best.put(output.getItem(), candidate);
            }
        }

        List<Candidate> found = new ArrayList<>(best.values());
        // 原料齐全的顶最前 —— 用户要的是「能做的那几道菜先看到」，不是「有菜谱的先看到」
        found.sort(Comparator
                .comparingInt(Candidate::missing)
                .thenComparing(entry -> entry.owned() ? 0 : 1)
                .thenComparing(entry -> entry.output().getHoverName().getString()));
        long ready = found.stream().filter(entry -> entry.missing() == 0).count();
        logger.info("[fast] 炒锅食谱：炒锅配方 {} 条，目录 {} 种，原料齐全 {} 种，已有菜谱 {} 张，服务端残留农夫烹饪配方 {} 条",
                potRecipes, found.size(), ready, ownedOutputs.size(), farmLeft);
        return found;
    }

    /** 还是农夫乐事烹饪类型的配方（服务端没被转换器替换掉时会剩这些）。 */
    private static boolean isFarmCooking(Recipe<?> recipe) {
        net.minecraft.resources.ResourceLocation key =
                net.minecraftforge.registries.ForgeRegistries.RECIPE_TYPES.getKey(recipe.getType());
        return key != null && key.toString().equals("farmersdelight:cooking");
    }

    /** 从背包里扣一份匹配 {@code ingredient} 的物品；没有就返回空。 */
    private static ItemStack take(List<ItemStack> bag, Map<Item, Integer> left, Ingredient ingredient) {
        for (ItemStack stack : bag) {
            Integer have = left.get(stack.getItem());
            if (have == null || have <= 0) {
                continue;
            }
            if (!ingredient.test(stack)) {
                continue;
            }
            left.put(stack.getItem(), have - 1);
            return stack.copyWithCount(1);
        }
        return ItemStack.EMPTY;
    }

    /** 缺料时给个代表物品用来显示；取不到就空着。 */
    private static ItemStack firstOption(Ingredient ingredient) {
        ItemStack[] options = ingredient.getItems();
        return options.length > 0 ? options[0].copyWithCount(1) : ItemStack.EMPTY;
    }

    /**
     * 配方真正要的原料。
     *
     * <p>{@code PotRecipe} 的构造器会走 {@code BaseRecipe#fillInputs}，把原料补齐到锅的 9 个格子，
     * 空位塞 {@link Ingredient#EMPTY}。直接拿 {@code getIngredients()} 会把空位当成「缺一种料」，
     * 一道 3 样料的甜菜汤能显示「还缺 6 种」。这里按「对空栈也有匹配」把空位筛掉。</p>
     *
     * <p>森罗的 {@code carrier}（碗 / 苹果串 / 花盆）不算原料 —— 写菜谱时由锅自己处理。</p>
     */
    private static List<Ingredient> recipeIngredients(Recipe<?> recipe) {
        List<Ingredient> list = new ArrayList<>();
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.test(ItemStack.EMPTY)) {
                continue;
            }
            list.add(ingredient);
        }
        return list;
    }

    private static List<ItemStack> bagStacks(Player player) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty()) {
                out.add(stack);
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (!stack.isEmpty()) {
                out.add(stack);
            }
        }
        return out;
    }

    public static void writeCandidates(FriendlyByteBuf buffer, List<Candidate> list) {
        buffer.writeVarInt(list.size());
        for (Candidate candidate : list) {
            buffer.writeItem(candidate.output());
            buffer.writeVarInt(candidate.missing());
            buffer.writeVarInt(candidate.total());
            buffer.writeBoolean(candidate.flex());
            buffer.writeBoolean(candidate.owned());
            buffer.writeVarInt(candidate.needs().size());
            for (ItemStack need : candidate.needs()) {
                buffer.writeItem(need);
            }
        }
    }

    public static List<Candidate> readCandidates(FriendlyByteBuf buffer) {
        int size = buffer.readVarInt();
        if (size < 0 || size > 1024) {
            size = 0;
        }
        List<Candidate> list = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            ItemStack output = buffer.readItem();
            int missing = buffer.readVarInt();
            int total = buffer.readVarInt();
            boolean flex = buffer.readBoolean();
            boolean owned = buffer.readBoolean();
            int needCount = buffer.readVarInt();
            if (needCount < 0 || needCount > 64) {
                needCount = 0;
            }
            List<ItemStack> needs = new ArrayList<>(needCount);
            for (int j = 0; j < needCount; j++) {
                needs.add(buffer.readItem());
            }
            list.add(new Candidate(null, output, needs, missing, total, flex, owned));
        }
        return list;
    }

    /** 写菜谱：只在服务端跑，客户端只发按钮下标。 */
    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (player.level().isClientSide) {
            return false;
        }
        if (id < 0 || id >= candidates.size()) {
            logger.info("[fast] 写菜谱失败：下标 {} 越界（共 {} 条）", id, candidates.size());
            return false;
        }
        Candidate candidate = candidates.get(id);
        if (candidate.recipe() == null) {
            logger.info("[fast] 写菜谱失败：服务端这条候选没有配方对象");
            return false;
        }
        ItemStack book = container.getItem(0);
        if (!RecipeBooks.isRecipeItem(book)) {
            player.displayClientMessage(Component.translatable("message.fast.cook.recipe.no_book"), true);
            logger.info("[fast] 写菜谱失败：槽内是 {}", book.isEmpty() ? "空" : book.getItem());
            return false;
        }
        ItemStack recorded = RecipeBooks.record(candidate.output(), candidate.needs(), candidate.flex());
        if (recorded.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.fast.cook.recipe.write_failed"), true);
            logger.info("[fast] 写菜谱失败：RecipeRecord 构造返回空");
            return false;
        }

        // 写完直接回背包：原菜谱吃掉，写好的塞进背包，界面留着继续写下一张。
        // 先塞背包再清格子 —— 下面这次 broadcastChanges 会重扫目录，顺序反了就会漏掉刚写好的这张。
        if (!player.getInventory().add(recorded)) {
            player.drop(recorded, false);
        }
        container.setItem(0, ItemStack.EMPTY);
        container.setChanged();
        broadcastChanges();
        player.displayClientMessage(Component.translatable("message.fast.cook.recipe.written",
                candidate.output().getHoverName()), true);
        logger.info("[fast] 写菜谱成功：{}（flex={}）", candidate.output().getItem(), candidate.flex());
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        boolean moved = index == 0
                ? moveItemStackTo(stack, 1, slots.size(), true)
                : moveItemStackTo(stack, 0, 1, false);
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    /** 关界面时把没写掉的菜谱还给玩家，SimpleContainer 不会自己吐东西。 */
    @Override
    public void removed(Player player) {
        super.removed(player);
        if (player.level().isClientSide) {
            return;
        }
        ItemStack left = container.getItem(0);
        if (!left.isEmpty()) {
            logger.info("[fast] 炒锅食谱关闭：槽内的 {} 还给玩家", left.getItem());
            container.setItem(0, ItemStack.EMPTY);
            if (!player.getInventory().add(left)) {
                player.drop(left, false);
            }
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return player.isAlive();
    }

    /** 收森罗菜谱：空白的，或已经写过别的菜的（点按钮会被新配方覆盖）。 */
    private static final class RecipeSlot extends Slot {

        private RecipeSlot(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return RecipeBooks.isRecipeItem(stack);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }
}
