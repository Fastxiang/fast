package com.main.fast.compat.saphyra;

import com.hp.saphyrareborn.boss.nameless.NamelessCombat;
import com.hp.saphyrareborn.boss.nameless.NamelessSkill;
import com.hp.saphyrareborn.entity.NamelessEntity;
import com.main.fast.skill.api.Area;
import com.main.fast.skill.api.BossTelegraph;
import com.mojang.logging.LogUtils;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 无名守门人（Saphyra Reborn 1.4.4-beta 的 {@link NamelessCombat}）的判定范围预警。
 *
 * <p>全部坐标、半径、内外环、半宽、起止 tick 都逐条抄自 NamelessCombat 的伤害判定本身，
 * 用 Fast 的 {@link BossTelegraph} 广播：</p>
 *
 * <pre>
 * 技能             伤害帧(t)        判定（NamelessCombat 源码）                         预警
 * ONCE            22              hitAround(boss.pos, 6.0)                           圆 6 跟随 Boss，22t 收圈 → 命中闪
 * ONCE 剑波       30(改)          fireWaveFan（原 t22，延迟 8t）                    t0 目标脚下锁定圈 2.0，30t(1.5s) 后朝锁定方向放
 * DOUBLE          16, 24          hitAround(boss.pos, 6.0) ×2                         圆 6 跟随，两段分别 16t / 8t
 * DOUBLE_ONCE     16, 24, 62      两次 slash 6.0 + 一次 slash 6.0 + 剑波              圆 6 跟随，16/8/38t；t32 剑波锁定圈，t62 放
 * FLOAT(改)       51              hitAround(锁定落点, 6.0) + 二阶段剑波(锁定 t21)      t21 落点红圈 30t(1.5s) → t51 闪红；二阶段同帧另有剑波锁定圈
 * ROT             18..26 (偶数)   hitRing(p, 0, 3.3)，p=锚点+dir×{4.5,8.5,12.5,16.5,20.5}
 *                                 一阶段 1 条方向、二阶段 3 条方向(±26°)              每个采样圆 3.3 单独一枚，8..16t 依次收圈
 * SHIELD          76              hitAround(boss.pos, 7.0) + 剑波                     圆 7 跟随，18t（从 t58 预警起）；t46 剑波锁定圈，t76 放
 * SHIELD_SLASH    28, 45          hitAround(boss.pos, 5.0) / hitAround(boss.pos, 6.0) 圆 5 跟随 28t；圆 6 跟随 17t
 * SUPER           25, 47, 63      hitAround(boss.pos, 6.0) ×3 + 剑波                   圆 6 跟随，25/22/16t；t33 剑波锁定圈，t63 放
 * GROUND          31              立即 hitRing(锚点, 0, 5.5)                           圆 5.5 跟随，31t
 *                 55, 75, 88(改)  hitRing(锚点, 0/6/11, 6.5/11.5/16.5)                 圆 6.5、圆环 6~11.5、11~16.5，24/44/57t
 * STOMP           56              hitRing(锚点, 0, 6.0) + 8 条 hitLine(锚点, 18.5, 1.35) 圆 6 + 8 条 1.35 半宽长条，均 36t
 * BRUELLEN        26              eruption(boss.pos, 15.0)；腐雨 t30(原 t26)          圆 15 跟随 26t；t0 Boss 脚下锁定圈 3.0，30t 后放腐雨
 * </pre>
 *
 * <p>投射物（剑波 / 腐雨）本身不画任何跟随圈：只在真正出手前 30 tick 画一枚“锁定圈”，
 * 读条结束立即撤掉，出手后的判定与伤害完全沿用原版。具体见 {@link NamelessProjectileLocks}。</p>
 *
 * <p>“精确”的边界：hitRing 系列的外半径判定用的是<b>实体碰撞箱到圆心的最近点距离</b>（即碰撞箱边缘碰到圆就中），
 * 内半径用的是<b>实体坐标到圆心的距离</b>；hitLine 的宽度额外放宽 {@code 0.45×实体宽度}，向后允许 0.5 格。
 * 这里画的永远是源码里那个半径/半宽本身（长条按 -0.5 起点、19 长度画，覆盖完整判定段），
 * 不把玩家碰撞箱的半宽偷偷算进红圈半径。所有预警的中心和朝向都取判定发生那一刻 Boss/锚点的真实值；
 * 命中瞬间换成不透明高亮只持续几 tick，不执行任何伤害。</p>
 */
