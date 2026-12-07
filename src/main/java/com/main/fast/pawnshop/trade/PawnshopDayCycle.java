package com.main.fast.pawnshop.trade;

import com.main.fast.Fast;
import com.main.fast.pawnshop.PawnshopLayout;
import com.main.fast.pawnshop.PawnshopManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 打烊：右键店里的讲台（账本）进入下一天。
 *
 * <p>每个店铺结构里本来就有一张 lectern（柜台上那本账），直接拿它当「结束营业」的按钮 ——
 * 不用另造方块，也不用睡觉。判定和接客铃一致：当铺维度 + 自己槽位内的讲台。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class PawnshopDayCycle {

    /** 防连点：20 tick 内同一玩家只结算一次。 */
    private static final Map<UUID, Integer> cooldown = new HashMap<>();

    private PawnshopDayCycle() {
    }

    @SubscribeEvent
    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (!level.dimension().equals(PawnshopLayout.dimension)) {
            return;
        }
        BlockPos pos = event.getPos();
        if (!level.getBlockState(pos).is(Blocks.LECTERN)) {
            return;
        }
        int slot = PawnshopManager.slotOf(player);
        if (slot < 0 || !PawnshopLayout.inSlot(pos, slot)) {
            return;
        }

        event.setCanceled(true);
        int now = player.tickCount;
        Integer last = cooldown.get(player.getUUID());
        if (last != null && now - last < 20) {
            return;
        }
        cooldown.put(player.getUUID(), now);
        PawnshopLedger.endDay(player);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        cooldown.remove(event.getEntity().getUUID());
    }
}
