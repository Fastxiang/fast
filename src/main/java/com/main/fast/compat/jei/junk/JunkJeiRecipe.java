package com.main.fast.compat.jei.junk;

import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 一条旧货 JEI 条目：一份旧货 → 若干产物。
 *
 * @param input      旧货
 * @param needsWater 清洗类为 true（处理台附近需要有水）
 * @param drawMin    最少抽取次数
 * @param drawMax    最多抽取次数
 * @param outputs    可能产物
 */
public record JunkJeiRecipe(ItemStack input, boolean needsWater,
                            int drawMin, int drawMax, List<JunkJeiOutput> outputs) {
}