public final class NamelessTelegraph {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** 读条预警色：与双剑 Boss 同一套半透明橙红。 */
    public static final int WARN_COLOR = BossTelegraph.WARNING;
    /** 命中闪白色（不透明亮红），和 TwinBladeComboGoal 的收刀闪一致。 */
    public static final int FLASH_COLOR = 0xFFFF2018;
    /** 飞行中的剑波：不透明琥珀色，逐 tick 跟随真实的 BladeWave 圆心。 */
    public static final int WAVE_COLOR = 0xC8FFB030;

    // ---------------------------------------------------------------
    // 判定参数（逐字取自 Saphyra Reborn 1.4.4-beta 的 NamelessCombat）
    // ---------------------------------------------------------------
    private static final float SLASH_RADIUS = 6.0F;
    private static final float GROUND_INITIAL_RADIUS = 5.5F;
    private static final float GROUND_RING_1_OUTER = 6.5F;
    private static final float GROUND_RING_2_INNER = 6.0F;
    private static final float GROUND_RING_2_OUTER = 11.5F;
    private static final float GROUND_RING_3_INNER = 11.0F;
    private static final float GROUND_RING_3_OUTER = 16.5F;
    private static final float SHIELD_SLASH_FIRST_RADIUS = 5.0F;
    private static final float SHIELD_COUNTER_RADIUS = 7.0F;
    private static final float BRUELLEN_RADIUS = 15.0F;

    private static final float ROT_CIRCLE_RADIUS = 3.3F;
    private static final float[] ROT_DISTANCES = {4.5F, 8.5F, 12.5F, 16.5F, 20.5F};
    private static final double ROT_FAN_RAD = Math.toRadians(26.0);

    private static final float STOMP_CIRCLE_RADIUS = 6.0F;
    /** hitLineUnique 的 length；源码里 along 允许到 -0.5，所以预警从锚点后 0.5 格起画到 18.5。 */
    private static final float STOMP_LINE_LENGTH = 18.5F;
    private static final float STOMP_LINE_BACK = 0.5F;
    private static final float STOMP_LINE_HALF_WIDTH = 1.35F;
    private static final float STOMP_LINE_REACH = STOMP_LINE_LENGTH + STOMP_LINE_BACK;

    /** tickWaves：圆心到实体碰撞箱最近点距离 <= 2.0 即命中。 */
    private static final float WAVE_RADIUS = 2.0F;

    // ---------------------------------------------------------------
    // 槽位：同一个 Boss 的不同预警可以同时存在；同槽新预警覆盖旧预警。
    // ---------------------------------------------------------------
    private static final int SLOT_WARN = 0;
    private static final int SLOT_FLASH = 1;
    private static final int SLOT_GROUND_RING = 10;   // 10,11,12
    private static final int SLOT_GROUND_INITIAL = 16;
    private static final int SLOT_STOMP_CIRCLE = 20;
    private static final int SLOT_STOMP_RAY = 30;     // 30..37
    private static final int SLOT_ROT = 60;           // 60..74
    /** 腐雨弹幕落点的锁定圈。 */
    private static final int SLOT_PROJECTILE_LOCK = 150;
    /** 剑波路径预警：每一枚剑波一条通道，最多 5 条（SUPER/SHIELD 二阶段）。 */
    private static final int SLOT_PROJECTILE_LANE_BASE = 151;
    private static final int MAX_PROJECTILE_LANES = 8;

    private static final int FLASH_TICKS = 4;
    private static final int ROT_FLASH_TICKS = 3;
    private static final int WAVE_LINGER_TICKS = 2;

