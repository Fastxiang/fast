package com.main.fast.compat.saphyra;

import com.hp.saphyrareborn.boss.BossCastLock;
import com.hp.saphyrareborn.boss.nameless.NamelessCombat;
import com.hp.saphyrareborn.boss.nameless.NamelessVfx;
import com.hp.saphyrareborn.entity.NamelessEntity;
import com.main.fast.mixin.saphyra.NamelessCombatAccess;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * 无名守门人两个招式的时间轴改写（由 {@code NamelessCombatMixin} 调用）。
 *
 * <p><b>跳劈 FLOAT</b>（Saphyra 原版：t1 起跳，t21 把速度指向目标，t24 拍地、t30 结束）：
 * <pre>
 *   t1        起跳（沿视线反方向、向上 1.5，与原版一样）
 *   t21       记录此刻目标脚底坐标为固定落点（不再朝目标改速度/追踪）；Boss 悬停
 *             同时开始 1.5 秒（30 tick）红圈预警
 *   t51       瞬移到固定落点并落刀：对落点半径 6.0、倍率 1.05、腐化 10 的 hitAround；
 *             二阶段照旧追加 3 道剑波
 *   t57       结算结束（51→57 留 6 tick 落地收招，然后原版的 repeats 逻辑继续/收招）
 * </pre>
 * t21 锁定后落点不再改变，玩家走出红圈就不会被这刀打中。
 *
 * <p><b>三连环 GROUND</b>（原版 t55/t68/t81 三环，间隔 13t）：
 * <pre>
 *   t55       第一环（0~6.5）照旧
 *   t75       第二环（6~11.5）——第一环之后整 20 tick = 1 秒才爆
 *   t88       第三环（11~16.5）——保持后两环原本的 13 tick 间隔
 * </pre>
 * 三环的伤害参数（内外半径、倍率、腐化、柱子数量）完全沿用原版 detonateGroundRing 的参数；
 * t31 的立即小范围伤害（5.5）保持不变，只是把地面倒计时环的时长同步改成 24 / 44 / 57 tick。
 * 想再调时间，只改下面的常量即可，{@link NamelessTelegraph} 的预警时长也直接引用这些常量。
 */
public final class NamelessCombatTweaks {

    /** FLOAT：t21 锁定落点并开始 1.5 秒红圈。 */
    public static final int FLOAT_LOCK_TICK = 21;
    /** 红圈/读条精确 30 tick = 1.5 秒（20 TPS）。 */
    public static final int FLOAT_WARNING_TICKS = 30;
    /** 红圈收圈并瞬移落刀。 */
    public static final int FLOAT_SLAM_TICK = FLOAT_LOCK_TICK + FLOAT_WARNING_TICKS;
    /** 落刀后的收招 tick；到此才允许 tickSkill 的原版 finishOrRepeat 结束/重放 FLOAT。 */
    public static final int FLOAT_END_TICK = FLOAT_SLAM_TICK + 6;

    /** 落刀判定的半径（原版 hitAround 的 6.0）与倍率/腐化。 */
    public static final float FLOAT_SLAM_RADIUS = 6.0F;
    public static final double FLOAT_SLAM_MULTIPLIER = 1.05;
    public static final double FLOAT_SLAM_ROT = 10.0;

    /** 三连环：第一环/第二环/第三环的结算 tick。 */
    public static final int GROUND_RING_1_TICK = 55;
    public static final int GROUND_RING_2_TICK = GROUND_RING_1_TICK + 20; // 第一次爆发后整 1 秒
    public static final int GROUND_RING_3_TICK = GROUND_RING_2_TICK + 13; // 后两环保留原版 13t 间隔

    private NamelessCombatTweaks() {}

