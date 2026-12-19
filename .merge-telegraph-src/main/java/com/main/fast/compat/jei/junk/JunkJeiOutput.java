package com.main.fast.compat.jei.junk;

import net.minecraft.world.item.ItemStack;

/**
 * 处理台 JEI 里的一个产物格：展示用物品栈 + 出现概率与数量范围。
 *
 * <p>概率是从 {@code junk_pools.json} 的权重估算的展示值，不参与实际抽取。</p>
 */
public record JunkJeiOutput(ItemStack stack, float chance, int countMin, int countMax) {
}
