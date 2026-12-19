package com.main.fast.mixin.ftbquests;

import com.main.fast.pawnshop.ftb.PawnshopQuestBridge;
import com.main.fast.pawnshop.ftb.PawnshopQuestLines;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.Task;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 当铺虚拟队伍没有对应的 FTB 队伍，FTB Quests 默认查不到在线成员，
 * 会导致进度更新包、完成提示、自动领奖都发不出去。
 *
 * <p>这里把虚拟队伍还原成真实队伍，并只保留同样身处当铺维度的成员：
 * 队伍仍然共享同一份当铺进度，但不会把当铺进度推送给主世界的队友。</p>
 */
@Mixin(value = TeamData.class, remap = false)
public abstract class TeamDataMixin {

    @Inject(method = "getOnlineMembers()Ljava/util/Collection;",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$pawnshopOnlineMembers(CallbackInfoReturnable<Collection<ServerPlayer>> cir) {
        TeamData self = (TeamData) (Object) this;
        if (!self.getFile().isServerSide()) {
            return;
        }
        UUID teamId = self.getTeamId();
        if (!PawnshopQuestBridge.isPawnshopTeamId(teamId)) {
            return;
        }
        UUID realTeamId = PawnshopQuestBridge.realTeamId(teamId);
        Collection<ServerPlayer> members = FTBTeamsAPI.api().getManager().getTeamByID(realTeamId)
                .map(team -> team.getOnlineMembers().stream()
                        .filter(PawnshopQuestBridge::isInPawnshop)
                        .collect(Collectors.toList()))
                .orElse(List.of());
        cir.setReturnValue(members);
    }

    /** 当铺进度只认当铺任务，主世界进度只认主世界任务，避免跨维度推进。 */
    @Inject(method = "setProgress(Ldev/ftb/mods/ftbquests/quest/task/Task;J)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$pawnshopGateProgress(Task task, long progress, CallbackInfo ci) {
        if (fast$crossDimension(task)) {
            ci.cancel();
        }
    }

    @Inject(method = "markTaskCompleted(Ldev/ftb/mods/ftbquests/quest/task/Task;)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$pawnshopGateCompleted(Task task, CallbackInfo ci) {
        if (fast$crossDimension(task)) {
            ci.cancel();
        }
    }

    @Inject(method = "checkAutoCompletion(Ldev/ftb/mods/ftbquests/quest/Quest;)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$pawnshopGateAutoCompletion(Quest quest, CallbackInfo ci) {
        if (fast$crossDimension(quest)) {
            ci.cancel();
        }
    }

    private boolean fast$crossDimension(QuestObjectBase object) {
        TeamData self = (TeamData) (Object) this;
        return self.getFile().isServerSide() && PawnshopQuestLines.dimensionMismatch(self, object);
    }
}
