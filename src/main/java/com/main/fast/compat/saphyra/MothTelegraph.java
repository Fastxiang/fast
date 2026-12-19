package com.main.fast.compat.saphyra;

import com.hp.saphyrareborn.boss.moth.MothCombat;
import com.hp.saphyrareborn.boss.moth.MothSkill;
import com.hp.saphyrareborn.entity.MothbossEntity;
import com.main.fast.skill.api.Area;
import com.main.fast.skill.api.BossTelegraph;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 象牙恶魔（Saphyra Reborn 的 {@link MothCombat}）的红圈预警。
 *
 * <p>所有半径、命中 tick、中心点、扇形半角和落雷延迟都直接对应当前版本的
 * MothCombat 判定；预警不参与伤害计算。落雷在 {@code scheduleBolt} 时按真实落点
 * 和延迟挂圈，真正结算的那一 tick 换成命中闪光。风暴波按真实弹道画整条通道；
 * 读条期间 Boss 的移动由 follow 预警或逐帧重画的近战圈跟随。</p>
 */
public final class MothTelegraph {
    private static final int WARN_COLOR = BossTelegraph.WARNING;
    private static final int FLASH_COLOR = 0xFFFF2018;

    private static final int SLOT_WARN = 0;
    private static final int SLOT_FLASH = 1;
    private static final int FIXED_BASE = 20;
    private static final int FIXED_COUNT = 120;
    private static final int WAVE_BASE = 160;
    private static final int WAVE_COUNT = 32;
    private static final int FLASH_TICKS = 4;

    private static final float SLASH_RADIUS = 10.5F;
    private static final float BACK_RADIUS = 8.0F;
    private static final float TWIRL_FIRST_RADIUS = 4.5F;
    private static final float TWIRL_SECOND_RADIUS = 7.2F;
    private static final float GROUND_FIRST_RADIUS = 5.2F;
    private static final float GROUND_SECOND_INNER = 4.5F;
    private static final float GROUND_SECOND_OUTER = 9.0F;
    private static final float STAB_RADIUS = 1.9F;
    private static final float TRIPLE_FIRST_RADIUS = 6.2F;
    private static final float TRIPLE_LAST_RADIUS = 7.2F;
    private static final float TRIPLE_HALF_ANGLE = 65.0F;
    private static final float BLOCK_COUNTER_RADIUS = 5.2F;

    /** STAB：t12..t18 共移动 7 次，每次 1.25。加两端命中半径后是 8.75 + 3.8。 */
    private static final float STAB_SPEED = 1.25F;
    private static final int STAB_MOVING_TICKS = 7;
    private static final float STAB_BEAM_LENGTH =
            STAB_MOVING_TICKS * STAB_SPEED + STAB_RADIUS * 2.0F;

    /** StormWave：origin+1.6 生成，每 tick 走 1.25，共 16 tick，命中半径 2.1。 */
    private static final float WAVE_SPAWN_AHEAD = 1.6F;
    private static final float WAVE_SPEED = 1.25F;
    private static final int WAVE_LIFE = 16;
    private static final float WAVE_RADIUS = 2.1F;
    private static final float WAVE_BACK = WAVE_RADIUS - WAVE_SPEED;
    private static final float WAVE_LENGTH =
            (WAVE_LIFE - 1) * WAVE_SPEED + WAVE_RADIUS * 2.0F;

    private static final Map<MothCombat, State> STATES = new IdentityHashMap<>();
    private MothTelegraph() {}

    private static final class PendingStrike {
        final int slot;
        final Vec3 center;
        final float radius;
        final int due;

        PendingStrike(int slot, Vec3 center, float radius, int due) {
            this.slot = slot;
            this.center = center;
            this.radius = radius;
            this.due = due;
        }
    }

    private static final class State {
        MothSkill active;
        int activeTick;
        int nextFixed;
        int nextWave;
        boolean primary;
        final List<PendingStrike> strikes = new ArrayList<>();
        final Set<Integer> waveSlots = new HashSet<>();
    }

    private static State state(MothCombat combat) {
        return STATES.computeIfAbsent(combat, key -> new State());
    }

    /** 每个 tick 在 tickStrikes 之前调用：clock 已经自增，正好是落雷将结算的 tick。 */
    public static void onClock(MothCombat combat, MothbossEntity boss, int clock) {
        if (boss.level().isClientSide) return;
        State state = STATES.get(combat);
        if (state == null) return;
        Iterator<PendingStrike> iterator = state.strikes.iterator();
        while (iterator.hasNext()) {
            PendingStrike strike = iterator.next();
            if (strike.due > clock) continue;
            iterator.remove();
            flash(boss, strike.slot, strike.center, 0F, Area.circle(strike.radius), FLASH_TICKS);
        }
    }

