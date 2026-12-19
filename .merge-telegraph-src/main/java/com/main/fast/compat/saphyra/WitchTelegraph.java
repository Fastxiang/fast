package com.main.fast.compat.saphyra;

import com.hp.saphyrareborn.boss.witch.WitchCombat;
import com.hp.saphyrareborn.boss.witch.WitchSkill;
import com.hp.saphyrareborn.entity.WitchbossEntity;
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
 * 萨菲拉（{@link WitchCombat}）的红圈预警，一阶段和二阶段新增招式都覆盖。
 *
 * <p>近战圆、三连爪、斧击和旋转的跟随圈直接取 Boss 当前坐标；地面爆炸、
 * 月光长矛、落点圆和月牙通道使用命中判定发生时的固定坐标/朝向。所有延迟
 * 预警在真实命中 tick 换成不透明闪光，清除逻辑不会误删已出手的投射物通道。</p>
 */
public final class WitchTelegraph {
    private static final int WARN_COLOR = BossTelegraph.WARNING;
    private static final int FLASH_COLOR = 0xFFFF2018;

    private static final int SLOT_WARN = 0;
    private static final int SLOT_FLASH = 1;
    private static final int FIXED_BASE = 20;
    private static final int FIXED_COUNT = 120;
    private static final int WAVE_BASE = 160;
    private static final int WAVE_COUNT = 32;
    private static final int FLASH_TICKS = 4;

    private static final float SLASH_RADIUS = 4.5F;
    private static final float CLAW_RADIUS = 5.2F;
    private static final float CLAW2_FIRST_RADIUS = 6.0F;
    private static final float CLAW2_SECOND_RADIUS = 7.0F;
    private static final float AXE_FIRST_RADIUS = 7.0F;
    private static final float AXE_FINAL_RADIUS = 7.5F;
    private static final float GROUND_FIRST_RADIUS = 8.0F;
    private static final float GROUND_RING_INNER = 7.5F;
    private static final float GROUND_RING_OUTER = 17.0F;
    private static final float GROUND_FINAL_RADIUS = 8.0F;
    private static final float JUMP_RADIUS = 6.0F;
    private static final float SPIN_PULSE_RADIUS = 4.8F;
    private static final float SPIN_FINAL_RADIUS = 6.2F;

    /** fireLanceRay：沿轴允许 -1.0..length，侧向半宽 1.05。 */
    private static final double LANCE_LENGTH = 22.0;
    private static final float LANCE_BACK = 1.0F;
    private static final float LANCE_HALF_WIDTH = 1.05F;
    private static final float GROUND_LANCE_LENGTH = 20.0F;

    /** LunarCrescent：速度 1.2，寿命 16，命中半径 1.9；扇形起点 +1.2，径向起点 +1.3。 */
    private static final double CRESCENT_SPEED = 1.2;
    private static final int CRESCENT_LIFE = 16;
    private static final float CRESCENT_RADIUS = 1.9F;
    private static final float CRESCENT_FAN_SPAWN = 1.2F;
    private static final float CRESCENT_RADIAL_SPAWN = 1.3F;
    private static final float CRESCENT_LANE_LENGTH =
            (float) ((CRESCENT_LIFE - 1) * CRESCENT_SPEED + CRESCENT_RADIUS * 2.0);

