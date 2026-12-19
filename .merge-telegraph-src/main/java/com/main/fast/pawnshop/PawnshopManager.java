package com.main.fast.pawnshop;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * 当铺街的进出与选店。
 *
 * <p>每个玩家有一个固定槽位（首次进入时分配），传送点是槽位正前方的街心。
 * 街道按需铺，玩家走多远生成多远。</p>
 */
public final class PawnshopManager {

    public static void enter(ServerPlayer player) {
        MinecraftServer server = player.server;
        ServerLevel level = server.getLevel(PawnshopLayout.dimension);
        if (level == null) {
            player.sendSystemMessage(Component.translatable("message.fast.pawnshop.dimension_missing"));
            return;
        }

        PawnshopSavedData data = PawnshopSavedData.get(server);
        int globalSlot = assignSlot(player);
        int streetIndex = PawnshopLayout.streetOf(globalSlot);
        ensureStreet(level, data, streetIndex - 1);
        ensureStreet(level, data, streetIndex);
        ensureStreet(level, data, streetIndex + 1);

        PawnshopLayout.Slot slot = PawnshopLayout.slot(PawnshopLayout.slotIndexOf(globalSlot));
        double x = PawnshopLayout.streetStart(streetIndex) + slot.centerX() + 0.5;
        double z = PawnshopLayout.streetCenterZ + 0.5;
        float yaw = slot.highSide() ? 0.0F : 180.0F;
        player.teleportTo(level, x, 84.0, z, yaw, 0.0F);

        // 铃不再自动摆：第一次进来发一只到背包，玩家自己放到柜台上
        com.main.fast.pawnshop.trade.PawnshopBell.giveBell(player);
        com.main.fast.pawnshop.item.ShopHammerItem.giveHammer(player);
        com.main.fast.pawnshop.trade.PawnshopDayCycle.giveBed(player);
        com.main.fast.pawnshop.trade.PawnshopProfessions.giveBadge(player);
        com.main.fast.pawnshop.worksite.WorksiteBuilder.givePassIfOwned(player);
        if (com.main.fast.pawnshop.trade.StarSilver.account(player).reimuMet) {
            com.main.fast.pawnshop.block.SaisenBoxBlock.giveIfMissing(player);
        }
    }

    public static void leave(ServerPlayer player) {
        PawnshopSavedData data = PawnshopSavedData.get(player.server);
        if (returnToTravelBack(player, data)) {
            return;
        }
        ServerLevel overworld = player.server.overworld();
        BlockPos spawn = overworld.getSharedSpawnPos();
        player.teleportTo(overworld, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, 0.0F, 0.0F);
    }

    /**
     * 按进店前记下的坐标送回（和副本一样），没有记录或维度没了才退回世界出生点。
     *
     * <p>契约从哪个维度、哪个点进来的，就从哪儿出去；开关店不再固定落在世界出生点。</p>
     */
    private static boolean returnToTravelBack(ServerPlayer player, PawnshopSavedData data) {
        java.util.UUID uuid = player.getUUID();
        net.minecraft.nbt.CompoundTag back = data.travelBackOf(uuid);
        if (back == null) {
            return false;
        }
        data.clearTravelBack(uuid);

        net.minecraft.resources.ResourceLocation id =
                net.minecraft.resources.ResourceLocation.tryParse(back.getString("dimension"));
        ServerLevel target = id == null ? null : player.server.getLevel(
                net.minecraft.resources.ResourceKey.create(
                        net.minecraft.core.registries.Registries.DIMENSION, id));
        if (target == null) {
            return false;
        }
        player.teleportTo(target, back.getDouble("x"), back.getDouble("y"), back.getDouble("z"),
                back.getFloat("yaw"), back.getFloat("pitch"));
        return true;
    }

    public static boolean choose(ServerPlayer player, String styleId) {
        PawnshopLayout.ShopStyle style = PawnshopLayout.style(styleId);
        if (style == null) {
            return false;
        }

        MinecraftServer server = player.server;
        ServerLevel level = server.getLevel(PawnshopLayout.dimension);
        if (level == null) {
            return false;
        }

        PawnshopSavedData data = PawnshopSavedData.get(server);
        int globalSlot = assignSlot(player);
        int streetIndex = PawnshopLayout.streetOf(globalSlot);
        ensureStreet(level, data, streetIndex);

        PawnshopLayout.Slot slot = PawnshopLayout.slot(PawnshopLayout.slotIndexOf(globalSlot));

        if (!PawnshopStructure.placeShop(level, globalSlot, styleId)) {
            return false;
        }
        data.setStyle(globalSlot, styleId);
        com.main.fast.pawnshop.network.PawnshopNetwork.sendSlot(player, globalSlot);
        teleportToShop(player, level, streetIndex, slot);
        // 契约第一次签约时也要发接客铃，否则玩家进店后没法开张
        com.main.fast.pawnshop.trade.PawnshopBell.giveBell(player);
        com.main.fast.pawnshop.item.ShopHammerItem.giveHammer(player);
        com.main.fast.pawnshop.trade.PawnshopDayCycle.giveBed(player);
        com.main.fast.pawnshop.trade.PawnshopProfessions.giveBadge(player);
        return true;
    }

    /** 选完店直接送到店门口，省得玩家站在街对面找不到自己的楼。 */
    private static void teleportToShop(ServerPlayer player, ServerLevel level, int streetIndex, PawnshopLayout.Slot slot) {
        double x = PawnshopLayout.streetStart(streetIndex) + slot.centerX() + 0.5;
        double z = slot.highSide() ? slot.minZ() - 2.5 : slot.maxZ() + 2.5;
        float yaw = slot.highSide() ? 0.0F : 180.0F;
        player.teleportTo(level, x, 84.0, z, yaw, 0.0F);
    }

    public static int slotOf(ServerPlayer player) {
        PawnshopSavedData data = PawnshopSavedData.get(player.server);
        return data.slotOfTeam(
                com.main.fast.pawnshop.trade.PawnshopTeams.teamId(player),
                com.main.fast.pawnshop.trade.PawnshopTeams.members(player),
                com.main.fast.pawnshop.trade.PawnshopTeams.owner(player));
    }

    /**
     * 取当前队伍槽位；队伍还没档时，会在所有成员的旧档里找一个已有的店（优先队长、优先进过店的）
     * 迁到队伍名下，实在没有才分配新槽位。这样组队后不会各开一家店。
     */
    public static int assignSlot(ServerPlayer player) {
        PawnshopSavedData data = PawnshopSavedData.get(player.server);
        return data.assignSlotForTeam(
                com.main.fast.pawnshop.trade.PawnshopTeams.teamId(player),
                com.main.fast.pawnshop.trade.PawnshopTeams.members(player),
                com.main.fast.pawnshop.trade.PawnshopTeams.owner(player));
    }

    public static String allStyles() {
        StringBuilder builder = new StringBuilder();
        for (PawnshopLayout.ShopStyle style : PawnshopLayout.styles) {
            if (builder.length() > 0) {
                builder.append("/");
            }
            builder.append(style.id());
        }
        return builder.toString();
    }

    /** 确保某个街区的路面已铺好。 */
    public static void ensureStreet(ServerLevel level, PawnshopSavedData data, int streetIndex) {
        if (streetIndex < 0 || data.isGenerated(streetIndex)) {
            return;
        }
        if (PawnshopStructure.placeStreet(level, streetIndex)) {
            data.markGenerated(streetIndex);
            data.markStepped(streetIndex);
        }
    }

    private PawnshopManager() {
    }
}
