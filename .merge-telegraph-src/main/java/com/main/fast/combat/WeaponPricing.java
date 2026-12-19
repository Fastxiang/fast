package com.main.fast.combat;

import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.nbt.ToolStack;
import slimeknights.tconstruct.library.tools.stat.ToolStats;

/**
 * 武器/工具的价格：**攻击力 × 4**。
 *
 * <p>匠魂武器取 {@code tconstruct:attack_damage} 这个 stat（就是 tooltip 上那个近战伤害，
 * 已经含锻造等级与材料词条的加成，所以锻得越深卖得越贵）；原版武器取
 * {@link VanillaWeaponBoost#panelOf} 算出来的目标面板减掉玩家基础 1 —— 两者都是
 * 「武器本身给玩家的攻击力加值」，同一个口径。</p>
 *
 * <p>当铺服务端价表（{@code PawnshopPrices}）和客户端价表（{@code PawnshopClientPrices}）
 * 都先问这里；返回负数表示「不是武器，走原来的价表」。</p>
 */
public final class WeaponPricing {

    private WeaponPricing() {
    }

    /** 价格系数：攻击力 × 4。 */
    public static final float pricePerAttack = 4.0F;

    /** 这件东西的价格；不是武器/工具返回 -1。 */
    public static int priceOf(ItemStack stack) {
        float attack = attackOf(stack);
        // 攻击力 <= 0 的不算武器（盾牌这类），别拿 1 块钱摆上货架
        return attack <= 0.0F ? -1 : Math.max(1, Math.round(attack * pricePerAttack));
    }

    /** 武器本身的攻击力（不含玩家基础 1）；不是武器/工具返回 -1。 */
    public static float attackOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return -1.0F;
        }
        // 匠魂：所有工具/武器都实现 IModifiable，stats 是按材质+词条实时重建的，
        // 所以锻造等级、材料加成天然算在里面，不用另外去读 NBT。
        if (stack.getItem() instanceof IModifiable) {
            ToolStack tool = ToolStack.from(stack);
            if (tool == null) {
                return -1.0F;
            }
            Float attack = tool.getStats().get(ToolStats.ATTACK_DAMAGE);
            return attack == null ? -1.0F : attack;
        }
        // 原版：panelOf 给的是含基础 1 的面板，减掉才是武器自己的加值
        float panel = VanillaWeaponBoost.panelOf(stack);
        return panel < 0.0F ? -1.0F : panel - 1.0F;
    }
}