    /**
     * 替换原 NamelessCombat#tickFloat(ServerLevel, int)。返回 false 的地方和原版一样：
     * t21 时目标已消失就中止整套 FLOAT（tickSkill 会走 aborted 的原版收尾）。
     */
    public static boolean tickFloat(NamelessCombat combat, NamelessEntity boss, NamelessCombatAccess access,
                                    ServerLevel level, int t) {
        if (t == 1) {
            // 原版起跳：沿视线水平反方向冲出去并向上 1.5，同时打一枚起跳尘环。
            Vec3 look = boss.getLookAngle();
            boss.setDeltaMovement(-look.x, 1.5, -look.z);
            boss.hurtMarked = true;
            level.sendParticles(ParticleTypes.POOF, boss.getX(), boss.getY(), boss.getZ(),
                    10, 0.5, 0.5, 0.5, 0.1);
            NamelessVfx.send(level, (byte) 1, boss.position(), boss.getYRot(), 2.5F,
                    NamelessVfx.ring(4, 0.0));
        }

        if (t == FLOAT_LOCK_TICK) {
            LivingEntity target = boss.getTarget();
            if (target == null || !target.isAlive()) return false;

            // 固定落点：就是此刻目标的脚底位置。之后不再读目标位置，也不再改速度追踪它。
            double x = target.getX();
            double y = target.getY();
            double z = target.getZ();
            access.fast$setAnchorX(x);
            access.fast$setAnchorY(y);
            access.fast$setAnchorZ(z);
            access.fast$setAnchorYaw(boss.getYRot());

            // 悬停在空中，并用原版 BossCastLock 把移动速度按住 30 tick（不挡伤害），
            // 这样红圈读条期间 Boss 不会因为寻路 AI 漂走。
            boss.setDeltaMovement(Vec3.ZERO);
            boss.hurtMarked = true;
            BossCastLock.lock(boss, FLOAT_WARNING_TICKS);

            // 原版自己的地面预警环也改成 30 tick，和 Fast 的红圈读条同一帧开始/结束。
            NamelessVfx.send(level, (byte) 2, new Vec3(x, y, z), boss.getYRot(), FLOAT_SLAM_RADIUS,
                    NamelessVfx.ring(FLOAT_WARNING_TICKS, 0.0));
        }

        if (t == FLOAT_SLAM_TICK) {
            Vec3 locked = new Vec3(access.fast$getAnchorX(), access.fast$getAnchorY(), access.fast$getAnchorZ());
            float lockedYaw = access.fast$getAnchorYaw();

            // 跳到红圈落点：瞬移并把位置/朝向写死，之后这一刀的所有判定都以落点圆心结算。
            boss.moveTo(locked.x, locked.y, locked.z, lockedYaw, boss.getXRot());
            boss.setDeltaMovement(0.0, -0.5, 0.0);
            boss.hurtMarked = true;

            access.fast$sound(level, "entity.player.attack.sweep", SoundSource.NEUTRAL, 2.0F, 1.0F);
            access.fast$hitAround(level, locked, FLOAT_SLAM_RADIUS, FLOAT_SLAM_MULTIPLIER, FLOAT_SLAM_ROT);
            NamelessVfx.send(level, (byte) 0, locked, lockedYaw, 5.5F, 2);
            NamelessVfx.send(level, (byte) 1, locked, lockedYaw, 6.0F, NamelessVfx.ring(6, 0.0));
            if (access.fast$isPhase2()) access.fast$fireWaveFan(level, 3, 22.0);
        }
        return true;
    }

    /** 替换原 NamelessCombat#tickGround(ServerLevel, int)：三连环按新时间轴调用原版结算方法。 */
    public static void tickGround(NamelessCombat combat, NamelessEntity boss, NamelessCombatAccess access,
                                  ServerLevel level, int t) {
        if (t == 31) {
            access.fast$lockAnchor();
            Vec3 c = access.fast$anchorPos();
            float yaw = access.fast$getAnchorYaw();
            access.fast$sound(level, "entity.generic.explode", SoundSource.NEUTRAL, 2.0F, 1.0F);
            level.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 10, 2.2, 0.4, 2.2, 0.01);
            access.fast$hitRing(level, c, 0.0, 5.5, 1.0, 10.0);
            NamelessVfx.send(level, (byte) 1, c, yaw, 5.5F, NamelessVfx.ring(6, 0.0));
            // 三环的原版倒计时环时长分别对齐到新的结算 tick：55-31=24、75-31=44、88-31=57。
            NamelessVfx.send(level, (byte) 2, c, yaw, 6.5F,
                    NamelessVfx.ring(GROUND_RING_1_TICK - 31, 0.0));
            NamelessVfx.send(level, (byte) 2, c, yaw, 11.5F,
                    NamelessVfx.ring(GROUND_RING_2_TICK - 31, 6.0));
            NamelessVfx.send(level, (byte) 2, c, yaw, 16.5F,
                    NamelessVfx.ring(GROUND_RING_3_TICK - 31, 11.0));
        }
        if (t == GROUND_RING_1_TICK) {
            access.fast$detonateGroundRing(level, 0.0, 6.5, 4.8, 6, 1.0, 20.0, 8, 1.05F);
        }
        if (t == GROUND_RING_2_TICK) {
            access.fast$detonateGroundRing(level, 6.0, 11.5, 8.8, 10, 1.05, 25.0, 9, 0.92F);
        }
        if (t == GROUND_RING_3_TICK) {
            access.fast$detonateGroundRing(level, 11.0, 16.5, 13.8, 14, 1.1, 30.0, 10, 0.8F);
        }
    }
}
