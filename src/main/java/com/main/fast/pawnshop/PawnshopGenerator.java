package com.main.fast.pawnshop;

import com.main.fast.Fast;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 按玩家位置补铺街道。
 *
 * <p>每 20 tick 检查一次当铺维度里的玩家，找到他附近最近的一个还没铺的街区，
 * 贴一次 {@code street.nbt}（3629 个方块）。一次只贴一段，避免传送瞬间卡顿；
 * 向前走时后续街区会在走到之前铺好。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class PawnshopGenerator {

    /** 玩家所在街区前后各补这么多段。 */
    private static final int lookAhead = 2;

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 20 != 0) {
            return;
        }
        ServerLevel level = server.getLevel(PawnshopLayout.dimension);
        if (level == null) {
            return;
        }

        PawnshopSavedData data = PawnshopSavedData.get(server);
        for (ServerPlayer player : level.players()) {
            int streetIndex = Math.floorDiv(player.getBlockX(), PawnshopLayout.streetLength);
            for (int offset = -lookAhead; offset <= lookAhead; offset++) {
                int index = streetIndex + offset;
                if (index < 0 || data.isGenerated(index)) {
                    continue;
                }
                if (PawnshopStructure.placeStreet(level, index)) {
                    data.markGenerated(index);
                }
                break;
            }
        }
    }

    private PawnshopGenerator() {
    }
}
