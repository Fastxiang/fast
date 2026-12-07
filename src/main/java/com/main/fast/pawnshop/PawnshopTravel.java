package com.main.fast.pawnshop;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.main.fast.Fast;
import com.main.fast.dungeon.DungeonMaids;
import com.main.fast.pawnshop.network.PawnshopNetwork;
import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 主世界 <-> 当铺维度的整套切换：玩家物品、女仆、魂符。
 *
 * <p>规则只有两条：</p>
 * <ol>
 *   <li><b>首次进入</b>：把进入前的状态存成「主世界档」，当铺档留空。</li>
 *   <li><b>再次切换</b>：先把当前背包覆盖写入所在维度的档，再把另一个维度的档套回来。</li>
 * </ol>
 *
 * <p>两个事件配合，顺序不能换：{@link EntityTravelToDimensionEvent} 在传送<b>之前</b>
 * （玩家还在旧维度，得先把女仆认领下来，玩家一走区块就卸了）；
 * {@link PlayerEvent.PlayerChangedDimensionEvent} 在传送<b>之后</b>（换背包、搬女仆）。
 * {@code /tp}、传送门、别的模组的传送都会走这两条。</p>
 *
 * <p>魂符（{@code touhou_little_maid:smart_slab}）是唯一跨维度共享的物品：
 * 进当铺时从主世界档摘出来带走，离开时从当铺档摘出来放回主世界，两边始终只有一份。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class PawnshopTravel {

    private static final Logger logger = LogUtils.getLogger();

    /** 传送前认领的女仆，等维度真正切过去后再搬到主人身边。 */
    private static final Map<UUID, List<Entity>> pendingMaids = new HashMap<>();

    /** 魂符使用前附近的女仆 UUID；RETURN 时多出来的就是这次刚放出来的。 */
    private static final Map<UUID, Set<UUID>> maidsBeforeSlab = new HashMap<>();

    @SubscribeEvent
    public static void onTravelToDimension(EntityTravelToDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        PawnshopSavedData data = PawnshopSavedData.get(player.server);
        UUID uuid = player.getUUID();

        if (PawnshopLayout.dimension.equals(event.getDimension())) {
            pendingMaids.put(uuid, captureMaids(player, data));
        } else if (PawnshopLayout.dimension.equals(player.level().dimension())) {
            pendingMaids.put(uuid, releaseMaids(player, data));
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        PawnshopSavedData data = PawnshopSavedData.get(player.server);
        UUID uuid = player.getUUID();

        try {
            if (PawnshopLayout.dimension.equals(event.getTo())) {
                enter(player, data, uuid);
            } else if (PawnshopLayout.dimension.equals(event.getFrom())) {
                leave(player, data, uuid);
            }

            List<Entity> escorts = pendingMaids.remove(uuid);
            if (escorts != null && !escorts.isEmpty()) {
                DungeonMaids.follow(player, escorts);
            }
        } catch (Throwable throwable) {
            // 事件里的异常会被 Forge 吞掉，必须自己打出来，否则表现成「没清背包」却查不到原因
            logger.error("[fast] 当铺维度切换处理失败（from={} to={}）",
                    event.getFrom().location(), event.getTo().location(), throwable);
        }
    }

    /** 玩家进当铺：进入这一刻的背包就是最新的主世界档，每次覆盖。 */
    private static void enter(ServerPlayer player, PawnshopSavedData data, UUID uuid) {
        data.setOrigin(uuid, PawnshopPlayerState.capture(player));
        CompoundTag origin = data.originOf(uuid);
        // 魂符跨维度共享同一份：从主世界档摘出来带走，主世界那边不留
        List<ItemStack> charms = PawnshopPlayerState.extractCharms(origin);
        data.setOrigin(uuid, origin);

        PawnshopPlayerState.applyShopState(player, data.shopStateOf(uuid));
        PawnshopPlayerState.addItems(player, charms);
        PawnshopNetwork.sendSlot(player, PawnshopManager.slotOf(player));
        PawnshopNetwork.sendPrices(player);
        PawnshopNetwork.sendTags(player);
        PawnshopNetwork.sendWorksite(player);
        save(player);
    }

    /** 玩家出当铺：当前背包覆盖当铺档，再恢复主世界档。 */
    private static void leave(ServerPlayer player, PawnshopSavedData data, UUID uuid) {
        CompoundTag shop = PawnshopPlayerState.capture(player);
        List<ItemStack> charms = PawnshopPlayerState.extractCharms(shop);
        data.setShopState(uuid, shop);

        CompoundTag origin = data.originOf(uuid);
        if (origin != null) {
            PawnshopPlayerState.restore(player, origin);
            data.clearOrigin(uuid);
        }
        PawnshopPlayerState.addItems(player, charms);
        save(player);
    }

    /**
     * 女仆进当铺。
     *
     * <p>进入这一刻的状态就是最新的主世界档，<b>每次覆盖</b> —— 只在首次建档的话，
     * 玩家上次回主世界后往女仆背包/身上放的东西会被旧档盖掉。</p>
     *
     * <p>首次进入（没有 {@code maidOrigins}）：当铺档留空。魂符放出来的女仆也一样，
     * 她的当前状态就是魂符里那份数据。</p>
     */
    private static List<Entity> captureMaids(ServerPlayer player, PawnshopSavedData data) {
        List<Entity> escorts = new ArrayList<>(nearbyOwnedMaids(player));
        int firstTime = 0;
        for (Entity escort : escorts) {
            if (!(escort instanceof EntityMaid maid)) {
                continue;
            }
            UUID maidId = maid.getUUID();
            CompoundTag shop = data.maidShopStateOf(maidId);
            if (data.maidOriginOf(maidId) == null) {
                // 首次进入：当铺档是空的
                data.clearMaidShopState(maidId);
                shop = null;
                firstTime++;
            }
            // 进当铺这一刻的女仆状态就是最新的主世界档
            data.setMaidOrigin(maidId, PawnshopMaidState.capture(maid));

            if (shop != null) {
                PawnshopMaidState.restore(maid, shop);
            } else {
                PawnshopMaidState.clear(maid);
            }
        }
        logger.info("[fast] 进当铺认领女仆 {} 只（首次 {} 只）", escorts.size(), firstTime);
        return escorts;
    }

    /** 女仆出当铺：当前状态覆盖当铺档，再恢复主世界档。 */
    private static List<Entity> releaseMaids(ServerPlayer player, PawnshopSavedData data) {
        List<Entity> escorts = new ArrayList<>();
        for (Entity escort : nearbyOwnedMaids(player)) {
            if (!(escort instanceof EntityMaid maid)) {
                continue;
            }
            CompoundTag current = PawnshopMaidState.capture(maid);
            data.setMaidShopState(maid.getUUID(), current);

            CompoundTag origin = data.maidOriginOf(maid.getUUID());
            if (origin == null) {
                // 魂符放出来的、或在当铺里新收的：主世界档从当前状态开始
                origin = current.copy();
                data.setMaidOrigin(maid.getUUID(), origin);
            }
            PawnshopMaidState.restore(maid, origin);
            escorts.add(maid);
        }
        logger.info("[fast] 出当铺认领女仆 {} 只", escorts.size());
        return escorts;
    }

    /**
     * 认领附近属于该玩家的女仆：活着、没开「家」模式、owner 必须是本人。
     *
     * <p>不用 {@code DungeonMaids.captured} 只是因为这里不需要墓碑；
     * owner 判定保持严格 —— 放宽会把别人的女仆也写进自己的档。</p>
     */
    private static List<Entity> nearbyOwnedMaids(ServerPlayer player) {
        List<Entity> escorts = new ArrayList<>();
        for (EntityMaid maid : nearbyMaids(player)) {
            if (!maid.isAlive() || maid.isHomeModeEnable()) {
                continue;
            }
            if (player.getUUID().equals(maid.getOwnerUUID())) {
                escorts.add(maid);
            }
        }
        return escorts;
    }

    /** 魂符使用前：记下附近女仆，RETURN 时用来找出这次新放出来的。 */
    public static void rememberMaids(ServerPlayer player) {
        Set<UUID> ids = new HashSet<>();
        for (EntityMaid maid : nearbyMaids(player)) {
            ids.add(maid.getUUID());
        }
        maidsBeforeSlab.put(player.getUUID(), ids);
    }

    /**
     * 女仆被收进魂符时，把她当前状态写进<b>所在维度</b>的档。
     *
     * <p>魂符只搬人，物品靠维度档。收起时不更新的话，档会停在「上次进出当铺」那一刻：
     * 玩家之后在主世界给她换的大背包、放的东西，等再放出来就会被旧档覆盖掉。</p>
     *
     * <p>这里只记档，不动实体 —— 魂符里存什么无所谓，放出时一律按维度档恢复。</p>
     */
    public static void rememberMaidState(EntityMaid maid) {
        if (maid == null || maid.level().getServer() == null) {
            return;
        }
        PawnshopSavedData data = PawnshopSavedData.get(maid.level().getServer());
        CompoundTag snapshot = PawnshopMaidState.capture(maid);
        if (PawnshopLayout.dimension.equals(maid.level().dimension())) {
            data.setMaidShopState(maid.getUUID(), snapshot);
        } else {
            data.setMaidOrigin(maid.getUUID(), snapshot);
        }
        maid.level().getServer().overworld().getDataStorage().save();
    }

    /**
     * 魂符使用后：把新放出来的女仆按<b>当前维度</b>取档，再把当前维度档刷一遍。
     *
     * <p>魂符只负责搬人，不携带物品：主世界放出来读 {@code maidOrigins}，
     * 当铺里放出来读 {@code maidShopStates}。魂符里那份 NBT（收起时的实体状态）不参与判断。</p>
     */
    public static void afterSlabUse(ServerPlayer player) {
        if (player == null) {
            return;
        }
        Set<UUID> before = maidsBeforeSlab.remove(player.getUUID());
        boolean inShop = PawnshopLayout.dimension.equals(player.level().dimension());
        PawnshopSavedData data = PawnshopSavedData.get(player.server);

        int spawned = 0;
        for (EntityMaid maid : nearbyMaids(player)) {
            if (before != null && before.contains(maid.getUUID())) {
                continue;
            }
            applyDimensionState(maid, data, inShop);
            spawned++;
        }

        syncCurrentDimension(player);
        if (spawned > 0) {
            logger.info("[fast] 魂符放出女仆 {} 只（维度={}）：按该维度档恢复",
                    spawned, player.level().dimension().location());
        }
    }

    /**
     * 按当前维度套用女仆的档。
     *
     * <p>有档就用档（主世界 → {@code maidOrigins}，当铺 → {@code maidShopStates}）；
     * 两边都没有才是首次进入：她当前的状态就是主世界档，当铺档留空。</p>
     */
    private static void applyDimensionState(EntityMaid maid, PawnshopSavedData data, boolean inShop) {
        UUID maidId = maid.getUUID();
        if (inShop) {
            // 魂符放出来时，她此刻的状态就是魂符里那份主世界数据（含背包）：
            // 先存成主世界档，再换成当铺档，否则回主世界会被旧档覆盖成空
            data.setMaidOrigin(maidId, PawnshopMaidState.capture(maid));

            CompoundTag shop = data.maidShopStateOf(maidId);
            if (shop != null) {
                PawnshopMaidState.restore(maid, shop);
            } else {
                data.clearMaidShopState(maidId);
                PawnshopMaidState.clear(maid);
            }
            return;
        }

        CompoundTag origin = data.maidOriginOf(maidId);
        if (origin != null) {
            PawnshopMaidState.restore(maid, origin);
            return;
        }
        data.setMaidOrigin(maidId, PawnshopMaidState.capture(maid));
        data.clearMaidShopState(maidId);
    }

    /**
     * 魂符使用后，把背包就地写回<b>所在维度</b>的存档。
     *
     * <p>魂符这类「用掉就变形态」的物品不改变维度，只靠维度切换捕获会滞后一拍：
     * 在当铺里用掉后直接掉线/崩服，{@code shopStates} 里还留着旧的，下次进来就会凭空多出一个。</p>
     */
    public static void syncCurrentDimension(ServerPlayer player) {
        if (player == null) {
            return;
        }
        boolean inShop = PawnshopLayout.dimension.equals(player.level().dimension());
        PawnshopSavedData data = PawnshopSavedData.get(player.server);
        UUID uuid = player.getUUID();

        if (inShop) {
            data.setShopState(uuid, PawnshopPlayerState.capture(player));
        } else if (data.originOf(uuid) != null) {
            data.setOrigin(uuid, PawnshopPlayerState.capture(player));
        }

        for (Entity escort : nearbyOwnedMaids(player)) {
            if (!(escort instanceof EntityMaid maid)) {
                continue;
            }
            CompoundTag snapshot = PawnshopMaidState.capture(maid);
            if (inShop) {
                data.setMaidShopState(maid.getUUID(), snapshot);
            } else {
                data.setMaidOrigin(maid.getUUID(), snapshot);
            }
        }

        save(player);
        logger.info("[fast] 魂符同步 {}：维度={}，背包 {} 件（魂符 {}）",
                player.getGameProfile().getName(), player.level().dimension().location(),
                PawnshopPlayerState.countItems(player), PawnshopPlayerState.countCharms(player));
    }

    /** 在当铺维度重连时补一次价表（没有维度切换，不会走 enter）。 */
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player
                && PawnshopLayout.dimension.equals(player.level().dimension())) {
            PawnshopNetwork.sendPrices(player);
            PawnshopNetwork.sendTags(player);
            PawnshopNetwork.sendWorksite(player);
        }
    }

    /** 掉线时把当前维度的档补一次，防止在当铺里断线丢东西。 */
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            syncCurrentDimension(player);
        }
    }

    /** 关服时所有在线玩家各存一次，然后统一落盘。 */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            syncCurrentDimension(player);
        }
        event.getServer().overworld().getDataStorage().save();
    }

    private static List<EntityMaid> nearbyMaids(ServerPlayer player) {
        AABB box = AABB.ofSize(player.position(), DungeonMaids.ESCORT_RADIUS * 2.0D,
                DungeonMaids.ESCORT_RADIUS * 2.0D, DungeonMaids.ESCORT_RADIUS * 2.0D);
        return player.serverLevel().getEntitiesOfClass(EntityMaid.class, box);
    }

    /** {@code setDirty} 只打标记，等服务器保存周期才写盘；这里的档一丢就是一套背包，所以立刻落盘。 */
    private static void save(ServerPlayer player) {
        player.server.overworld().getDataStorage().save();
    }

    /** mixin 诊断：确认注入点到底有没有跑到、跑的时候玩家在哪个维度。 */
    public static void debugSlot(String phase, ServerPlayer player) {
        logger.info("[fast] {} {}：维度={}，是当铺={}", phase, player.getGameProfile().getName(),
                player.level().dimension().location(),
                PawnshopLayout.dimension.equals(player.level().dimension()));
    }

    private PawnshopTravel() {
    }
}
