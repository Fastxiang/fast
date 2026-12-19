package com.main.fast.skill.client.telegraph;

import com.main.fast.skill.api.Area;

/** 图形只关心局部 XZ 平面。底色始终覆盖整个危险区，较亮的扫线只表示读条进度。 */
final class Glyphs {
    private static final double PI = Math.PI;
    private final GroundMesh mesh;
    private final double progress, seconds;
    private final int fill, shade, rim, light, sweep;

    Glyphs(GroundMesh mesh, int argb, float fade, float progress, float age, boolean flash) {
        this.mesh = mesh;
        this.progress = progress;
        this.seconds = age / 20.0;
        int rgb = argb & 0xffffff;
        double strength = (argb >>> 24) * fade;
        double pulse = .5 - .5 * Math.cos(age * .52);
        double finish = Math.max(0, (progress - .76) / .24);
        int warm = mix(rgb, (rgb >> 16) > (rgb & 255) ? 0xffca58 : 0xa5ffff, .52);
        fill = paint(rgb, strength * (flash ? .68 : .38 + .08 * pulse + .24 * finish));
        shade = paint(warm, strength * .26);
        rim = paint(warm, strength * 1.72);
        light = paint(mix(warm, 0xfff9e2, .55 + .28 * finish), strength * (1.22 + .35 * pulse));
        sweep = paint(warm, strength * (.56 + finish * .45));
    }

    private static int paint(int rgb, double alpha) { return (int) Math.min(255, alpha) << 24 | rgb; }
    private static int mix(int a, int b, double t) {
        int result = 0;
        for (int i = 0; i <= 16; i += 8) {
            result |= (int) (((a >> i) & 255) * (1 - t) + ((b >> i) & 255) * t) << i;
        }
        return result;
    }

    void draw(Area area) {
        double r = area.reach(), w = area.halfWidth(), h = Math.toRadians(area.halfAngle());
        switch (area.kind()) {
            case BEAM, DASH -> lane(r, w, area.kind() == Area.Kind.DASH);
            case RECTANGLE -> box(w, r, 0);
            case SQUARE_RING -> box(r, r, area.inner());
            case CROSS, SALTIRE -> cross(r, w);
            case SECTOR, RING_SECTOR -> radial(area.inner(), r, 0, h);
            case DOUBLE_SECTOR -> {
                if (h == PI / 2) radial(0, r, 0, PI);
                else { radial(0, r, 0, h); radial(0, r, PI, h); }
            }
            case DONUT -> radial(area.inner(), r, 0, PI);
            case CIRCLE -> radial(0, r, 0, PI);
            case LEFT_CLEAVE, RIGHT_CLEAVE -> {
                double a = area.kind() == Area.Kind.LEFT_CLEAVE ? PI / 2 : -PI / 2;
                radial(0, r, a, PI / 2);
                // 刀锋指向被斩的一侧，避免把半场刀误读成安全区。
                for (int i = 0; i < 3; i++) chevron(a, r * (.25 + .18 * i + .12 * progress), .15 * r, true, light);
            }
            case STACK, SPREAD, TOWER, PULL, KNOCKBACK, SAFE, HEAL, METEOR -> {
                radial(0, r, 0, PI);
                marker(area.kind(), r);
            }
        }
    }

    private void radial(double inner, double outer, double angle, double half) {
        double span = outer - inner;
        double edge = Math.min(span * .16, Math.min(.14, .056 + outer * .009));
        double lo = angle - half, hi = angle + half;
        int steps = Math.max(4, (int) Math.ceil(half / PI * Math.min(256, 56 + outer * 6)));
        double front = inner + span * progress;
        for (int i = 0; i < steps; i++) {
            double a = lo + (hi - lo) * i / steps, b = lo + (hi - lo) * (i + 1) / steps;
            double ax = Math.sin(a), az = Math.cos(a), bx = Math.sin(b), bz = Math.cos(b);
            band(ax, az, bx, bz, inner, outer, fill);
            band(ax, az, bx, bz, outer - edge * 2.8, outer, shade);
            band(ax, az, bx, bz, outer - edge, outer, rim);
            if (inner > 0) {
                band(ax, az, bx, bz, inner, inner + edge * 2.8, shade);
                band(ax, az, bx, bz, inner, inner + edge, light);
            }
            if (progress < 1) {
                band(ax, az, bx, bz, Math.max(inner, front - edge * 2.6), front, shade);
                band(ax, az, bx, bz, Math.max(inner, front - edge * .8), front, sweep);
            }
            if (i % 4 == 0) band(ax, az, bx, bz, outer - edge * 1.8, outer - edge, light);
        }
        if (half < PI) {
            // 边线向扇形内部偏移；环扇的空心区不连接到圆心。
            for (int side : new int[]{-1, 1}) {
                double a = angle + side * half;
                double offset = Math.min(half * .24, edge / outer);
                double b = a - side * offset;
                band(Math.sin(a), Math.cos(a), Math.sin(b), Math.cos(b), inner, outer, rim);
            }
        }
    }

    private void band(double ax, double az, double bx, double bz, double in, double out, int color) {
        if (out <= in) return;
        mesh.quad(ax * in, az * in, ax * out, az * out, bx * out, bz * out, bx * in, bz * in, color);
    }

    private void rect(double left, double back, double right, double front, int color) {
        if (left >= right || back >= front) return;
        mesh.quad(left, back, left, front, right, front, right, back, color);
    }

