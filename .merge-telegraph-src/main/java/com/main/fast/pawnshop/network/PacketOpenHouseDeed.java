package com.main.fast.pawnshop.network;

import com.main.fast.pawnshop.client.HouseDeedScreen;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 -&gt; 客户端：打开房契结算页面。
 */
public class PacketOpenHouseDeed {

    private final int paid;
    private final int extra;
    private final int extraCut;
    private final int total;

    public PacketOpenHouseDeed(int paid, int extra, int extraCut, int total) {
        this.paid = paid;
        this.extra = extra;
        this.extraCut = extraCut;
        this.total = total;
    }

    public static void encode(PacketOpenHouseDeed msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.paid);
        buf.writeVarInt(msg.extra);
        buf.writeVarInt(msg.extraCut);
        buf.writeVarInt(msg.total);
    }

    public static PacketOpenHouseDeed decode(FriendlyByteBuf buf) {
        return new PacketOpenHouseDeed(buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(PacketOpenHouseDeed msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> HouseDeedScreen.open(msg.paid, msg.extra, msg.extraCut, msg.total)));
        context.setPacketHandled(true);
    }
}
