package com.main.fast.pawnshop.worksite;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;

import java.io.InputStream;

/**
 * 工作区域的结构形状：哪一格是「结构自带的方块」，以及它的原状态。
 *
 * <p>需求是「玩家无法破坏边界（就是现在的结构的所有方块）」，而玩家自己放进 50×50 空地里的
 * 东西必须能拆 —— 所以不能靠「模块包围盒内一律禁止」这种粗略判定：那样贴墙那一列
 * 玩家放的东西也拆不掉。这里直接把结构 nbt 的方块坐标和状态读进来，判定精确到格；
 * 修补接缝时也能按原样补回去。</p>
 *
 * <p>数据从 mod 自带资源读一次就缓存（56×12×56），服务端和客户端都能用 ——
 * 客户端要靠它决定挖掘时要不要把速度归零。</p>
 */
public final class WorksiteShape {

    private static final Logger logger = LogUtils.getLogger();

    /** 结构尺寸（与 worksite.nbt 的 size 一致）。 */
    public static final int sizeX = 56;
    public static final int sizeY = 12;
    public static final int sizeZ = 56;

    private static final String resource = "/data/fast/structures/pawnshop/worksite.nbt";

    /** 结构自带的方块：true = 这一格有方块。 */
    private static boolean[] mask;
    /** 与 mask 对应的原方块状态，修补接缝时用。 */
    private static BlockState[] states;
    private static boolean failed;

    private WorksiteShape() {
    }

    /** 读一次结构 nbt，把方块的相对坐标和状态缓存下来。 */
    private static synchronized void ensure() {
        if (mask != null || failed) {
            return;
        }
        try (InputStream stream = WorksiteShape.class.getResourceAsStream(resource)) {
            if (stream == null) {
                logger.warn("[fast] 找不到工作区结构资源 {}，边界保护会失效", resource);
                failed = true;
                return;
            }
            CompoundTag tag = NbtIo.readCompressed(stream);
            ListTag palette = tag.getList("palette", Tag.TAG_COMPOUND);
            ListTag blocks = tag.getList("blocks", Tag.TAG_COMPOUND);

            boolean[] loaded = new boolean[sizeX * sizeY * sizeZ];
            BlockState[] loadedStates = new BlockState[sizeX * sizeY * sizeZ];
            int recorded = 0;
            for (int i = 0; i < blocks.size(); i++) {
                CompoundTag block = blocks.getCompound(i);
                // 结构 nbt 的 blocks[].pos 是 List<Int>（原版 StructureTemplate 的写法），
                // 不是 IntArray —— 这两种都兼容一下，读空的话位图会全 false，边界就没人管了
                int x;
                int y;
                int z;
                ListTag posList = block.getList("pos", Tag.TAG_INT);
                if (posList.size() >= 3) {
                    x = posList.getInt(0);
                    y = posList.getInt(1);
                    z = posList.getInt(2);
                } else {
                    int[] posArray = block.getIntArray("pos");
                    if (posArray.length < 3) {
                        continue;
                    }
                    x = posArray[0];
                    y = posArray[1];
                    z = posArray[2];
                }
                if (x < 0 || x >= sizeX || y < 0 || y >= sizeY || z < 0 || z >= sizeZ) {
                    continue;
                }
                int index = (y * sizeZ + z) * sizeX + x;
                loaded[index] = true;
                loadedStates[index] = NbtUtils.readBlockState(
                        BuiltInRegistries.BLOCK.asLookup(), palette.getCompound(block.getInt("state")));
                recorded++;
            }
            mask = loaded;
            states = loadedStates;
            logger.info("[fast] 工作区结构形状已载入：{} 个方块（实际置位 {}）", blocks.size(), recorded);
        } catch (Throwable throwable) {
            logger.error("[fast] 读取工作区结构失败，边界保护会失效", throwable);
            failed = true;
        }
    }

    /** 世界坐标在锚点这一块里是不是结构自带的方块。 */
    public static boolean isStructure(BlockPos pos, BlockPos anchor) {
        ensure();
        if (mask == null) {
            // 读不到结构就退回「地基和地坪层（y<=1）都算结构」：
            // 宁可墙拆不掉，也不能把整块地都锁死、让玩家连自己的空地都用不了
            return pos.getY() <= anchor.getY() + 1 && WorksiteLayout.inFootprint(pos, anchor);
        }
        int x = pos.getX() - anchor.getX();
        int y = pos.getY() - anchor.getY();
        int z = pos.getZ() - anchor.getZ();
        if (x < 0 || x >= sizeX || y < 0 || y >= sizeY || z < 0 || z >= sizeZ) {
            return false;
        }
        return mask[(y * sizeZ + z) * sizeX + x];
    }

    /**
     * 把某一条边的边界方块按原结构补回去（相对 0..3 或 52..55 的 4 列）。
     *
     * <p>用于修老存档：早期版本把接缝整面拆过，这里只还原「边界那一圈」，
     * 内部的空地（玩家自己建的东西）一概不碰。</p>
     *
     * @return 补回去的方块数
     */
    public static int restoreEdge(ServerLevel level, BlockPos anchor, Direction dir) {
        ensure();
        if (mask == null) {
            return 0;
        }
        int x1;
        int x2;
        int z1;
        int z2;
        switch (dir) {
            case EAST -> {
                x1 = 52;
                x2 = 55;
                z1 = 0;
                z2 = 55;
            }
            case WEST -> {
                x1 = 0;
                x2 = 3;
                z1 = 0;
                z2 = 55;
            }
            case SOUTH -> {
                x1 = 0;
                x2 = 55;
                z1 = 52;
                z2 = 55;
            }
            default -> {
                // NORTH
                x1 = 0;
                x2 = 55;
                z1 = 0;
                z2 = 3;
            }
        }

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int restored = 0;
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                for (int y = 0; y < sizeY; y++) {
                    int index = (y * sizeZ + z) * sizeX + x;
                    if (!mask[index] || states[index] == null) {
                        continue;
                    }
                    cursor.set(anchor.getX() + x, anchor.getY() + y, anchor.getZ() + z);
                    if (level.getBlockState(cursor) != states[index]) {
                        level.setBlock(cursor, states[index], Block.UPDATE_ALL);
                        restored++;
                    }
                }
            }
        }
        return restored;
    }
}
