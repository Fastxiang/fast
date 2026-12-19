package com.main.fast.pawnshop.trade;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.main.fast.pawnshop.trade.client.PawnshopClientCategories;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 当铺品类系统。
 *
 * <p>原来叫「标签」，2026-11-29 重命名为「品类」，语义没变：<b>一件货可以同时属于多个品类</b>，
 * 品类是叠加出来的，不是二选一。比如土豆同时是「蔬菜 + 谷物 + 食物」。</p>
 *
 * <p>品类分两层：</p>
 * <ul>
 *   <li><b>大类</b> {@link #food} / {@link #material} —— 买家卖家收什么、卖什么，只看这一层；</li>
 *   <li><b>食材细分</b> {@link #meat} / {@link #seafood} / {@link #eggDairy} / {@link #vegetable} /
 *       {@link #grain} / {@link #fruit} / {@link #mushroom} / {@link #seasoning} / {@link #insect}
 *       —— 厨师牌用：{@link #isMeat} 命中动物性就算「肉类原料」，其余食材算「植物类原料」。</li>
 * </ul>
 *
 * <p>细分品类来自手写表 {@code data/fast/pawnshop/data.json} 的 {@code categories} 段，覆盖森罗物语 1.7.0
 * 全部 {@code pot / flex_pot / stockpot / flex_stockpot} 配方（375 个）的原料。
 * 表里没有的物品再按商店分类、烹饪配方、物品类型逐层兜底。整合包可以用
 * {@code com.main.fast.pawnshop.api.FastPawnshop#registerIngredient} 追加或覆盖。</p>
 */
public final class PawnshopCategories {

    // ---- 大类 ----
    /** 食物：<b>能直接吃</b>的东西（由 {@code ItemStack#isEdible} 自动判定，不靠手写）。 */
    public static final String food = "食物";
    /**
     * 食物原料：做菜用的原料，<b>不管能不能吃</b>。
     *
     * <p>稻米穗、面粉、小麦不能吃，所以只是「食物原料」；生肉、土豆既能吃又是原料，
     * 会同时带「食物 + 食物原料」。厨师牌的畜牧业老板 / 农夫<b>只卖这一类</b>，
     * 成品菜（鸡尾酒、果冻、派）不写这个品类，就不会被当成食材。</p>
     */
    public static final String foodMaterial = "食物原料";
    /** 材料：生物材料、建材等非食物货品（矿物是它的细分，见 {@link #mineral}）。 */
    public static final String material = "材料";
    /**
     * 矿物：煤炭、原矿、宝石、矿物块、金属锭。
     *
     * <p>材料商人不卖矿物 —— 矿物统一由「矿物商人」供货；材料采购照样收。
     * 原矿不管手写表怎么写，都<b>强制</b>算「材料 + 矿物」，见 {@link #isRawOre}。</p>
     */
    public static final String mineral = "矿物";
    /** 存储：精妙存储的箱子与升级，和材料分开走。 */
    public static final String storage = "存储";

    // ---- 食材细分 ----
    /** 陆生动物肉。 */
    public static final String meat = "肉";
    /** 鱼虾蟹贝。 */
    public static final String seafood = "水产";
    /** 蛋、奶、奶酪、黄油。 */
    public static final String eggDairy = "蛋奶";
    public static final String vegetable = "蔬菜";
    /** 谷物、米面、豆类主食。 */
    public static final String grain = "谷物";
    public static final String fruit = "水果";
    public static final String mushroom = "菌类";
    /** 糖、茶、香辛料。 */
    public static final String seasoning = "调料";
    /** 虫子（森罗的幼虫串）。 */
    public static final String insect = "昆虫";

    // ---- 装备（只用于 tooltip 显示，不参与买卖分派） ----
    public static final String weapon = "武器";
    /** 机械动力那一套：齿轮、传动件、机械材料（荷取的货都算这一类）。 */
    public static final String mechanical = "机械";
    public static final String tool = "工具";
    public static final String armor = "饰品";
    /** 盾牌：原版盾和匠魂盾都归这一类（不是饰品、也不是武器）。 */
    public static final String shield = "盾牌";

    /** 成品：能直接吃但属于做好的菜（不参与厨师进货）。 */
    public static final String cooked = "成品";

    /**
     * 任意品类：收购商这种「什么都收」的买家专用。
     *
     * <p>{@link #inGroup} 见到它一律返回 true（有价就收），所以不写进 {@link #tradeable()}，
     * 也不参与周需求抽取。价格用 {@code PawnshopPricing} 的规则压。</p>
     */
    public static final String any = "任意";

    /** 一条都没命中。 */
    public static final String misc = "杂货";

    /**
     * 旧货：清仓客人整批卖的那种未处理货。
     *
     * <p>单独一类，<b>不写进 {@link #tradeable()}</b> —— 普通买家不主动买；
     * 也不参与任何卖家配货池（{@code PawnshopPrices#pool()} 已经把它们排掉）。
     * 只有收购商用 {@link #any} 收，价格走 {@code PawnshopPrices#priceOf} 的基础参考价。</p>
     */
    public static final String junk = "旧货";

    /**
     * 收藏：固定 id 的收藏品与「部分看起来像收藏品的末影饰品」。
     *
     * <p>只用来标记和定价，不进普通买卖分派 —— 玩家想变现只能卖给什么都收的收购商。</p>
     */
    public static final String collectible = "收藏";

    /**
     * 品类的显示名（翻译键）。品类常量本身是数据 id（写进 data.json、跨端同步），不能直接改，
     * 所以显示时经这里换成翻译键；未知品类原样显示。
     */
    public static Component display(String category) {
        String key = displayKey(category);
        return key == null ? Component.literal(category) : Component.translatable(key);
    }

    private static String displayKey(String category) {
        if (category == null) {
            return null;
        }
        return switch (category) {
            case food -> "pawnshop.category.food";
            case foodMaterial -> "pawnshop.category.food_material";
            case material -> "pawnshop.category.material";
            case mineral -> "pawnshop.category.mineral";
            case storage -> "pawnshop.category.storage";
            case meat -> "pawnshop.category.meat";
            case seafood -> "pawnshop.category.seafood";
            case eggDairy -> "pawnshop.category.egg_dairy";
            case vegetable -> "pawnshop.category.vegetable";
            case grain -> "pawnshop.category.grain";
            case fruit -> "pawnshop.category.fruit";
            case mushroom -> "pawnshop.category.mushroom";
            case seasoning -> "pawnshop.category.seasoning";
            case insect -> "pawnshop.category.insect";
            case weapon -> "pawnshop.category.weapon";
            case tool -> "pawnshop.category.tool";
            case mechanical -> "pawnshop.category.mechanical";
            case armor -> "pawnshop.category.armor";
            case cooked -> "pawnshop.category.cooked";
            case any -> "pawnshop.category.any";
            case junk -> "pawnshop.category.junk";
            case misc -> "pawnshop.category.misc";
            default -> null;
        };
    }

    /**
     * 买家卖家收的大类（当前只做食物和材料）。
     *
     * <p>「食物原料」不在这里 —— 普通买家只收能吃的食物和材料，原料由厨师牌卖家供货，
     * 没有对应买家（玩家筛出来的面粉、稻米穗自己留着做菜）。</p>
     */
    private static final List<String> tradeable = List.of(food, material, weapon, storage);

    /**
     * 会随交易界面同步的品类（{@link #tradeable} + {@link #any}）。
     *
     * <p>交易界面用 {@code ContainerData} 里的<b>下标</b>传品类，收购商收「任意」也得有个下标，
     * 所以同步表比 {@link #tradeable} 多一项；周需求抽取仍然只认 {@link #tradeable}。</p>
     */
    /** Forge 的盾牌标签：匠魂盾牌走它，别被算成武器。 */
    private static final net.minecraft.tags.TagKey<Item> forgeShields =
            net.minecraft.tags.ItemTags.create(new net.minecraft.resources.ResourceLocation("forge", "tools/shields"));

    private static final List<String> synced = List.of(food, material, weapon, shield, any, storage);

    /** 动物性食材：命中任意一个就算「肉类原料」。 */
    private static final List<String> animalCategories = List.of(meat, seafood, eggDairy, insect);
    /** 植物性食材：命中任意一个就算「植物类原料」。 */
    private static final List<String> plantCategories =
            List.of(vegetable, grain, fruit, mushroom, seasoning);
    /** 全部食材细分。 */
    private static final List<String> ingredientCategories;

    static {
        List<String> all = new ArrayList<>(animalCategories);
        all.addAll(plantCategories);
        ingredientCategories = List.copyOf(all);
    }

    /**
     * 所有「做菜 / 食品加工」配方类型（产物 = 菜，原料 = 食材）。
     *
     * <p>只写森罗的会漏掉农夫乐事、果园乐事和 Create 的加工产物 —— 那些成品能吃，
     * 以前被 {@code isEdible && !isDish} 兜底当成食材塞进厨师池，就是「农夫卖鸡尾酒和果冻」的根因。</p>
     */
    private static final Set<String> cookingTypes = Set.of(
            // 森罗物语
            "kaleidoscope_cookery:pot",
            "kaleidoscope_cookery:flex_pot",
            "kaleidoscope_cookery:stockpot",
            "kaleidoscope_cookery:flex_stockpot",
            "kaleidoscope_cookery:chopping_board",
            "kaleidoscope_cookery:steamer",
            "kaleidoscope_cookery:teapot",
            "kaleidoscope_cookery:millstone",
            "kaleidoscope_cookery:bamboo_tray",
            "kaleidoscope_cookery:rice_bowl",
            // 农夫乐事
            "farmersdelight:cooking",
            "farmersdelight:cutting",
            "farmersdelight:food_serving",
            "farmersdelight:dough",
            // 果园乐事
            "fruitsdelight:jelly_craft_shapeless",
            // Create 加工
            "create:filling",
            "create:mixing",
            "create:compacting",
            "create:cutting",
            "create:milling",
            // 原版炉灶
            "minecraft:campfire_cooking",
            "minecraft:smoking",
            "minecraft:smelting",
            "minecraft:blasting"
    );

    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    /** 手写表：物品 → 品类。 */
    private static Map<Item, List<String>> manual;
    /** 手写表里的 tag 规则（保留原样，供 {@link #rulesOfTag} 查）。 */
    private static Map<ResourceLocation, List<String>> tagRules;
    /** 运行时追加（API 注册），优先级最高。 */
    private static final Map<Item, List<String>> custom = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, List<String>> customTags = new ConcurrentHashMap<>();

    /** 每个配方表算一次的烹饪集合。 */
    private static final Map<net.minecraft.world.item.crafting.RecipeManager, Cooking> cookingCache =
            new java.util.WeakHashMap<>();

    /** 烹饪配方的产物与原料。 */
    private record Cooking(Set<Item> dishes, Set<Item> materials) {
        static final Cooking empty = new Cooking(Set.of(), Set.of());
    }

    private PawnshopCategories() {
    }

    // ------------------------------------------------------------------
    // 查询
    // ------------------------------------------------------------------

    /** 物品的全部品类；至少一条（兜底是「杂货」）。 */
    public static List<String> categoriesOf(ItemStack stack) {
        return categoriesOf(null, stack);
    }

    /** 物品的全部品类；带世界才能算出「食物 / 食材」。 */
    public static List<String> categoriesOf(@Nullable Level level, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return List.of(misc);
        }
        if (level != null && level.isClientSide) {
            // 服务端算好的整表优先，保证 tooltip 和成交判定一致
            List<String> synced = PawnshopClientCategories.categoriesOf(stack.getItem());
            if (!synced.isEmpty()) {
                return synced;
            }
        }

        Set<String> categories = new LinkedHashSet<>(manualFor(stack));

        // 旧货只有「旧货」一类：不参与原矿 / 匠魂 / 工具 / 食物判定，
        // 免得带 forge 标签的旧货被矿物商人当成原矿、或者被厨师当成食材
        if (stack.getItem() instanceof com.main.fast.pawnshop.junk.JunkItem) {
            categories.add(junk);
            return List.copyOf(categories);
        }

        // 收藏品只有「收藏」一类：可卖可摆，但普通买家不会把它当材料/食物收
        if (com.main.fast.pawnshop.collectible.PawnshopCollectibles.isCollectible(stack)) {
            categories.add(collectible);
            return List.copyOf(categories);
        }

        // 原矿必定算「材料 + 矿物」：不看手写表，模组新加的粗矿也自动跟上
        if (isRawOre(stack)) {
            categories.add(material);
            categories.add(mineral);
        } else if (PawnshopPrices.tinkerMetal(stack) != null) {
            // 没有粗矿的匠魂矿，矿物商人卖的是锭 —— 锭也是「材料 + 矿物」，别标成杂项
            categories.add(material);
            categories.add(mineral);
        }

        Item item = stack.getItem();
        // 精妙存储的箱子与堆叠升级单独归「存储」，不进材料池
        if (isStorageItem(item)) {
            categories.add(storage);
        }
        if (item instanceof SwordItem) {
            categories.add(weapon);
        } else if (item instanceof AxeItem) {
            categories.add(tool);
            categories.add(weapon);
        } else if (item instanceof DiggerItem) {
            categories.add(tool);
        } else if (item instanceof slimeknights.tconstruct.library.tools.item.IModifiable) {
            // 匠魂工具不继承原版 SwordItem / DiggerItem，按自己的盾牌标签分一下：
            // 盾牌单列一类，其余一律「工具 + 武器」（匠魂的镐和剑攻击力是同一个值，本来就都能打）
            if (stack.is(forgeShields)) {
                categories.add(shield);
            } else {
                categories.add(tool);
                categories.add(weapon);
            }
        }
        if (item instanceof net.minecraft.world.item.ShieldItem) {
            categories.add(shield);
        }
        if (item instanceof ArmorItem) {
            categories.add(armor);
        }

        // 「食物」只看能不能吃 —— 稻米穗、面粉不能吃，就只留「食物原料」
        if (stack.isEdible()) {
            categories.add(food);
        }

        if (categories.isEmpty()) {
            categories.add(misc);
        }
        return List.copyOf(categories);
    }

    /** 是不是属于某个品类（精确匹配）。 */
    public static boolean hasCategory(@Nullable Level level, String category, ItemStack stack) {
        return category != null && !category.isEmpty() && stack != null && !stack.isEmpty()
                && categoriesOf(level, stack).contains(category);
    }

    /**
     * 是不是属于某个「大类」。
     *
     * <p>和 {@link #hasCategory} 的区别：食物大类同时包含做好的菜（{@code 食物}）和食材 ——
     * 小麦、面粉这类不能直接吃，只有细分类，但食物买家必须收，所以买卖分派一律走这里。</p>
     */
    public static boolean inGroup(@Nullable Level level, String group, ItemStack stack) {
        if (group == null || group.isEmpty() || stack == null || stack.isEmpty()) {
            return false;
        }
        // 收购商：什么都收（有没有价由调用方另外判）
        if (any.equals(group)) {
            return true;
        }
        List<String> categories = categoriesOf(level, stack);
        if (food.equals(group)) {
            return categories.contains(food);
        }
        return categories.contains(group);
    }

    /** 精妙存储的箱子与升级：统一归「存储」大类。 */
    private static final Set<String> storageItemIds = Set.of(
            "sophisticatedstorage:chest",
            "sophisticatedstorage:iron_chest",
            "sophisticatedstorage:gold_chest",
            "sophisticatedstorage:diamond_chest",
            "sophisticatedstorage:stack_upgrade_tier_1");

    private static boolean isStorageItem(Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        return id != null && storageItemIds.contains(id.toString());
    }

    /** 是不是做好的菜（烹饪配方的产物）。 */
    public static boolean isDish(@Nullable Level level, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return cooking(level).dishes().contains(stack.getItem());
    }

    /**
     * 是不是食材：<b>按品类表判定</b>，命中任一食材细分就算。
     *
     * <p>注意不能只看「能不能吃」—— 小麦、面粉不能吃，但它们是食材；做好的菜能吃，但不算食材。
     * 所以以手写品类表为准，表里没写的再生效兜底（在烹饪配方原料里，或能吃但不是菜）。</p>
     */
    public static boolean isIngredient(@Nullable Level level, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        // 只认品类表：写了「食物原料」才算食材。
        // 不用「在烹饪配方原料里」兜底 —— 面包、番茄酱这类半成品也出现在配方原料里，
        // 一兜底就会被厨师当成原料卖，正是「农夫卖成品」的来源。新模组食材用 API 注册。
        return categoriesOf(level, stack).contains(foodMaterial);
    }

    /**
     * 是不是未烧制的原矿（{@code forge:raw_materials} 及其子 tag）。
     *
     * <p>粗铁 / 粗金 / 粗铜 / 粗锌，以及模组自己注册进这个 tag 的粗矿都算。原矿<b>必定</b>
     * 同时是「材料 + 矿物」，所以材料采购收、材料商人不卖、矿物商人卖。</p>
     *
     * <p>判定看 tag 而不是物品 id：{@code forge:raw_materials} 本身和
     * {@code forge:raw_materials/iron} 这类子 tag 都算命中 —— 子 tag 不一定被父 tag 收进去，
     * 只查父 tag 会漏掉只挂子 tag 的模组。</p>
     */
    public static boolean isRawOre(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return stack.getTags().anyMatch(tag -> {
            ResourceLocation id = tag.location();
            return "forge".equals(id.getNamespace()) && id.getPath().startsWith("raw_materials");
        });
    }

    /** 是不是矿物（煤炭、原矿、宝石、矿物块、金属锭）—— 矿物商人的货。 */
    public static boolean isMineral(@Nullable Level level, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return categoriesOf(level, stack).contains(mineral);
    }

    /**
     * 是不是「肉类原料」—— 厨师牌的畜牧业老板卖这些。
     *
     * <p>按动物性细分品类判定（肉 / 水产 / 蛋奶 / 昆虫），而不是按物品 id 猜词根，
     * 所以模组加的新肉只要在品类表里写一条就能生效。</p>
     */
    public static boolean isMeat(@Nullable Level level, ItemStack stack) {
        if (!isIngredient(level, stack)) {
            return false;
        }
        List<String> categories = categoriesOf(level, stack);
        for (String category : animalCategories) {
            if (categories.contains(category)) {
                return true;
            }
        }
        return false;
    }

    /** 是不是「植物类原料」—— 农夫卖这些（食材里除肉以外的全部）。 */
    public static boolean isPlantIngredient(@Nullable Level level, ItemStack stack) {
        return isIngredient(level, stack) && !isMeat(level, stack);
    }

    /** 这件货符合某个收货品类（旧名保留，等价于 {@link #hasCategory}）。 */
    public static boolean accepts(@Nullable Level level, String category, ItemStack stack) {
        return hasCategory(level, category, stack);
    }

    /** 可交易的品类（当前只有食物/材料）。 */
    public static List<String> tradeable() {
        return tradeable;
    }

    /** 交易界面同步用的品类表（食物 / 材料 / 任意）。 */
    public static List<String> synced() {
        return synced;
    }

    /**
     * 品类快照，进当铺时同步给客户端。
     *
     * <p>除了价表里的货，把手写表里的物品也带上 —— 生食材（内脏、羊排这些）不一定在价表里，
     * 但玩家在当铺里翻到时要能看到真实品类，不能显示成「杂货」。</p>
     */
    public static Map<Item, List<String>> snapshot(@Nullable Level level) {
        ensureLoaded();
        Set<Item> all = new LinkedHashSet<>();
        for (ItemStack stack : PawnshopPrices.pool()) {
            all.add(stack.getItem());
        }
        all.addAll(manual.keySet());
        all.addAll(custom.keySet());

        Map<Item, List<String>> map = new HashMap<>();
        for (Item item : all) {
            List<String> categories = categoriesOf(level, new ItemStack(item));
            if (!categories.isEmpty()) {
                map.put(item, categories);
            }
        }
        return map;
    }

    // ------------------------------------------------------------------
    // 注册（API 用）
    // ------------------------------------------------------------------

    /**
     * 给某个物品追加品类（整合包 / KubeJS 用）。
     *
     * <p>会<b>覆盖</b>手写表里的同名条目，所以模组作者可以改掉默认分类。</p>
     *
     * @param itemId     物品 id，例如 {@code minecraft:beef}
     * @param categories 品类列表，例如 {@code "肉", "食物"}
     * @return 物品存在且注册成功
     */
    public static boolean registerIngredient(String itemId, String... categories) {
        ResourceLocation id = ResourceLocation.tryParse(itemId);
        if (id == null || categories == null || categories.length == 0) {
            return false;
        }
        Item item = BuiltInRegistries.ITEM.get(id);
        if (item == null || item == net.minecraft.world.item.Items.AIR) {
            LOGGER.warn("[pawnshop/category] 物品不存在：{}", itemId);
            return false;
        }
        custom.put(item, normalize(List.of(categories)));
        return true;
    }

    /** 给某个 tag 追加品类规则（影响 tag 下所有物品）。 */
    public static boolean registerTag(String tagId, String... categories) {
        ResourceLocation id = ResourceLocation.tryParse(tagId);
        if (id == null || categories == null || categories.length == 0) {
            return false;
        }
        customTags.put(id, normalize(List.of(categories)));
        manual = null; // 下次访问重算
        return true;
    }

    /** 清掉运行时注册并重新读表（整合包重载时用）。 */
    public static void invalidate() {
        custom.clear();
        customTags.clear();
        manual = null;
        tagRules = null;
        cookingCache.clear();
    }

    // ------------------------------------------------------------------
    // 内部
    // ------------------------------------------------------------------

    /** 合并同类目、去掉空串，并给食材自动补「食物」大类。 */
    private static List<String> normalize(List<String> raw) {
        Set<String> set = new LinkedHashSet<>();
        for (String one : raw) {
            if (one != null && !one.isBlank()) {
                set.add(one.trim());
            }
        }
        for (String category : ingredientCategories) {
            if (set.contains(category)) {
                set.add(foodMaterial);
                break;
            }
        }
        return List.copyOf(set);
    }

    private static List<String> manualFor(ItemStack stack) {
        ensureLoaded();
        List<String> customList = custom.get(stack.getItem());
        if (customList != null) {
            return customList;
        }
        return manual.getOrDefault(stack.getItem(), List.of());
    }

    /** 读手写表 + 展开 tag。只做一次。 */
    private static synchronized void ensureLoaded() {
        if (manual != null) {
            return;
        }
        Map<Item, List<String>> items = new HashMap<>();
        Map<ResourceLocation, List<String>> tags = new HashMap<>();

        try (InputStream in = PawnshopCategories.class
                .getResourceAsStream("/data/fast/pawnshop/data.json")) {
            if (in != null) {
                JsonObject root = JsonParser.parseReader(
                        new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                JsonObject categories = root.getAsJsonObject("categories");
                JsonObject itemsSection = categories == null ? null : categories.getAsJsonObject("items");
                JsonObject tagsSection = categories == null ? null : categories.getAsJsonObject("tags");
                readSection(itemsSection, (id, list) -> {
                    Item item = BuiltInRegistries.ITEM.get(new ResourceLocation(id));
                    if (item != null && item != net.minecraft.world.item.Items.AIR) {
                        items.put(item, normalize(list));
                    }
                });
                readSection(tagsSection, (id, list) -> {
                    ResourceLocation rl = ResourceLocation.tryParse(id);
                    if (rl != null) {
                        tags.put(rl, normalize(list));
                    }
                });
            } else {
                LOGGER.warn("[pawnshop/category] 找不到 data.json");
            }
        } catch (Exception exception) {
            LOGGER.warn("[pawnshop/category] 读品类表失败", exception);
        }

        // tag 展开：物品自己写的优先，tag 只补空缺
        for (Map.Entry<ResourceLocation, List<String>> entry : tags.entrySet()) {
            TagKey<Item> key = TagKey.create(Registries.ITEM, entry.getKey());
            BuiltInRegistries.ITEM.getTag(key).ifPresent(holders -> {
                for (Holder<Item> holder : holders) {
                    items.putIfAbsent(holder.value(), entry.getValue());
                }
            });
        }
        // 运行时注册的 tag 覆盖
        for (Map.Entry<ResourceLocation, List<String>> entry : customTags.entrySet()) {
            TagKey<Item> key = TagKey.create(Registries.ITEM, entry.getKey());
            BuiltInRegistries.ITEM.getTag(key).ifPresent(holders -> {
                for (Holder<Item> holder : holders) {
                    items.put(holder.value(), entry.getValue());
                }
            });
        }

        tagRules = tags;
        manual = items;
        LOGGER.info("[pawnshop/category] 品类表加载完成：手写 {} 条，tag 规则 {} 条",
                items.size(), tags.size());
    }

    private interface SectionReader {
        void accept(String id, List<String> categories);
    }

    private static void readSection(@Nullable JsonObject section, SectionReader reader) {
        if (section == null) {
            return;
        }
        for (Map.Entry<String, JsonElement> entry : section.entrySet()) {
            if (entry.getKey().startsWith("_") || !entry.getValue().isJsonArray()) {
                continue;
            }
            List<String> list = new ArrayList<>();
            for (JsonElement element : entry.getValue().getAsJsonArray()) {
                if (element.isJsonPrimitive()) {
                    list.add(element.getAsString());
                }
            }
            if (!list.isEmpty()) {
                reader.accept(entry.getKey(), list);
            }
        }
    }

    /** 取（必要时构建）这个配方表对应的烹饪集合。 */
    private static Cooking cooking(@Nullable Level level) {
        if (level == null) {
            return Cooking.empty;
        }
        net.minecraft.world.item.crafting.RecipeManager manager = level.getRecipeManager();
        if (manager == null) {
            return Cooking.empty;
        }
        return cookingCache.computeIfAbsent(manager, m -> buildCooking(m, level.registryAccess()));
    }

    private static Cooking buildCooking(net.minecraft.world.item.crafting.RecipeManager manager,
                                        net.minecraft.core.RegistryAccess registries) {
        Set<Item> dishItems = new java.util.HashSet<>();
        Set<Item> materialItems = new java.util.HashSet<>();
        for (net.minecraft.world.item.crafting.Recipe<?> recipe : manager.getRecipes()) {
            ResourceLocation type = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
            if (type == null || !cookingTypes.contains(type.toString())) {
                continue;
            }
            ItemStack output = recipe.getResultItem(registries);
            if (!output.isEmpty()) {
                dishItems.add(output.getItem());
            }
            for (net.minecraft.world.item.crafting.Ingredient ingredient : recipe.getIngredients()) {
                for (ItemStack option : ingredient.getItems()) {
                    if (!option.isEmpty()) {
                        materialItems.add(option.getItem());
                    }
                }
            }
        }
        return new Cooking(dishItems, materialItems);
    }

    /**
     * 给品类表里明确是食材、但价表没定价的物品补一个底价。
     *
     * <p>森罗的内脏、羊排、茶包这些不会出现在主世界商店价表里，配方反推也轮不到它们，
     * 不补价的话 {@link PawnshopPrices#pool()} 里根本没有，厨师牌就抽不到 —— 表现是
     * 「放了畜牧牌却没人卖肉」。底价只用于当铺内部结算，不动主世界商店。</p>
     *
     * <p>只读手写表，不调 {@code categoriesOf}，所以不会和 {@link PawnshopPrices#ensure()}
     * 互相递归。</p>
     */
    public static void applyIngredientBasePrices(Map<Item, Integer> prices) {
        ensureLoaded();
        for (Map.Entry<Item, List<String>> entry : manual.entrySet()) {
            if (prices.getOrDefault(entry.getKey(), 0) > 0) {
                continue;
            }
            if (!entry.getValue().contains(foodMaterial)) {
                continue;
            }
            int base = basePriceOf(entry.getValue());
            if (base > 0) {
                prices.put(entry.getKey(), base);
            }
        }
    }

    /** 食材细分的兜底价（刻意压在原版生肉 20 以下，避免抢主世界商店的价）。 */
    private static int basePriceOf(List<String> categories) {
        if (categories.contains(meat) || categories.contains(seafood)) {
            return 16;
        }
        if (categories.contains(eggDairy) || categories.contains(fruit)
                || categories.contains(mushroom)) {
            return 8;
        }
        if (categories.contains(vegetable) || categories.contains(grain)) {
            return 6;
        }
        if (categories.contains(seasoning) || categories.contains(insect)) {
            return 4;
        }
        return 0;
    }

    /** tag 规则（调试/API 查询用）。 */
    public static List<String> rulesOfTag(ResourceLocation tag) {
        ensureLoaded();
        return tagRules.getOrDefault(tag, List.of());
    }

    /** 某个品类下的全部食材（给 API 用，不缓存，调用方自行控制频率）。 */
    public static List<ItemStack> ingredients(@Nullable Level level, String category) {
        List<ItemStack> out = new ArrayList<>();
        if (category == null || category.isEmpty()) {
            return out;
        }
        for (ItemStack stack : PawnshopPrices.pool()) {
            if (categoriesOf(level, stack).contains(category)) {
                out.add(stack);
            }
        }
        return out;
    }

    /** 品类名的小写 id（给外部序列化用，中文名直接返回拼音不方便，这里用序号保证稳定）。 */
    public static String keyOf(String category) {
        return category == null ? "" : category.toLowerCase(Locale.ROOT);
    }
}
