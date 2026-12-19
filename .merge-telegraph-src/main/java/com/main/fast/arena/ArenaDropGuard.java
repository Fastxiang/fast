package com.main.fast.arena;

import com.main.fast.Fast;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 竞技场里的植物掉落物守门员。
 *
 * <p>结构里的花草、睡莲、藤蔓在被水冲掉 / 被方块更新挤掉时会生成 {@link ItemEntity}；
 * 这些实体一旦落到未加载区块里就会“冻结”，下次玩家靠近才重新出现，靠定时清场永远清不干净。</p>
 *
 * <p>所以直接在实体进世界的那一刻拦掉：只要是竞技场维度里的植物掉落物，就不让它加入世界。
 * 对 {@code loadedFromDisk} 的实体同样生效——旧存档里冻结的花瓣，下次区块加载时也会被拒之门外。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class ArenaDropGuard {

    private ArenaDropGuard() {
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof ItemEntity item)) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!ArenaDimensions.isArena(level)) return;
        if (ArenaStructures.isPlantDrop(item.getItem())) {
            event.setCanceled(true);
        }
    }
}
