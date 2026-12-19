package com.main.fast.pawnshop.junk;

/**
 * 旧货的处理方式。
 *
 * <p>只描述「怎么处理」（要不要水、走不走处理台），产物仍然由
 * {@link JunkPools} 里 {@code manual} 路线的配置决定，这里不掺任何概率。</p>
 */
public enum JunkKind {

    /** 清洗：蒙尘矿石 / 沾泥古物 / 生锈零件，处理台附近必须有水。 */
    WASH(true),

    /** 拆解：废旧家具 / 损坏设备，不需要水。 */
    DISASSEMBLE(false),

    /** 自带开箱：快递 / 麻袋 / 工业箱，右键物品本身即可，不经过处理台。 */
    OPEN(false);

    private final boolean needsWater;

    JunkKind(boolean needsWater) {
        this.needsWater = needsWater;
    }

    public boolean needsWater() {
        return needsWater;
    }
}
