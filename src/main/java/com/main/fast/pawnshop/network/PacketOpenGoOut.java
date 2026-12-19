package com.main.fast.pawnshop.network;

import com.main.fast.pawnshop.client.PawnshopGoOutScreen;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 -&gt; 客户端：打开「出门」选项界面。
 */
public class PacketOpenGoOut {

    /** 是否已经在赛钱箱解锁「夜钓水塘」。 */
    private final boolean pondUnlocked;

    public PacketOpenGoOut(boolean pondUnlocked) {
        this.pondUnlocked = pondUnlocked;
    }

    public static void encode(PacketOpenGoOut msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.pondUnlocked);
    }

    public static PacketOpenGoOut decode(FriendlyByteBuf buf) {
        return new PacketOpenGoOut(buf.readBoolean());
    }

    public static void handle(PacketOpenGoOut msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> PawnshopGoOutScreen.open(msg.pondUnlocked)));
        context.setPacketHandled(true);
    }
}
