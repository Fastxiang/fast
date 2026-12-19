package com.main.fast.pawnshop.fishing;

import com.main.fast.Fast;
import com.main.fast.pawnshop.PawnshopLayout;
import com.main.fast.pawnshop.PawnshopStorage;
import com.main.fast.pawnshop.trade.PawnshopTradeData;
import com.main.fast.pawnshop.trade.StarSilver;
import com.main.fast.registry.FastItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 「出门 → 池塘钓鱼」的具体流程。
 *
 * <p>进钓池后开始 5 分钟倒计时（action bar 可见），时间到自动传送回出发时的店铺位置；
 * 背包里会发一张「返回」道具，右键可以立刻回店。</p>
 *
 * <p>进入时补发鱼竿（只查背包，已有就不重复给）。来过钓池会记到账本里，
 * 第二天渔具商必定上门，之后每周固定来。</p>
 *
 * <p>倒计时状态和当铺其它存档一起存在当铺维度，重连 / 重启后仍会继续并把人送回店铺。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class PawnshopPondTrip {

    /** 5 分钟。 */
    public static final int durationTicks = 5 * 60 * 20;

    private static final String dataName = "fast_pawnshop_pond_trip";

    private PawnshopPondTrip() {
    }

    /**
     * 开始一次钓鱼外出：记录回来的位置、贴好钓池、传送、发鱼竿、写倒计时。
     *
     * @return 是否成功出发（结构缺失时返回 false，调用方不应消耗「出门」）
     */
    public static boolean start(ServerPlayer player) {
        ServerLevel pond = player.server.getLevel(PawnshopLayout.dimension);
        if (pond == null || !PawnshopFishingPond.ensurePlaced(pond)) {
            return false;
        }
        Data data = Data.get(player.server);
        data.put(player.getUUID(), new Trip(
                player.level().dimension().location(),
                player.blockPosition(),
                player.server.overworld().getGameTime() + durationTicks));
        data.setDirty();
        markVisited(player);

        BlockPos dock = PawnshopFishingPond.dockSpot();
        player.teleportTo(pond, dock.getX() + 0.5D, dock.getY(), dock.getZ() + 0.5D,
                player.getYRot(), player.getXRot());
        giveSupplies(player);
        player.sendSystemMessage(Component.translatable("message.fast.pawnshop.go_out.pond_start"));
        return true;
    }

    /** 记下「来过钓池」：第二天和之后每周渔具商都会固定上门。 */
    private static void markVisited(ServerPlayer player) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        if (account.visitedPond) {
            return;
        }
        account.visitedPond = true;
        account.pondVisitDay = account.businessDay;
        PawnshopTradeData.get(player.server).markDirty();
    }

    /** 手动用「返回」道具时调用：立刻结束这次钓鱼并回店。 */
    public static boolean returnNow(ServerPlayer player) {
        Data data = Data.get(player.server);
        Trip trip = data.get(player.getUUID());
        if (trip == null) {
            return false;
        }
        data.remove(player.getUUID());
        data.setDirty();
        returnTo(player, trip);
        return true;
    }

    /** 每 tick 刷新倒计时；到点把人送回出发位置。 */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        Data data = Data.get(player.server);
        Trip trip = data.get(player.getUUID());
        if (trip == null) {
            return;
        }
        // 只要人已经不在当铺维度（回主世界 / 被传送走），这次钓鱼就结束，倒计时立即清掉
        if (!player.level().dimension().equals(PawnshopLayout.dimension)) {
            data.remove(player.getUUID());
            data.setDirty();
            player.displayClientMessage(Component.empty(), true);
            return;
        }
        long left = trip.end() - player.server.overworld().getGameTime();
        if (left <= 0L) {
            data.remove(player.getUUID());
            data.setDirty();
            returnTo(player, trip);
            return;
        }
        long seconds = (left + 19L) / 20L;
        player.displayClientMessage(Component.translatable("message.fast.pawnshop.go_out.countdown",
                Component.literal(String.format("%02d:%02d", seconds / 60L, seconds % 60L))), true);
    }

    private static void returnTo(ServerPlayer player, Trip trip) {
        ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, trip.dimension());
        ServerLevel target = player.server.getLevel(key);
        if (target == null) {
            target = player.server.overworld();
        }
        BlockPos back = trip.pos();
        player.teleportTo(target, back.getX() + 0.5D, back.getY(), back.getZ() + 0.5D,
                player.getYRot(), player.getXRot());
        removeReturnItem(player);
        // 清掉 action bar 上残留的倒计时
        player.displayClientMessage(Component.empty(), true);
        player.sendSystemMessage(Component.translatable("message.fast.pawnshop.go_out.pond_return"));
    }

    // ------------------------------------------------------------------
    // 赠品
    // ------------------------------------------------------------------

    private static void giveSupplies(ServerPlayer player) {
        if (!hasFishingRod(player)) {
            give(player, new ItemStack(Items.FISHING_ROD));
        }
        if (!hasReturnItem(player) && FastItems.POND_RETURN != null) {
            give(player, new ItemStack(FastItems.POND_RETURN.get()));
        }
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    /** 鱼竿只检测背包（含副手）。 */
    private static boolean hasFishingRod(ServerPlayer player) {
        for (ItemStack stack : player.getInventory().items) {
            if (stack.getItem() instanceof FishingRodItem) {
                return true;
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (stack.getItem() instanceof FishingRodItem) {
                return true;
            }
        }
        return false;
    }

    /** 背包（含副手）里有没有「返回」道具。 */
    private static boolean hasReturnItem(ServerPlayer player) {
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(FastItems.POND_RETURN.get())) {
                return true;
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (stack.is(FastItems.POND_RETURN.get())) {
                return true;
            }
        }
        return false;
    }

    /** 回店后清掉所有「返回」道具。 */
    private static void removeReturnItem(ServerPlayer player) {
        for (int i = 0; i < player.getInventory().items.size(); i++) {
            if (player.getInventory().items.get(i).is(FastItems.POND_RETURN.get())) {
                player.getInventory().items.set(i, ItemStack.EMPTY);
            }
        }
        for (int i = 0; i < player.getInventory().offhand.size(); i++) {
            if (player.getInventory().offhand.get(i).is(FastItems.POND_RETURN.get())) {
                player.getInventory().offhand.set(i, ItemStack.EMPTY);
            }
        }
    }

    // ------------------------------------------------------------------
    // 存档
    // ------------------------------------------------------------------

    private record Trip(ResourceLocation dimension, BlockPos pos, long end) {
    }

    /** 玩家 UUID → 正在进行的钓鱼外出。 */
    private static final class Data extends SavedData {

        private final Map<UUID, Trip> trips = new HashMap<>();

        static Data get(MinecraftServer server) {
            return PawnshopStorage.get(server, dataName, Data::load, Data::new);
        }

        Trip get(UUID player) {
            return trips.get(player);
        }

        void put(UUID player, Trip trip) {
            trips.put(player, trip);
        }

        void remove(UUID player) {
            trips.remove(player);
        }

        static Data load(CompoundTag tag) {
            Data data = new Data();
            ListTag list = tag.getList("trips", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag one = list.getCompound(i);
                ResourceLocation dimension = ResourceLocation.tryParse(one.getString("dimension"));
                if (dimension == null) {
                    continue;
                }
                if (one.hasUUID("player")) {
                    data.trips.put(one.getUUID("player"),
                            new Trip(dimension, BlockPos.of(one.getLong("pos")), one.getLong("end")));
                }
            }
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            ListTag list = new ListTag();
            for (Map.Entry<UUID, Trip> entry : trips.entrySet()) {
                CompoundTag one = new CompoundTag();
                one.putUUID("player", entry.getKey());
                one.putString("dimension", entry.getValue().dimension().toString());
                one.putLong("pos", entry.getValue().pos().asLong());
                one.putLong("end", entry.getValue().end());
                list.add(one);
            }
            tag.put("trips", list);
            return tag;
        }
    }
}