    private static final Map<NamelessCombat, State> STATES = new IdentityHashMap<>();

    private NamelessTelegraph() {}

    // ---------------------------------------------------------------
    // 对 NamelessCombatMixin 暴露的生命周期入口
    // ---------------------------------------------------------------

    public static void onBegin(NamelessCombat combat, NamelessEntity boss, NamelessSkill skill, boolean phase2) {
        if (skill == null || boss.level().isClientSide) return;
        State state = STATES.computeIfAbsent(combat, key -> new State());
        clearSkillSlots(boss, state);
        switch (skill) {
            case ONCE -> warnFollow(boss, state, SLOT_WARN, Area.circle(SLASH_RADIUS), 22);
            case DOUBLE, DOUBLE_ONCE -> warnFollow(boss, state, SLOT_WARN, Area.circle(SLASH_RADIUS), 16);
            case SHIELD_SLASH -> warnFollow(boss, state, SLOT_WARN,
                    Area.circle(SHIELD_SLASH_FIRST_RADIUS), 28);
            case SUPER -> warnFollow(boss, state, SLOT_WARN, Area.circle(SLASH_RADIUS), 25);
            case GROUND -> warnFollow(boss, state, SLOT_WARN, Area.circle(GROUND_INITIAL_RADIUS), 31);
            case BRUELLEN -> warnFollow(boss, state, SLOT_WARN, Area.circle(BRUELLEN_RADIUS), 26);
            default -> { }
        }
        NamelessProjectileLocks.onBegin(combat, boss, skill, phase2);
    }

    /**
     * 每个技能帧的 RETURN 调用：此时该帧的伤害判定刚执行完，anchorX/Y/Z、anchorYaw、rotDirX/Z
     * 都已经是这一帧真正用于判定的值；skillTick 就是 NamelessCombat 里的 t。
     */
    public static void onSkillTick(NamelessCombat combat, NamelessEntity boss, NamelessSkill skill, int t,
                                   boolean phase2, double anchorX, double anchorY, double anchorZ,
                                   float anchorYaw, double rotDirX, double rotDirZ) {
        if (skill == null || boss.level().isClientSide) return;
        // 只有 start/begin 之后才需要画；若状态被死亡/重置清理过，就不要凭空补圈。
        State state = STATES.get(combat);
        if (state == null) return;

        switch (skill) {
            case ONCE -> {
                if (t == 22) flashAt(boss, state, SLOT_FLASH, boss.position(), 0F, Area.circle(SLASH_RADIUS));
            }
            case DOUBLE -> tickDouble(boss, state, t, false);
            case DOUBLE_ONCE -> {
                tickDouble(boss, state, t, true);
                if (t == 62) flashAt(boss, state, SLOT_FLASH, boss.position(), 0F, Area.circle(SLASH_RADIUS));
            }
            case FLOAT -> {
                // 跳劈已改写：t21 在锁定的落点放固定红圈 30t（1.5 秒），t51 落刀时原位闪红。
                if (t == NamelessCombatTweaks.FLOAT_LOCK_TICK) {
                    Vec3 locked = new Vec3(anchorX, anchorY, anchorZ);
                    show(boss, state, SLOT_WARN, false, locked, anchorYaw,
                            Area.circle(NamelessCombatTweaks.FLOAT_SLAM_RADIUS),
                            NamelessCombatTweaks.FLOAT_WARNING_TICKS,
                            NamelessCombatTweaks.FLOAT_WARNING_TICKS, WARN_COLOR);
                } else if (t == NamelessCombatTweaks.FLOAT_SLAM_TICK) {
                    flashAt(boss, state, SLOT_FLASH, new Vec3(anchorX, anchorY, anchorZ), anchorYaw,
                            Area.circle(NamelessCombatTweaks.FLOAT_SLAM_RADIUS));
                }
            }
            case SHIELD -> {
                if (t == 58) {
                    warnFollow(boss, state, SLOT_WARN, Area.circle(SHIELD_COUNTER_RADIUS), 18);
                } else if (t == 76) {
                    flashAt(boss, state, SLOT_FLASH, boss.position(), 0F, Area.circle(SHIELD_COUNTER_RADIUS));
                }
            }
            case SHIELD_SLASH -> {
                if (t == 28) {
                    flashAt(boss, state, SLOT_FLASH, boss.position(), 0F,
                            Area.circle(SHIELD_SLASH_FIRST_RADIUS));
                    warnFollow(boss, state, SLOT_WARN, Area.circle(SLASH_RADIUS), 17);
                } else if (t == 45) {
                    flashAt(boss, state, SLOT_FLASH, boss.position(), 0F, Area.circle(SLASH_RADIUS));
                }
            }
            case SUPER -> {
                if (t == 25) {
                    flashAt(boss, state, SLOT_FLASH, boss.position(), 0F, Area.circle(SLASH_RADIUS));
                    warnFollow(boss, state, SLOT_WARN, Area.circle(SLASH_RADIUS), 22);
                } else if (t == 47) {
                    flashAt(boss, state, SLOT_FLASH, boss.position(), 0F, Area.circle(SLASH_RADIUS));
                    warnFollow(boss, state, SLOT_WARN, Area.circle(SLASH_RADIUS), 16);
                } else if (t == 63) {
                    flashAt(boss, state, SLOT_FLASH, boss.position(), 0F, Area.circle(SLASH_RADIUS));
                }
            }
            case GROUND -> tickGround(boss, state, t, anchorX, anchorY, anchorZ, anchorYaw);
            case ROT -> tickRot(boss, state, t, phase2, anchorX, anchorY, anchorZ, rotDirX, rotDirZ);
            case STOMP -> tickStomp(boss, state, t, anchorX, anchorY, anchorZ, anchorYaw);
            case BRUELLEN -> {
                if (t == 26) flashAt(boss, state, SLOT_FLASH, boss.position(), 0F, Area.circle(BRUELLEN_RADIUS));
            }
            default -> { }
        }
        NamelessProjectileLocks.onSkillTick(combat, boss, skill, t, phase2,
                anchorX, anchorY, anchorZ, anchorYaw);
    }

