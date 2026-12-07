package com.main.fast.pawnshop.api;

import com.main.fast.pawnshop.trade.PawnshopCategories;
import com.main.fast.pawnshop.trade.PawnshopGoods;
import com.main.fast.pawnshop.trade.PawnshopPrices;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.List;

/**
 * 深空当铺 · 对外 API。
 *
 * <p>整合包 / KubeJS 用这个类读写品类，不要去碰内部的 {@link PawnshopCategories}：
 * 内部实现随时会改，这里的方法签名稳定。</p>
 *
 * <p>KubeJS 调用示例：</p>
 * <pre>{@code
 * const FastPawnshop = Java.loadClass('com.main.fast.pawnshop.api.FastPawnshop')
 *
 * // 查一件货的品类
 * FastPawnshop.categoriesOf(itemstack)        // -> ['肉', '食物']
 *
 * // 追加/覆盖某个物品的品类（可多品类）
 * FastPawnshop.registerIngredient('minecraft:beef', '肉', '食物')
 * FastPawnshop.registerIngredient('kubejs:magic_meat', '肉', '食物')
 *
 * // 给整个 tag 写规则
 * FastPawnshop.registerTag('forge:raw_fishes', '水产', '食物')
 *
 * // 拿食材池
 * FastPawnshop.ingredients()                  // 全部食材
 * FastPawnshop.ingredients('肉')              // 肉类原料
 * FastPawnshop.isMeat(stack)                  // 厨师牌分派用
 * FastPawnshop.isPlantIngredient(stack)
 * }</pre>
 *
 * <p><b>厨师牌</b>内部就是按 {@link #isMeat} 分派的：畜牧業老板只卖 {@code true} 的，
 * 农夫卖 {@code false} 的（{@link #isPlantIngredient}）。所以模组作者只要把新食材注册进品类，
 * 两个厨师职业会自动认得。</p>
 */
public final class FastPawnshop {

    // ---- 大类 ----
    /** 能直接吃的东西（由 isEdible 自动判定）。 */
    public static final String FOOD = PawnshopCategories.food;
    /** 做菜用的原料，不管能不能吃；厨师牌的畜牧/农夫只卖这一类。 */
    public static final String FOOD_MATERIAL = PawnshopCategories.foodMaterial;
    public static final String MATERIAL = PawnshopCategories.material;
    /** 矿物：煤炭、原矿、宝石、矿物块、金属锭；矿物商人的货，材料商人不卖。 */
    public static final String MINERAL = PawnshopCategories.mineral;

    // ---- 食材细分 ----
    public static final String MEAT = PawnshopCategories.meat;
    public static final String SEAFOOD = PawnshopCategories.seafood;
    public static final String EGG_DAIRY = PawnshopCategories.eggDairy;
    public static final String VEGETABLE = PawnshopCategories.vegetable;
    public static final String GRAIN = PawnshopCategories.grain;
    public static final String FRUIT = PawnshopCategories.fruit;
    public static final String MUSHROOM = PawnshopCategories.mushroom;
    public static final String SEASONING = PawnshopCategories.seasoning;
    public static final String INSECT = PawnshopCategories.insect;

    private FastPawnshop() {
    }

    // ------------------------------------------------------------------
    // 品类查询
    // ------------------------------------------------------------------

    /** 一件货的全部品类；至少一条（兜底「杂货」）。 */
    public static List<String> categoriesOf(ItemStack stack) {
        return PawnshopCategories.categoriesOf(level(), stack);
    }

    /** 是否属于某个品类（精确匹配）。 */
    public static boolean hasCategory(ItemStack stack, String category) {
        return PawnshopCategories.hasCategory(level(), category, stack);
    }

    /** 是否属于某个大类（{@link #FOOD} / {@link #MATERIAL}）。 */
    public static boolean inGroup(ItemStack stack, String group) {
        return PawnshopCategories.inGroup(level(), group, stack);
    }

    /** 是不是「食物原料」（做菜用的原料，不含做好的菜）。 */
    public static boolean isIngredient(ItemStack stack) {
        return PawnshopCategories.isIngredient(level(), stack);
    }

    /**
     * 是不是肉类原料 —— 厨师牌的<b>畜牧业老板</b>卖这些。
     *
     * <p>命中「肉 / 水产 / 蛋奶 / 昆虫」任一即为 true。</p>
     */
    public static boolean isMeat(ItemStack stack) {
        return PawnshopCategories.isMeat(level(), stack);
    }

    /**
     * 是不是植物类原料 —— 厨师牌的<b>农夫</b>卖这些。
     *
     * <p>= 是食材，且不是肉类原料。</p>
     */
    public static boolean isPlantIngredient(ItemStack stack) {
        return PawnshopCategories.isPlantIngredient(level(), stack);
    }

    /** 是不是做好的菜（烹饪配方产物）。 */
    public static boolean isDish(ItemStack stack) {
        return PawnshopCategories.isDish(level(), stack);
    }

    // ------------------------------------------------------------------
    // 货品池
    // ------------------------------------------------------------------

