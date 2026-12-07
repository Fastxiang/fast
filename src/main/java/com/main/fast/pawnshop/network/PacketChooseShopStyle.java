package com.main.fast.pawnshop.network;

import com.main.fast.pawnshop.PawnshopManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 -&gt; 服务端：玩家在选店界面点了某个样式，服务端贴楼并送进当铺街。
 */
public class PacketChooseShopStyle {

    private final String style;

    public PacketChooseShopStyle(String style) {
        this.style = style;
    }

    public static void encode(PacketChooseShopStyle msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.style, 32);
    }

    public static PacketChooseShopStyle decode(FriendlyByteBuf buf) {
        return new PacketChooseShopStyle(buf.readUtf(32));
    }

    public static void handle(PacketChooseShopStyle msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        ServerPlayer player = context.getSender();
        context.enqueueWork(() -> {
            if (player != null) {
                PawnshopManager.choose(player, msg.style);
            }
        });
        context.setPacketHandled(true);
    }
}
