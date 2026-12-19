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

    /** 界面上显示的名字（默认用 id）；内置规则会换成「收购价」这类中文名。 */
    default net.minecraft.network.chat.Component label() {
        return net.minecraft.network.chat.Component.literal(id());
    }

    /** 这条规则对这件货、这场交易生不生效。 */
    default boolean applies(PriceContext context, ItemStack stack) {
        return true;
    }

    /**
     * 是否在交易界面的「价格修正行」列出。
     *
     * <p>随机事件这类需要改由物品 tooltip 展示的规则返回 {@code false}，不写进收购价那一栏。</p>
     */
    default boolean showInAdjustments() {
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
        return simple(id, null, multiplier, filter);
    }

    /** 同上，但给界面指定一个翻译键当名字（如收购商的「收购价」）。 */
    static PriceRule simple(String id, String labelKey, float multiplier,
                            BiPredicate<PriceContext, ItemStack> filter) {
        final BiPredicate<PriceContext, ItemStack> guard = filter;
        return new PriceRule() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public net.minecraft.network.chat.Component label() {
                return labelKey == null
                        ? net.minecraft.network.chat.Component.literal(id)
                        : net.minecraft.network.chat.Component.translatable(labelKey);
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
