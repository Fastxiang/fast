package com.main.fast.mixin.ftbquests.client;

import com.main.fast.pawnshop.ftb.PawnshopQuestBridge;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 客户端任务书的「玩家是否属于该队伍」判定也要认领当铺虚拟队伍，
 * 否则任务置顶、章节置顶这类按玩家保存的状态在当铺里会失效。
 */
@Mixin(value = ClientQuestFile.class, remap = false)
public abstract class ClientQuestFileMixin {

    @Inject(method = "isPlayerOnTeam(Lnet/minecraft/world/entity/player/Player;Ldev/ftb/mods/ftbquests/quest/TeamData;)Z",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$pawnshopIsPlayerOnTeam(Player player, TeamData teamData, CallbackInfoReturnable<Boolean> cir) {
        if (PawnshopQuestBridge.ownsPawnshopTeamData(player, teamData.getTeamId())) {
            cir.setReturnValue(true);
        }
    }
}
