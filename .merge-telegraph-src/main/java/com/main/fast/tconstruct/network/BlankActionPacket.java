package com.main.fast.tconstruct.network;

import com.main.fast.tconstruct.BlankForge;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 -> 服务端：摆胚 / 敲一下 / 把胚收走。
 *
 * <p>三条动作共用一个包，靠 {@code action} 区分。原版左键（挖掘循环）被客户端取消掉了，
 * 服务端收不到那块包，所以敲击必须自己发。</p>
 */
public class BlankActionPacket {

    public static final byte place = 0;
    public static final byte strike = 1;
    public static final byte take = 2;

    private final byte action;
    private final BlockPos pos;
    private final byte hand;

    public BlankActionPacket(byte action, BlockPos pos, byte hand) {
        this.action = action;
        this.pos = pos;
        this.hand = hand;
    }

    public static void send(byte action, BlockPos pos, byte hand) {
        BlankNetwork.channel.sendToServer(new BlankActionPacket(action, pos, hand));
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(action);
        buf.writeBlockPos(pos);
        buf.writeByte(hand);
    }

    public static BlankActionPacket decode(FriendlyByteBuf buf) {
        return new BlankActionPacket(buf.readByte(), buf.readBlockPos(), buf.readByte());
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null) {
                return;
            }
            switch (action) {
                case place -> BlankForge.place(player, pos, hand);
                case strike -> BlankForge.strike(player, pos);
                case take -> BlankForge.take(player, pos);
                default -> {
                }
            }
        });
        context.setPacketHandled(true);
    }
}