    public static void onSkillCleared(NamelessCombat combat, NamelessEntity boss) {
        State state = STATES.get(combat);
        if (state != null) clearSkillSlots(boss, state);
        NamelessProjectileLocks.clear(combat, boss);
    }

    public static void onReset(NamelessCombat combat, NamelessEntity boss) {
        NamelessProjectileLocks.clear(combat, boss);
        releaseAll(combat, boss);
    }

    public static void onDeath(NamelessCombat combat, NamelessEntity boss) {
        NamelessProjectileLocks.clear(combat, boss);
        releaseAll(combat, boss);
    }

    // ---------------------------------------------------------------
    // 技能帧细节
    // ---------------------------------------------------------------

    /** DOUBLE 与 DOUBLE_ONCE 共用的前两刀（t16 头顶、t24 右手），半径都是 6.0。 */
    private static void tickDouble(NamelessEntity boss, State state, int t, boolean doubleOnce) {
        if (t == 16) {
            flashAt(boss, state, SLOT_FLASH, boss.position(), 0F, Area.circle(SLASH_RADIUS));
            warnFollow(boss, state, SLOT_WARN, Area.circle(SLASH_RADIUS), 8);
        } else if (t == 24) {
            flashAt(boss, state, SLOT_FLASH, boss.position(), 0F, Area.circle(SLASH_RADIUS));
            if (doubleOnce) {
                // DOUBLE_ONCE 的第三刀在 t62，间隔正好 38t。
                warnFollow(boss, state, SLOT_WARN, Area.circle(SLASH_RADIUS), 38);
            }
        }
    }

