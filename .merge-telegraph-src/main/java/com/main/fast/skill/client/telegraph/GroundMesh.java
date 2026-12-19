package com.main.fast.skill.client.telegraph;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** 将局部凸四边形按地图行、列裁剪后平铺。不会跨台阶拉伸三角形，也不沿方块把圆边取整。 */
final class GroundMesh {
    private final Ground ground;
    private final VertexConsumer vertices;
    private final Matrix4f pose;
    private final Vec3 camera, origin;
    private final double cos, sin;
    private final Polygon src = new Polygon(), tmp = new Polygon(), row = new Polygon(), tile = new Polygon();

    GroundMesh(Ground ground, VertexConsumer vertices, Matrix4f pose, Vec3 camera, Vec3 origin, float yaw) {
        this.ground = ground;
        this.vertices = vertices;
        this.pose = pose;
        this.camera = camera;
        this.origin = origin;
        cos = Math.cos(Math.toRadians(yaw));
        sin = Math.sin(Math.toRadians(yaw));
    }

    private void point(double x, double z) {
        src.add(origin.x + cos * x - sin * z, origin.z + sin * x + cos * z);
    }

    void quad(double ax, double az, double bx, double bz, double cx, double cz, double dx, double dz, int color) {
        if ((color >>> 24) == 0) return;
        src.n = 0;
        point(ax, az); point(bx, bz); point(cx, cz); point(dx, dz);
        int minZ = Math.max(Mth.floor(camera.z) - 96, src.min(false));
        int maxZ = Math.min(Mth.floor(camera.z) + 96, src.max(false));
        for (int z = minZ; z <= maxZ; z++) {
            tmp.clip(src, false, z, true);
            row.clip(tmp, false, z + 1, false);
            if (row.n < 3) continue;
            int minX = Math.max(Mth.floor(camera.x) - 96, row.min(true));
            int maxX = Math.min(Mth.floor(camera.x) + 96, row.max(true));
            for (int x = minX; x <= maxX; x++) {
                tmp.clip(row, true, x, true);
                tile.clip(tmp, true, x + 1, false);
                if (tile.n < 3) continue;
                double height = ground.height(x, z);
                if (!Double.isFinite(height)) continue;
                float y = (float) (height - camera.y + .024);
                for (int i = 1; i + 1 < tile.n; i += 2) {
                    emit(0, y, color);
                    emit(i, y, color);
                    emit(i + 1, y, color);
                    emit(Math.min(i + 2, tile.n - 1), y, color);
                }
            }
        }
    }

    private void emit(int i, float y, int argb) {
        vertices.vertex(pose, (float) (tile.x[i] - camera.x), y, (float) (tile.z[i] - camera.z))
                .color(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24).endVertex();
    }

    /** 凸四边形裁四次，最多八点。复用缓冲区，避免逐格分配。 */
    private static final class Polygon {
        final double[] x = new double[12], z = new double[12];
        int n;
        void add(double a, double b) { x[n] = a; z[n++] = b; }
        int min(boolean horizontal) {
            double[] a = horizontal ? x : z;
            double v = a[0];
            for (int i = 1; i < n; i++) v = Math.min(v, a[i]);
            return Mth.floor(v);
        }
        int max(boolean horizontal) {
            double[] a = horizontal ? x : z;
            double v = a[0];
            for (int i = 1; i < n; i++) v = Math.max(v, a[i]);
            return Mth.ceil(v) - 1;
        }
        void clip(Polygon from, boolean horizontal, double edge, boolean lower) {
            n = 0;
            double[] a = horizontal ? from.x : from.z;
            for (int i = 0, j = from.n - 1; i < from.n; j = i++) {
                boolean in = lower ? a[i] >= edge : a[i] <= edge;
                boolean prev = lower ? a[j] >= edge : a[j] <= edge;
                if (prev != in) {
                    double t = (edge - a[j]) / (a[i] - a[j]);
                    add(from.x[j] + (from.x[i] - from.x[j]) * t, from.z[j] + (from.z[i] - from.z[j]) * t);
                }
                if (in) add(from.x[i], from.z[i]);
            }
        }
    }
}
