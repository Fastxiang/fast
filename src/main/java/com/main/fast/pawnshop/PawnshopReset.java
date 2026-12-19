package com.main.fast.pawnshop;

import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityTombstone;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.main.fast.dungeon.DungeonMaids;
import com.main.fast.pawnshop.trade.PawnshopTeams;
import com.main.fast.pawnshop.trade.PawnshopTradeData;
import com.main.fast.pawnshop.trade.PawnshopTrader;
import com.main.fast.pawnshop.worksite.Worksite;
import com.main.fast.pawnshop.worksite.WorksiteLayout;
import com.main.fast.pawnshop.worksite.WorksiteSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 测试用的整维重置：清空所有店铺槽位、工作区域的内容与档。
 *
 * <p>做事的顺序是按「先删实体、再删方块、最后再扫一遍掉落物」来的：</p>
 * <ol>
 *   <li>把还在当铺里的玩家按正常 {@link PawnshopManager#leave} 送回主世界（背包会还原）；</li>
 *   <li>把店铺槽位和工作区域所在的区块<b>强制加载</b> —— 区块没加载时实体不在
 *       {@code level.getAllEntities()} 里，直接遍历会漏删，等区块下次加载它们又冒出来；</li>
 *   <li><b>先删实体</b>：{@code discard()} 不会走死亡掉落。先删再拆方块，动物/顾客不会因为
 *       脚下方块被抽走而踩空、掉进虚空摔死再掉一地战利品；女仆和墓碑能找回主人的先送回主人；
 *   <li>把店铺槽位从 y=2 到建造上限清成空气，再补一层石板；工作区域清到与店铺相同的建造上限
 *       （y=0 那层是新维度的地基，留着免得挖穿）；</li>
 *   <li>再扫一遍清方块过程中被其它模组的 {@code onRemove} 挤出来的掉落物 / 经验球 /
 *       下落方块 / 箭（照副本 {@code ArenaStructures#clearLooseEntities} 的做法）；</li>
 *   <li>{@link PawnshopSavedData#resetAll()} 清槽位认领 / 样式 / 玩家与女仆快照 / 重生点档
 *       （离线玩家的主世界档会先备份，登录时还原）；</li>
 *   <li>{@link PawnshopTradeData#resetAll()} 清星银、客流、租金账本。</li>
 * </ol>
 *
 * <p>已铺的街道保留（重复铺没有意义，也不挡重新选店）。</p>
 */
public final class PawnshopReset {

    private static final org.slf4j.Logger logger = com.mojang.logging.LogUtils.getLogger();

    /** 强制加载时向外多带一圈区块：店门口的顾客/特殊 NPC 常站在槽位外的街上。 */
    private static final int CHUNK_MARGIN = 16;

    /** 玩家 NBT 里记录「已适配到哪一次整维重置」。 */
    private static final String NBT_EPOCH = "FastPawnshopEpoch";

    /**
     * 清掉一块工作区域。
     *
     * <p>只清相对锚点 y=1 以上：y=0 那层是新维度的地基，清成空气会挖穿世界。
     * 高度一直清到 {@link WorksiteLayout#buildHeight}，玩家在工场里自己盖的楼也一起拆，
     * 不再只清结构自带的 12 层。残留的旧方块交给重新开辟时的贴图覆盖。</p>
     */
    private static void clearWorksite(ServerLevel level, BlockPos anchor) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int top = WorksiteLayout.buildHeight - WorksiteLayout.baseY;
        for (int x = 0; x < 56; x++) {
            for (int z = 0; z < 56; z++) {
                for (int y = 1; y <= top; y++) {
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

    /** @return 被清掉的店铺槽位数量（认领过或建过店的都算） */
    public static int resetAll(MinecraftServer server) {
        ServerLevel level = server.getLevel(PawnshopLayout.dimension);
        PawnshopSavedData data = PawnshopSavedData.get(server);

        // 建过店的槽位 + 只认领还没选店的槽位：后者也允许玩家自由搭建，同样要清
        Set<Integer> slots = new HashSet<>(data.styledSlots());
        slots.addAll(data.assignedSlots());

        WorksiteSavedData sites = WorksiteSavedData.get(server);
        List<Long> cells = new ArrayList<>();
        for (Worksite worksite : sites.teams()) {
            cells.addAll(worksite.cells());
        }

        if (level != null) {
            // 1. 先把人送出去，走正常 leave 流程，背包/重生点按快照还原
            for (ServerPlayer player : new ArrayList<>(level.players())) {
                PawnshopManager.leave(player);
            }

            // 2. 店铺和工作区不在同一片区域（工场在负 Z 的网格里），逐块收集包围盒
            List<AABB> regions = new ArrayList<>();
            for (int globalSlot : slots) {
                regions.add(slotBox(globalSlot));
            }
            for (long cell : cells) {
                regions.add(worksiteBox(cell));
            }

            // 3. 区块不加载时实体表里看不到它们，先强制加载，保证卸载的动物/顾客也能删掉
            forceLoadChunks(level, regions);

            // 4. 先删实体：discard 不掉落，避免拆方块时动物踩空/摔死再掉战利品
            int entities = discardAllEntities(server, level);

            // 5. 再清方块
            for (int globalSlot : slots) {
                clearSlot(level, globalSlot);
            }
            for (long cell : cells) {
                clearWorksite(level, WorksiteLayout.anchorOf(cell));
            }

            // 6. 清方块时被挤出来的掉落物再收一遍
            sweepLooseEntities(level);

            logger.info("[fast] resetall：清掉 {} 个店铺槽位、{} 块工作区、{} 个实体",
                    slots.size(), cells.size(), entities);
        } else {
            logger.info("[fast] resetall：清掉 {} 个店铺槽位、{} 块工作区（维度不可用，只清档）",
                    slots.size(), cells.size());
        }

        sites.resetAll();
        // 清档前先把只存在快照里的魂符 / 店铺契约还给在线玩家，避免重置把跨维度物品一起清掉
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            PawnshopPlayerState.rescueCharms(player,
                    data.originOf(player.getUUID()), data.shopStateOf(player.getUUID()));
        }
        data.resetAll();
        PawnshopTradeData trade = PawnshopTradeData.get(server);
        trade.resetAll();
        // 重置结果和离线玩家备份立刻落盘，避免重置后崩服又回到旧状态
        PawnshopStorage.saveNow(server);
        int epoch = trade.epoch();

        // 重置后要能重新领营生牌和接客铃：把在线玩家的发放标记与版本号同步掉
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            clearOneTimeFlags(player);
            com.main.fast.pawnshop.PawnshopPlayerState.setNumber(player, NBT_EPOCH, epoch);
        }
        return slots.size();
    }

    /**
     * 登录时补做整维重置的清理。
     *
     * <p>{@link #resetAll} 只能清在线玩家；离线玩家错过的那次在这里补上：
     * 清掉营生牌 / 接客铃等发放标记和个人职业。如果他还停在当铺维度里，
     * 他原来的店铺和店铺档都已被重置，直接送回主世界，避免被当成重连而分到新的空槽位。</p>
     *
     * @return true 表示这次确实做了一次补清
     */
    public static boolean syncAfterReset(ServerPlayer player) {
        PawnshopTradeData trade = PawnshopTradeData.get(player.server);
        int current = trade.epoch();
        if (com.main.fast.pawnshop.PawnshopPlayerState.number(player, NBT_EPOCH) == current) {
            return false;
        }
        com.main.fast.pawnshop.PawnshopPlayerState.setNumber(player, NBT_EPOCH, current);
        clearOneTimeFlags(player);

        if (PawnshopLayout.dimension.equals(player.level().dimension())) {
            ServerLevel overworld = player.server.overworld();
            // 维度档和重生点都已被重置，这里只需要把人安全送回主世界
            player.setRespawnPosition(overworld.dimension(), overworld.getSharedSpawnPos(), 0.0F, false, false);
            PawnshopManager.leave(player);
            // leave 会把当前旧背包写回 shopState，清掉，免得下次进店又带出这份旧档
            PawnshopSavedData.get(player.server).clearPlayerState(player.getUUID());
        }
        return true;
    }

    private static void clearOneTimeFlags(ServerPlayer player) {
        com.main.fast.pawnshop.PawnshopPlayerState.clearFlag(player, "FastTradeBadge");
        com.main.fast.pawnshop.PawnshopPlayerState.clearFlag(player, "FastPawnshopBell");
        com.main.fast.pawnshop.PawnshopPlayerState.clearFlag(player, "FastShopHammer");
        com.main.fast.pawnshop.PawnshopPlayerState.clearFlag(player, "FastPawnshopBed");
        com.main.fast.pawnshop.PawnshopPlayerState.clearFlag(player,
                com.main.fast.pawnshop.trade.PawnshopProfessions.NBT_PROFESSION);
        com.main.fast.pawnshop.PawnshopPlayerState.clearFlag(player,
                com.main.fast.pawnshop.trade.PawnshopTeamMerge.NBT_LAST_TEAM);
    }

    /** 店铺槽位（含建筑高度余量）的包围盒。 */
    private static AABB slotBox(int globalSlot) {
        PawnshopLayout.Slot slot = PawnshopLayout.slot(PawnshopLayout.slotIndexOf(globalSlot));
        int start = PawnshopLayout.streetStart(PawnshopLayout.streetOf(globalSlot));
        return new AABB(
                start + slot.minX(), PawnshopLayout.shopY, slot.minZ(),
                start + slot.maxX() + 1, PawnshopLayout.buildHeightLimit + 1, slot.maxZ() + 1);
    }

    /** 一块工作区域（56×56，到建造上限）的包围盒。 */
    private static AABB worksiteBox(long cell) {
        BlockPos anchor = WorksiteLayout.anchorOf(cell);
        return new AABB(
                anchor.getX(), WorksiteLayout.baseY, anchor.getZ(),
                anchor.getX() + 56, WorksiteLayout.buildHeight + 1, anchor.getZ() + 56);
    }

    /**
     * 把区域覆盖到的区块拉起来。
     *
     * <p>{@code ServerLevel#getChunk} 会同步等到 FULL 状态，区块里的实体在
     * {@code LevelChunk} 构造时就已经加进实体表，之后的 {@code getAllEntities()} 才看得见。</p>
     */
    private static void forceLoadChunks(ServerLevel level, List<AABB> regions) {
        Set<Long> loaded = new HashSet<>();
        for (AABB box : regions) {
            int minX = Mth.floor(box.minX) - CHUNK_MARGIN;
            int maxX = Mth.floor(box.maxX) + CHUNK_MARGIN;
            int minZ = Mth.floor(box.minZ) - CHUNK_MARGIN;
            int maxZ = Mth.floor(box.maxZ) + CHUNK_MARGIN;
            for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
                for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                    if (loaded.add(ChunkPos.asLong(cx, cz))) {
                        level.getChunk(cx, cz);
                    }
                }
            }
        }
    }

    /**
     * 删掉维度里所有非玩家实体。
     *
     * <p>女仆 / 女仆墓碑先把主世界物品档还回去，再送回在线主人（走 {@link DungeonMaids#follow}，
     * 跨维度也能搬）；主人不在线则撤到主世界出生点，登录后女仆会自己跟回去。
     * 店铺客人（{@link PawnshopTrader}）即使底层是女仆模型也按客人删。</p>
     *
     * @return 删掉（或搬走）的实体数量
     */
    private static int discardAllEntities(MinecraftServer server, ServerLevel level) {
        List<Entity> snapshot = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            snapshot.add(entity);
        }

        int count = 0;
        for (Entity entity : snapshot) {
            if (entity instanceof ServerPlayer || entity.isRemoved()) {
                continue;
            }
            if (isEscort(entity)) {
                ServerPlayer owner = ownerOf(server, entity);
                if (owner != null) {
                    // 搬人走的是实体身上的「当铺档」，必须先把主世界档套回去再搬
                    restoreMaidOrigin(server, entity);
                    DungeonMaids.follow(owner, List.of(entity));
                    count++;
                    continue;
                }
                // 主人离线：也先还主世界档，再撤到主世界出生点，别跟着维度一起删
                restoreMaidOrigin(server, entity);
                if (relocateToOverworldSpawn(server, entity)) {
                    count++;
                    continue;
                }
            }
            entity.discard();
            count++;
        }
        return count;
    }

    /**
     * 女仆被重置流程送回主世界前，先把主世界那一套物品还给她。
     *
     * <p>进当铺时 {@link PawnshopTravel} 会把女仆的主世界物品换成 {@code maidOrigins} 里的快照，
     * 她身上只剩当铺档（空背包）。重置如果直接 {@link DungeonMaids#follow} 搬人，
     * 搬过去的就是空背包；紧接着 {@link PawnshopSavedData#resetAll()} 又会把
     * {@code maidOrigins} 整份清掉，主世界物品就彻底找不回来了。</p>
     */
    private static void restoreMaidOrigin(MinecraftServer server, Entity escort) {
        if (!(escort instanceof EntityMaid maid)) {
            return;
        }
        PawnshopSavedData data = PawnshopSavedData.get(server);
        CompoundTag origin = data.maidOriginOf(maid.getUUID());
        if (origin != null) {
            PawnshopMaidState.restore(maid, origin);
        }
        // 店都要没了：这只女仆的两套档不再需要，留着下次放出来会套用旧档
        data.clearMaidOrigin(maid.getUUID());
        data.clearMaidShopState(maid.getUUID());
    }

    /** 主人离线时把女仆 / 墓碑撤到主世界出生点，登录后女仆会自己跟回去。 */
    private static boolean relocateToOverworldSpawn(MinecraftServer server, Entity escort) {
        ServerLevel overworld = server.overworld();
        BlockPos spawn = overworld.getSharedSpawnPos();
        return DungeonMaids.relocate(List.of(escort), overworld,
                spawn.getX() + 0.5D, spawn.getY(), spawn.getZ() + 0.5D) > 0;
    }

    /** 玩家带进当铺的女仆 / 墓碑；店铺客人虽然也继承女仆，但不算。 */
    private static boolean isEscort(Entity entity) {
        if (entity instanceof PawnshopTrader) {
            return false;
        }
        return entity instanceof EntityMaid || entity instanceof EntityTombstone;
    }

    private static ServerPlayer ownerOf(MinecraftServer server, Entity entity) {
        if (entity instanceof EntityMaid maid && maid.getOwnerUUID() != null) {
            return server.getPlayerList().getPlayer(maid.getOwnerUUID());
        }
        if (entity instanceof EntityTombstone tombstone) {
            return server.getPlayerList().getPlayer(tombstone.getOwnerId());
        }
        return null;
    }

    /** 清掉维度里散落的掉落物 / 经验球 / 下落方块 / 箭（照副本的清理方式）。 */
    private static void sweepLooseEntities(ServerLevel level) {
        List<Entity> snapshot = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            snapshot.add(entity);
        }
        for (Entity entity : snapshot) {
            if (entity.isRemoved()) {
                continue;
            }
            if (entity instanceof ItemEntity || entity instanceof ExperienceOrb
                    || entity instanceof FallingBlockEntity || entity instanceof AbstractArrow) {
                entity.discard();
            }
        }
    }

    /**
     * 清掉单个店铺槽位：删掉其中的实体、拆掉建筑（容器内容不掉落），再扫掉被挤出的掉落物。
     * 用于组队合并时删除普通队员的旧店。
     */
    public static void clearSingleSlot(MinecraftServer server, int globalSlot) {
        ServerLevel level = server.getLevel(PawnshopLayout.dimension);
        if (level == null) {
            return;
        }
        AABB box = slotBox(globalSlot);
        forceLoadChunks(level, List.of(box));
        discardEntitiesIn(server, level, box);
        clearSlot(level, globalSlot);
        sweepLooseEntitiesIn(level, box);
        logger.info("[fast] 组队合并：已清除旧店铺槽位 {}", globalSlot);
    }

    /**
     * 只重置一个队伍的当铺：店铺槽位、工场、账本，不碰其他队伍。
     *
     * <p>房契交割用这个，替代整维 {@link #resetAll}。</p>
     */
    public static void resetTeam(ServerPlayer player) {
        MinecraftServer server = player.server;
        UUID teamId = PawnshopTeams.teamId(player);
        Set<UUID> members = PawnshopTeams.members(player);

        PawnshopSavedData data = PawnshopSavedData.get(server);
        int slot = data.slotOf(teamId);
        WorksiteSavedData sites = WorksiteSavedData.get(server);
        Worksite worksite = sites.worksite(teamId);
        List<Long> cells = worksite == null
                ? List.of()
                : new ArrayList<>(worksite.cells());

        ServerLevel level = server.getLevel(PawnshopLayout.dimension);
        if (level != null) {
            // 1. 先送走本队伍还在当铺维度里的玩家（走正常 leave，背包/重生点按快照还原）
            for (ServerPlayer online : new ArrayList<>(level.players())) {
                if (members.contains(online.getUUID())
                        || teamId.equals(PawnshopTeams.teamId(online))) {
                    PawnshopManager.leave(online);
                }
            }

            // 2. 只收集本队伍的区域
            List<AABB> regions = new ArrayList<>();
            if (slot >= 0) {
                regions.add(slotBox(slot));
            }
            for (long cell : cells) {
                regions.add(worksiteBox(cell));
            }
            forceLoadChunks(level, regions);

            // 3. 先删实体，再清方块，最后扫掉落物
            for (AABB box : regions) {
                discardEntitiesIn(server, level, box);
            }
            if (slot >= 0) {
                clearSlot(level, slot);
            }
            for (long cell : cells) {
                clearWorksite(level, WorksiteLayout.anchorOf(cell));
            }
            for (AABB box : regions) {
                sweepLooseEntitiesIn(level, box);
            }
        }

        // 4. 只清本队伍的档
        for (long cell : cells) {
            sites.release(teamId, cell);
        }
        if (slot >= 0) {
            data.clearStyle(slot);
        }
        data.removePlayerSlot(teamId);
        for (UUID member : members) {
            data.removePlayerSlot(member);
            ServerPlayer online = server.getPlayerList().getPlayer(member);
            if (online != null) {
                // 快照马上要被清掉：先把只存在档里的魂符 / 店铺契约捞回玩家身上
                PawnshopPlayerState.rescueCharms(online,
                        data.originOf(member), data.shopStateOf(member));
            }
            data.clearPlayerState(member);
            if (online != null) {
                clearOneTimeFlags(online);
            }
        }
        PawnshopTradeData.get(server).removeAccount(teamId);
        // 离线成员的主世界档备份要立刻落盘，等他登录时才能取到
        PawnshopStorage.saveNow(server);
        logger.info("[fast] 房契交割：已重置队伍 {} 的店铺槽位 {} 与 {} 块工作区",
                teamId, slot, cells.size());
    }

    private static void discardEntitiesIn(MinecraftServer server, ServerLevel level, AABB box) {
        for (Entity entity : new ArrayList<>(level.getEntities((Entity) null, box))) {
            if (entity instanceof ServerPlayer || entity.isRemoved()) {
                continue;
            }
            if (isEscort(entity)) {
                ServerPlayer owner = ownerOf(server, entity);
                if (owner != null) {
                    restoreMaidOrigin(server, entity);
                    DungeonMaids.follow(owner, List.of(entity));
                    continue;
                }
                restoreMaidOrigin(server, entity);
                if (relocateToOverworldSpawn(server, entity)) {
                    continue;
                }
            }
            entity.discard();
        }
    }

    private static void sweepLooseEntitiesIn(ServerLevel level, AABB box) {
        for (Entity entity : new ArrayList<>(level.getEntities((Entity) null, box))) {
            if (entity.isRemoved()) {
                continue;
            }
            if (entity instanceof ItemEntity || entity instanceof ExperienceOrb
                    || entity instanceof FallingBlockEntity || entity instanceof AbstractArrow) {
                entity.discard();
            }
        }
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
