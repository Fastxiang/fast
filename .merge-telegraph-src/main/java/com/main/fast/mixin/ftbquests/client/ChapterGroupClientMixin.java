package com.main.fast.mixin.ftbquests.client;

import com.main.fast.pawnshop.ftb.PawnshopQuestBridge;
import com.main.fast.pawnshop.ftb.PawnshopQuestLines;
import dev.ftb.mods.ftbquests.quest.Chapter;
import dev.ftb.mods.ftbquests.quest.ChapterGroup;
import dev.ftb.mods.ftbquests.quest.TeamData;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collections;
import java.util.List;

/**
 * 任务书按维度显示对应的任务线：
 * 当铺维度内只显示「当铺任务线」组，主世界只显示其余章节。
 */
@Mixin(value = ChapterGroup.class, remap = false)
public abstract class ChapterGroupClientMixin {

    @Inject(method = "getVisibleChapters(Ldev/ftb/mods/ftbquests/quest/TeamData;)Ljava/util/List;",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$filterByDimension(TeamData data, CallbackInfoReturnable<List<Chapter>> cir) {
        if (Minecraft.getInstance().player == null) {
            return;
        }
        ChapterGroup self = (ChapterGroup) (Object) this;
        boolean pawnshopGroup = self.id == PawnshopQuestLines.GROUP_ID;
        if (pawnshopGroup != PawnshopQuestBridge.isInPawnshop(Minecraft.getInstance().player)) {
            cir.setReturnValue(Collections.emptyList());
        }
    }

    @Inject(method = "getFirstVisibleChapter(Ldev/ftb/mods/ftbquests/quest/TeamData;)Ldev/ftb/mods/ftbquests/quest/Chapter;",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$filterFirstByDimension(TeamData data, CallbackInfoReturnable<Chapter> cir) {
        if (Minecraft.getInstance().player == null) {
            return;
        }
        ChapterGroup self = (ChapterGroup) (Object) this;
        boolean pawnshopGroup = self.id == PawnshopQuestLines.GROUP_ID;
        if (pawnshopGroup != PawnshopQuestBridge.isInPawnshop(Minecraft.getInstance().player)) {
            cir.setReturnValue(null);
        }
    }
}
