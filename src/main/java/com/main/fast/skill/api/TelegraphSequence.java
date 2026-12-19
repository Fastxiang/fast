package com.main.fast.skill.api;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * 由服务端 Goal 驱动的一次施法。创建时排好节拍，start 时 tick(0)，之后每 tick 用动画的已过帧数推进。
 * 下标从 0 开始，使用连续的独立槽位。不要与其他技能共用这些槽；打断或切阶段时调用 cancel()。
 * 不注册全局计时器，不替 Boss 选择仇恨目标、扣血或处理无敌帧。
 */
public final class TelegraphSequence {
    public enum Aim { FIXED, FOLLOW, SNAPSHOT }

    /** 实际结算点，和命中闪光复用同一组参数。 */
    public record Hit(int index, int tick, Vec3 center, float yaw, Area area, int color) {
        public boolean contains(Vec3 point) {
            return area.contains(point.x - center.x, point.z - center.z, yaw);
        }

        /** 以脚底位置判定，含上下各 height 格。阵营、旁观者等由调用方过滤。 */
        public boolean contains(Entity entity, double height) {
            return Math.abs(entity.getY() - center.y) <= height && contains(entity.position());
        }

        /** 供踩塔、分摊、分散等使用。传入已筛选的参战者。 */
        public int count(Iterable<? extends Entity> participants, double height) {
            int count = 0;
            for (Entity entity : participants) if (entity.isAlive() && contains(entity, height)) count++;
            return count;
        }
    }

    private static final class Step {
        final int index, start, hit, color;
        final Entity target;
        final Area area;
        final float angle;
        final Aim aim;
        Vec3 center;
        float yaw;
        boolean visible, resolved;

        Step(int index, int start, int windup, Entity target, Vec3 center, float angle, Aim aim, Area area, int color) {
            this.index = index;
            this.start = start;
            this.hit = Math.addExact(start, windup);
            this.target = target;
            this.center = center;
            this.angle = angle;
            this.yaw = angle;
            this.aim = aim;
            this.area = Objects.requireNonNull(area);
            this.color = color;
        }

        void sample() {
            if (aim == Aim.FIXED || (aim == Aim.SNAPSHOT && center != null)) return;
            center = target.position();
            yaw = target.getViewYRot(1) + angle;
        }
    }

    private final Entity boss;
    private final int firstSlot;
    private final List<Step> steps = new ArrayList<>();
    private int last = -1, end, flash = 3;
    private boolean cancelled;

    public TelegraphSequence(Entity boss, int firstSlot) {
        this.boss = Objects.requireNonNull(boss);
        if (firstSlot < 0) throw new IllegalArgumentException("槽位必须非负");
        this.firstSlot = firstSlot;
    }

    /** 可选：命中后原地闪光并淡出，0 表示关闭。须在排招前设置。 */
    public TelegraphSequence flash(int ticks) {
        if (ticks < 0 || !steps.isEmpty() || last >= 0) throw new IllegalArgumentException("请先设置非负闪光时长");
        flash = ticks;
        return this;
    }

    private TelegraphSequence add(int start, int windup, Entity target, Vec3 point, float angle,
                                   Aim aim, Area area, int color) {
        if (last >= 0 || cancelled) throw new IllegalStateException("施法已经开始或取消");
        if (start < 0 || windup <= 0 || !Float.isFinite(angle) || steps.size() >= 128
                || firstSlot > Integer.MAX_VALUE - steps.size()) throw new IllegalArgumentException("检查时间、角度和槽位；最多 128 段");
        Step step = new Step(steps.size(), start, windup, target, point, angle, aim, area, color);
        end = Math.max(end, Math.addExact(step.hit, flash));
        steps.add(step);
        return this;
    }

    /** 开始帧是绝对偏移，不是上一段结束后的等待。相同帧可以排多个范围。 */
    public TelegraphSequence at(int start, int windup, Vec3 point, float yaw, Area area, int color) {
        return add(start, windup, null, Objects.requireNonNull(point), yaw, Aim.FIXED, area, color);
    }

    /** 读条开始时采样目标脚下位置及朝向，以后不追踪；可用于连续点名、追地火。 */
    public TelegraphSequence lock(int start, int windup, Entity target, float offset, Area area, int color) {
        return add(start, windup, Objects.requireNonNull(target), null, offset, Aim.SNAPSHOT, area, color);
    }

    /** 跟随施法者到结算。offset 为 Minecraft yaw 偏角，负左正右。 */
    public TelegraphSequence follow(int start, int windup, float offset, Area area, int color) {
        return add(start, windup, boss, null, offset, Aim.FOLLOW, area, color);
    }

    public TelegraphSequence left(int start, int windup, float radius) {
        return follow(start, windup, 0, Area.leftCleave(radius), BossTelegraph.WARNING);
    }

    public TelegraphSequence right(int start, int windup, float radius) {
        return follow(start, windup, 0, Area.rightCleave(radius), BossTelegraph.WARNING);
    }

