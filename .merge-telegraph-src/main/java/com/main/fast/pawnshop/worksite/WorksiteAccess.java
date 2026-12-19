package com.main.fast.pawnshop.worksite;

import com.main.fast.pawnshop.PawnshopLayout;
import com.main.fast.pawnshop.PawnshopManager;
import com.main.fast.pawnshop.trade.PawnshopTeams;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;


/**
 * 工作区域的归属与进出。
 *
 * <p>权限只有一条规则：<b>这块地是谁的，就只有谁的队伍能改</b>。
 * 但在自己的地里也不是随便拆 —— 结构自带的方块（地坪、围墙、灯柱、接口）一律拆不动，
 * 玩家自己摆的才能拆，判定见 {@link WorksiteShape}。</p>
 *
 * <p>进出用通行证（{@code fast:worksite_pass}）或者工头对话框里的「去我的工场」，
 * 两边都是同一套坐标，不会落到墙里。</p>
 */
public final class WorksiteAccess {

    private WorksiteAccess() {
    }

    /** 玩家自己的工场；还没开辟返回 null。 */
    @Nullable
    public static Worksite of(ServerPlayer player) {
        return WorksiteSavedData.get(player.server).worksite(PawnshopTeams.teamId(player));
    }

    /**
     * 玩家能不能改这一格（服务端判定）。
     *
     * <p>只遍历自己队伍的格子：别人的地根本不进候选，权限判定天然隔离，
     * 也不会因为别人扩得多而变慢。</p>
     */
    public static boolean canEdit(ServerPlayer player, BlockPos pos) {
        if (pos.getY() > WorksiteLayout.buildHeight) {
            return false;
        }
        Worksite worksite = of(player);
        if (worksite == null) {
            return false;
        }
        // 接缝那一圈同时属于两块，两块的边界形状又是左右镜像的 —— 只认「先命中的那块」
        // 会出现「A 这块算结构、B 那块不算」，于是一部分墙能拆。这里改成保守判定：
        // 只要有任何一块认为它是结构方块，就不许动。
        boolean inside = false;
        for (long cell : worksite.cells()) {
            BlockPos anchor = WorksiteLayout.anchorOf(cell);
            if (!WorksiteLayout.inFootprint(pos, anchor)) {
                continue;
            }
            inside = true;
            if (WorksiteShape.isStructure(pos, anchor)) {
                return false;
            }
        }
        return inside;
    }

    /** 这一格是不是落在任何队伍的工场里（爆炸 / 流体保护用）。 */
    public static boolean inAnyWorksite(LevelAccessor level, BlockPos pos) {
        if (!(level instanceof Level world) || world.getServer() == null) {
            return false;
        }
        return WorksiteSavedData.get(world.getServer()).ownerAt(pos) != null;
    }

    /** 玩家现在是不是正站在自己的工场里。 */
    public static boolean standingOnOwnSite(ServerPlayer player) {
        WorksiteSavedData data = WorksiteSavedData.get(player.server);
        UUID owner = data.ownerAt(player.blockPosition());
        return owner != null && owner.equals(PawnshopTeams.teamId(player));
    }

    /**
     * 玩家脚下（或点击位置）的格子编号；不在自己的工场里返回 null。
     *
     * <p><b>不能拿 -1 当「没找到」</b>：格子编号是 {@code (gx << 32) | gz}，
     * gx 为负时结果本身就是负数，会和哨兵撞车（工场在基准 Z 的负方向，
     * 大多数格号都是负的）。所以这里用可空的 Long。</p>
     */
    @Nullable
    public static Long cellOf(ServerPlayer player, BlockPos pos) {
        Worksite worksite = of(player);
        if (worksite == null) {
            return null;
        }
        // 站在接缝那 3 格上时，两块都包含这个坐标；取「离中心更近」的那块，
        // 否则扩建方向会从错误的块出发，新接缝就打不通（表现为偶尔不打洞）。
        Long best = null;
        double bestDistance = Double.MAX_VALUE;
        for (long cell : worksite.cells()) {
            BlockPos anchor = WorksiteLayout.anchorOf(cell);
            if (!WorksiteLayout.inFootprint(pos, anchor)) {
                continue;
            }
            double dx = pos.getX() - (anchor.getX() + 27.5D);
            double dz = pos.getZ() - (anchor.getZ() + 27.5D);
            double distance = dx * dx + dz * dz;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = cell;
            }
        }
        return best;
    }

    /** 送到自己工场的第一块中心；没开辟时只提示，不传送。 */
    public static boolean teleportToWorksite(ServerPlayer player) {
        Worksite worksite = of(player);
        if (worksite == null || worksite.size() == 0) {
            player.sendSystemMessage(Component.translatable("message.fast.worksite.no_area"));
            return false;
        }
        ServerLevel level = player.server.getLevel(PawnshopLayout.dimension);
        if (level == null) {
            return false;
        }
        BlockPos spot = WorksiteLayout.centerOf(worksite.originAnchor());
        // 先把落点区块拉起来，免得传过去站在还在生成的空地里
        level.getChunkAt(spot);
        player.teleportTo(level, spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0.0F, 0.0F);
        return true;
    }

    /** 送回当铺店门口（还没选店就送回街心）。 */
    public static boolean teleportToShop(ServerPlayer player) {
        ServerLevel level = player.server.getLevel(PawnshopLayout.dimension);
        if (level == null) {
            return false;
        }
        int globalSlot = PawnshopManager.slotOf(player);
        if (globalSlot < 0) {
            player.teleportTo(level, 0.5, 84.0, PawnshopLayout.streetCenterZ + 0.5, 0.0F, 0.0F);
            return true;
        }
        PawnshopLayout.Slot slot = PawnshopLayout.slot(PawnshopLayout.slotIndexOf(globalSlot));
        int streetStart = PawnshopLayout.streetStart(PawnshopLayout.streetOf(globalSlot));
        double x = streetStart + slot.centerX() + 0.5;
        double z = slot.highSide() ? slot.minZ() - 2.5 : slot.maxZ() + 2.5;
        float yaw = slot.highSide() ? 0.0F : 180.0F;
        level.getChunkAt(new BlockPos((int) x, 4, (int) z));
        player.teleportTo(level, x, 84.0, z, yaw, 0.0F);
        return true;
    }
}