    private static void tickGround(NamelessEntity boss, State state, int t,
                                   double anchorX, double anchorY, double anchorZ, float anchorYaw) {
        Vec3 anchor = new Vec3(anchorX, anchorY, anchorZ);
        if (t == 31) {
            // 改写后的 tickGround 先 lockAnchor，再立刻 hitRing(c, 0, 5.5) 打一下；同 tick 给后面三环挂倒计时。
            int first = NamelessCombatTweaks.GROUND_RING_1_TICK - 31;
            int second = NamelessCombatTweaks.GROUND_RING_2_TICK - 31;
            int third = NamelessCombatTweaks.GROUND_RING_3_TICK - 31;
            clearSlot(boss, state, SLOT_WARN);
            flashAt(boss, state, SLOT_GROUND_INITIAL, anchor, anchorYaw, Area.circle(GROUND_INITIAL_RADIUS));
            show(boss, state, SLOT_GROUND_RING, false, anchor, anchorYaw,
                    Area.circle(GROUND_RING_1_OUTER), first, first, WARN_COLOR);
            show(boss, state, SLOT_GROUND_RING + 1, false, anchor, anchorYaw,
                    Area.donut(GROUND_RING_2_INNER, GROUND_RING_2_OUTER), second, second, WARN_COLOR);
            show(boss, state, SLOT_GROUND_RING + 2, false, anchor, anchorYaw,
                    Area.donut(GROUND_RING_3_INNER, GROUND_RING_3_OUTER), third, third, WARN_COLOR);
        } else if (t == NamelessCombatTweaks.GROUND_RING_1_TICK) {
            flashAt(boss, state, SLOT_GROUND_RING, anchor, anchorYaw, Area.circle(GROUND_RING_1_OUTER));
        } else if (t == NamelessCombatTweaks.GROUND_RING_2_TICK) {
            flashAt(boss, state, SLOT_GROUND_RING + 1, anchor, anchorYaw,
                    Area.donut(GROUND_RING_2_INNER, GROUND_RING_2_OUTER));
        } else if (t == NamelessCombatTweaks.GROUND_RING_3_TICK) {
            flashAt(boss, state, SLOT_GROUND_RING + 2, anchor, anchorYaw,
                    Area.donut(GROUND_RING_3_INNER, GROUND_RING_3_OUTER));
        }
    }

    /**
     * ROT：t10 锁锚点后把 5×方向数 个「小圆」一次挂好。
     * 第 idx 个圆在 t = 18 + 2*idx 炸；t10 起算读条就是 8 + 2*idx tick。
     * 二阶段 rotDirections() 是正中 + 左右各 26° 共 3 条；一阶段只有正中 1 条。
     */
    private static void tickRot(NamelessEntity boss, State state, int t, boolean phase2,
                                double anchorX, double anchorY, double anchorZ,
                                double rotDirX, double rotDirZ) {
        if (t == 10) {
            double[][] dirs = rotDirections(phase2, rotDirX, rotDirZ);
            for (int d = 0; d < dirs.length; d++) {
                for (int i = 0; i < ROT_DISTANCES.length; i++) {
                    Vec3 p = new Vec3(anchorX + dirs[d][0] * ROT_DISTANCES[i], anchorY,
                            anchorZ + dirs[d][1] * ROT_DISTANCES[i]);
                    int ticks = 8 + i * 2;
                    show(boss, state, SLOT_ROT + d * ROT_DISTANCES.length + i, false, p, 0F,
                            Area.circle(ROT_CIRCLE_RADIUS), ticks, ticks, WARN_COLOR);
                }
            }
        } else if (t >= 18 && t <= 26 && (t & 1) == 0) {
            int i = (t - 18) / 2;
            double[][] dirs = rotDirections(phase2, rotDirX, rotDirZ);
            for (int d = 0; d < dirs.length; d++) {
                Vec3 p = new Vec3(anchorX + dirs[d][0] * ROT_DISTANCES[i], anchorY,
                        anchorZ + dirs[d][1] * ROT_DISTANCES[i]);
                flashAt(boss, state, SLOT_ROT + d * ROT_DISTANCES.length + i, p, 0F,
                        Area.circle(ROT_CIRCLE_RADIUS), ROT_FLASH_TICKS);
            }
        }
    }

