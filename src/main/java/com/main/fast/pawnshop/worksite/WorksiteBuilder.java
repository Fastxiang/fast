package com.main.fast.pawnshop.worksite;

import com.main.fast.pawnshop.PawnshopLayout;
import com.main.fast.pawnshop.trade.PawnshopTeams;
import com.main.fast.registry.FastItems;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.UUID;

/**
 * 工作区域的落地：贴结构、四面扩建、把相邻两块的共享墙打通。
 *
 * <p>贴的是 {@code data/fast/structures/pawnshop/worksite.nbt}（56×12×56），
 * 锚点由 {@link WorksiteLayout} 的网格算出来，所以两块之间的接缝永远对齐。
 * 玩家走不过去是没意义的扩建，所以每扩一块就把共享墙中间挖出一个 4 格宽、2 格高的门洞 ——
 * 挖的是我们自己刚贴的结构方块，不违反「边界不可破坏」。</p>
 */
public final class WorksiteBuilder {

    private static final Logger logger = LogUtils.getLogger();

    /** 结构 id。 */
    private static final ResourceLocation structure =
            new ResourceLocation("fast", "pawnshop/worksite");

    /** 扩建结果，交给物品决定提示什么。 */
    public enum Result {
        /** 成了。 */
        OK,
        /** 已经开辟过（首次开辟时） / 这一面已经开过了（扩建时）。 */
        ALREADY,
        /** 这一面被别人的工场占着。 */
        OCCUPIED,
        /** 出网格范围了。 */
        OUT_OF_RANGE,
        /** 不在自己的工场里。 */
        NOT_ON_SITE,
        /** 贴图失败（结构资源缺失之类）。 */
        FAILED
    }

    private WorksiteBuilder() {
    }

    /**
     * 首次开辟：给玩家队伍划一块 50×50。
     *
     * @return 成功返回第一块的锚点，失败返回 null
     */
    @Nullable
    public static BlockPos create(ServerPlayer player) {
        ServerLevel level = player.server.getLevel(PawnshopLayout.dimension);
        if (level == null) {
            return null;
        }
        WorksiteSavedData data = WorksiteSavedData.get(player.server);
        UUID team = PawnshopTeams.teamId(player);
        if (data.worksite(team) != null) {
            return null;
        }

        int slot = com.main.fast.pawnshop.PawnshopManager.slotOf(player);
        Long cell = data.findFreeOrigin(Math.max(0, slot));
        if (cell == null) {
            logger.warn("[fast] 工作区网格已满，队伍 {} 无法开辟", team);
            return null;
        }

        BlockPos anchor = WorksiteLayout.anchorOf(cell);
        data.claim(team, cell);
        data.setOrigin(team, cell);
        if (!paste(level, anchor)) {
            data.release(team, cell);
            return null;
        }
        givePass(player);
        com.main.fast.pawnshop.network.PawnshopNetwork.sendWorksite(player);
        logger.info("[fast] 队伍 {} 开辟工作区域，锚点 {}（格子 {}）", team, anchor, cell);
        return anchor;
    }

