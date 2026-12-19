package com.main.fast.pawnshop.collectible;

import com.main.fast.Fast;
import com.main.fast.pawnshop.PawnshopLayout;
import com.main.fast.registry.FastItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.ItemFishedEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 收藏品的两个运行时入口：夜钓的漂流瓶、进背包后的图鉴记录。
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class CollectibleEvents {

    /** 当铺夜钓出漂流瓶的概率（比旧货还低，图鉴不该被刷烂）。 */
    private static final float driftBottleChance = 0.06F;

    private CollectibleEvents() {
    }

    @SubscribeEvent
    public static void onFished(ItemFishedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().dimension() != PawnshopLayout.dimension) {
            return;
        }
        if (player.getRandom().nextFloat() >= driftBottleChance) {
            return;
        }
        event.getDrops().add(new ItemStack(FastItems.DRIFT_BOTTLE.get()));
    }

    /** 每 2 秒扫一次背包：新拿到的收藏品记进图鉴（交易、开箱、捡起都能覆盖）。 */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        if (player.tickCount % 40 != 0) {
            return;
        }
        PawnshopCollectibles.scanInventory(player);
    }
}
