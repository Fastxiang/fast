package com.main.fast.pawnshop.ftb;

import com.main.fast.pawnshop.PawnshopLayout;
import dev.ftb.mods.ftbquests.net.SyncTeamDataMessage;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import dev.ftb.mods.ftbteams.api.client.KnownClientPlayer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.UUID;

/**
 * 当铺维度内的 FTB Quests 进度隔离。
 *
 * <p>FTB Quests 的进度按 FTB 队伍（{@link TeamData}）保存。这里不新建、不拆分队伍，
 * 只用「真实队伍 id 异或固定掩码」派生出同一个队伍在当铺维度内专用的虚拟队伍 id：
 * 队伍成员仍然共享同一份当铺进度，但和主世界的进度完全分开。</p>
 *
 * <p>虚拟 id 是异或派生，重启后仍可稳定还原真实队伍 id，因此进度可以正常落盘/读档。</p>
 */
public final class PawnshopQuestBridge {

    /** 虚拟队伍 id 掩码；异或两次即还原。 */
    private static final long MASK_MSB = 0x4641535450515553L;
    private static final long MASK_LSB = 0x2D5F5041574E5348L;

    private PawnshopQuestBridge() {
    }

    /** 玩家是否身处当铺维度。 */
    public static boolean isInPawnshop(Player player) {
        return player != null && player.level().dimension().equals(PawnshopLayout.dimension);
    }

    /** 玩家当前真实 FTB 队伍 id；没有队伍时退回玩家 UUID（与 FTB Teams 的单人队伍一致）。 */
    public static UUID realTeamIdOf(Player player) {
        if (player == null) {
            return new UUID(0L, 0L);
        }
        try {
            if (player instanceof ServerPlayer serverPlayer) {
                return FTBTeamsAPI.api().getManager().getTeamForPlayer(serverPlayer)
                        .map(Team::getId)
                        .orElse(player.getUUID());
            }
            return FTBTeamsAPI.api().getClientManager().getKnownPlayer(player.getUUID())
                    .map(KnownClientPlayer::teamId)
                    .orElse(player.getUUID());
        } catch (Throwable ignored) {
            return player.getUUID();
        }
    }

    /** 真实队伍 id → 当铺虚拟队伍 id。 */
    public static UUID syntheticTeamId(UUID realTeamId) {
        return new UUID(realTeamId.getMostSignificantBits() ^ MASK_MSB,
                realTeamId.getLeastSignificantBits() ^ MASK_LSB);
    }

    /** 当铺虚拟队伍 id → 真实队伍 id（异或自反）。 */
    public static UUID realTeamId(UUID syntheticTeamId) {
        return syntheticTeamId(syntheticTeamId);
    }

    /** 是否是本模组派生出来的当铺虚拟队伍 id（能反查回一个真实 FTB 队伍）。 */
    public static boolean isPawnshopTeamId(UUID teamId) {
        if (teamId == null) {
            return false;
        }
        UUID real = realTeamId(teamId);
        if (real.equals(teamId)) {
            return false;
        }
        try {
            return FTBTeamsAPI.api().getManager().getTeamByID(real).isPresent();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 虚拟队伍 id 是否就是该玩家队伍在当铺维度内的那一份。 */
    public static boolean ownsPawnshopTeamData(Player player, UUID teamId) {
        return teamId != null
                && teamId.equals(syntheticTeamId(realTeamIdOf(player)));
    }

    /**
     * 把玩家「当前维度应该看到的那份进度」同步到客户端。
     *
     * <p>进入当铺 → 同步虚拟队伍进度；离开当铺 → 同步回真实队伍进度。</p>
     */
    public static void syncSelf(ServerPlayer player) {
        ServerQuestFile file = ServerQuestFile.INSTANCE;
        if (file == null) {
            return;
        }
        TeamData data = file.getOrCreateTeamData(player);
        if (data != null) {
            new SyncTeamDataMessage(data, true).sendTo(player);
        }
    }
}