    /** scheduleBolt 返回时调用：此刻 x/y/z/radius/delay 正是 Strike 真正保存的值。 */
    public static void onStrikeScheduled(MothCombat combat, MothbossEntity boss, int clock,
                                         double x, double y, double z, int delay, double radius) {
        if (boss.level().isClientSide) return;
        State state = state(combat);
        int slot = FIXED_BASE;
        for (int i = 0; i < FIXED_COUNT; i++) {
            int candidate = FIXED_BASE + state.nextFixed++ % FIXED_COUNT;
            boolean used = false;
            for (PendingStrike pending : state.strikes) {
                if (pending.slot == candidate) {
                    used = true;
                    break;
                }
            }
            if (!used) {
                slot = candidate;
                break;
            }
        }
        Vec3 center = new Vec3(x, y, z);
        int ticks = Math.max(1, delay);
        BossTelegraph.show(boss, slot, false, center, 0F, Area.circle((float) radius),
                ticks, ticks, WARN_COLOR);
        state.strikes.add(new PendingStrike(slot, center, (float) radius, clock + ticks));
    }

    /** spawnStormWave 返回时调用：画这枚风暴波整段真实扫过的通道。 */
    public static void onWaveSpawned(MothCombat combat, MothbossEntity boss, float yawDeg) {
        if (boss.level().isClientSide) return;
        State state = state(combat);
        Vec3 origin = boss.position();
        double rad = Math.toRadians(yawDeg);
        double dx = -Math.sin(rad), dz = Math.cos(rad);
        Vec3 spawn = origin.add(dx * WAVE_SPAWN_AHEAD, 0, dz * WAVE_SPAWN_AHEAD);
        Vec3 start = spawn.add(-dx * WAVE_BACK, 0, -dz * WAVE_BACK);
        int slot = WAVE_BASE + state.nextWave++ % WAVE_COUNT;
        BossTelegraph.show(boss, slot, false, start, yawDeg,
                Area.beam(WAVE_LENGTH, WAVE_RADIUS), WAVE_LIFE, WAVE_LIFE, WARN_COLOR);
        state.waveSlots.add(slot);
    }

    public static void onSkillTick(MothCombat combat, MothbossEntity boss, MothSkill skill, int t,
                                   boolean phase2, int counterTick, double dirX, double dirZ,
                                   MothSkill postSkill) {
        if (skill == null || boss.level().isClientSide) return;
        State state = state(combat);
        if (state.active != skill || t <= state.activeTick) {
            clearSkill(boss, state);
            state.active = skill;
        }
        state.activeTick = t;
        Vec3 center = boss.position();
        float yaw = boss.getYRot();

        switch (skill) {
            case ONCE -> {
                if (t == 1) warnFollow(boss, state, Area.circle(SLASH_RADIUS), 23);
                else if (t == 24) flashAt(boss, state, SLOT_FLASH, center, 0F, Area.circle(SLASH_RADIUS));
            }
            case TWIRL -> {
                if (t == 1) {
                    warnFollow(boss, state, Area.circle(TWIRL_FIRST_RADIUS), 19);
                } else if (t == 20) {
                    flashAt(boss, state, SLOT_FLASH, center, 0F, Area.circle(TWIRL_FIRST_RADIUS));
                    warnFollow(boss, state, Area.circle(TWIRL_SECOND_RADIUS), 28);
                } else if (t == 48) {
                    flashAt(boss, state, SLOT_FLASH, center, 0F, Area.circle(TWIRL_SECOND_RADIUS));
                }
            }
            case GROUND -> {
                if (t == 1) {
                    warnFollow(boss, state, Area.circle(GROUND_FIRST_RADIUS), 27);
                } else if (t == 28) {
                    flashAt(boss, state, SLOT_FLASH, center, 0F, Area.circle(GROUND_FIRST_RADIUS));
                    warnFollow(boss, state,
                            Area.donut(GROUND_SECOND_INNER, GROUND_SECOND_OUTER), 14);
                } else if (t == 42) {
                    flashAt(boss, state, SLOT_FLASH, center, 0F,
                            Area.donut(GROUND_SECOND_INNER, GROUND_SECOND_OUTER));
                }
            }
            case BACK, BACK_ONCE -> {
                if (t == 1) {
                    warnFollow(boss, state, Area.circle(BACK_RADIUS), 15);
                } else if (t == 16) {
                    flashAt(boss, state, SLOT_FLASH, center, 0F, Area.circle(BACK_RADIUS));
                    if (skill == MothSkill.BACK_ONCE) {
                        warnFollow(boss, state, Area.circle(SLASH_RADIUS), 43);
                    }
                } else if (skill == MothSkill.BACK_ONCE && t == 59) {
                    flashAt(boss, state, SLOT_FLASH, center, 0F, Area.circle(SLASH_RADIUS));
                }
            }
            case STAB -> {
                if (t == 9) {
                    double len = Math.hypot(dirX, dirZ);
                    if (len > 1.0E-4) {
                        double dx = dirX / len, dz = dirZ / len;
                        Vec3 start = center.add(-dx * STAB_RADIUS, 0, -dz * STAB_RADIUS);
                        float beamYaw = yawOf(dx, dz);
                        showPrimary(boss, state, false, start, beamYaw,
                                Area.beam(STAB_BEAM_LENGTH, STAB_RADIUS), 3, 12, WARN_COLOR, false);
                    }
                }
            }
            case TRIPLE -> {
                if (t == 1) {
                    warnFollow(boss, state,
                            Area.sector(TRIPLE_FIRST_RADIUS, TRIPLE_HALF_ANGLE), 17);
                } else if (t == 18) {
                    flashAt(boss, state, SLOT_FLASH, center, yaw,
                            Area.sector(TRIPLE_FIRST_RADIUS, TRIPLE_HALF_ANGLE));
                    warnFollow(boss, state,
                            Area.sector(TRIPLE_FIRST_RADIUS, TRIPLE_HALF_ANGLE), 8);
                } else if (t == 26) {
                    flashAt(boss, state, SLOT_FLASH, center, yaw,
                            Area.sector(TRIPLE_FIRST_RADIUS, TRIPLE_HALF_ANGLE));
                    warnFollow(boss, state,
                            Area.sector(TRIPLE_LAST_RADIUS, TRIPLE_HALF_ANGLE), 3);
                } else if (t == 29) {
                    flashAt(boss, state, SLOT_FLASH, center, yaw,
                            Area.sector(TRIPLE_LAST_RADIUS, TRIPLE_HALF_ANGLE));
                }
            }
            case BLOCK -> {
                if (t == 1) {
                    warnFollow(boss, state, Area.circle(BLOCK_COUNTER_RADIUS), 59);
                } else if (counterTick >= 0 && t == counterTick) {
                    // tickBlock 刚把 Boss 瞬移到反击目标身后：从这里重新读条 20t。
                    warnFollow(boss, state, Area.circle(BLOCK_COUNTER_RADIUS), 20);
                } else if (counterTick >= 0 && t == counterTick + 20) {
                    flashAt(boss, state, SLOT_FLASH, center, 0F,
                            Area.circle(BLOCK_COUNTER_RADIUS));
                } else if (counterTick < 0 && t == 60) {
                    flashAt(boss, state, SLOT_FLASH, center, 0F,
                            Area.circle(BLOCK_COUNTER_RADIUS));
                }
            }
            default -> { }
        }
        // phase2 在预警几何里不改变半径；保留参数便于以后版本扩展。
        if (postSkill == null) {
            clearSkill(boss, state);
            state.active = null;
            state.activeTick = 0;
        }
    }

