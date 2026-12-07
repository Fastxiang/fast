package com.main.fast.pawnshop.worksite;

import net.minecraft.core.BlockPos;

/**
 * 「零号工场」工作区域的网格几何。
 *
 * <p>结构素材 {@code data/fast/structures/pawnshop/worksite.nbt} 是 56×12×56：
 * 内部 50×50 地坪（相对坐标 3..52），四周各留 3 格边界（围墙 + 灯柱 + 四边中点的黄黑接口）。</p>
 *
 * <p>锚点间距取 <b>53</b>：一块的边界 3 格（相对 53..55）正好压在另一块的边界 3 格
 * （相对 0..2）上。结构左右镜像对称，后贴的那块会把墙补成对称的 D-G-D 三层，
 * 既没有错位的花纹，也不会在接缝处留出空档（间距 56 会在两块之间漏出一格没有地坪的沟）。</p>
 *
 * <p>位置：当铺街沿 X 轴无限延伸、占 z 0..51，所以工作区网格整体推到 z 负方向很远处
 * （基准 {@code baseZ}），和街区、其它维度都不重叠。格子按 (gx, gz) 二维编号，
 * 每块由 {@link WorksiteSavedData} 登记归属，玩家之间不会串台。</p>
 */
public final class WorksiteLayout {

    /** 单个模块的内部可用边长（结构里的 50×50 地坪）。 */
    public static final int moduleSize = 50;

    /** 相邻模块的锚点间距：让两块的 3 格边界精确重合，接缝不空、不错纹。 */
    public static final int cellStep = 53;

    /** 结构贴的 Y。和当铺街同一高度：地表在 y=80，结构自身的 y=0 就是地基，地坪顶面在 y=81。 */
    public static final int baseY = 80;

    /** 网格基准 Z：离当铺街区（z 0..51）足够远，扩建到极限也撞不上。 */
    public static final int baseZ = -2048;

    /** 结构里内部地坪从第 3 格开始（0..2 是边界）。 */
    public static final int inset = 3;

    /** 内部区中心相对锚点的偏移（(3 + 52) / 2 取整）。 */
    public static final int centerOffset = 27;

    /** 结构高度：0..11，共 12 层。 */
    public static final int moduleHeight = 12;

    /** 允许建造的高度上限，和店铺槽位一致。 */
    public static final int buildHeight = 128;

    /** 网格坐标的合理范围，防止手改存档把区域丢到天边。 */
    public static final int gridXLimit = 200;
    public static final int gridZLimit = 32;

    /**
     * 格子编号：(gx << 32) | gz。
     *
     * <p><b>注意会出负数</b>：工作区在基准 Z 的负方向，gx 为负时整个 long 就是负的。
     * 任何「没找到」的哨兵都不能用 -1，得用可空的 Long。</p>
     */
    public static long cellKey(int gx, int gz) {
        return ((long) gx << 32) ^ (gz & 0xffffffffL);
    }

    public static int cellX(long key) {
        return (int) (key >> 32);
    }

    public static int cellZ(long key) {
        return (int) key;
    }

    /** 网格坐标对应的结构锚点（结构 y=0 那一层的西北角）。 */
    public static BlockPos anchorOf(int gx, int gz) {
        return new BlockPos(gx * cellStep, baseY, baseZ - gz * cellStep);
    }

    public static BlockPos anchorOf(long key) {
        return anchorOf(cellX(key), cellZ(key));
    }

    /** 某块内部的传送落点：正中心，脚站在地坪上方一层（地坪是 y=1，站位 y=2）。 */
    public static BlockPos centerOf(BlockPos anchor) {
        return anchor.offset(centerOffset, 2, centerOffset);
    }

    /** 世界坐标是否落在这块结构（含边界）的包围盒里，只看平面。 */
    public static boolean inFootprint(BlockPos pos, BlockPos anchor) {
        return pos.getX() >= anchor.getX() && pos.getX() < anchor.getX() + 56
                && pos.getZ() >= anchor.getZ() && pos.getZ() < anchor.getZ() + 56;
    }

    /**
     * 世界坐标是不是落在这块结构自身的 12 层高度里。
     *
     * <p>权限判定不能用它 —— 玩家要在作业区上方盖楼（最高 {@link #buildHeight} 层），
     * 那属于这块地，只是不在结构高度内。这个只用来兜底判断「这一格算不算结构方块」。</p>
     */
    public static boolean inModule(BlockPos pos, BlockPos anchor) {
        return inFootprint(pos, anchor)
                && pos.getY() >= anchor.getY() && pos.getY() < anchor.getY() + moduleHeight;
    }

    /** 网格是否在允许范围内（扩建时用来挡掉越界）。 */
    public static boolean inRange(int gx, int gz) {
        return Math.abs(gx) <= gridXLimit && Math.abs(gz) <= gridZLimit;
    }

    private WorksiteLayout() {
    }
}