    private void frame(double x, double z, double ix, double iz, int color) {
        rect(-x, -z, x, -iz, color);
        rect(-x, iz, x, z, color);
        rect(-x, -iz, -ix, iz, color);
        rect(ix, -iz, x, iz, color);
    }

    private void box(double x, double z, double inner) {
        double edge = Math.min(.11, (Math.min(x, z) - inner) * .18);
        frame(x, z, inner, inner, fill);
        frame(x, z, x - edge * 2.6, z - edge * 2.6, shade);
        frame(x, z, x - edge, z - edge, rim);
        if (inner > 0) frame(inner + edge, inner + edge, inner, inner, light);
        double fx = inner + (x - inner) * progress, fz = inner + (z - inner) * progress;
        if (progress < 1) frame(fx, fz, Math.max(inner, fx - edge), Math.max(inner, fz - edge), sweep);
    }

    private void lane(double length, double width, boolean dash) {
        double edge = Math.min(.12, Math.min(length, width) * .17);
        rect(-width, 0, width, length, fill);
        rect(-width, 0, -width + edge, length, rim);
        rect(width - edge, 0, width, length, rim);
        rect(-width, 0, width, edge, rim);
        rect(-width, length - edge, width, length, light);
        double z = length * progress;
        rect(-width + edge, 0, width - edge, z, shade);
        rect(-width, Math.max(0, z - edge * 1.6), width, z, light);
        if (!dash) return;
        double arrow = Math.min(Math.min(width * .66, length * .28), 1.25);
        double spacing = Math.max(arrow * 2.4, Math.min(2.5, length * .5));
        double phase = seconds * 1.8 % 1;
        for (double d = arrow + phase * spacing; d < length - edge; d += spacing) {
            chevron(0, d, arrow, true, light);
        }
    }

    private void cross(double r, double w) {
        // 四臂和中心分开填充，交点不会重复混色或出现内部边线。
        double e = Math.min(.105, Math.min(w, r - w) * .24);
        rect(-w, -w, w, w, fill);
        for (int i = 0; i < 4; i++) {
            arm(i, -w, w, w, r, fill);
            arm(i, -w, w, -w + e, r, rim);
            arm(i, w - e, w, w, r, rim);
            arm(i, -w, r - e, w, r, light);
            double f = w + (r - w) * progress;
            arm(i, -w, Math.max(w, f - e), w, f, sweep);
        }
    }

    private void arm(int i, double left, double back, double right, double front, int color) {
        switch (i) {
            case 0 -> rect(left, back, right, front, color);
            case 1 -> rect(-front, left, -back, right, color);
            case 2 -> rect(-right, -front, -left, -back, color);
            case 3 -> rect(back, -right, front, -left, color);
        }
    }

    private void marker(Area.Kind kind, double r) {
        if (kind == Area.Kind.SAFE) {
            // 内收的四道门与中心菱形，和分摊的活动箭头分开。
            double q = .22 * r;
            mesh.quad(0, -q, -q, 0, 0, q, q, 0, light);
            for (int i = 0; i < 4; i++) {
                arm(i, -.24*r, .59*r, .24*r, .64*r, light);
                for (int side : new int[]{-1, 1}) {
                    double x = side * .21*r;
                    arm(i, x-.03*r, .45*r, x+.03*r, .6*r, rim);
                }
            }
            return;
        }
        if (kind == Area.Kind.HEAL) {
            rect(-.38*r, -.11*r, .38*r, .11*r, light);
            rect(-.11*r, .11*r, .11*r, .38*r, light);
            rect(-.11*r, -.38*r, .11*r, -.11*r, light);
            return;
        }
        if (kind == Area.Kind.METEOR) {
            double lock = (.18 + .52 * (1 - progress)) * r;
            for (int i = 0; i < 4; i++) arm(i, -.036*r, lock, .036*r, lock + .24*r, light);
            for (int i = 0; i < 32; i++) {
                double a = i * PI / 16, b = (i + 1) * PI / 16;
                band(Math.sin(a), Math.cos(a), Math.sin(b), Math.cos(b), lock - .05*r, lock, rim);
            }
            return;
        }
        if (kind == Area.Kind.TOWER) {
            double w = .24 * r;
            frame(w, w, .68 * w, .68 * w, light);
            for (int i = 0; i < 4; i++) arm(i, -.055 * r, .37 * r, .055 * r, .71 * r, light);
            return;
        }
        boolean inward = kind == Area.Kind.STACK || kind == Area.Kind.PULL;
        boolean force = kind == Area.Kind.KNOCKBACK || kind == Area.Kind.PULL;
        int count = force ? 8 : 4;
        double phase = seconds * 1.4 % 1;
        double d = r * (inward ? .58 - phase * .32 : .42 + phase * .32);
        for (int i = 0; i < count; i++) {
            double angle = i * PI * 2 / count;
            chevron(angle, d, r * (force ? .12 : .18), !inward, light);
            if (force) chevron(angle, d + (inward ? 1 : -1) * r * .15, r * .12, !inward, rim);
        }
    }

    private void chevron(double angle, double distance, double size, boolean outward, int color) {
        double dx = Math.sin(angle), dz = Math.cos(angle), sign = outward ? 1 : -1;
        double x = dx * distance, z = dz * distance;
        double bx = dx * size * sign, bz = dz * size * sign;
        for (int s = -1; s <= 1; s += 2) {
            double px = x + dz * size * s, pz = z - dx * size * s;
            mesh.quad(x, z, px - bx * .62, pz - bz * .62, px - bx * .94, pz - bz * .94,
                    x - bx * .32, z - bz * .32, color);
        }
    }
}
