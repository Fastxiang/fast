package com.main.fast.compat.saphyra;

import com.hp.saphyrareborn.boss.puppet.PuppetCombat;
import com.hp.saphyrareborn.boss.puppet.PuppetSkill;
import com.hp.saphyrareborn.entity.PuppetOfYivaNemorEntity;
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
 * 伊瓦的傀儡（{@link PuppetCombat}）的红圈预警。
 *
 * <p>近战和第四式的圆心在 Boss 正前方三格且会随转向移动，所以逐 tick 用最新
 * {@code flatLook} 重画同一个固定槽位；锁方向后的第五式、第三式的裂纹、十字火柱
 * 和第三式的落地爆炸则在锁定时一次性排好，到各自真实命中 tick 换成闪光。
 * 地狱火波的通道按真实起点、速度、寿命和命中半径绘制。</p>
 */
public final class PuppetTelegraph {
    private static final int WARN_COLOR = BossTelegraph.WARNING;
    private static final int FLASH_COLOR = 0xFFFF2018;

    private static final int SLOT_WARN = 0;
    private static final int SLOT_FLASH = 1;
    private static final int FIXED_BASE = 20;
    private static final int FIXED_COUNT = 120;
    private static final int WAVE_BASE = 160;
    private static final int WAVE_COUNT = 32;
    private static final int FLASH_TICKS = 4;

    private static final float MELEE_FRONT = 3.0F;
    private static final float MELEE_RADIUS = 4.0F;
    private static final float FIFTH_RADIUS = 2.6F;
    private static final float[] FIFTH_DISTANCES = {4.5F, 9.0F, 13.5F, 18.0F};
    private static final float[] FIFTH_FAN = {-24.0F, 0.0F, 24.0F};
    private static final float[] CRACK_DISTANCES = {6.0F, 9.0F, 12.0F, 15.0F};
    private static final float CRACK_RADIUS = 2.5F;
    private static final float RISE_RADIUS = 5.2F;
    private static final float CROSS_RADIUS = 2.1F;
    private static final float CROSS_ARM = 6.2F;
    private static final float[] CROSS_X = {45.0F, -45.0F};
    private static final float[] CROSS_PLUS = {0.0F, 90.0F};

    /** InfernoWave：origin+1.6 生成，每 tick 走 1.1，共 15 tick，命中半径 1.9。 */
    private static final float WAVE_SPAWN_AHEAD = 1.6F;
    private static final float WAVE_SPEED = 1.1F;
    private static final int WAVE_LIFE = 15;
    private static final float WAVE_RADIUS = 1.9F;
    private static final float WAVE_BACK = WAVE_RADIUS - WAVE_SPEED;
    private static final float WAVE_LENGTH =
            (WAVE_LIFE - 1) * WAVE_SPEED + WAVE_RADIUS * 2.0F;

    private static final Map<PuppetCombat, State> STATES = new IdentityHashMap<>();
    private PuppetTelegraph() {}

    private static final class PendingFixed {
        final int slot;
        final Vec3 center;
        final float yaw;
        final Area area;
        final int hitTick;

        PendingFixed(int slot, Vec3 center, float yaw, Area area, int hitTick) {
            this.slot = slot;
            this.center = center;
            this.yaw = yaw;
            this.area = area;
            this.hitTick = hitTick;
        }
    }

    private static final class State {
        PuppetSkill active;
        int activeTick;
        int nextFixed;
        int nextWave;
        boolean primary;
        boolean fourthFlashed;
        final List<PendingFixed> fixed = new ArrayList<>();
        final Set<Integer> waveSlots = new HashSet<>();
    }

    private static State state(PuppetCombat combat) {
        return STATES.computeIfAbsent(combat, key -> new State());
    }

    public static void onWaveSpawned(PuppetCombat combat, PuppetOfYivaNemorEntity boss, float yawDeg) {
        if (boss.level().isClientSide) return;
        State state = state(combat);
        double rad = Math.toRadians(yawDeg);
        double dx = -Math.sin(rad), dz = Math.cos(rad);
        Vec3 spawn = boss.position().add(dx * WAVE_SPAWN_AHEAD, 0, dz * WAVE_SPAWN_AHEAD);
        Vec3 start = spawn.add(-dx * WAVE_BACK, 0, -dz * WAVE_BACK);
        int slot = WAVE_BASE + state.nextWave++ % WAVE_COUNT;
        BossTelegraph.show(boss, slot, false, start, yawDeg,
                Area.beam(WAVE_LENGTH, WAVE_RADIUS), WAVE_LIFE, WAVE_LIFE, WARN_COLOR);
        state.waveSlots.add(slot);
    }