    /** 与 NamelessCombat#rotDirections 完全同式：未归一化时退化到 (0,1)。 */
    private static double[][] rotDirections(boolean phase2, double rotDirX, double rotDirZ) {
        double len = Math.hypot(rotDirX, rotDirZ);
        double bx = len > 1.0E-4 ? rotDirX / len : 0.0;
        double bz = len > 1.0E-4 ? rotDirZ / len : 1.0;
        if (!phase2) return new double[][]{{bx, bz}};
        double cos = Math.cos(ROT_FAN_RAD);
        double sin = Math.sin(ROT_FAN_RAD);
        return new double[][]{
                {bx, bz},
                {bx * cos - bz * sin, bx * sin + bz * cos},
                {bx * cos + bz * sin, -bx * sin + bz * cos}
        };
    }

    /**
     * STOMP：t20 锁锚点（二阶段 anchorYaw 会 +22.5°），36t 后的 t56 同时结算
     * 「以锚点为圆心半径 6.0 的圆」和「从锚点出发、长 18.5、半宽 1.35 的 8 条射线」。
     */
    private static void tickStomp(NamelessEntity boss, State state, int t,
                                  double anchorX, double anchorY, double anchorZ, float anchorYaw) {
        if (t != 20 && t != 56) return;
        boolean hit = t == 56;
        Vec3 anchor = new Vec3(anchorX, anchorY, anchorZ);
        showStomp(boss, state, SLOT_STOMP_CIRCLE, anchor, anchorYaw, Area.circle(STOMP_CIRCLE_RADIUS), hit);
        for (int k = 0; k < 8; k++) {
            float rayYaw = anchorYaw + k * 45.0F;
            double rad = Math.toRadians(rayYaw);
            double fx = -Math.sin(rad);
            double fz = Math.cos(rad);
            // hitLineUnique 的 along 允许 -0.5：把长条起点向反方向挪 0.5，长度 19.0，判定段完全一致。
            Vec3 start = new Vec3(anchorX - fx * STOMP_LINE_BACK, anchorY, anchorZ - fz * STOMP_LINE_BACK);
            showStomp(boss, state, SLOT_STOMP_RAY + k, start, rayYaw,
                    Area.beam(STOMP_LINE_REACH, STOMP_LINE_HALF_WIDTH), hit);
        }
    }

    private static void showStomp(NamelessEntity boss, State state, int slot, Vec3 center,
                                  float yaw, Area area, boolean hit) {
        if (hit) {
            flashAt(boss, state, slot, center, yaw, area);
        } else {
            show(boss, state, slot, false, center, yaw, area, 36, 36, WARN_COLOR);
        }
    }

    // ---------------------------------------------------------------
    // 底层发圈 / 清圈
    // ---------------------------------------------------------------

    /**
     * 投射物出手前 1.5 秒的“锁定圈”：固定在世界坐标的红色圆形读条，windup=lifetime=ticks。
     * 只由 {@link NamelessProjectileLocks} 调用；槽位 SLOT_PROJECTILE_LOCK 与技能预警互不覆盖，
     * 由本类的 skillSlots 统一清理（技能取消/自然结束/死亡/重置时撤圈）。
     */
    public static void projectileLock(NamelessCombat combat, NamelessEntity boss, Vec3 center, float radius, int ticks) {
        if (boss.level().isClientSide) return;
        State state = STATES.get(combat);
        if (state == null) return;
        show(boss, state, SLOT_PROJECTILE_LOCK, false, center, 0F, Area.circle(radius), ticks, ticks, WARN_COLOR);
    }

