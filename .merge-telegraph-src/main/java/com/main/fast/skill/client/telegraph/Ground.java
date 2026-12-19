package com.main.fast.skill.client.telegraph;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/** 只搜索施法层附近的碰撞面，不把地牢里的预警投到屋顶。缓存跟随单次施法释放。 */
final class Ground {
    private final Long2DoubleOpenHashMap heights = new Long2DoubleOpenHashMap();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private Level level;
    private long epoch;
    private double base;

    void begin(Level level, double y) {
        this.level = level;
        long now = level.getGameTime() / 4;
        if (epoch != now || Math.abs(base - y) > .24 || heights.size() > 32768) {
            heights.clear();
            base = y;
            epoch = now;
        }
    }

    double height(int x, int z) {
        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        double h = heights.getOrDefault(key, Double.NEGATIVE_INFINITY);
        if (h != Double.NEGATIVE_INFINITY) return h;
        h = sample(x, z);
        heights.put(key, h);
        return h;
    }

    private double sample(int x, int z) {
        int floor = Mth.floor(base - .001);
        if (!level.hasChunkAt(pos.set(x, floor, z))) return Double.NaN;
        double best = Double.NaN, delta = 2.51;
        // 从脚底向两侧搜索，半砖等非整方块使用真实碰撞面高度。
        for (int i = 0; i <= 6; i++) {
            int y = floor + ((i & 1) == 0 ? -i / 2 : (i + 1) / 2);
            pos.set(x, y, z);
            var state = level.getBlockState(pos);
            if (state.isAir()) continue;
            var shape = state.getCollisionShape(level, pos);
            if (shape.isEmpty()) continue;
            double top = y + shape.max(Direction.Axis.Y);
            double d = Math.abs(top - base);
            if (d >= delta) continue;
            // 在坡上不能选到上层方块内部的面。
            pos.set(x, Mth.floor(top + .001), z);
            if (pos.getY() > y && level.getBlockState(pos).isCollisionShapeFullBlock(level, pos)) continue;
            best = top;
            delta = d;
            if (d < .001) break;
        }
        return best;
    }
}
