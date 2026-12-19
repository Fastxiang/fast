package com.main.fast.pawnshop.network;

import com.main.fast.pawnshop.trade.HouseDeedSettlement;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 -&gt; 服务端：确认房契结算。
 */
public class PacketConfirmHouseDeed {

    public static void encode(PacketConfirmHouseDeed msg, FriendlyByteBuf buf) {
    }

    public static PacketConfirmHouseDeed decode(FriendlyByteBuf buf) {
        return new PacketConfirmHouseDeed();
    }

    public static void handle(PacketConfirmHouseDeed msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            context.enqueueWork(() -> HouseDeedSettlement.confirm(player));
        }
        context.setPacketHandled(true);
    }
}
