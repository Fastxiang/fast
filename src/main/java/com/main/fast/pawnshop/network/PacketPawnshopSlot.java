package com.main.fast.pawnshop.network;

import com.main.fast.pawnshop.client.PawnshopClientState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 -> 客户端：同步玩家在当铺街的槽位号（-1 = 还没认领）。
 */
public class PacketPawnshopSlot {

    private final int slot;

    public PacketPawnshopSlot(int slot) {
        this.slot = slot;
    }

    public int getSlot() {
        return slot;
    }

    public static void encode(PacketPawnshopSlot msg, FriendlyByteBuf buf) {
        buf.writeInt(msg.slot);
    }

    public static PacketPawnshopSlot decode(FriendlyByteBuf buf) {
        return new PacketPawnshopSlot(buf.readInt());
    }

    public static void handle(PacketPawnshopSlot msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> PawnshopClientState.setSlot(msg.slot)));
        context.setPacketHandled(true);
    }
}
