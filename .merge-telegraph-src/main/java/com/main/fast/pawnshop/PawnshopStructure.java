package com.main.fast.pawnshop;

import com.main.fast.pawnshop.block.DisplayRackBlock;
import com.main.fast.registry.FastBlocks;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import org.slf4j.Logger;

/**
 * 把 {@code data/fast/structures/pawnshop/*.nbt} 贴进世界。
 *
 * <p>街道结构是 71×3×51 的整段路面（含两侧店铺地基），按街区索引贴在 {@code x = index * 71}。
 * 店铺结构是从原素材里按槽位裁出来的，锚点对齐槽位：低侧贴槽位最靠街的一边，
 * 高侧贴另一侧。建筑只在玩家选店时贴一次，之后就是普通方块，区块重载不会重建。</p>
 */
public final class PawnshopStructure {

    private static final Logger logger = LogUtils.getLogger();

    public static boolean placeStreet(ServerLevel level, int streetIndex) {
        StructureTemplate template = template(level, "pawnshop/street");
        if (template == null) {
            return false;
        }
        BlockPos pos = new BlockPos(PawnshopLayout.streetStart(streetIndex), PawnshopLayout.streetY, 0);
        boolean placed = template.placeInWorld(level, pos, pos, settings(Rotation.NONE), level.getRandom(), Block.UPDATE_CLIENTS);
        if (!placed) {
            logger.warn("[fast] 街道 {} 贴失败，模板尺寸 {}", streetIndex, template.getSize());
            return false;
        }
        ensureSteps(level, streetIndex);
        return true;
    }

    /** 台阶用的方块。 */
    private static final BlockState stepState = Blocks.POLISHED_ANDESITE.defaultBlockState();

    /**
     * 沿街道两条长边外侧补两级台阶。
     *
     * <p>街面（人行道）顶面在 {@code y=83}，中间车道在 {@code y=82}，而街外是超平坦地面
     * （脚底 {@code y=80}）。直接掉下去差 2~3 格跳不回来，所以在内侧补一级
     * {@code y=81}（顶面 82）、外侧补一级 {@code y=80}（顶面 81）：
     * 地面 → 81 → 82 → 街面，每一级都只差 1 格，可以走回去。</p>
     *
     * <p>只补空气/可替换的位置，已有正确台阶的格子直接跳过，旧存档也能安全补一遍。</p>
     */
    public static void ensureSteps(ServerLevel level, int streetIndex) {
        int start = PawnshopLayout.streetStart(streetIndex);
        int innerY = PawnshopLayout.streetY + 1;
        int outerY = PawnshopLayout.streetY;
        for (int x = start; x < start + PawnshopLayout.streetLength; x++) {
            // 南侧（z < 0）
            putStep(level, new BlockPos(x, innerY, -1));
            putStep(level, new BlockPos(x, outerY, -2));
            // 北侧（z > 50）
            putStep(level, new BlockPos(x, innerY, 51));
            putStep(level, new BlockPos(x, outerY, 52));
        }
    }

    private static void putStep(ServerLevel level, BlockPos pos) {
        BlockState current = level.getBlockState(pos);
        if (current.is(stepState.getBlock())) {
            return;
        }
        if (!current.isAir() && !current.canBeReplaced()) {
            return;
        }
        level.setBlock(pos, stepState, Block.UPDATE_CLIENTS);
    }

    public static boolean placeShop(ServerLevel level, int globalSlot, String styleId) {
        PawnshopLayout.ShopStyle style = PawnshopLayout.style(styleId);
        if (style == null) {
            return false;
        }
        StructureTemplate template = template(level, style.structure());
        if (template == null) {
            return false;
        }

        Placement placement = placement(template, globalSlot, style);
        boolean placed = template.placeInWorld(level, placement.anchor(), placement.anchor(),
                settings(placement.rotation()), level.getRandom(), Block.UPDATE_CLIENTS);
        if (!placed) {
            return false;
        }
        placeRack(level, template, placement);
        return true;
    }

