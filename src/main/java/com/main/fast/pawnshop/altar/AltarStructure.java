package com.main.fast.pawnshop.altar;

import com.github.tartaricacid.touhoulittlemaid.api.block.IMultiBlock;
import com.github.tartaricacid.touhoulittlemaid.block.multiblock.MultiBlockAltar;
import com.github.tartaricacid.touhoulittlemaid.block.multiblock.MultiBlockManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 女仆祭坛的结构数据：<b>直接读 TLM 自己的四个结构模板</b>，不在 fast 里另抄一份坐标。
 *
 * <p>TLM 的祭坛是 8×6×8 的多方块：18 根原木（御柱）+ 20 块红羊毛（鸟居），用御币右键
 * 第四层中间偏左的羊毛后，{@code MultiBlockAltar#build} 会把整片占位方块替换成
 * {@code touhou_little_maid:altar} 方块群。这里只负责把模板翻成「世界坐标 + 原木/羊毛」
 * 的清单，放置与建造仍然交给 TLM 自己，避免版本更新后坐标对不上。</p>
 *
 * <p>朝向映射照 TLM {@code getTemplate} / {@code getCenterPos} 的写法：玩家朝北时用
 * {@code altar_south} 模板，其余同理。</p>
 */
public final class AltarStructure {

    /** 一个要摆的方块：世界坐标 + 是不是原木（否则是红羊毛）。 */
    public record Cell(BlockPos pos, boolean log) {
    }

    /** 一份算好的布局：模板原点、方块清单、两种材料的数量。 */
    public record Layout(BlockPos origin, Direction direction, List<Cell> cells,
                         int logs, int wool) {
    }

    private AltarStructure() {
    }

    /** TLM 注册的祭坛多方块行为；女仆模组没加载或还没初始化时返回 null。 */
    @Nullable
    public static MultiBlockAltar altar() {
        try {
            java.util.List<IMultiBlock> list = MultiBlockManager.getMultiBlockList();
            if (list == null) {
                return null;
            }
            for (IMultiBlock multiBlock : list) {
                if (multiBlock instanceof MultiBlockAltar found) {
                    return found;
                }
            }
        } catch (Throwable ignored) {
            // 女仆模组没装 / 初始化顺序不对，当没有
        }
        return null;
    }

    /**
     * 按朝向取 TLM 的结构模板。
     *
     * @return 模板；女仆模组没加载 / 读取失败时返回 null
     */
    @Nullable
    public static StructureTemplate template(ServerLevel level, Direction direction) {
        MultiBlockAltar altar = altar();
        if (altar == null) {
            return null;
        }
        try {
            return altar.getTemplate(level, direction);
        } catch (Throwable failed) {
            return null;
        }
    }

    /**
     * 按「结构地面中心」锚点算布局。
     *
     * @param anchor 玩家右键的位置（结构中心那一格的地面），结构水平居中于它
     * @return 布局；TLM 未加载 / 模板为空时返回 null
     */
    @Nullable
    public static Layout layout(ServerLevel level, BlockPos anchor, Direction direction) {
        try {
            StructureTemplate template = template(level, direction);
            if (template == null) {
                return null;
            }
            Vec3i size = template.getSize();
            BlockPos origin = anchor.offset(-size.getX() / 2, 0, -size.getZ() / 2);

            // palettes 是 private，走公开的 filterBlocks：按方块种类各筛一遍，
            // 拿到「原木 / 红羊毛」两类占位方块（其余方块模板里没有）
            StructurePlaceSettings settings = new StructurePlaceSettings();
            BlockPos probe = new BlockPos(1000, 100, 1000);
            List<Cell> cells = new ArrayList<>();
            int logs = 0;
            int wool = 0;
            for (StructureTemplate.StructureBlockInfo info
                    : template.filterBlocks(probe, settings, Blocks.OAK_LOG)) {
                cells.add(new Cell(origin.offset(info.pos().subtract(probe)), true));
                logs++;
            }
            for (StructureTemplate.StructureBlockInfo info
                    : template.filterBlocks(probe, settings, Blocks.RED_WOOL)) {
                cells.add(new Cell(origin.offset(info.pos().subtract(probe)), false));
                wool++;
            }
            if (cells.isEmpty()) {
                return null;
            }
            return new Layout(origin, direction, cells, logs, wool);
        } catch (Throwable failed) {
            return null;
        }
    }
}
