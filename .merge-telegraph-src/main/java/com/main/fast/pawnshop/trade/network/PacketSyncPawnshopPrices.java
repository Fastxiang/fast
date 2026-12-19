package com.main.fast.pawnshop.trade.network;

import com.main.fast.pawnshop.trade.client.PawnshopClientPrices;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 服务端 → 客户端：整张当铺价表（item + 基础价），进当铺维度时发一次。
 */
public class PacketSyncPawnshopPrices {

    private final Map<Item, Integer> prices;

    public PacketSyncPawnshopPrices(Map<Item, Integer> prices) {
        this.prices = prices;
    }

    public static void encode(PacketSyncPawnshopPrices msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.prices.size());
        for (Map.Entry<Item, Integer> entry : msg.prices.entrySet()) {
            buf.writeItem(new ItemStack(entry.getKey()));
            buf.writeVarInt(entry.getValue());
        }
    }

    public static PacketSyncPawnshopPrices decode(FriendlyByteBuf buf) {
        int size = buf.readVarInt();
        Map<Item, Integer> map = new HashMap<>();
        for (int i = 0; i < size; i++) {
            Item item = buf.readItem().getItem();
            map.put(item, buf.readVarInt());
        }
        return new PacketSyncPawnshopPrices(map);
    }

    public static void handle(PacketSyncPawnshopPrices msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> PawnshopClientPrices.set(msg.prices)));
        context.setPacketHandled(true);
    }
}