    /**
     * 扩建：在玩家指定的方向上再接一块。
     *
     * @param from  玩家当前所在的格子编号
     * @param dir   水平方向（东南西北）
     */
    public static Result expand(ServerPlayer player, long from, Direction dir) {
        if (dir == null || dir.getAxis().isVertical()) {
            return Result.NOT_ON_SITE;
        }
        ServerLevel level = player.server.getLevel(PawnshopLayout.dimension);
        if (level == null) {
            return Result.FAILED;
        }
        WorksiteSavedData data = WorksiteSavedData.get(player.server);
        UUID team = PawnshopTeams.teamId(player);
        Worksite worksite = data.worksite(team);
        if (worksite == null || !worksite.owns(from)) {
            return Result.NOT_ON_SITE;
        }

        int gx = WorksiteLayout.cellX(from);
        int gz = WorksiteLayout.cellZ(from);
        // 网格的 Z 是「基准 Z 减去 gz*cellStep」，所以朝北（-z）是 gz+1
        int targetX = gx + dir.getStepX();
        int targetZ = gz - dir.getStepZ();
        if (!WorksiteLayout.inRange(targetX, targetZ)) {
            return Result.OUT_OF_RANGE;
        }
        long target = WorksiteLayout.cellKey(targetX, targetZ);
        BlockPos anchor = WorksiteLayout.anchorOf(targetX, targetZ);
        logger.info("[fast/worksite] 扩建：from={}(gx={},gz={}) dir={} target={}(gx={},gz={}) owns={} occupied={}",
                from, gx, gz, dir, target, targetX, targetZ, worksite.owns(target), data.occupied(target));

        if (worksite.owns(target)) {
            // 记录在、但那个高度上其实没有结构：维度整体抬高或删过区块的老记录就是这样，
            // 直接判「已经接过」会让那一面永远少一块。这里按原地补一张。
            if (!hasStructure(level, anchor)) {
                if (!paste(level, anchor)) {
                    return Result.FAILED;
                }
                carveAround(level, worksite, target);
                logger.info("[fast/worksite] 目标格有旧记录但没有方块，已补建：{}", anchor);
                return Result.OK;
            }
            return Result.ALREADY;
        }
        if (data.occupied(target)) {
            return Result.OCCUPIED;
        }

        data.claim(team, target);
        if (!paste(level, anchor)) {
            data.release(team, target);
            return Result.FAILED;
        }
        // 新块和旧块的所有接壤边都重刷一遍。只刷旧块不够 —— 万一玩家站在接缝上、
        // cellOf 取到的是旁边那块，真正的新接缝就漏掉了（表现为偶尔不打洞）。
        carveAround(level, worksite, from);
        if (target != from) {
            carveAround(level, worksite, target);
        }
        logger.info("[fast] 队伍 {} 扩建工作区域 {}：{} -> {}", team, dir, from, target);
        return Result.OK;
    }

    /** 这一格的锚点上有没有实际的结构方块（中心那格地坪应该总是实的）。 */
    private static boolean hasStructure(ServerLevel level, BlockPos anchor) {
        return !level.getBlockState(anchor.offset(27, 1, 27)).isAir();
    }

    /** 把某个格子四周所有「有邻居」的接缝都掏成隧道。 */
    private static void carveAround(ServerLevel level, Worksite worksite, long cell) {
        BlockPos cellAnchor = WorksiteLayout.anchorOf(cell);
        for (Direction side : new Direction[]{Direction.EAST, Direction.SOUTH,
                Direction.WEST, Direction.NORTH}) {
            if (worksite.owns(neighborCell(cell, side))) {
                carveTunnel(level, cellAnchor, side);
            }
        }
    }

    /** 把结构贴进世界；模板读不到或贴失败都返回 false。 */
    private static boolean paste(ServerLevel level, BlockPos anchor) {
        StructureTemplate template = level.getStructureManager().get(structure).orElse(null);
        if (template == null) {
            logger.warn("[fast] 找不到当铺结构 {}", structure);
            return false;
        }
        StructurePlaceSettings settings = new StructurePlaceSettings()
                .setIgnoreEntities(true)
                .setMirror(Mirror.NONE)
                .setRotation(Rotation.NONE)
                .setKnownShape(true);
        boolean placed = template.placeInWorld(level, anchor, anchor, settings,
                level.getRandom(), Block.UPDATE_ALL);
        if (!placed) {
            logger.warn("[fast] 工作区域贴图失败，锚点 {}", anchor);
        }
        return placed;
    }

