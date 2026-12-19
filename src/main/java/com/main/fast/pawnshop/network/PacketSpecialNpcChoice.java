package com.main.fast.pawnshop.network;

import com.main.fast.pawnshop.npc.SpecialNpcSession;
import com.main.fast.pawnshop.trade.PawnshopDayCycle;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 -&gt; 服务端：在特殊 NPC 对话界面点了某个选项。
 *
 * <p>只认「实体 id + 选项 id」，钱和状态全在服务端算，客户端不参与结算。</p>
 */
public class PacketSpecialNpcChoice {

    private final int entityId;
    private final String optionId;

    public PacketSpecialNpcChoice(int entityId, String optionId) {
        this.entityId = entityId;
        this.optionId = optionId == null ? "" : optionId;
    }

    public static void encode(PacketSpecialNpcChoice msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeUtf(msg.optionId);
    }

    public static PacketSpecialNpcChoice decode(FriendlyByteBuf buf) {
        return new PacketSpecialNpcChoice(buf.readVarInt(), buf.readUtf());
    }

    public static void handle(PacketSpecialNpcChoice msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            if (msg.entityId == PawnshopDayCycle.LEDGER_DIALOG_ID) {
                context.enqueueWork(() -> PawnshopDayCycle.handleLedgerChoice(player, msg.optionId));
            } else {
                context.enqueueWork(() -> SpecialNpcSession.choose(player, msg.entityId, msg.optionId));
            }
        }
        context.setPacketHandled(true);
    }
}
