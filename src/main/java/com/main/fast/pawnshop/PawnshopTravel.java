package com.main.fast.pawnshop;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.main.fast.Fast;
import com.main.fast.dungeon.DungeonMaids;
import com.main.fast.pawnshop.network.PawnshopNetwork;
import com.main.fast.pawnshop.trade.PawnshopTime;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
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
 * 主世界 <-> 当铺维度的整套切换：玩家物品（含末影箱与饰品栏）、魂符、回程点。
 *
 * <p>规则只有两条：</p>
 * <ol>
 *   <li><b>首次进入</b>：把进入前的状态存成「主世界档」，当铺档留空。</li>
 *   <li><b>再次切换</b>：先把当前背包覆盖写入所在维度的档，再把另一个维度的档套回来。</li>
 * </ol>
 *
 * <p>两个事件配合，顺序不能换：{@link EntityTravelToDimensionEvent} 在传送<b>之前</b>
 * （玩家还在旧维度，先记下回程点）；{@link PlayerEvent.PlayerChangedDimensionEvent}
 * 在传送<b>之后</b>（换背包）。{@code /tp}、传送门、别的模组的传送都会走这两条。</p>
 *
 * <p>魂符（{@code touhou_little_maid:smart_slab}）是唯一跨维度共享的物品：
 * 进当铺时从主世界档摘出来带走，离开时从当铺档摘出来放回主世界，两边始终只有一份。
 * 女仆本身不再随玩家传送，只能靠魂符带进带出，但两边的女仆物品档照旧各存一套。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class PawnshopTravel {

    private static final Logger logger = LogUtils.getLogger();

    /** 魂符使用前附近的女仆 UUID；RETURN 时多出来的就是这次刚放出来的。 */
    private static final Map<UUID, Set<UUID>> maidsBeforeSlab = new HashMap<>();

    @SubscribeEvent
    public static void onTravelToDimension(EntityTravelToDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!PawnshopLayout.dimension.equals(event.getDimension())) {
            return;
        }
        // 传送前玩家还站在旧维度，这一刻的位置就是回程点（和副本一样按坐标回去）
        PawnshopSavedData data = PawnshopSavedData.get(player.server);
        data.setTravelBack(player.getUUID(), captureTravelBack(player));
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

            if (PawnshopLayout.dimension.equals(event.getTo())
                    || PawnshopLayout.dimension.equals(event.getFrom())) {
                // 技能属性奖励和物品栏一样分维度：在当铺里摘掉，回主世界再挂回
                PawnshopSkills.refresh(player);
            }
        } catch (Throwable throwable) {
            // 事件里的异常会被 Forge 吞掉，必须自己打出来，否则表现成「没清背包」却查不到原因
            logger.error("[fast] 当铺维度切换处理失败（from={} to={}）",
                    event.getFrom().location(), event.getTo().location(), throwable);
        }
    }

    /**
     * 死亡重生。
     *
     * <p>在当铺里死亡时，重生点已经在进店时改到店里的槽位前，这里再补一次，
     * 保证下一次死亡也留在店里；万一被别的模组送回店外，就按「离开当铺」
     * 把主世界背包还回去，别让下次进店把主世界档覆盖成死亡后的空背包。</p>
     */
    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        PawnshopSavedData data = PawnshopSavedData.get(player.server);
        UUID uuid = player.getUUID();

        if (PawnshopLayout.dimension.equals(player.level().dimension())) {
            applyShopRespawn(player);
            // 重生在店里时技能效果也一律不挂（重生的新实体可能会重新结算奖励）
            PawnshopSkills.refresh(player);
            return;
        }

        if (data.originOf(uuid) != null) {
            try {
                leave(player, data, uuid);
            } catch (Throwable throwable) {
                logger.error("[fast] 当铺死亡重生处理失败", throwable);
            }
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
        PawnshopNetwork.sendEvents(player);

        // 在当铺里死亡要重生在店里；原版重生点先存起来，出店时再还回去
        if (data.respawnOf(uuid) == null) {
            data.setRespawn(uuid, captureRespawn(player));
        }
        applyShopRespawn(player);

        // 进店时对齐当铺昼夜：打烊未睡 = 黑夜，其余白天
        PawnshopTime.refresh(player);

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
            // 只有真的换回了主世界背包才需要把跨维度物品补回去；没有主世界档时
            // 当前背包原样留着，此时再补一份就会凭空多出契约 / 魂符
            PawnshopPlayerState.addItems(player, charms);
        }

        // 出生点跟着维度走：离开当铺时还原成进店前的原版重生点
        CompoundTag respawn = data.respawnOf(uuid);
        if (respawn != null) {
            applyRespawn(player, respawn);
            data.clearRespawn(uuid);
        }

        save(player);
    }

    /**
     * 认领附近属于该玩家的女仆：活着、没开「家」模式、owner 必须是本人。
     *
     * <p>女仆不再随玩家传送，这里只用于「掉线/关服时把当前维度档补一道」；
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
        PawnshopStorage.saveNow(maid.level().getServer());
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
            // 魂符里的状态不一定属于主世界：魂符可能是在当铺里收的（装的是当铺档）。
            // 主世界档在「收起」时（rememberMaidState）已经更新过，这里只在完全没有档时补一次，
            // 否则在当铺里收了再放出来会把主世界档覆盖成当铺物品，回主世界就丢了。
            if (data.maidOriginOf(maidId) == null) {
                data.setMaidOrigin(maidId, PawnshopMaidState.capture(maid));
            }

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
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        PawnshopSavedData data = PawnshopSavedData.get(player.server);
        UUID uuid = player.getUUID();
        boolean inShop = PawnshopLayout.dimension.equals(player.level().dimension());

        // 离线期间店被重置：主世界档清掉前备份过。先放回 origin，
        // 这样后面的 leave（整维重置 / 房契交割送人出店）会按正常流程把物品还给玩家。
        boolean rescued = false;
        if (inShop) {
            rescued = data.restoreBackupOrigin(uuid);
        } else if (data.hasBackupOrigin(uuid)) {
            // 人已经不在当铺：主世界物品本来就在身上，备份没有用了
            data.dropBackupOrigin(uuid);
        }

        // 离线错过整维重置：补清个人标记；若还停在旧当铺里则直接送回主世界
        if (PawnshopReset.syncAfterReset(player)) {
            if (rescued) {
                logger.info("[fast] {} 登录：补做整维重置清理，主世界物品已按备份还原",
                        player.getGameProfile().getName());
            }
            return;
        }

        if (inShop) {
            if (rescued) {
                // 房契交割这类不带重置版本号的删除：此刻把人送出当铺，
                // leave 会还原 origin（备份的主世界档）和进店前的重生点
                PawnshopManager.leave(player);
                // 刚离开时 leave 会把当前背包写进 shopStates；店已经没了，顺手清掉
                data.clearPlayerState(uuid);
                logger.info("[fast] {} 登录：检测到离线期间店铺被重置，已送出当铺并还原主世界物品",
                        player.getGameProfile().getName());
                return;
            }
            // 在当铺里重连时，重生点也保持在店里
            if (data.respawnOf(uuid) == null) {
                data.setRespawn(uuid, captureRespawn(player));
            }
            applyShopRespawn(player);
            PawnshopTime.refresh(player);
            // 在当铺里重连：把技能奖励重新按 0 次结算一遍，避免旧 tag / 属性残留
            PawnshopSkills.refresh(player);

            PawnshopNetwork.sendPrices(player);
            PawnshopNetwork.sendTags(player);
            PawnshopNetwork.sendWorksite(player);
            PawnshopNetwork.sendEvents(player);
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
        PawnshopStorage.saveNow(event.getServer());
    }

    private static List<EntityMaid> nearbyMaids(ServerPlayer player) {
        AABB box = AABB.ofSize(player.position(), DungeonMaids.ESCORT_RADIUS * 2.0D,
                DungeonMaids.ESCORT_RADIUS * 2.0D, DungeonMaids.ESCORT_RADIUS * 2.0D);
        return player.serverLevel().getEntitiesOfClass(EntityMaid.class, box);
    }

    /** 记下进当铺前站的位置（维度 + 坐标 + 朝向），出店时原路送回。 */
    private static CompoundTag captureTravelBack(ServerPlayer player) {
        CompoundTag tag = new CompoundTag();
        tag.putString("dimension", player.level().dimension().location().toString());
        tag.putDouble("x", player.getX());
        tag.putDouble("y", player.getY());
        tag.putDouble("z", player.getZ());
        tag.putFloat("yaw", player.getYRot());
        tag.putFloat("pitch", player.getXRot());
        return tag;
    }

    /** 记下进当铺前的原版重生点（维度 + 位置 + 是否强制）。 */
    private static CompoundTag captureRespawn(ServerPlayer player) {
        CompoundTag tag = new CompoundTag();
        tag.putString("dimension", player.getRespawnDimension().location().toString());
        BlockPos pos = player.getRespawnPosition();
        if (pos != null) {
            tag.putLong("pos", pos.asLong());
            tag.putBoolean("forced", player.isRespawnForced());
        }
        return tag;
    }

    /** 还原进当铺前的原版重生点。 */
    private static void applyRespawn(ServerPlayer player, CompoundTag tag) {
        ResourceLocation id = ResourceLocation.tryParse(tag.getString("dimension"));
        ResourceKey<Level> dimension = id != null
                ? ResourceKey.create(Registries.DIMENSION, id)
                : player.server.overworld().dimension();
        BlockPos pos = tag.contains("pos") ? BlockPos.of(tag.getLong("pos")) : null;
        player.setRespawnPosition(dimension, pos, 0.0F,
                pos != null && tag.getBoolean("forced"), false);
    }

    /** 当铺里的重生点：自己槽位正前方的街心，和进店传送点一致。 */
    private static void applyShopRespawn(ServerPlayer player) {
        int globalSlot = com.main.fast.pawnshop.PawnshopManager.assignSlot(player);
        int streetIndex = PawnshopLayout.streetOf(globalSlot);
        PawnshopLayout.Slot slot = PawnshopLayout.slot(PawnshopLayout.slotIndexOf(globalSlot));
        double x = PawnshopLayout.streetStart(streetIndex) + slot.centerX() + 0.5;
        double z = PawnshopLayout.streetCenterZ + 0.5;
        player.setRespawnPosition(PawnshopLayout.dimension,
                BlockPos.containing(x, 84.0, z), 0.0F, true, false);
    }

    /** {@code setDirty} 只打标记，等服务器保存周期才写盘；这里的档一丢就是一套背包，所以立刻落盘。 */
    private static void save(ServerPlayer player) {
        PawnshopStorage.saveNow(player.server);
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