    /**
     * 剑波释放前 1.5 秒的整条路径通道：按原版 fireWaveFan 的数量与扩散角，每枚剑波画一条
     * {@link Area#beam(float, float)}。起点、长度、半宽都来自真实 BladeWave 弹道：
     * origin+0.55 起、长 21.25、半宽 2.0，方向 yaw=baseYaw+扩散偏移。
     * 同一轮的通道共用固定槽位（151..），Boss 移动重画时只覆盖旧通道，不会叠圈。
     */
    public static void projectileWavePaths(NamelessCombat combat, NamelessEntity boss, Vec3 origin, float baseYaw,
                                           int count, double spreadDeg, int ticks) {
        if (boss.level().isClientSide) return;
        State state = STATES.get(combat);
        if (state == null) return;
        int n = Math.max(0, Math.min(count, MAX_PROJECTILE_LANES));
        for (int i = 0; i < MAX_PROJECTILE_LANES; i++) {
            int slot = SLOT_PROJECTILE_LANE_BASE + i;
            if (i >= n) {
                if (state.skillSlots.contains(slot)) clearSlot(boss, state, slot);
                continue;
            }
            double offset = n == 1 ? 0.0 : (i - (n - 1) * 0.5) * spreadDeg;
            float yaw = (float) (baseYaw + offset);
            double rad = Math.toRadians(yaw);
            double fx = -Math.sin(rad);
            double fz = Math.cos(rad);
            Vec3 laneStart = new Vec3(
                    origin.x + fx * NamelessProjectileLocks.WAVE_LANE_START,
                    origin.y,
                    origin.z + fz * NamelessProjectileLocks.WAVE_LANE_START);
            show(boss, state, slot, false, laneStart, yaw,
                    Area.beam(NamelessProjectileLocks.WAVE_LANE_LENGTH, NamelessProjectileLocks.WAVE_LANE_HALF_WIDTH),
                    ticks, ticks, WARN_COLOR);
        }
    }

    /** 剑波真正释放后立即撤掉全部通道预警（槽位 151..158）。 */
    public static void clearProjectilePaths(NamelessCombat combat, NamelessEntity boss) {
        State state = STATES.get(combat);
        if (state == null) return;
        for (int i = 0; i < MAX_PROJECTILE_LANES; i++) {
            int slot = SLOT_PROJECTILE_LANE_BASE + i;
            if (state.skillSlots.contains(slot)) clearSlot(boss, state, slot);
        }
    }

    private static void show(NamelessEntity boss, State state, int slot, boolean follow, Vec3 center, float yaw,
                             Area area, int windup, int lifetime, int color) {
        BossTelegraph.show(boss, slot, follow, center, yaw, area, windup, lifetime, color);
        state.skillSlots.add(slot);
    }

    /** 读条预警：跟随实体（中心每帧取实体位置，朝向取实体视线，yaw 传 0）。 */
    private static void warnFollow(NamelessEntity boss, State state, int slot, Area area, int ticks) {
        show(boss, state, slot, true, boss.position(), 0F, area, ticks, ticks, WARN_COLOR);
    }

    /** 命中闪光：固定在判定发生时的真实中心，不透明亮红，windup=0 立刻铺满，几 tick 后淡出。 */
    private static void flashAt(NamelessEntity boss, State state, int slot, Vec3 center, float yaw, Area area) {
        flashAt(boss, state, slot, center, yaw, area, FLASH_TICKS);
    }

    private static void flashAt(NamelessEntity boss, State state, int slot, Vec3 center, float yaw,
                                Area area, int ticks) {
        BossTelegraph.show(boss, slot, false, center, yaw, area, 0, ticks, FLASH_COLOR);
        state.skillSlots.add(slot);
    }

    private static void clearSlot(NamelessEntity boss, State state, int slot) {
        BossTelegraph.clear(boss, slot);
        state.skillSlots.remove(slot);
    }

    private static void clearSkillSlots(NamelessEntity boss, State state) {
        for (int slot : new ArrayList<>(state.skillSlots)) BossTelegraph.clear(boss, slot);
        state.skillSlots.clear();
    }

    private static void releaseAll(NamelessCombat combat, NamelessEntity boss) {
        State state = STATES.remove(combat);
        if (state == null) return;
        clearSkillSlots(boss, state);
    }

    private static final class State {
        final Set<Integer> skillSlots = new HashSet<>();
    }
}