    /**
     * 讲台旁边摆一只展示柜，朝向和讲台一致（都朝店里）。
     *
     * <p>五种样式的讲台都摆在门口内侧、正面朝店内，所以「里面」就是结构背向街道的那一侧：
     * 低侧样式（chinese/dome/timber）在 -z，高侧样式（brick/modern）在 +z；整栋转到对面槽位时
     * 绕 Y 转了 180°，这个方向也跟着翻。</p>
     *
     * <p>候选是讲台左右两格（沿朝向的垂直轴），取第一个「本身可替换、底下有地板、正前方也不挡」
     * 的格子；两旁都占着就跳过 —— 宁可没有，也不硬塞到墙里或悬空。</p>
     */
    private static boolean placeRack(ServerLevel level, StructureTemplate template, Placement placement) {
        java.util.List<StructureTemplate.StructureBlockInfo> lecterns =
                template.filterBlocks(placement.anchor(), settings(placement.rotation()), Blocks.LECTERN);
        if (lecterns.isEmpty()) {
            return false;
        }
        BlockPos lectern = lecterns.get(0).pos();
        // 世界里的讲台还在才补：玩家把楼拆了就别在空地上凭空长出一只柜子
        if (!level.getBlockState(lectern).is(Blocks.LECTERN)) {
            return false;
        }
        Direction inside = placement.inside();
        for (Direction side : new Direction[]{inside.getCounterClockWise(), inside.getClockWise()}) {
            BlockPos pos = lectern.relative(side);
            BlockState occupant = level.getBlockState(pos);
            if (occupant.is(FastBlocks.DISPLAY_RACK.get())) {
                // 玩家已经自己摆了一只，算补过
                return true;
            }
            if (!occupant.canBeReplaced()) {
                continue;
            }
            if (level.getBlockState(pos.below()).canBeReplaced()) {
                continue;
            }
            if (!level.getBlockState(pos.relative(inside)).canBeReplaced()) {
                continue;
            }
            level.setBlock(pos, FastBlocks.DISPLAY_RACK.get().defaultBlockState()
                    .setValue(DisplayRackBlock.FACING, inside), Block.UPDATE_ALL);
            return true;
        }
        return false;
    }

    /** 一次贴图要用到的锚点 / 旋转 / 「朝店里」的方向。 */
    private record Placement(BlockPos anchor, Rotation rotation, Direction inside) {
    }

    private static Placement placement(StructureTemplate template, int globalSlot,
                                       PawnshopLayout.ShopStyle style) {
        PawnshopLayout.Slot slot = PawnshopLayout.slot(PawnshopLayout.slotIndexOf(globalSlot));

        int width = template.getSize().getX();
        int depth = template.getSize().getZ();
        int streetStart = PawnshopLayout.streetStart(PawnshopLayout.streetOf(globalSlot));
        int minX = streetStart + slot.minX() + (slot.width() - width) / 2;
        int minZ = slot.minZ();

        // 结构在原素材里是固定朝向的：低侧店朝 +z，高侧店朝 -z。
        // 放到另一侧时绕 Y 轴转 180°，门/楼梯/陷阱门这些朝向由原版 StructureTemplate 自动旋转。
        // 转 180° 后相对坐标取负，锚点要挪到包围盒的另一角，否则整栋楼会往反方向摊开。
        boolean flipped = style.highSide() != slot.highSide();
        Rotation rotation = flipped ? Rotation.CLOCKWISE_180 : Rotation.NONE;
        BlockPos anchor = flipped
                ? new BlockPos(minX + width - 1, PawnshopLayout.shopY, minZ + depth - 1)
                : new BlockPos(minX, PawnshopLayout.shopY, minZ);

        // 低侧样式的门口在结构的高 z 端，店里在 -z；高侧样式反过来。转了 180° 就整个翻个个儿。
        Direction inside = style.highSide() ? Direction.SOUTH : Direction.NORTH;
        return new Placement(anchor, rotation, flipped ? inside.getOpposite() : inside);
    }