    /** 交替半场刀；interval 是相邻两次起手之间的帧数，可小于读条。 */
    public TelegraphSequence alternate(int start, int windup, int interval, int count, float radius, boolean leftFirst) {
        checkSeries(interval, count);
        for (int i = 0; i < count; i++) {
            int t = time(start, interval, i);
            if ((i % 2 == 0) == leftFirst) left(t, windup, radius); else right(t, windup, radius);
        }
        return this;
    }

    /** 每次重新锁定一次目标当时的位置，已落地的圈不会随人移动。 */
    public TelegraphSequence chase(int start, int windup, int interval, int count, Entity target, float radius) {
        checkSeries(interval, count);
        for (int i = 0; i < count; i++) lock(time(start, interval, i), windup, target, 0, Area.circle(radius), BossTelegraph.WARNING);
        return this;
    }

    /** 沿直线铺设连续圆，支持重叠、留空或同点多次爆炸。 */
    public TelegraphSequence trail(int start, int windup, int interval, int count, Vec3 origin, Vec3 step, float radius) {
        checkSeries(interval, count);
        for (int i = 0; i < count; i++) at(time(start, interval, i), windup, origin.add(step.scale(i)), 0, Area.circle(radius), BossTelegraph.WARNING);
        return this;
    }

    /** 第一段钢铁，之后每段向外扩一层。在同一帧起手可将 interval 设为 0。 */
    public TelegraphSequence ripples(int start, int windup, int interval, int count, Vec3 origin, float thickness) {
        checkSeries(interval, count);
        for (int i = 0; i < count; i++) {
            Area ring = i == 0 ? Area.steel(thickness) : Area.donut(i * thickness, (i + 1) * thickness);
            at(time(start, interval, i), windup, origin, 0, ring, BossTelegraph.WARNING);
        }
        return this;
    }

    /** 固定中心逐段转动。interval=0 可做同时发射的放射线；负角度步长反转。 */
    public TelegraphSequence rotate(int start, int windup, int interval, int count, Vec3 origin,
                                    float yaw, float angleStep, Area area, int color) {
        checkSeries(interval, count);
        for (int i = 0; i < count; i++) at(time(start, interval, i), windup, origin, yaw + i * angleStep, area, color);
        return this;
    }

    /** 沿圆周排点。0 度从 +Z 起，正角度向 -X 转。 */
    public TelegraphSequence orbit(int start, int windup, int interval, int count, Vec3 origin,
                                   float distance, float yaw, float angleStep, Area area, int color) {
        checkSeries(interval, count);
        if (!(distance >= 0 && distance <= 256)) throw new IllegalArgumentException("请检查轨道半径");
        for (int i = 0; i < count; i++) {
            float direction = yaw + i * angleStep;
            double a = Math.toRadians(direction);
            Vec3 p = origin.add(-Math.sin(a) * distance, 0, Math.cos(a) * distance);
            at(time(start, interval, i), windup, p, direction, area, color);
        }
        return this;
    }

    private void checkSeries(int interval, int count) {
        if (interval < 0 || count < 1 || count > 128 - steps.size()) throw new IllegalArgumentException("请检查间隔和连段数量");
    }

    private static int time(int start, int interval, int i) {
        return Math.addExact(start, Math.multiplyExact(interval, i));
    }

    /** 由服务端推进。重复帧无效，跳帧按命中顺序补结算，不补过期预警。返回是否已结束。 */
    public boolean tick(int elapsed, Consumer<Hit> onHit) {
        if (boss.level().isClientSide || cancelled) return true;
        if (!boss.isAlive()) { cancel(); return true; }
        if (elapsed <= last) return elapsed >= end;
        last = elapsed;
        for (Step s : steps) {
            if (s.resolved || elapsed < s.start || s.visible) continue;
            if (s.target != null && (!s.target.isAlive() || s.target.level() != boss.level())) {
                s.resolved = true;
                continue;
            }
            s.sample();
            int remaining = s.hit - elapsed;
            if (remaining > 0) {
                boolean follow = s.aim == Aim.FOLLOW;
                BossTelegraph.show(boss, firstSlot + s.index, follow, s.center, follow ? s.angle : s.yaw,
                        s.area, remaining, remaining, s.color);
                s.visible = true;
            }
        }
        while (!cancelled) {
            Step next = null;
            for (Step s : steps) if (!s.resolved && s.hit <= elapsed && (next == null || s.hit < next.hit)) next = s;
            if (next == null) break;
            next.resolved = true;
            next.sample();
            int remaining = next.hit + flash - elapsed;
            if (remaining > 0) {
                BossTelegraph.show(boss, firstSlot + next.index, false, next.center, next.yaw,
                        next.area, 0, remaining, next.color | 0xff000000);
                next.visible = true;
            } else if (next.visible && elapsed > next.hit) {
                BossTelegraph.clear(boss, firstSlot + next.index);
            }
            onHit.accept(new Hit(next.index, next.hit, next.center, next.yaw, next.area, next.color));
            if (!boss.isAlive()) cancel();
        }
        return cancelled || elapsed >= end;
    }

    /** 仅取消本次施法已发出的有效槽位，不动其他并行技能。 */
    public void cancel() {
        if (cancelled) return;
        cancelled = true;
        for (Step s : steps) if (s.visible && last < s.hit + flash) BossTelegraph.clear(boss, firstSlot + s.index);
    }
}