    public static void onSkillTick(PuppetCombat combat, PuppetOfYivaNemorEntity boss, PuppetSkill skill,
                                   int t, boolean phase2, boolean fourthLanded,
                                   double dirX, double dirZ,
                                   double originX, double originY, double originZ,
                                   double crossX, double crossY, double crossZ,
                                   PuppetSkill postSkill) {
        if (skill == null || boss.level().isClientSide) return;
        State state = state(combat);
        if (state.active != skill || t <= state.activeTick) {
            clearSkill(boss, state);
            state.active = skill;
        }
        state.activeTick = t;
        tickFixed(boss, state, t);

        switch (skill) {
            case FIRST -> {
                int hitTick = t <= 28 ? 28 : 48;
                if (t == 28 || t == 48) {
                    flash(boss, SLOT_FLASH, front(boss, MELEE_FRONT), 0F,
                            Area.circle(MELEE_RADIUS), FLASH_TICKS);
                } else if (t < hitTick) {
                    warnFront(boss, state, MELEE_FRONT, MELEE_RADIUS, hitTick - t);
                }
            }
            case SECOND -> {
                if (t == 24) {
                    flash(boss, SLOT_FLASH, front(boss, MELEE_FRONT), 0F,
                            Area.circle(MELEE_RADIUS), FLASH_TICKS);
                } else if (t < 24) {
                    warnFront(boss, state, MELEE_FRONT, MELEE_RADIUS, 24 - t);
                }
            }
            case FOURTH -> {
                if (!fourthLanded) {
                    // 跳劈的落点在 t42 前的落地帧才确定，圈跟着真实前爪位置逐帧更新。
                    warnFront(boss, state, MELEE_FRONT, MELEE_RADIUS, 2);
                } else if (!state.fourthFlashed) {
                    state.fourthFlashed = true;
                    flash(boss, SLOT_FLASH, front(boss, MELEE_FRONT), 0F,
                            Area.circle(MELEE_RADIUS), FLASH_TICKS);
                }
            }
            case FIFTH -> {
                if (t == 12) {
                    Vec3 origin = new Vec3(originX, originY, originZ);
                    float baseYaw = yawOf(dirX, dirZ);
                    if (phase2) {
                        for (float off : FIFTH_FAN) {
                            addFifthRay(boss, state, origin, baseYaw + off, t);
                        }
                    } else {
                        addFifthRay(boss, state, origin, baseYaw, t);
                    }
                }
            }
            case THIRD -> {
                if (t < 23) {
                    warnFront(boss, state, MELEE_FRONT, MELEE_RADIUS, 23 - t);
                } else if (t == 23) {
                    flash(boss, SLOT_FLASH, front(boss, MELEE_FRONT), 0F,
                            Area.circle(MELEE_RADIUS), FLASH_TICKS);
                }
                if (t == 8) {
                    Vec3 origin = new Vec3(originX, originY, originZ);
                    double len = Math.hypot(dirX, dirZ);
                    double dx = len > 1.0E-4 ? dirX / len : 0.0;
                    double dz = len > 1.0E-4 ? dirZ / len : 1.0;
                    float yaw = yawOf(dx, dz);
                    for (int i = 0; i < CRACK_DISTANCES.length; i++) {
                        Vec3 p = origin.add(dx * CRACK_DISTANCES[i], 0.0, dz * CRACK_DISTANCES[i]);
                        addFixed(boss, state, p, yaw, Area.circle(CRACK_RADIUS), 25 + i * 2);
                    }
                }
                if (t == 32) {
                    warnFollow(boss, state, Area.circle(RISE_RADIUS), 11);
                } else if (t == 43) {
                    flash(boss, SLOT_FLASH, boss.position(), 0F,
                            Area.circle(RISE_RADIUS), FLASH_TICKS);
                }
            }
            case CROSS -> {
                if (t < 24) {
                    warnFront(boss, state, MELEE_FRONT, MELEE_RADIUS, 24 - t);
                } else if (t == 24) {
                    flash(boss, SLOT_FLASH, front(boss, MELEE_FRONT), 0F,
                            Area.circle(MELEE_RADIUS), FLASH_TICKS);
                }
                if (t == 1) {
                    addCross(boss, state, dirX, dirZ, crossX, crossY, crossZ, CROSS_X, 24);
                }
                if (phase2 && t == 25) {
                    addCross(boss, state, dirX, dirZ, crossX, crossY, crossZ, CROSS_PLUS, 36);
                }
            }
            default -> { }
        }

        if (postSkill == null) {
            clearSkill(boss, state);
            state.active = null;
            state.activeTick = 0;
        }
    }

    public static void onSkillCancelled(PuppetCombat combat, PuppetOfYivaNemorEntity boss) {
        State state = STATES.get(combat);
        if (state == null || boss.level().isClientSide) return;
        clearSkill(boss, state);
        state.active = null;
        state.activeTick = 0;
    }