    private static final Map<WitchCombat, State> STATES = new IdentityHashMap<>();
    private WitchTelegraph() {}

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
        WitchSkill active;
        int activeTick;
        int nextFixed;
        int nextWave;
        boolean primary;
        final List<PendingFixed> fixed = new ArrayList<>();
        final Set<Integer> waveSlots = new HashSet<>();
    }

    private static State state(WitchCombat combat) {
        return STATES.computeIfAbsent(combat, key -> new State());
    }

    public static void onSkillTick(WitchCombat combat, WitchbossEntity boss, WitchSkill skill, int t,
                                   boolean phase2, double anchorX, double anchorY, double anchorZ,
                                   float anchorYaw, double dirX, double dirZ, WitchSkill postSkill) {
        if (skill == null || boss.level().isClientSide) return;
        State state = state(combat);
        if (state.active != skill || t <= state.activeTick) {
            clearSkill(boss, state);
            state.active = skill;
        }
        state.activeTick = t;
        tickFixed(boss, state, t);

        Vec3 center = boss.position();
        Vec3 anchor = new Vec3(anchorX, anchorY, anchorZ);
        switch (skill) {
            case SLASH -> {
                if (t == 1) warnFollow(boss, state, Area.circle(SLASH_RADIUS), 14);
                else if (t == 15) flash(boss, SLOT_FLASH, center, 0F,
                        Area.circle(SLASH_RADIUS), FLASH_TICKS);
            }
            case CLAW -> {
                if (t == 1) warnFollow(boss, state, Area.circle(CLAW_RADIUS), 17);
                else if (t == 18) flash(boss, SLOT_FLASH, center, 0F,
                        Area.circle(CLAW_RADIUS), FLASH_TICKS);
            }
            case CLAW2 -> {
                if (t == 1) {
                    warnFollow(boss, state, Area.circle(CLAW2_FIRST_RADIUS), 20);
                } else if (t == 21) {
                    flash(boss, SLOT_FLASH, center, 0F,
                            Area.circle(CLAW2_FIRST_RADIUS), FLASH_TICKS);
                    warnFollow(boss, state, Area.circle(CLAW2_SECOND_RADIUS), 32);
                } else if (t == 53) {
                    flash(boss, SLOT_FLASH, center, 0F,
                            Area.circle(CLAW2_SECOND_RADIUS), FLASH_TICKS);
                }
            }
            case AXE -> {
                if (t == 1) {
                    warnFollow(boss, state, Area.circle(AXE_FIRST_RADIUS), 25);
                } else if (t == 26) {
                    flash(boss, SLOT_FLASH, center, 0F, Area.circle(AXE_FIRST_RADIUS), FLASH_TICKS);
                    warnFollow(boss, state, Area.circle(AXE_FIRST_RADIUS), 13);
                } else if (t == 39) {
                    flash(boss, SLOT_FLASH, center, 0F, Area.circle(AXE_FIRST_RADIUS), FLASH_TICKS);
                    warnFollow(boss, state, Area.circle(AXE_FIRST_RADIUS), 12);
                } else if (t == 51) {
                    flash(boss, SLOT_FLASH, center, 0F, Area.circle(AXE_FIRST_RADIUS), FLASH_TICKS);
                    warnFollow(boss, state, Area.circle(AXE_FINAL_RADIUS), 30);
                } else if (t == 81) {
                    flash(boss, SLOT_FLASH, center, 0F, Area.circle(AXE_FINAL_RADIUS), FLASH_TICKS);
                }
            }
            case SPIN -> {
                if (t == 1) {
                    warnFollow(boss, state, Area.circle(SPIN_PULSE_RADIUS), 29);
                } else if (t >= 30 && t <= 70 && (t - 25) % 10 == 5) {
                    flash(boss, SLOT_FLASH, center, 0F,
                            Area.circle(SPIN_PULSE_RADIUS), FLASH_TICKS);
                    if (t < 70) {
                        warnFollow(boss, state, Area.circle(SPIN_PULSE_RADIUS), 10);
                    } else {
                        warnFollow(boss, state, Area.circle(SPIN_FINAL_RADIUS), 10);
                    }
                } else if (t == 80) {
                    flash(boss, SLOT_FLASH, center, 0F,
                            Area.circle(SPIN_FINAL_RADIUS), FLASH_TICKS);
                }
            }
            case WAND -> {
                int shot = (t - 1) / 16;
                int local = (t - 1) % 16 + 1;
                if (shot <= 2 && local == 1) {
                    float baseYaw = yawOf(dirX, dirZ);
                    int hitTick = t + 12; // WAND_AIM=10，WAND_FIRE=13
                    if (shot == 2) {
                        addLanceWarnings(boss, state, center, baseYaw, new float[]{-20.0F, 0.0F, 20.0F},
                                LANCE_LENGTH, hitTick);
                    } else {
                        addLanceWarnings(boss, state, center, baseYaw, new float[]{0.0F},
                                LANCE_LENGTH, hitTick);
                    }
                }
            }
            case GROUND -> {
                if (t == 20) {
                    addFixed(boss, state, anchor, 0F, Area.circle(GROUND_FIRST_RADIUS), 35);
                } else if (t == 40) {
                    addFixed(boss, state, anchor, 0F,
                            Area.donut(GROUND_RING_INNER, GROUND_RING_OUTER), 58);
                } else if (t == 76) {
                    addFixed(boss, state, anchor, 0F, Area.circle(GROUND_FINAL_RADIUS), 95);
                    for (int k = 0; k < 8; k++) {
                        float rayYaw = anchorYaw + k * 45.0F;
                        double rad = Math.toRadians(rayYaw);
                        double dx = -Math.sin(rad), dz = Math.cos(rad);
                        Vec3 start = anchor.add(-dx * LANCE_BACK, 0.0, -dz * LANCE_BACK);
                        addFixed(boss, state, start, rayYaw,
                                Area.beam(GROUND_LANCE_LENGTH + LANCE_BACK, LANCE_HALF_WIDTH), 95);
                    }
                }
            }
            case JUMP -> {
                if (t == 36) {
                    addFixed(boss, state, anchor, 0F, Area.circle(JUMP_RADIUS), 46);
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

    /** fireCrescentFan 返回时调用：每枚月牙一条真实扫过的通道。 */
    public static void onCrescentFan(WitchCombat combat, WitchbossEntity boss, Vec3 origin,
                                     float baseYaw, int count, double spreadDeg) {
        if (boss.level().isClientSide || count <= 0) return;
        State state = state(combat);
        for (int i = 0; i < count; i++) {
            double offset = count == 1 ? 0.0 : (i - (count - 1) * 0.5) * spreadDeg;
            addCrescentLane(boss, state, origin, (float) (baseYaw + offset), CRESCENT_FAN_SPAWN);
        }
    }

    /** fireRadialCrescents 返回时调用：环形等角发射的每一枚月牙都有独立通道槽位。 */
    public static void onCrescentRadial(WitchCombat combat, WitchbossEntity boss, Vec3 origin,
                                        float startYaw, int count) {
        if (boss.level().isClientSide || count <= 0) return;
        State state = state(combat);
        for (int i = 0; i < count; i++) {
            addCrescentLane(boss, state, origin, startYaw + i * (360.0F / count),
                    CRESCENT_RADIAL_SPAWN);
        }
    }

    public static void onSkillCancelled(WitchCombat combat, WitchbossEntity boss) {
        State state = STATES.get(combat);
        if (state == null || boss.level().isClientSide) return;
        clearSkill(boss, state);
        state.active = null;
        state.activeTick = 0;
    }

    public static void onReset(WitchCombat combat, WitchbossEntity boss) {
        if (boss.level().isClientSide) return;
        State state = STATES.remove(combat);
        if (state == null) return;
        clearSkill(boss, state);
        for (int slot : state.waveSlots) BossTelegraph.clear(boss, slot);
        state.waveSlots.clear();
    }

    private static void addCrescentLane(WitchbossEntity boss, State state, Vec3 origin,
                                        float yawDeg, float spawnAhead) {
        double rad = Math.toRadians(yawDeg);
        double dx = -Math.sin(rad), dz = Math.cos(rad);
        double startAhead = spawnAhead + CRESCENT_SPEED - CRESCENT_RADIUS;
        Vec3 start = origin.add(dx * startAhead, 0.0, dz * startAhead);
        int slot = WAVE_BASE + state.nextWave++ % WAVE_COUNT;
        BossTelegraph.show(boss, slot, false, start, yawDeg,
                Area.beam(CRESCENT_LANE_LENGTH, CRESCENT_RADIUS),
                CRESCENT_LIFE, CRESCENT_LIFE, WARN_COLOR);
        state.waveSlots.add(slot);
    }

    private static void addLanceWarnings(WitchbossEntity boss, State state, Vec3 origin,
                                         float baseYaw, float[] offsets, double length, int hitTick) {
        for (float offset : offsets) {
            float yaw = baseYaw + offset;
            double rad = Math.toRadians(yaw);
            double dx = -Math.sin(rad), dz = Math.cos(rad);
            Vec3 start = origin.add(-dx * LANCE_BACK, 0.0, -dz * LANCE_BACK);
            addFixed(boss, state, start, yaw,
                    Area.beam((float) length + LANCE_BACK, LANCE_HALF_WIDTH), hitTick);
        }
    }

    private static void addFixed(WitchbossEntity boss, State state, Vec3 center, float yaw,
                                 Area area, int hitTick) {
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

    private static void tickFixed(WitchbossEntity boss, State state, int t) {
        Iterator<PendingFixed> iterator = state.fixed.iterator();
        while (iterator.hasNext()) {
            PendingFixed pending = iterator.next();
            if (pending.hitTick > t) continue;
            iterator.remove();
            flash(boss, pending.slot, pending.center, pending.yaw, pending.area, FLASH_TICKS);
        }
    }

    private static void clearSkill(WitchbossEntity boss, State state) {
        if (state.primary) {
            BossTelegraph.clear(boss, SLOT_WARN);
            state.primary = false;
        }
        for (PendingFixed pending : state.fixed) BossTelegraph.clear(boss, pending.slot);
        state.fixed.clear();
    }

    private static void warnFollow(WitchbossEntity boss, State state, Area area, int ticks) {
        int n = Math.max(1, ticks);
        BossTelegraph.show(boss, SLOT_WARN, true, boss.position(), 0F, area, n, n, WARN_COLOR);
        state.primary = true;
    }

    private static void flash(WitchbossEntity boss, int slot, Vec3 center, float yaw,
                              Area area, int ticks) {
        BossTelegraph.show(boss, slot, false, center, yaw, area, 0, ticks, FLASH_COLOR);
    }

    private static float yawOf(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0F;
    }
}