    /**
     * 在接缝上打通那条「隧道」：就是结构四边中点那个黄黑接口。
     *
     * <p>这套模块的外壳四面中点各留了一个接口（相对 23..32 一带的灰/黄混凝土块），
     * 本来就是扩建的定位口。扩建时只把接口<b>里面</b>掏空，四周各留 1 格边：
     * 横向掏相对 24..31（8 格宽，两边各留 1 格），纵向掏 y=2..6（5 格高，顶上留 y=7 当门楣），
     * 打通后就是一条 8×5 的短隧道，而不是把整面墙拆掉。</p>
     *
     * <p>接缝厚度是 5 格：旧块内侧的接口凸出 1 格 + 两块共用的边界 3 格 + 新块内侧的接口凸出 1 格，
     * 这 5 格都要穿透，隧道才真正连通。</p>
     */
    private static void carveTunnel(ServerLevel level, BlockPos anchor, Direction dir) {
        int x1;
        int x2;
        int z1;
        int z2;
        switch (dir) {
            case EAST -> {
                x1 = anchor.getX() + 52;
                x2 = anchor.getX() + 56;
                z1 = anchor.getZ() + 24;
                z2 = anchor.getZ() + 31;
            }
            case WEST -> {
                x1 = anchor.getX() - 1;
                x2 = anchor.getX() + 3;
                z1 = anchor.getZ() + 24;
                z2 = anchor.getZ() + 31;
            }
            case SOUTH -> {
                x1 = anchor.getX() + 24;
                x2 = anchor.getX() + 31;
                z1 = anchor.getZ() + 52;
                z2 = anchor.getZ() + 56;
            }
            default -> {
                // NORTH
                x1 = anchor.getX() + 24;
                x2 = anchor.getX() + 31;
                z1 = anchor.getZ() - 1;
                z2 = anchor.getZ() + 3;
            }
        }

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        // y=1 是地坪、y>=7 是接口顶盖，都留着
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                for (int y = WorksiteLayout.baseY + 2; y <= WorksiteLayout.baseY + 6; y++) {
                    cursor.set(x, y, z);
                    if (!level.getBlockState(cursor).isAir()) {
                        level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
            }
        }
    }

    /**
     * 把自己名下所有已接壤的接缝重新修一遍：先把边界补回原结构，再按隧道规则掏空。
     *
     * <p>用于老存档：早期版本把接缝整面拆过，这里只还原「边界那一圈」，
     * 内部空地和玩家自己建的东西一概不碰。只处理「两边都是自己的地」的边，
     * 不会把没邻居的外墙拆了。</p>
     *
     * @return 处理的接缝条数
     */
    public static int refit(ServerPlayer player) {
        ServerLevel level = player.server.getLevel(PawnshopLayout.dimension);
        if (level == null) {
            return 0;
        }
        Worksite worksite = WorksiteSavedData.get(player.server)
                .worksite(PawnshopTeams.teamId(player));
        if (worksite == null) {
            return 0;
        }

        java.util.List<BlockPos> anchors = new java.util.ArrayList<>();
        java.util.List<Direction> sides = new java.util.ArrayList<>();
        for (long cell : worksite.cells()) {
            BlockPos anchor = WorksiteLayout.anchorOf(cell);
            for (Direction side : new Direction[]{Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH}) {
                if (worksite.owns(neighborCell(cell, side))) {
                    anchors.add(anchor);
                    sides.add(side);
                }
            }
        }

        // 先把所有边界补回原样（共用边界会被两边各写一次，结果一致）
        for (int i = 0; i < anchors.size(); i++) {
            WorksiteShape.restoreEdge(level, anchors.get(i), sides.get(i));
        }
        // 再统一掏隧道，避免「补完又被另一块补回去」
        for (int i = 0; i < anchors.size(); i++) {
            carveTunnel(level, anchors.get(i), sides.get(i));
        }
        return anchors.size();
    }

    /** 相邻格子的编号；Z 轴要反过来（网格的 z 是「基准 Z 减去 gz*步长」）。 */
    private static long neighborCell(long cell, Direction dir) {
        int gx = WorksiteLayout.cellX(cell) + dir.getStepX();
        int gz = WorksiteLayout.cellZ(cell) - dir.getStepZ();
        return WorksiteLayout.cellKey(gx, gz);
    }

    /**
     * 已经开了工场的队伍，进店时补一张通行证。
     *
     * <p>和接客铃 / 退筑魔镐一样是「丢了也要能找回来」的必需品 —— 工作区在维度另一头，
     * 没这张证就只能靠工头每周来一次带路。</p>
     */
    public static void givePassIfOwned(ServerPlayer player) {
        if (!com.main.fast.pawnshop.saisen.SaisenProjects.bought(
                com.main.fast.pawnshop.trade.StarSilver.account(player)).contains("worksite")) {
            return;
        }
        givePass(player);
    }

    /** 发一张工场通行证（已经有了就不发第二张）。 */
    private static void givePass(ServerPlayer player) {
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(FastItems.WORKSITE_PASS.get())) {
                return;
            }
        }
        ItemStack pass = new ItemStack(FastItems.WORKSITE_PASS.get());
        if (!player.getInventory().add(pass)) {
            player.drop(pass, false);
        }
    }
}