    /** 价表里全部食材（做菜用的原料，不含做好的菜）。 */
    public static List<ItemStack> ingredients() {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack stack : PawnshopPrices.pool()) {
            if (PawnshopCategories.isIngredient(level(), stack)) {
                out.add(stack.copy());
            }
        }
        return out;
    }

    /** 某个细分品类下的全部食材，例如 {@code ingredients(MEAT)}。 */
    public static List<ItemStack> ingredients(String category) {
        return PawnshopCategories.ingredients(level(), category);
    }

    /** 某个大类的全部货品，例如 {@code goods(FOOD)} / {@code goods(MATERIAL)}。 */
    public static List<ItemStack> goods(String group) {
        return PawnshopGoods.poolOfGroup(level(), group);
    }

    /** 当铺收购价；不在价表里返回 0（当铺不收）。 */
    public static int priceOf(ItemStack stack) {
        return PawnshopPrices.priceOf(stack);
    }

    // ------------------------------------------------------------------
    // 注册
    // ------------------------------------------------------------------

    /**
     * 给物品写品类（覆盖手写表）。可传多个品类，会自动补「食物」大类。
     *
     * @return 物品存在且注册成功
     */
    public static boolean registerIngredient(String itemId, String... categories) {
        return PawnshopCategories.registerIngredient(itemId, categories);
    }

    /** 给 tag 写品类规则（该 tag 下所有物品）。 */
    public static boolean registerTag(String tagId, String... categories) {
        return PawnshopCategories.registerTag(tagId, categories);
    }

    /** 重新读品类表（整合包重载脚本后调用）。 */
    public static void reload() {
        PawnshopCategories.invalidate();
    }

    /**
     * 登记一条匠魂材料的阶段（1~3），锻造材料商人只卖 1~2 阶段的材料。
     *
     * <p><b>必须由 KubeJS 推</b>：Java 读不到脚本里的 {@code forgeStageOf}，
     * 一般在 {@code server_scripts} 顶层循环 {@code FastPawnshop.registerTinkerStage(id, stage)}。
     * 一件都没推的时候会退回匠魂自带的材料 tier 判断。</p>
     *
     * @param materialId 材料 id，例如 {@code tconstruct:copper} / {@code fast:mithril}
     * @param stage      阶段，{@code <= 0} 视为不卖
     */
    public static void registerTinkerStage(String materialId, int stage) {
        com.main.fast.pawnshop.trade.TinkerStages.register(materialId, stage);
    }

    // ------------------------------------------------------------------
    // 价格修正（特殊事件 / 特殊职业 / 特殊 NPC）
    // ------------------------------------------------------------------

    /**
     * 注册一条价格修正：基础价 × {@code multiplier}。
     *
     * <p>用来做「周末市集全场 +20%」「某个营生的买家多给 15%」「缺货事件食物涨价」
     * 这类<b>场合性</b>涨跌幅；只影响当铺内的成交，不动主世界商店，也不改价表本身。</p>
     *
     * @param id         唯一 id，重复注册会覆盖；{@code unregisterPriceRule} 用它撤掉
     * @param multiplier 倍率：0.85 = 压价 15%，1.2 = 加价 20%
     * @param category   只作用于某个收货/售货品类（{@code 食物} / {@code 材料} / {@code 矿物} /
     *                   {@code 任意}）；空串 = 所有品类
     * @param side       只作用于某个方向：{@code "buy"}（玩家买）/ {@code "sell"}（玩家卖）；
     *                   空串 = 两个方向都算
     */
    public static void registerPriceRule(String id, float multiplier, String category, String side) {
        final String wantedCategory = category == null ? "" : category;
        final String wantedSide = side == null ? "" : side.toLowerCase(java.util.Locale.ROOT);
        com.main.fast.pawnshop.pricing.PawnshopPricing.register(
                com.main.fast.pawnshop.pricing.PriceRule.simple(id, multiplier, (context, stack) -> {
                    if (!wantedCategory.isEmpty() && !wantedCategory.equals(context.category())) {
                        return false;
                    }
                    if (!wantedSide.isEmpty() && !wantedSide.equals(context.side().name().toLowerCase(java.util.Locale.ROOT))) {
                        return false;
                    }
                    return true;
                }));
    }

    /** 撤掉一条价格修正（活动结束、事件过去时调用）。 */
    public static void unregisterPriceRule(String id) {
        com.main.fast.pawnshop.pricing.PawnshopPricing.unregister(id);
    }

    /**
     * 某件货在「这个 NPC / 这个方向」下的实价（基础价 × 全部规则）。
     *
     * <p>拿不准 UI 显示对不对时用它核对；{@link #priceOf} 返回的是没算修正的基础价。</p>
     */
    public static int effectivePrice(ItemStack stack, String category, String side) {
        com.main.fast.pawnshop.pricing.PriceSide priceSide =
                "sell".equalsIgnoreCase(side)
                        ? com.main.fast.pawnshop.pricing.PriceSide.SELL
                        : com.main.fast.pawnshop.pricing.PriceSide.BUY;
        com.main.fast.pawnshop.pricing.PriceContext context =
                new com.main.fast.pawnshop.pricing.PriceContext(null, null, "", category, priceSide);
        return com.main.fast.pawnshop.pricing.PawnshopPricing.adjusted(
                PawnshopPrices.priceOf(stack), context, stack);
    }

    // ------------------------------------------------------------------
    // 内部
    // ------------------------------------------------------------------

    /** API 从服务端取一个 level 用来算烹饪配方；客户端返回 null（走同步表）。 */
    private static Level level() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? null : server.overworld();
    }
}
