package com.main.fast.mixin.ftbquests;

import com.main.fast.pawnshop.ftb.PawnshopQuestBridge;
import dev.ftb.mods.ftbquests.quest.BaseQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/**
 * 当铺维度内改用虚拟队伍进度。
 *
 * <p>FTB Quests 里所有「按玩家取队伍进度」的入口最终都会走到
 * {@link BaseQuestFile#getOrCreateTeamData(Entity)}，这里在玩家位于当铺维度时
 * 换成虚队伍 id，主世界进度保持不动。</p>
 */
@Mixin(value = BaseQuestFile.class, remap = false)
public abstract class BaseQuestFileMixin {

    @Inject(method = "getOrCreateTeamData(Lnet/minecraft/world/entity/Entity;)Ldev/ftb/mods/ftbquests/quest/TeamData;",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$pawnshopTeamData(Entity entity, CallbackInfoReturnable<TeamData> cir) {
        if (entity instanceof ServerPlayer player && PawnshopQuestBridge.isInPawnshop(player)) {
            BaseQuestFile file = (BaseQuestFile) (Object) this;
            UUID teamId = PawnshopQuestBridge.syntheticTeamId(PawnshopQuestBridge.realTeamIdOf(player));
            cir.setReturnValue(file.getOrCreateTeamData(teamId));
        }
    }
}
