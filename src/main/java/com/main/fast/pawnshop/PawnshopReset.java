package com.main.fast.pawnshop;

import com.main.fast.pawnshop.trade.PawnshopCustomer;
import com.main.fast.pawnshop.trade.PawnshopTradeData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Set;

/**
 * 测试用的整维重置：清空所有店铺槽位的内容与档。
 *
 * <p>做的事：</p>
 * <ol>
 *   <li>把还在当铺里的玩家按正常 {@link PawnshopManager#leave} 送回主世界（背包会还原）；</li>
 *   <li>删掉维度里所有顾客实体；</li>
 *   <li>把每个建过店的槽位从 y=2 到建造上限清成空气，再补一层石板，避免槽位变成坑；</li>
 *   <li>{@link PawnshopSavedData#resetAll()} 清槽位认领 / 样式 / 玩家与女仆快照；</li>
 *   <li>{@link PawnshopTradeData#resetAll()} 清星银、客流、租金账本。</li>
 * </ol>
 *
 * <p>已铺的街道保留（重复铺没有意义，也不挡重新选店）。</p>
 */
public final class PawnshopReset {

    private static final org.slf4j.Logger logger = com.mojang.logging.LogUtils.getLogger();

    /**
     * 清掉一块工作区域：只清 y=1 以上，y=0 那层是新维度的基岩，清成空气会挖穿世界。
     * 残留的旧方块交给重新开辟时的贴图覆盖。
     */
    private static void clearWorksite(ServerLevel level, BlockPos anchor) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = 0; x < 56; x++) {
            for (int z = 0; z < 56; z++) {
                for (int y = 1; y < 12; y++) {
                    cursor.set(anchor.getX() + x, anchor.getY() + y, anchor.getZ() + z);
                    if (!level.getBlockState(cursor).isAir()) {
                        level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }

    private PawnshopReset() {
    }

    /** @return 被清掉的店铺数量（有样式记录的槽位） */
    public static int resetAll(MinecraftServer server) {
        ServerLevel level = server.getLevel(PawnshopLayout.dimension);
        PawnshopSavedData data = PawnshopSavedData.get(server);
        Set<Integer> slots = data.styledSlots();

        if (level != null) {
            // 先把人送出去，走正常 leave 流程，背包按快照还原
            for (ServerPlayer player : new ArrayList<>(level.players())) {
                PawnshopManager.leave(player);
            }
            // 两种客人都要清：女仆型（PawnshopCustomer）和原版皮肤型（PawnshopGuest）
            for (net.minecraft.world.entity.Entity entity : level.getEntities().getAll()) {
                if (entity instanceof com.main.fast.pawnshop.trade.PawnshopTrader) {
                    entity.discard();
                }
            }
            for (int globalSlot : slots) {
                clearSlot(level, globalSlot);
            }
        }

        // 工作区域也得一起重置：方块清掉（y=0 那层基岩留着，免得挖穿世界），
        // 记录清掉；账本一起清，玩家才能重新投「开辟工作区域」。
        int worksites = 0;
        com.main.fast.pawnshop.worksite.WorksiteSavedData sites =
                com.main.fast.pawnshop.worksite.WorksiteSavedData.get(server);
        if (level != null) {
            for (com.main.fast.pawnshop.worksite.Worksite worksite : sites.teams()) {
                for (long cell : worksite.cells()) {
                    clearWorksite(level, com.main.fast.pawnshop.worksite.WorksiteLayout.anchorOf(cell));
                    worksites++;
                }
            }
        }
        sites.resetAll();
        logger.info("[fast] resetall：清掉 {} 个店铺槽位、{} 块工作区", slots.size(), worksites);

        data.resetAll();
        PawnshopTradeData.get(server).resetAll();

        // 重置后要能重新领营生牌和接客铃：把在线的玩家的发放标记清掉
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            player.getPersistentData().remove("FastTradeBadge");
            player.getPersistentData().remove("FastPawnshopBell");
            player.getPersistentData().remove("FastShopHammer");
        }
        return slots.size();
    }

    /** 清掉一个槽位里的建筑，并补一层石板当空地。 */
    private static void clearSlot(ServerLevel level, int globalSlot) {
        PawnshopLayout.Slot slot = PawnshopLayout.slot(PawnshopLayout.slotIndexOf(globalSlot));
        int start = PawnshopLayout.streetStart(PawnshopLayout.streetOf(globalSlot));

        BlockPos min = new BlockPos(start + slot.minX(), PawnshopLayout.shopY, slot.minZ());
        BlockPos max = new BlockPos(start + slot.maxX(), PawnshopLayout.buildHeightLimit, slot.maxZ());
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (!level.getBlockState(pos).isAir()) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }

        BlockPos floor = new BlockPos(start + slot.minX(), PawnshopLayout.shopY, slot.minZ());
        BlockPos floorMax = new BlockPos(start + slot.maxX(), PawnshopLayout.shopY, slot.maxZ());
        for (BlockPos pos : BlockPos.betweenClosed(floor, floorMax)) {
            if (level.getBlockState(pos).isAir()) {
                level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }
}
