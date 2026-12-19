package com.main.fast.pawnshop.ftb;

import com.main.fast.pawnshop.PawnshopLayout;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.fml.ModList;

/**
 * 当铺维度与主世界之间的 FTB Quests 进度切换。
 *
 * <p>两端 SOURCE 的委托逻辑已经按维度自动选进度，这里只需要在跨维度时把对应那份
 * 进度重新同步给客户端，避免任务书还显示上一个维度的内容。</p>
 */
public final class PawnshopQuestEvents {

    private PawnshopQuestEvents() {
    }

    public static void register() {
        if (!ModList.get().isLoaded("ftbquests")) {
            return;
        }
        MinecraftForge.EVENT_BUS.addListener(PawnshopQuestEvents::onChangedDimension);
    }

    private static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!event.getFrom().equals(PawnshopLayout.dimension)
                && !event.getTo().equals(PawnshopLayout.dimension)) {
            return;
        }
        PawnshopQuestBridge.syncSelf(player);
    }
}