    public static void onSkillCancelled(MothCombat combat, MothbossEntity boss) {
        State state = STATES.get(combat);
        if (state == null || boss.level().isClientSide) return;
        clearSkill(boss, state);
        state.active = null;
        state.activeTick = 0;
    }

    public static void onReset(MothCombat combat, MothbossEntity boss) {
        if (boss.level().isClientSide) return;
        State state = STATES.remove(combat);
        if (state == null) return;
        clearSkill(boss, state);
        clearStrikes(boss, state);
        clearWaves(boss, state);
    }

    private static void clearSkill(MothbossEntity boss, State state) {
        if (state.primary) {
            BossTelegraph.clear(boss, SLOT_WARN);
            state.primary = false;
        }
    }

    private static void clearStrikes(MothbossEntity boss, State state) {
        for (PendingStrike strike : state.strikes) BossTelegraph.clear(boss, strike.slot);
        state.strikes.clear();
    }

    private static void clearWaves(MothbossEntity boss, State state) {
        for (int slot : state.waveSlots) BossTelegraph.clear(boss, slot);
        state.waveSlots.clear();
    }

    private static void warnFollow(MothbossEntity boss, State state, Area area, int ticks) {
        int n = Math.max(1, ticks);
        showPrimary(boss, state, true, boss.position(), 0F, area, n, n, WARN_COLOR, false);
    }

    private static void flashAt(MothbossEntity boss, State state, int slot, Vec3 center,
                                float yaw, Area area) {
        flash(boss, slot, center, yaw, area, FLASH_TICKS);
    }

    private static void flash(MothbossEntity boss, int slot, Vec3 center, float yaw,
                              Area area, int ticks) {
        BossTelegraph.show(boss, slot, false, center, yaw, area, 0, ticks, FLASH_COLOR);
    }

    private static void showPrimary(MothbossEntity boss, State state, boolean follow, Vec3 center,
                                    float yaw, Area area, int windup, int lifetime,
                                    int color, boolean clearAfter) {
        BossTelegraph.show(boss, SLOT_WARN, follow, center, yaw, area, windup, lifetime, color);
        state.primary = !clearAfter;
    }

    private static float yawOf(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0F;
    }

}
