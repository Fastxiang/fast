package com.main.fast.pawnshop.trade.network;

import com.main.fast.pawnshop.event.PawnshopEvents;
import com.main.fast.pawnshop.event.client.PawnshopClientEvents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 服务端 → 客户端：当前队伍进行中的随机事件（id + 剩余天数）。
 *
 * <p>进当铺、过天、重连时各发一次；tooltip 靠它在客户端算出「事件价」。</p>
 */
public class PacketSyncPawnshopEvents {

    private final List<PawnshopEvents.Active> events;

    public PacketSyncPawnshopEvents(List<PawnshopEvents.Active> events) {
        this.events = events;
    }

    public static void encode(PacketSyncPawnshopEvents msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.events.size());
        for (PawnshopEvents.Active event : msg.events) {
            buf.writeUtf(event.id());
            buf.writeVarInt(event.daysLeft());
        }
    }

    public static PacketSyncPawnshopEvents decode(FriendlyByteBuf buf) {
        int size = buf.readVarInt();
        List<PawnshopEvents.Active> events = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            events.add(new PawnshopEvents.Active(buf.readUtf(), buf.readVarInt()));
        }
        return new PacketSyncPawnshopEvents(events);
    }

    public static void handle(PacketSyncPawnshopEvents msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> PawnshopClientEvents.set(msg.events)));
        context.setPacketHandled(true);
    }
}
