package com.main.fast.pawnshop.trade;

import com.main.fast.pawnshop.PawnshopLayout;
import com.main.fast.pawnshop.PawnshopManager;
import com.main.fast.pawnshop.PawnshopSavedData;
import com.main.fast.pawnshop.block.DisplayRackBlockEntity;
import com.main.fast.registry.FastItems;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 读「这家店的展示柜」。
 *
 * <p>展示柜本身没有 owner 字段（{@link DisplayRackBlockEntity} 只有 4 格物品栏），所以归属只能靠
 * <b>店槽位几何</b>判定：{@link PawnshopLayout#inSlot(BlockPos, int)} 圈出这家店的包围盒，
 * 只扫它覆盖的那几个 chunk 的方块实体，挑出展示柜。柜子拆了、挪了都会自动跟着变，
 * 不需要额外维护索引。</p>
 *
 * <p>{@code racks} 被 {@link PawnshopRoster}（每天算一次名单）和 {@link PawnshopGoods}
 * （算展厅品类价值）直接调用；{@code chefSigns} 只是给调试/命令看数量的便捷入口。
 * 牌子数量的缓存保留，避免每条命令都扫 chunk。</p>
 */
public final class PawnshopSigns {

    /** 缓存有效期（tick）。 */
    private static final int cacheTtl = 20;

    private static final Map<Integer, Cached> cache = new HashMap<>();
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    /** 上次打印过的牌数，变了才打日志（存 slot -> 牌数）。 */
    private static final Map<Integer, Integer> logged = new HashMap<>();

    private record Cached(int signs, long until) {
    }

    private PawnshopSigns() {
    }

    /** 这家店展示柜里的厨师牌数量；没有店（globalSlot < 0）返回 0。 */
    public static int chefSigns(ServerPlayer player) {
        int globalSlot = PawnshopManager.slotOf(player);
        if (globalSlot < 0) {
            return 0;
        }
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        Cached cached = cache.get(globalSlot);
        if (cached != null && now < cached.until()) {
            return cached.signs();
        }
        int signs = chefSigns(level, globalSlot);
        cache.put(globalSlot, new Cached(signs, now + cacheTtl));
        Integer previous = logged.put(globalSlot, signs);
        if (previous == null || previous != signs) {
            LOGGER.info("[pawnshop/chef] slot={} 厨师牌={} 展示柜={}",
                    globalSlot, signs, racks(level, globalSlot).size());
        }
        return signs;
    }

    /** 指定槽位的厨师牌数量（不走缓存，给命令/调试用）。 */
    public static int chefSigns(ServerLevel level, int globalSlot) {
        int count = 0;
        for (DisplayRackBlockEntity rack : racks(level, globalSlot)) {
            for (int slot = 0; slot < DisplayRackBlockEntity.SLOTS; slot++) {
                ItemStack stack = rack.getStack(slot);
                if (!stack.isEmpty() && stack.is(FastItems.CHEF_SIGN.get())) {
                    count += stack.getCount();
                }
            }
        }
        return count;
    }

    /** 这家店所有连成结构的展示柜方块（未加载的 chunk 直接跳过，不强制生成）。 */
    public static List<DisplayRackBlockEntity> racks(ServerLevel level, int globalSlot) {
        List<DisplayRackBlockEntity> found = new ArrayList<>();
        if (globalSlot < 0) {
            return found;
        }
        PawnshopLayout.Slot slot = PawnshopLayout.slot(PawnshopLayout.slotIndexOf(globalSlot));
        int start = PawnshopLayout.streetStart(PawnshopLayout.streetOf(globalSlot));
        int minX = start + slot.minX();
        int maxX = start + slot.maxX();
        int minZ = slot.minZ();
        int maxZ = slot.maxZ();

        for (int chunkX = minX >> 4; chunkX <= maxX >> 4; chunkX++) {
            for (int chunkZ = minZ >> 4; chunkZ <= maxZ >> 4; chunkZ++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    if (blockEntity instanceof DisplayRackBlockEntity rack
                            && PawnshopLayout.inSlot(blockEntity.getBlockPos(), globalSlot)) {
                        found.add(rack);
                    }
                }
            }
        }
        return found;
    }

    /** 结构提示：牌子变化时清缓存（放置/破坏柜子、往柜子里塞牌都走这里）。 */
    public static void invalidate(int globalSlot) {
        cache.remove(globalSlot);
    }

    /**
     * 按坐标清缓存：展示柜里的物品一变就调一次，免得刚塞进厨师牌还要等 1 秒才生效。
     *
     * <p>反查归属用的是 {@link PawnshopSavedData#assignedSlots()}（通常只有几个人），
     * 比按坐标反算槽位稳妥。</p>
     */
    public static void invalidateAt(ServerLevel level, BlockPos pos) {
        for (int globalSlot : PawnshopSavedData.get(level.getServer()).assignedSlots()) {
            if (PawnshopLayout.inSlot(pos, globalSlot)) {
                cache.remove(globalSlot);
                return;
            }
        }
    }
}