    public static void onReset(PuppetCombat combat, PuppetOfYivaNemorEntity boss) {
        if (boss.level().isClientSide) return;
        State state = STATES.remove(combat);
        if (state == null) return;
        clearSkill(boss, state);
        for (int slot : state.waveSlots) BossTelegraph.clear(boss, slot);
        state.waveSlots.clear();
    }

    private static void addFifthRay(PuppetOfYivaNemorEntity boss, State state, Vec3 origin,
                                    float yaw, int t) {
        double rad = Math.toRadians(yaw);
        double dx = -Math.sin(rad), dz = Math.cos(rad);
        for (int i = 0; i < FIFTH_DISTANCES.length; i++) {
            Vec3 p = origin.add(dx * FIFTH_DISTANCES[i], 0.0, dz * FIFTH_DISTANCES[i]);
            addFixed(boss, state, p, yaw, Area.circle(FIFTH_RADIUS), t + 8 + i * 2);
        }
    }

    private static void addCross(PuppetOfYivaNemorEntity boss, State state,
                                 double dirX, double dirZ,
                                 double crossX, double crossY, double crossZ,
                                 float[] offsets, int firstHit) {
        Vec3 center = new Vec3(crossX, crossY, crossZ);
        float baseYaw = yawOf(dirX, dirZ);
        addFixed(boss, state, center, 0F, Area.circle(CROSS_RADIUS), firstHit);
        for (int ring : new int[]{2, 4}) {
            double distance = CROSS_ARM * ring / 4.0;
            for (float offset : offsets) {
                double rad = Math.toRadians(baseYaw + offset);
                double dx = -Math.sin(rad), dz = Math.cos(rad);
                for (int sign = -1; sign <= 1; sign += 2) {
                    Vec3 p = center.add(dx * distance * sign, 0.0, dz * distance * sign);
                    addFixed(boss, state, p, 0F, Area.circle(CROSS_RADIUS), firstHit + ring);
                }
            }
        }
    }

    private static void addFixed(PuppetOfYivaNemorEntity boss, State state, Vec3 center,
                                 float yaw, Area area, int hitTick) {
        int slot = FIXED_BASE;
        for (int i = 0; i < FIXED_COUNT; i++) {
            int candidate = FIXED_BASE + state.nextFixed++ % FIXED_COUNT;
            boolean used = false;
            for (PendingFixed pending : state.fixed) {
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
        int ticks = Math.max(1, hitTick - state.activeTick);
        BossTelegraph.show(boss, slot, false, center, yaw, area, ticks, ticks, WARN_COLOR);
        state.fixed.add(new PendingFixed(slot, center, yaw, area, hitTick));
    }

    private static void tickFixed(PuppetOfYivaNemorEntity boss, State state, int t) {
        Iterator<PendingFixed> iterator = state.fixed.iterator();
        while (iterator.hasNext()) {
            PendingFixed pending = iterator.next();
            if (pending.hitTick > t) continue;
            iterator.remove();
            flash(boss, pending.slot, pending.center, pending.yaw, pending.area, FLASH_TICKS);
        }
    }

    private static void clearSkill(PuppetOfYivaNemorEntity boss, State state) {
        if (state.primary) {
            BossTelegraph.clear(boss, SLOT_WARN);
            state.primary = false;
        }
        for (PendingFixed pending : state.fixed) BossTelegraph.clear(boss, pending.slot);
        state.fixed.clear();
        state.fourthFlashed = false;
    }

    private static void warnFront(PuppetOfYivaNemorEntity boss, State state, float front,
                                  float radius, int ticks) {
        int n = Math.max(1, ticks);
        Vec3 center = front(boss, front);
        BossTelegraph.show(boss, SLOT_WARN, false, center, 0F, Area.circle(radius),
                n, n, WARN_COLOR);
        state.primary = true;
    }

    private static void warnFollow(PuppetOfYivaNemorEntity boss, State state, Area area, int ticks) {
        int n = Math.max(1, ticks);
        BossTelegraph.show(boss, SLOT_WARN, true, boss.position(), 0F, area, n, n, WARN_COLOR);
        state.primary = true;
    }

    private static void flash(PuppetOfYivaNemorEntity boss, int slot, Vec3 center, float yaw,
                              Area area, int ticks) {
        BossTelegraph.show(boss, slot, false, center, yaw, area, 0, ticks, FLASH_COLOR);
    }

    private static Vec3 front(PuppetOfYivaNemorEntity boss, double distance) {
        Vec3 look = boss.getLookAngle();
        double dx = look.x, dz = look.z;
        double len = Math.hypot(dx, dz);
        if (len < 1.0E-4) {
            double rad = Math.toRadians(boss.getYRot());
            dx = -Math.sin(rad);
            dz = Math.cos(rad);
        } else {
            dx /= len;
            dz /= len;
        }
        Vec3 p = boss.position();
        return new Vec3(p.x + dx * distance, p.y, p.z + dz * distance);
    }

    private static float yawOf(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0F;
    }
}
