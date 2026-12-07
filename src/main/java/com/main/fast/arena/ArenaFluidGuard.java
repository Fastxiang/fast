package com.main.fast.arena;

import com.main.fast.Fast;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.EntityEvent;
import net.minecraftforge.event.entity.living.LivingBreatheEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 竞技场里的流体复位，纯事件驱动，不做周期扫描。
 *
 * <p>Forge 没有「实体进入流体」这种事件，所以用三个已经存在的触发点拼起来：</p>
 * <ul>
 *   <li>{@link EntityEvent.EnteringSection}：实体跨区块 section（16³）时检查一次，覆盖掉落 / 击飞 / 瞬移进水；</li>
 *   <li>{@link LivingBreatheEvent}：眼睛在水里时每 tick 由 {@code LivingEntity#baseTick} 触发，覆盖站在原地泡水；</li>
 *   <li>{@link LivingDamageEvent}：受到熔岩 / 岩浆块伤害时触发，覆盖站在熔岩里（火免 BOSS 靠 section 事件）。</li>
 * </ul>
 *
 * <p>命中后直接把实体传回最近的实地（{@link ArenaStructures#resetToGround}），不再累计 tick。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class ArenaFluidGuard {

    private ArenaFluidGuard() {
    }

    @SubscribeEvent
    public static void onSectionChange(EntityEvent.EnteringSection event) {
        resetIfFluid(event.getEntity());
    }

    @SubscribeEvent
    public static void onBreathe(LivingBreatheEvent event) {
        resetIfFluid(event.getEntity());
    }

    @SubscribeEvent
    public static void onLavaDamage(LivingDamageEvent event) {
        if (!event.getSource().is(DamageTypes.LAVA) && !event.getSource().is(DamageTypes.HOT_FLOOR)) return;
        resetIfFluid(event.getEntity());
    }

    private static void resetIfFluid(Entity entity) {
        if (!(entity instanceof LivingEntity living)) return;
        if (!(entity.level() instanceof ServerLevel level)) return;
        if (!ArenaDimensions.isArena(level)) return;
        if (living.isDeadOrDying()) return;
        if (living instanceof Player player && player.isSpectator()) return;
        if (!living.isInWater() && !living.isInLava()) return;
        ArenaStructures.resetToGround(level, living);
    }
}
