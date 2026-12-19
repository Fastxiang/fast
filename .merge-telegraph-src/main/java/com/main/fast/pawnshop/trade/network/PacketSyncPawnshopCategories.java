package com.main.fast.pawnshop.trade.network;

import com.main.fast.pawnshop.trade.client.PawnshopClientCategories;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 服务端 → 客户端：价表里每件物品的品类，进当铺维度时发一次。
 *
 * <p>客户端算不出商店分类（KubeJS 只在服务端注入），所以品类由服务端算好发下来，
 * tooltip 和买家收货判定用的是同一份结果。</p>
 */
public class PacketSyncPawnshopCategories {

    private final Map<Item, List<String>> categories;

    public PacketSyncPawnshopCategories(Map<Item, List<String>> categories) {
        this.categories = categories;
    }

    public static void encode(PacketSyncPawnshopCategories msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.categories.size());
        for (Map.Entry<Item, List<String>> entry : msg.categories.entrySet()) {
            buf.writeItem(new ItemStack(entry.getKey()));
            List<String> list = entry.getValue() == null ? List.of() : entry.getValue();
            buf.writeVarInt(list.size());
            for (String category : list) {
                buf.writeUtf(category);
            }
        }
    }

    public static PacketSyncPawnshopCategories decode(FriendlyByteBuf buf) {
        int size = buf.readVarInt();
        Map<Item, List<String>> map = new HashMap<>();
        for (int i = 0; i < size; i++) {
            Item item = buf.readItem().getItem();
            int count = buf.readVarInt();
            List<String> list = new ArrayList<>(count);
            for (int j = 0; j < count; j++) {
                list.add(buf.readUtf());
            }
            map.put(item, list);
        }
        return new PacketSyncPawnshopCategories(map);
    }

    public static void handle(PacketSyncPawnshopCategories msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> PawnshopClientCategories.set(msg.categories)));
        context.setPacketHandled(true);
    }
}
