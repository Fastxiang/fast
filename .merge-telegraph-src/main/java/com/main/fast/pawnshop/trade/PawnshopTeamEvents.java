package com.main.fast.pawnshop.trade;

import dev.ftb.mods.ftbteams.api.event.TeamEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;

/**
 * 监听 FTB Teams 的入队 / 离队事件：队伍一变就立刻结算合并，
 * 不再等玩家先回到主世界再用一次契约。
 *
 * <p>事件本身走 Architectury 的 Event，这里用下一 tick 执行，
 * 保证读到的队伍成员 / 队长已经是更新后的最终状态。</p>
 */
public final class PawnshopTeamEvents {

    private PawnshopTeamEvents() {
    }

    public static void register() {
        if (!ModList.get().isLoaded("ftbteams")) {
            return;
        }
        Hooks.register();
    }

    private static void run(ServerPlayer player, Runnable task) {
        if (player == null || player.server == null) {
            return;
        }
        player.server.execute(() -> {
            if (!player.isRemoved()) {
                task.run();
            }
        });
    }

    /** 单独放一层，只有确认安装了 FTB Teams 才会加载到这些事件类。 */
    private static final class Hooks {
        private static void register() {
            TeamEvent.PLAYER_JOINED_PARTY.register(event -> {
                ServerPlayer player = event.getPlayer();
                run(player, () -> PawnshopTeamMerge.reconcile(player));
            });
            TeamEvent.PLAYER_LEFT_PARTY.register(event -> {
                ServerPlayer player = event.getPlayer();
                run(player, () -> PawnshopTeamMerge.onLeftTeam(player));
            });
        }
    }
}
