package com.main.fast.pawnshop.network;

import com.main.fast.pawnshop.client.WorksiteClientState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 -> 客户端：同步「玩家自己队伍的工作区域格子」。
 *
 * <p>客户端要靠它判断「这一锤挖下去有没有权限」—— {@code BreakSpeed} 是两端都会跑的，
 * 客户端不知道归属就会把速度归零，结果玩家在自己地里也挖不动。
 * 只下发自己的格子，别人的格子客户端压根不认，权限判定永远以服务端为准。</p>
 */
public class PacketSyncWorksite {

    private final long[] cells;

    public PacketSyncWorksite(long[] cells) {
        this.cells = cells == null ? new long[0] : cells;
    }

    public static void encode(PacketSyncWorksite msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.cells.length);
        for (long cell : msg.cells) {
            buf.writeLong(cell);
        }
    }

    public static PacketSyncWorksite decode(FriendlyByteBuf buf) {
        int size = buf.readVarInt();
        long[] cells = new long[Math.max(0, Math.min(size, 4096))];
        for (int i = 0; i < cells.length; i++) {
            cells[i] = buf.readLong();
        }
        return new PacketSyncWorksite(cells);
    }

    public static void handle(PacketSyncWorksite msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> WorksiteClientState.accept(msg.cells)));
        context.setPacketHandled(true);
    }
}
