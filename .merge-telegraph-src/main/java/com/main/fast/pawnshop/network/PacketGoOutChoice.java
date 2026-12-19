package com.main.fast.pawnshop.network;

import com.main.fast.pawnshop.trade.PawnshopGoOut;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 -&gt; 服务端：玩家在「出门」选项界面选了要做的事。
 */
public class PacketGoOutChoice {

    /** 池塘钓鱼。 */
    public static final String pond = "pond";

    private final String choice;

    public PacketGoOutChoice(String choice) {
        this.choice = choice;
    }

    public static void encode(PacketGoOutChoice msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.choice, 16);
    }

    public static PacketGoOutChoice decode(FriendlyByteBuf buf) {
        return new PacketGoOutChoice(buf.readUtf(16));
    }

    public static void handle(PacketGoOutChoice msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        ServerPlayer player = context.getSender();
        context.enqueueWork(() -> {
            if (player == null) {
                return;
            }
            if (pond.equals(msg.choice)) {
                PawnshopGoOut.choosePond(player);
            }
        });
        context.setPacketHandled(true);
    }
}
