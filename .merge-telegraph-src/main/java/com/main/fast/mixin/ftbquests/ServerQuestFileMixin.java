package com.main.fast.mixin.ftbquests;

import com.main.fast.pawnshop.ftb.PawnshopQuestBridge;
import com.main.fast.pawnshop.ftb.PawnshopQuestLines;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbteams.api.Team;
import dev.ftb.mods.ftbteams.api.event.PlayerLoggedInAfterTeamEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 在当铺维度里重新登录时，登录自检（checkOnLogin、自动完成等）也要落在当铺那份进度上，
 * 不能把当铺里背包里的东西拿去推进主世界任务。
 */
@Mixin(value = ServerQuestFile.class, remap = false)
public abstract class ServerQuestFileMixin {

    @Redirect(method = "playerLoggedIn(Ldev/ftb/mods/ftbteams/api/event/PlayerLoggedInAfterTeamEvent;)V",
            at = @At(value = "INVOKE",
                    target = "Ldev/ftb/mods/ftbquests/quest/ServerQuestFile;getOrCreateTeamData(Ldev/ftb/mods/ftbteams/api/Team;)Ldev/ftb/mods/ftbquests/quest/TeamData;"),
            remap = false)
    private TeamData fast$pawnshopLoginData(ServerQuestFile file, Team team, PlayerLoggedInAfterTeamEvent event) {
        ServerPlayer player = event.getPlayer();
        if (PawnshopQuestBridge.isInPawnshop(player)) {
            return file.getOrCreateTeamData(player);
        }
        return file.getOrCreateTeamData(team);
    }

    /**
     * 虚拟队伍不是真实 FTB 队伍，默认的「玩家是否属于该队伍」判定会返回 false，
     * 导致当铺里的任务置顶等按玩家存储的数据全部失效；这里认领派生出来的虚拟队伍。
     */
    @Inject(method = "isPlayerOnTeam(Lnet/minecraft/world/entity/player/Player;Ldev/ftb/mods/ftbquests/quest/TeamData;)Z",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$pawnshopIsPlayerOnTeam(Player player, TeamData teamData, CallbackInfoReturnable<Boolean> cir) {
        if (PawnshopQuestBridge.ownsPawnshopTeamData(player, teamData.getTeamId())) {
            cir.setReturnValue(true);
        }
    }

    /** 任务数据加载完成后，确保「当铺任务线」章节组存在。 */
    @Inject(method = "load()V", at = @At("RETURN"), remap = false)
    private void fast$ensurePawnshopGroup(CallbackInfo ci) {
        PawnshopQuestLines.ensureGroup((ServerQuestFile) (Object) this);
    }
}
