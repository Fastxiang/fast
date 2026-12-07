package com.main.fast.pawnshop;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * 当铺街的固定几何：街区长度、街道中线、店铺槽位与可选样式。
 *
 * <p>素材来自 {@code 深空当铺街_·_三扇交易窗}：一条 71 格长、51 格宽的街，
 * 街心在 z=18..33，两侧各 17 格深的店铺用地。结构文件已按槽位拆成
 * {@code data/fast/structures/pawnshop/*.nbt}。</p>
 *
 * <p>街区沿 X 轴无限重复：第 n 个街区的起点是 {@code n * 71}。
 * 每个街区 6 个槽位（3 段 × 两侧），玩家选店后把建筑贴在自己的槽位上。</p>
 */
public final class PawnshopLayout {

    public static final ResourceKey<Level> dimension =
            ResourceKey.create(Registries.DIMENSION, new ResourceLocation("fast", "pawnshop"));

    /** 一个街区的 X 长度，与 street.nbt 的 size.x 一致。 */
    public static final int streetLength = 71;

    /** 街道中心线的 Z，传送与顾客站位都用它。 */
    public static final int streetCenterZ = 25;

    /** 街道结构贴在世界 y=80（维度最底下 80 层是石头/基岩，地表在这一层），路面顶面是 y=82。 */
    public static final int streetY = 80;

    /** 店铺结构内部 y=0 对应世界的这一层（街道贴 y=80，建筑从 y=82 起）。 */
    public static final int shopY = 82;

    /** 地表那层（y=80）就是地基；往下是 79 层石头和 1 层基岩，任何手段都不许破坏。 */
    public static final int floorY = 80;

    /** 是不是当铺的不可破坏地基。 */
    public static boolean isFloor(BlockPos pos) {
        return pos.getY() <= floorY;
    }

    /** 每个街区的槽位数，与 {@link #slots} 数量一致。 */
    public static final int slotsPerStreet = 6;

    /** 槽位可编辑的高度上限；建筑最高 22 格，从 y=80 起算留足余量。 */
    public static final int buildHeightLimit = 128;

    /** 6 个槽位，坐标相对街区起点。highSide 表示在街的北侧（z 较大一侧）。 */
    public static final List<Slot> slots = List.of(
            new Slot(0, 2, 22, 1, 17, false),
            new Slot(1, 2, 22, 34, 50, true),
            new Slot(2, 25, 45, 1, 17, false),
            new Slot(3, 25, 45, 34, 50, true),
            new Slot(4, 49, 67, 1, 17, false),
            new Slot(5, 49, 67, 34, 50, true)
    );

    /**
     * 5 种店铺样式。结构本身是从原街里对应位置裁下来的，
     * 所以朝向已经固定：low 侧的朝街心（z+），high 侧的朝街心（z-）。
     */
    public static final List<ShopStyle> styles = List.of(
            new ShopStyle("chinese", "pawnshop/shop_chinese", false, "中式绿瓦"),
            new ShopStyle("dome", "pawnshop/shop_dome", false, "紫金圆顶"),
            new ShopStyle("timber", "pawnshop/shop_timber", false, "木架白帘"),
            new ShopStyle("brick", "pawnshop/shop_brick", true, "红砖工业"),
            new ShopStyle("modern", "pawnshop/shop_modern", true, "白色现代")
    );

    public static int streetStart(int streetIndex) {
        return streetIndex * streetLength;
    }

    public static Slot slot(int slotIndex) {
        return slots.get(slotIndex);
    }

    public static int streetOf(int globalSlot) {
        return globalSlot / slotsPerStreet;
    }

    public static int slotIndexOf(int globalSlot) {
        return globalSlot % slotsPerStreet;
    }

    /** 世界坐标是否落在某个槽位内（含建筑高度余量）。 */
    public static boolean inSlot(BlockPos pos, int globalSlot) {
        if (globalSlot < 0) {
            return false;
        }
        Slot slot = slot(slotIndexOf(globalSlot));
        int start = streetStart(streetOf(globalSlot));
        return pos.getX() >= start + slot.minX() && pos.getX() <= start + slot.maxX()
                && pos.getZ() >= slot.minZ() && pos.getZ() <= slot.maxZ()
                && pos.getY() >= floorY && pos.getY() <= buildHeightLimit;
    }

    public static ShopStyle style(String id) {
        for (ShopStyle style : styles) {
            if (style.id().equals(id)) {
                return style;
            }
        }
        return null;
    }

    public record Slot(int index, int minX, int maxX, int minZ, int maxZ, boolean highSide) {

        public int width() {
            return maxX - minX + 1;
        }

        public int depth() {
            return maxZ - minZ + 1;
        }

        public int centerX() {
            return (minX + maxX) / 2;
        }
    }

    public record ShopStyle(String id, String structure, boolean highSide, String displayName) {
    }

    private PawnshopLayout() {
    }
}