    /**
     * 柜台中心（4 只 barrel 那排的顶面中点），选店后在这里放接客铃。
     *
     * <p>严格按结构 nbt 认：柜台的形状是「同一 y 层、同一 z、x 每隔 3 格一只、共 4 只」
     * （chinese/dome/timber 在 z=3，brick/modern 在 z=12）；后墙货架是整排十几只，
     * 所以先取最低的一层 barrel，再按 z 分组，只认 3~6 只的那组。</p>
     *
     * <p>中心取这一排 x 的平均值 —— 四只间隔 3 时正好落在中间两只之间的空位，
     * y 抬高一层放在台面上。</p>
     */
    public static BlockPos counterSpot(ServerLevel level, int globalSlot, String styleId) {
        PawnshopLayout.ShopStyle style = PawnshopLayout.style(styleId);
        if (style == null) {
            return null;
        }
        PawnshopLayout.Slot slot = PawnshopLayout.slot(PawnshopLayout.slotIndexOf(globalSlot));
        StructureTemplate template = template(level, style.structure());
        if (template == null) {
            return null;
        }

        int width = template.getSize().getX();
        int depth = template.getSize().getZ();
        int streetStart = PawnshopLayout.streetStart(PawnshopLayout.streetOf(globalSlot));
        int minX = streetStart + slot.minX() + (slot.width() - width) / 2;
        int minZ = slot.minZ();
        boolean flipped = style.highSide() != slot.highSide();

        Rotation rotation = flipped ? Rotation.CLOCKWISE_180 : Rotation.NONE;
        BlockPos anchor = flipped
                ? new BlockPos(minX + width - 1, PawnshopLayout.shopY, minZ + depth - 1)
                : new BlockPos(minX, PawnshopLayout.shopY, minZ);

        // filterBlocks 会把模板坐标按 rotation/anchor 换算成世界坐标，省得自己算旋转
        java.util.List<StructureTemplate.StructureBlockInfo> found =
                template.filterBlocks(anchor, settings(rotation), net.minecraft.world.level.block.Blocks.BARREL);
        if (found.isEmpty()) {
            return null;
        }

        int lowestY = Integer.MAX_VALUE;
        for (StructureTemplate.StructureBlockInfo info : found) {
            lowestY = Math.min(lowestY, info.pos().getY());
        }

        // 同一层按 z 分行；柜台那行是 4 只（其它行是货架整排）
        java.util.Map<Integer, java.util.List<BlockPos>> rows = new java.util.LinkedHashMap<>();
        for (StructureTemplate.StructureBlockInfo info : found) {
            BlockPos pos = info.pos();
            if (pos.getY() == lowestY) {
                rows.computeIfAbsent(pos.getZ(), k -> new java.util.ArrayList<>()).add(pos);
            }
        }

        java.util.List<BlockPos> counter = null;
        for (java.util.List<BlockPos> row : rows.values()) {
            if (row.size() >= 3 && row.size() <= 6) {
                counter = row;
                break;
            }
        }
        if (counter == null) {
            for (java.util.List<BlockPos> row : rows.values()) {
                if (counter == null || row.size() > counter.size()) {
                    counter = row;
                }
            }
        }
        if (counter == null || counter.isEmpty()) {
            return null;
        }

        int sumX = 0;
        for (BlockPos pos : counter) {
            sumX += pos.getX();
        }
        int centerX = sumX / counter.size();
        return new BlockPos(centerX, lowestY + 1, counter.get(0).getZ());
    }

    /**
     * 店铺结构实际的 Z 深度（不同样式不一样：现代店只有 15，其余 17）。
     *
     * <p>结构总是贴在 {@code slot.minZ()} 起往 +Z 方向展开，所以低侧店的<b>临街面</b>
     * 在 {@code minZ + depth - 1}，不是槽位的 maxZ —— 现代店会在门口空出 2 格。</p>
     *
     * @return 结构深度；样式不存在或模板读不到时返回 -1
     */
    public static int depthOf(ServerLevel level, String styleId) {
        PawnshopLayout.ShopStyle style = PawnshopLayout.style(styleId);
        if (style == null) {
            return -1;
        }
        StructureTemplate template = template(level, style.structure());
        return template == null ? -1 : template.getSize().getZ();
    }

    private static StructureTemplate template(ServerLevel level, String path) {
        ResourceLocation id = new ResourceLocation("fast", path);
        StructureTemplate template = level.getStructureManager().get(id).orElse(null);
        if (template == null) {
            logger.warn("[fast] 找不到当铺结构 {}", id);
        }
        return template;
    }

    private static StructurePlaceSettings settings(Rotation rotation) {
        return new StructurePlaceSettings()
                .setIgnoreEntities(true)
                .setMirror(Mirror.NONE)
                .setRotation(rotation)
                .setKnownShape(true);
    }

    private PawnshopStructure() {
    }
}
