package com.main.fast.pawnshop.pricing;

import com.main.fast.pawnshop.trade.PawnshopCategories;
import com.main.fast.pawnshop.trade.PawnshopGuest;
import com.main.fast.pawnshop.trade.PawnshopPrices;
import com.main.fast.pawnshop.trade.PawnshopTrader;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 当铺的「动态价格」层：基础价 × 规则倍率。
 *
 * <p>基础价永远只来自 {@link PawnshopPrices}（价表 + 配方推导），这一层只负责叠加
 * <b>场合性的涨跌幅</b>：特殊 NPC（收购商压价）、特殊事件（周末市集、缺货涨价）、
 * 特殊职业（某个营生的买家多给一点）。要加一条就 {@link #register}，
 * 不用去交易结算里到处改。</p>
 *
 * <p>规则是乘算且顺序无关；{@link #adjusted} 保证结果至少 1（不会因为打折变成白送）。</p>
 */
public final class PawnshopPricing {

    private static final Map<String, PriceRule> rules = new LinkedHashMap<>();

    private PawnshopPricing() {
    }

    /** 注册一条规则（同 id 覆盖）。 */
    public static void register(PriceRule rule) {
        if (rule != null && rule.id() != null && !rule.id().isEmpty()) {
            rules.put(rule.id(), rule);
        }
    }

    public static void unregister(String id) {
        rules.remove(id);
    }

    /** 当前生效的规则快照（调试 / 账本界面用）。 */
    public static List<PriceRule> rules() {
        return new ArrayList<>(rules.values());
    }

    /** 全部规则叠加后的倍率（没有规则命中就是 1.0）。 */
    public static float multiplier(PriceContext context, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 1.0F;
        }
        float result = 1.0F;
        for (PriceRule rule : rules.values()) {
            if (rule.applies(context, stack)) {
                result *= rule.multiplier(context, stack);
            }
        }
        return result;
    }

    /** 把一个基础价按规则换算成实价。 */
    public static int adjusted(int base, PriceContext context, ItemStack stack) {
        if (base <= 0) {
            return 0;
        }
        float multiplier = multiplier(context, stack);
        if (multiplier == 1.0F) {
            return base;
        }
        return Math.max(1, Math.round(base * multiplier));
    }

    /** 单件实价（基础价来自价表，查不到价返回 0）。 */
    public static int unitPrice(@Nullable Player player, @Nullable PawnshopTrader trader,
                                ItemStack stack, PriceSide side) {
        int base = PawnshopPrices.priceOf(stack);
        if (base <= 0) {
            return 0;
        }
        return adjusted(base, contextOf(player, trader, side), stack);
    }

    /** 一叠的实价（单价 × 数量）。 */
    public static int stackPrice(@Nullable Player player, @Nullable PawnshopTrader trader,
                                 ItemStack stack, PriceSide side) {
        return unitPrice(player, trader, stack, side) * Math.max(0, stack.getCount());
    }

    /** 一整批货的实价合计（卖家货架 / 批发价用）。 */
    public static int totalPrice(@Nullable Player player, @Nullable PawnshopTrader trader,
                                 List<ItemStack> stacks, PriceSide side) {
        int total = 0;
        for (ItemStack stack : stacks) {
            if (stack != null && !stack.isEmpty()) {
                total += stackPrice(player, trader, stack, side);
            }
        }
        return total;
    }

    /** 从「交易对面是谁」拼出上下文。 */
    public static PriceContext contextOf(@Nullable Player player, @Nullable PawnshopTrader trader,
                                         PriceSide side) {
        if (trader == null) {
            return new PriceContext(player, null, "", "", side);
        }
        String npcId = trader.entity() instanceof PawnshopGuest guest ? guest.specialId() : "";
        return new PriceContext(player, trader.entity(), npcId, trader.category(), side);
    }

    /** 内置规则（在 {@code Fast} 初始化里调一次）。 */
    public static void bootstrap() {
        // 收购商（友商）：什么都收，但只肯给市场价的 85% —— 给交不上房租的人一条砸锅卖铁的活路
        register(PriceRule.simple("acquirer_discount", 0.85F,
                (context, stack) -> context.selling()
                        && PawnshopCategories.any.equals(context.category())));
    }
}
