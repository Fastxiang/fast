package com.main.fast.mixin.ftbquests;

import com.main.fast.pawnshop.ftb.PawnshopQuestBridge;
import com.main.fast.pawnshop.ftb.PawnshopQuestLines;
import dev.architectury.networking.NetworkManager;
import dev.ftb.mods.ftbquests.net.CreateObjectMessage;
import dev.ftb.mods.ftbquests.quest.QuestObjectType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 在当铺维度里新建的章节自动归入「当铺任务线」组。
 *
 * <p>FTB Quests 新建章节时从 extra 的 {@code group} 字段决定所属章节组，
 * 在创建请求处理前把它改成当铺组即可，后续章节里的任务天然都属于当铺任务线。</p>
 */
@Mixin(value = CreateObjectMessage.class, remap = false)
public abstract class CreateObjectMessageMixin {

    @Shadow
    private QuestObjectType type;

    @Shadow
    private CompoundTag extra;

    @Inject(method = "handle(Ldev/architectury/networking/NetworkManager$PacketContext;)V",
            at = @At("HEAD"), remap = false)
    private void fast$pawnshopChapterGroup(NetworkManager.PacketContext context, CallbackInfo ci) {
        if (this.type != QuestObjectType.CHAPTER || this.extra == null) {
            return;
        }
        if (context.getPlayer() instanceof ServerPlayer player && PawnshopQuestBridge.isInPawnshop(player)) {
            this.extra.putLong("group", PawnshopQuestLines.GROUP_ID);
        }
    }
}
