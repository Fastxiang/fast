package com.main.fast.pawnshop.network;

import com.main.fast.pawnshop.client.PawnshopShopPickerScreen;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 -&gt; 客户端：打开「选择店铺样式」界面（店铺契约在无签约时触发）。
 */
public class PacketOpenShopPicker {

    public static void encode(PacketOpenShopPicker msg, FriendlyByteBuf buf) {
    }

    public static PacketOpenShopPicker decode(FriendlyByteBuf buf) {
        return new PacketOpenShopPicker();
    }

    public static void handle(PacketOpenShopPicker msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> PawnshopShopPickerScreen::open));
        context.setPacketHandled(true);
    }
}
