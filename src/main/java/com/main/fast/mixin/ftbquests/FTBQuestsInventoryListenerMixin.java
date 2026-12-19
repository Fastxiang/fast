package com.main.fast.mixin.ftbquests;

import com.main.fast.pawnshop.ftb.PawnshopQuestBridge;
import dev.architectury.hooks.level.entity.PlayerHooks;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.Task;
import dev.ftb.mods.ftbquests.util.FTBQuestsInventoryListener;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Map;

/**
 * 背包检测的进度写入也按维度分流。
 *
 * <p>原版 detect 用 {@code getNullableTeamData(team.getId())} 直接按真实队伍取数据，
 * 绕过了「按玩家选进度」的入口；当铺维度内需要改走虚拟队伍，否则物品任务会污染主世界进度。</p>
 */
@Mixin(value = FTBQuestsInventoryListener.class, remap = false)
public abstract class FTBQuestsInventoryListenerMixin {

    @Shadow
    private static Map<Item, List<ItemStack>> inventorySummaryCache;

    @Shadow
    private static List<ItemStack> nonEmptyStacks;

    @Shadow
    private static void buildInventorySummary(ServerPlayer player) {
        throw new AssertionError();
    }

    @Inject(method = "detect(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/item/ItemStack;J)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private static void fast$pawnshopDetect(ServerPlayer player, ItemStack craftedItem, long sourceTask, CallbackInfo ci) {
        if (!PawnshopQuestBridge.isInPawnshop(player)) {
            return;
        }
        ci.cancel();

        ServerQuestFile file = ServerQuestFile.INSTANCE;
        if (file == null || PlayerHooks.isFake(player)) {
            return;
        }
        List<Task> tasksToCheck = craftedItem.isEmpty() ? file.getSubmitTasks() : file.getCraftingTasks();
        if (tasksToCheck.isEmpty()) {
            return;
        }
        TeamData data = file.getOrCreateTeamData(player);
        if (data.isLocked()) {
            return;
        }
        file.withPlayerContext(player, () -> {
            buildInventorySummary(player);
            for (Task task : tasksToCheck) {
                if (task.id == sourceTask || !data.canStartTasks(task.getQuest())) {
                    continue;
                }
                task.submitTask(data, player, craftedItem);
            }
            inventorySummaryCache.clear();
            nonEmptyStacks.clear();
        });
    }
}
