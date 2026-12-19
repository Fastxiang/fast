package com.main.fast.compat.saphyra;

import com.hp.saphyrareborn.boss.nameless.NamelessCombat;
import com.hp.saphyrareborn.boss.nameless.NamelessSkill;
import com.hp.saphyrareborn.entity.NamelessEntity;
import com.main.fast.mixin.saphyra.NamelessCombatAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 无名守门人所有“释放投射物”动作的 1.5 秒路径预警。
 *
 * <p>不再在目标脚下画小红圈：剑波释放前 1.5 秒，直接画出每一枚剑波<b>将要经过的整条通道</b>
 * （与真实弹道同起点、同方向、同长度、同宽度）。通道是扇形排开的：一阶段 1 条，二阶段
 * 3 条（ONCE / DOUBLE_ONCE / FLOAT）或 3→5 条（SUPER / SHIELD），扩散角与原版 fireWaveFan 完全一致。</p>
 *
 * <pre>
 * 来源（原版出手点）             通道出现      真正释放        路径中心方向
 * ONCE fireWaveFan t22           t0            t30 (延迟8t)    锁定那一刻 Boss 指向目标的方向
 * DOUBLE_ONCE fireWaveFan t62    t32           t62             同上
 * SUPER fireWaveFan t63          t33           t63             同上
 * SHIELD fireWaveFan t76         t46           t76             同上
 * FLOAT(二阶段) fireWaveFan t51  t21           t51             落点处原版朝向 anchorYaw；起点为落点 anchor
 * BRUELLEN throwRotRain t26      t0            t30 (延迟4t)    Boss 脚下半径 3.0 的腐雨落点圈（不是剑波）
 * </pre>
 *
 * <p>路径几何逐项来自 NamelessCombat：spawn = origin + dir×1.4；每 tick 位移 1.15；寿命 16 tick；
 * 命中圆半径 2.0。因此一条剑波扫过的范围正好是沿 dir 从 origin+0.55 到 origin+21.8、
 * 半宽 2.0 的通道（{@link #WAVE_LANE_START} / {@link #WAVE_LANE_LENGTH}）。</p>
 *
 * <p>ONCE、DOUBLE_ONCE、SUPER 的 Boss 会在读条期间因 stepIn 前移：通道每 tick 跟着 Boss 的
 * 实际出手原点重画，真正释放的那一帧在 fireWaveFan 的原版生成之前把通道对到当前 Boss 位置，
 * 所以最终画出来的通道与弹道完全同一条。SHIELD / FLOAT 的出手原点在锁定时已确定，画一次即可。
 * 投射物出手之后不画任何跟随圈。</p>
 */
public final class NamelessProjectileLocks {

    /** 所有投射物释放前统一的读条时长：30 tick = 1.5 秒。 */
    public static final int WARNING_TICKS = 30;

    // NamelessCombat.fireWaveFan / BladeWave / tickWaves 的原始参数。
    private static final float WAVE_SPAWN_AHEAD = 1.4F;
    private static final float WAVE_SPEED = 1.15F;
    private static final int WAVE_LIFE = 16;
    private static final float WAVE_HIT_RADIUS = 2.0F;
    /** 剑波最早能碰到实体的位置（相对 Boss 原点沿弹道）：spawn 1.4 + 首 tick 位移 1.15 − 命中半径 2.0。 */
    public static final float WAVE_LANE_START = WAVE_SPAWN_AHEAD + WAVE_SPEED - WAVE_HIT_RADIUS; // 0.55
    /** 通道长度：从最早判定位置到末次判定圆的最远端（origin + 1.4 + 16×1.15 + 2.0）。 */
    public static final float WAVE_LANE_LENGTH =
            WAVE_SPAWN_AHEAD + WAVE_LIFE * WAVE_SPEED + WAVE_HIT_RADIUS - WAVE_LANE_START; // 21.25
    /** 通道半宽：BladeWave 的命中圆半径。 */
    public static final float WAVE_LANE_HALF_WIDTH = WAVE_HIT_RADIUS;

    /** 腐雨落点锁定圈半径：腐雨池对玩家的影响范围（碰撞箱 ±3 格）。 */
    public static final float ROT_RAIN_LOCK_RADIUS = 3.0F;

    private static final Map<NamelessCombat, State> STATES = new IdentityHashMap<>();

    private NamelessProjectileLocks() {}

    private enum Kind { WAVE, ROT_RAIN }

    private static final class Pending {
        final Kind kind;
        final long dueGameTime;
        final int count;
        final double spreadDeg;
        final float aimYaw;

        Pending(Kind kind, long dueGameTime, int count, double spreadDeg, float aimYaw) {
            this.kind = kind;
            this.dueGameTime = dueGameTime;
            this.count = count;
            this.spreadDeg = spreadDeg;
            this.aimYaw = aimYaw;
        }
    }

    private static final class State {
        /** 剑波通道预警是否在读条中。 */
        boolean waveActive;
        /** FLOAT：原点固定为落点 anchor；其他技能原点跟 Boss 当前位置走。 */
        boolean waveFixedOrigin;
        float waveAimYaw;
        int waveCount;
        double waveSpreadDeg;
        int waveReleaseTick;
        long waveReleaseGameTime;
        /** 上一次画通道时的 Boss 出手原点。 */
        double laneOriginX;
        double laneOriginY;
        double laneOriginZ;
        boolean hasDrawnLanes;
        final List<Pending> pending = new ArrayList<>();
        boolean emitting;
    }

    /** fireWaveFan 的 HEAD 决定：取消原调用 / 暂用锁定朝向 / 原样放行。 */
    public record WaveFanDecision(boolean cancel, boolean overrideYaw, float yaw) {
        private static final WaveFanDecision PASS = new WaveFanDecision(false, false, 0F);
        private static final WaveFanDecision CANCEL = new WaveFanDecision(true, false, 0F);

        static WaveFanDecision aim(float yaw) {
            return new WaveFanDecision(false, true, yaw);
        }
    }

    // ---------------------------------------------------------------
    // 技能生命周期（由 NamelessTelegraph 的帧回调转发）
    // ---------------------------------------------------------------

    /** 每次 begin：丢掉上一轮留存的预警状态；给出手点太早的 ONCE 在 t0 挂好剑波通道，BRUELLEN 挂腐雨落点圈。 */
    public static void onBegin(NamelessCombat combat, NamelessEntity boss, NamelessSkill skill, boolean phase2) {
        if (boss.level().isClientSide) return;
        State state = STATES.computeIfAbsent(combat, key -> new State());
        state.waveActive = false;
        state.hasDrawnLanes = false;
        state.pending.clear();
        state.emitting = false;
        ServerLevel level = (ServerLevel) boss.level();

        switch (skill) {
            case ONCE -> lockWave(combat, boss, state, phase2, skill, 30, false, Vec3.ZERO, 0F, level);
            case BRUELLEN -> lockRotRain(combat, boss, state, level);
            default -> { }
        }
    }

    /**
     * 每个技能帧的 RETURN 调用（此时该帧的移动/伤害/原版出手都已执行完）：
     * 到锁定 tick 就画出剑波通道；还在读条且 Boss 位置变了就把通道跟着重画到当前原点。
     */
    public static void onSkillTick(NamelessCombat combat, NamelessEntity boss, NamelessSkill skill, int t,
                                   boolean phase2, double anchorX, double anchorY, double anchorZ, float anchorYaw) {
        State state = STATES.get(combat);
        if (state == null || boss.level().isClientSide) return;
        ServerLevel level = (ServerLevel) boss.level();

        switch (skill) {
            case DOUBLE_ONCE -> {
                if (t == 32) lockWave(combat, boss, state, phase2, skill, 62, false, Vec3.ZERO, 0F, level);
            }
            case SUPER -> {
                if (t == 33) lockWave(combat, boss, state, phase2, skill, 63, false, Vec3.ZERO, 0F, level);
            }
            case SHIELD -> {
                if (t == 46) lockWave(combat, boss, state, phase2, skill, 76, false, Vec3.ZERO, 0F, level);
            }
            case FLOAT -> {
                // 跳劈只有二阶段才追加剑波；落点 anchor 在 t21 已锁定，t51 才出手。
                if (t == NamelessCombatTweaks.FLOAT_LOCK_TICK && phase2) {
                    lockWave(combat, boss, state, true, skill, NamelessCombatTweaks.FLOAT_SLAM_TICK, true,
                            new Vec3(anchorX, anchorY, anchorZ), anchorYaw, level);
                }
            }
            default -> { }
        }

        if (state.waveActive && !state.waveFixedOrigin && t < state.waveReleaseTick) {
            Vec3 current = boss.position();
            if (!state.hasDrawnLanes || !sameOrigin(state, current)) {
                int ticks = (int) Math.max(1L, state.waveReleaseGameTime - level.getGameTime());
                drawLanes(combat, boss, state, current, ticks);
            }
        }
    }

    /** begin / 取消 / 自然收招 / 重置 / 死亡时丢掉未发出的队列（通道槽位由 NamelessTelegraph 统一清）。 */
    public static void clear(NamelessCombat combat, NamelessEntity boss) {
        State state = STATES.remove(combat);
        if (state == null) return;
        state.pending.clear();
        state.waveActive = false;
        state.hasDrawnLanes = false;
        state.emitting = false;
    }

    // ---------------------------------------------------------------
    // 剑波通道 / 腐雨落点圈：锁定
    // ---------------------------------------------------------------

    /** 原版 fireWaveFan 的每技能剑波数量与扩散角；phase2 一旦在本技能中生效直到技能结束不会改变。 */
    private static int waveCount(NamelessSkill skill, boolean phase2) {
        return switch (skill) {
            case ONCE, DOUBLE_ONCE -> phase2 ? 3 : 1;
            case SUPER, SHIELD -> phase2 ? 5 : 3;
            case FLOAT -> 3;
            default -> 1;
        };
    }

    private static double waveSpread(NamelessSkill skill, boolean phase2) {
        return switch (skill) {
            case ONCE, DOUBLE_ONCE -> 18.0;
            case SUPER -> phase2 ? 16.0 : 20.0;
            case SHIELD -> 20.0;
            case FLOAT -> 22.0;
            default -> 18.0;
        };
    }

    private static void lockWave(NamelessCombat combat, NamelessEntity boss, State state, boolean phase2,
                                 NamelessSkill skill, int releaseTick, boolean fixedOrigin,
                                 Vec3 originOverride, float yawOverride, ServerLevel level) {
        Vec3 origin;
        float aimYaw;
        if (fixedOrigin) {
            // FLOAT：t51 瞬移到落点后按落点保存的朝向挥剑，通道起点就是落点。
            origin = originOverride;
            aimYaw = yawOverride;
        } else {
            origin = boss.position();
            LivingEntity target = boss.getTarget();
            if (target != null && target.isAlive()) {
                aimYaw = (float) Math.toDegrees(Math.atan2(-(target.getX() - origin.x), target.getZ() - origin.z));
            } else {
                aimYaw = boss.getYRot();
            }
        }

        state.waveActive = true;
        state.waveFixedOrigin = fixedOrigin;
        state.waveAimYaw = aimYaw;
        state.waveCount = waveCount(skill, phase2);
        state.waveSpreadDeg = waveSpread(skill, phase2);
        state.waveReleaseTick = releaseTick;
        state.waveReleaseGameTime = level.getGameTime() + WARNING_TICKS;
        drawLanes(combat, boss, state, origin, WARNING_TICKS);
    }

    private static void drawLanes(NamelessCombat combat, NamelessEntity boss, State state, Vec3 origin, int ticks) {
        state.laneOriginX = origin.x;
        state.laneOriginY = origin.y;
        state.laneOriginZ = origin.z;
        state.hasDrawnLanes = true;
        NamelessTelegraph.projectileWavePaths(combat, boss, origin, state.waveAimYaw,
                state.waveCount, state.waveSpreadDeg, Math.max(1, ticks));
    }

    private static boolean sameOrigin(State state, Vec3 origin) {
        return Math.abs(state.laneOriginX - origin.x) < 1.0E-4
                && Math.abs(state.laneOriginY - origin.y) < 1.0E-4
                && Math.abs(state.laneOriginZ - origin.z) < 1.0E-4;
    }

    /** 腐雨弹幕：从 Boss 脚下升空再落回原处；锁定圈画在 Boss 脚下半径 3.0，1.5 秒后原样出手。 */
    private static void lockRotRain(NamelessCombat combat, NamelessEntity boss, State state, ServerLevel level) {
        Vec3 center = boss.position();
        state.pending.add(new Pending(Kind.ROT_RAIN, level.getGameTime() + WARNING_TICKS, 0, 0.0, 0F));
        NamelessTelegraph.projectileLock(combat, boss, center, ROT_RAIN_LOCK_RADIUS, WARNING_TICKS);
    }

    // ---------------------------------------------------------------
    // 出手钩子（NamelessCombatMixin 调用）
    // ---------------------------------------------------------------

    /**
     * 原版 fireWaveFan 的 HEAD：
     * 1. 我方在发 pending（emitting）时直接放行，走原版生成；
     * 2. ONCE t22：取消立即出手，排到通道读满 30t 的那一 tick（t30）再用锁定朝向释放；
     * 3. DOUBLE_ONCE t62 / SUPER t63 / FLOAT t51 / SHIELD t76：释放帧先把通道对到 Boss 此刻的实际原点，
     *    再把 Boss 朝向临时改成锁定朝向走原版生成。
     */
    public static WaveFanDecision beforeWaveFan(NamelessCombat combat, NamelessEntity boss,
                                                NamelessSkill skill, int skillTick, ServerLevel level,
                                                int count, double spreadDeg) {
        State state = STATES.get(combat);
        if (state == null || state.emitting) return WaveFanDecision.PASS;

        if (skill == NamelessSkill.ONCE && skillTick == 22) {
            if (!state.waveActive) return WaveFanDecision.PASS;
            long due = Math.max(state.waveReleaseGameTime, level.getGameTime() + 1);
            state.pending.add(new Pending(Kind.WAVE, due, count, spreadDeg, state.waveAimYaw));
            return WaveFanDecision.CANCEL;
        }

        boolean scheduledRelease =
                (skill == NamelessSkill.DOUBLE_ONCE && skillTick == 62)
                || (skill == NamelessSkill.SUPER && skillTick == 63)
                || (skill == NamelessSkill.FLOAT && skillTick == NamelessCombatTweaks.FLOAT_SLAM_TICK)
                || (skill == NamelessSkill.SHIELD && skillTick == 76);
        if (scheduledRelease && state.waveActive) {
            if (!state.waveFixedOrigin) {
                Vec3 origin = boss.position();
                if (!state.hasDrawnLanes || !sameOrigin(state, origin)) {
                    int remaining = (int) Math.max(1L, state.waveReleaseGameTime - level.getGameTime());
                    drawLanes(combat, boss, state, origin, remaining);
                }
            }
            float yaw = state.waveAimYaw;
            state.waveActive = false;
            return WaveFanDecision.aim(yaw);
        }
        return WaveFanDecision.PASS;
    }

    /**
     * fireWaveFan 返回后：这一轮剑波已经真正生成，通道读条到此结束（不再续画、不再跟随投射物）。
     * 不在这里立即清屏：若释放帧 Boss 因 stepIn 挪了一点点，beforeWaveFan 刚用 ticks=1 把通道对齐到
     * 真实出手原点，让这一帧的通道自然在下一 tick 过期，玩家看到的最后一条通道就与弹道完全同源。
     */
    public static void afterWaveFan(NamelessCombat combat, NamelessEntity boss) {
        State state = STATES.get(combat);
        if (state == null) return;
        state.waveActive = false;
    }

    /** 原版 throwRotRain 只会被 BRUELLEN 调用；非我方放行阶段一律先拦下，等锁定圈走满 30t 再发。 */
    public static boolean suppressRotRain(NamelessCombat combat) {
        State state = STATES.get(combat);
        return state != null && !state.emitting;
    }

    /** 在每个 server tick 的 NamelessCombat.tick() HEAD 调用：到期后原样执行被延迟的出手。 */
    public static void tick(NamelessCombat combat, NamelessEntity boss, NamelessCombatAccess access) {
        State state = STATES.get(combat);
        if (state == null || state.pending.isEmpty() || boss.level().isClientSide) return;
        ServerLevel level = (ServerLevel) boss.level();
        long now = level.getGameTime();
        Iterator<Pending> iterator = state.pending.iterator();
        while (iterator.hasNext()) {
            Pending p = iterator.next();
            if (now < p.dueGameTime) continue;
            iterator.remove();
            state.emitting = true;
            try {
                if (p.kind == Kind.WAVE) {
                    // 真正的出手帧：先把通道对齐到 Boss 此刻原点 / 朝向，再由原版 fireWaveFan 生成弹体。
                    if (state.waveActive && !state.waveFixedOrigin) {
                        drawLanes(combat, boss, state, boss.position(), 1);
                    }
                    float savedYaw = boss.getYRot();
                    boss.setYRot(p.aimYaw);
                    access.fast$fireWaveFan(level, p.count, p.spreadDeg);
                    boss.setYRot(savedYaw);
                } else {
                    access.fast$throwRotRain(level);
                }
            } finally {
                state.emitting = false;
            }
        }
    }
}
