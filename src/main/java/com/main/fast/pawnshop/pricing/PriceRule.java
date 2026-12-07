package com.main.fast.pawnshop.pricing;

import net.minecraft.world.item.ItemStack;

import java.util.function.BiPredicate;

/**
 * 一条价格修正规则。
 *
 * <p>规则之间是<b>乘算</b>：收购商 0.85、周末市集 1.2，同一个人碰上就是 0.85×1.2。
 * 全部规则默认对所有物品生效，缩小范围靠 {@link #applies}。</p>
 */
public interface PriceRule {

    /** 唯一 id（重复注册会覆盖，方便热调）。 */
    String id();

    /** 这条规则对这件货、这场交易生不生效。 */
    default boolean applies(PriceContext context, ItemStack stack) {
        return true;
    }

    /** 价格倍率：0.85 = 打八五折，1.2 = 涨两成。 */
    float multiplier(PriceContext context, ItemStack stack);

    /**
     * 最常用的一种：固定倍率 + 过滤条件。
     *
     * <pre>{@code
     * // 收购商：什么都收，但只给市场价的 85%
     * PriceRule.simple("acquirer_discount", 0.85F,
     *         (ctx, stack) -> ctx.selling() && PawnshopCategories.any.equals(ctx.category()));
     * }</pre>
     */
    static PriceRule simple(String id, float multiplier,
                            BiPredicate<PriceContext, ItemStack> filter) {
        final BiPredicate<PriceContext, ItemStack> guard = filter;
        return new PriceRule() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public boolean applies(PriceContext context, ItemStack stack) {
                return guard == null || guard.test(context, stack);
            }

            @Override
            public float multiplier(PriceContext context, ItemStack stack) {
                return multiplier;
            }
        };
    }
}
