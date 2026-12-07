package com.main.fast.pawnshop.network;

import com.main.fast.pawnshop.client.PawnshopProfessionScreen;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 -&gt; 客户端：打开「选择营生」界面（营生牌右键）。
 */
public class PacketOpenProfessionPicker {

    public static void encode(PacketOpenProfessionPicker msg, FriendlyByteBuf buf) {
    }

    public static PacketOpenProfessionPicker decode(FriendlyByteBuf buf) {
        return new PacketOpenProfessionPicker();
    }

    public static void handle(PacketOpenProfessionPicker msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> PawnshopProfessionScreen::open));
        context.setPacketHandled(true);
    }
}
