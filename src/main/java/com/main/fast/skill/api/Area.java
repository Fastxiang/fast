package com.main.fast.skill.api;

/** 水平范围。距离单位是格，角度单位是度；宽度和夹角统一传半值。 */
public record Area(Kind kind, float reach, float inner, float halfWidth, float halfAngle) {
    public enum Kind {
        CIRCLE, DONUT, SECTOR, RING_SECTOR, DOUBLE_SECTOR,
        BEAM, DASH, RECTANGLE, SQUARE_RING, CROSS, SALTIRE,
        STACK, SPREAD, TOWER, KNOCKBACK, PULL,
        LEFT_CLEAVE, RIGHT_CLEAVE, SAFE, HEAL, METEOR
    }

    public Area {
        if (kind == null || !(reach > 0 && reach <= 256) || !(inner >= 0 && inner < reach)
                || !(halfWidth >= 0 && halfWidth <= 256) || !(halfAngle >= 0 && halfAngle <= 180)) {
            throw new IllegalArgumentException("非法预警范围，距离上限 256 格");
        }
        switch (kind) {
            case DONUT, SQUARE_RING, RING_SECTOR -> require(inner > 0);
            case SECTOR -> require(halfAngle > 0);
            case DOUBLE_SECTOR -> require(halfAngle > 0 && halfAngle <= 90);
            case BEAM, DASH, RECTANGLE -> require(halfWidth > 0);
            case CROSS, SALTIRE -> require(halfWidth > 0 && halfWidth < reach);
            default -> { }
        }
        if (kind == Kind.RING_SECTOR) require(halfAngle > 0);
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("请检查内半径、半宽或半角");
    }

    public static Area circle(float r) { return radial(Kind.CIRCLE, r); }
    public static Area steel(float r) { return circle(r); }
    public static Area donut(float inner, float outer) { return new Area(Kind.DONUT, outer, inner, 0, 0); }
    public static Area sector(float r, float halfAngle) { return new Area(Kind.SECTOR, r, 0, 0, halfAngle); }
    public static Area ringSector(float inner, float outer, float halfAngle) {
        return new Area(Kind.RING_SECTOR, outer, inner, 0, halfAngle);
    }
    public static Area doubleSector(float r, float halfAngle) {
        return new Area(Kind.DOUBLE_SECTOR, r, 0, 0, halfAngle);
    }
    public static Area beam(float length, float halfWidth) { return strip(Kind.BEAM, length, halfWidth); }
    public static Area dash(float length, float halfWidth) { return strip(Kind.DASH, length, halfWidth); }
    public static Area rectangle(float halfLength, float halfWidth) { return strip(Kind.RECTANGLE, halfLength, halfWidth); }
    public static Area square(float halfSide) { return rectangle(halfSide, halfSide); }
    public static Area squareRing(float inner, float outer) { return new Area(Kind.SQUARE_RING, outer, inner, 0, 0); }
    public static Area cross(float arm, float halfWidth) { return strip(Kind.CROSS, arm, halfWidth); }
    public static Area saltire(float arm, float halfWidth) { return strip(Kind.SALTIRE, arm, halfWidth); }
    public static Area stack(float r) { return radial(Kind.STACK, r); }
    public static Area spread(float r) { return radial(Kind.SPREAD, r); }
    public static Area tower(float r) { return radial(Kind.TOWER, r); }
    public static Area knockback(float r) { return radial(Kind.KNOCKBACK, r); }
    public static Area pull(float r) { return radial(Kind.PULL, r); }

    /** 从施法者视角看，面向 +Z 时左边是 +X。 */
    public static Area leftCleave(float r) { return radial(Kind.LEFT_CLEAVE, r); }
    public static Area rightCleave(float r) { return radial(Kind.RIGHT_CLEAVE, r); }
    public static Area safe(float r) { return radial(Kind.SAFE, r); }
    public static Area heal(float r) { return radial(Kind.HEAL, r); }
    public static Area meteor(float r) { return radial(Kind.METEOR, r); }

    private static Area radial(Kind kind, float radius) { return new Area(kind, radius, 0, 0, 0); }
    private static Area strip(Kind kind, float length, float width) { return new Area(kind, length, 0, width, 0); }

    /** 可选的水平点判定。传相对原点的世界坐标差及 Minecraft 朝向；不处理高度、碰撞箱和伤害。 */
    public boolean contains(double dx, double dz, float yaw) {
        double angle = Math.toRadians(yaw + (kind == Kind.SALTIRE ? 45 : 0));
        double lateral = dx * Math.cos(angle) + dz * Math.sin(angle);
        double x = Math.abs(lateral);
        double z = dz * Math.cos(angle) - dx * Math.sin(angle);
        double az = Math.abs(z), r = Math.hypot(dx, dz);
        return switch (kind) {
            case LEFT_CLEAVE -> r <= reach && lateral >= -1e-9;
            case RIGHT_CLEAVE -> r <= reach && lateral <= 1e-9;
            case BEAM, DASH -> x <= halfWidth && z >= 0 && z <= reach;
            case RECTANGLE -> x <= halfWidth && az <= reach;
            case CROSS, SALTIRE -> Math.max(x, az) <= reach && Math.min(x, az) <= halfWidth;
            case SQUARE_RING -> Math.max(x, az) <= reach && Math.max(x, az) >= inner;
            case DONUT -> r >= inner && r <= reach;
            case SECTOR, RING_SECTOR, DOUBLE_SECTOR -> r <= reach && r >= inner && (r == 0 ||
                    Math.atan2(x, kind == Kind.DOUBLE_SECTOR ? az : z) <= Math.toRadians(halfAngle));
            default -> r <= reach;
        };
    }
}
