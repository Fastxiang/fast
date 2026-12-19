package com.main.fast.pawnshop.junk.create;

/**
 * JEI 展示用的 NBT 标记：把机械产物的数量区间挂在展示栈上，
 * 由 {@code CreateJeiChanceTooltipMixin} 在 Create 的概率行之后补一行。
 *
 * <p>只在 JEI 展示栈上出现，实际发放前会被 {@code JunkMechanicalRoll.stripDisplay} 清掉。</p>
 */
public final class JunkJeiTags {

    public static final String MIN = "fast:jei_min";
    public static final String MAX = "fast:jei_max";

    private JunkJeiTags() {
    }
}
