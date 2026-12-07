package com.main.fast.pawnshop.network;

import com.main.fast.pawnshop.trade.CookingRecipeMenu;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

/**
 * 服务端 -&gt; 客户端：炒锅食谱目录重扫结果。
 *
 * <p>玩家在界面里换了菜谱格的内容，服务端会按新背包重算整张目录（缺料数、已有菜谱星标、排序都会变），
 * 这里把结果整体推给客户端。必须推整张表而不是「让客户端自己算」：列表按服务端的背包算，
 * 两边序号一旦错开，点「写入菜谱」就会写到另一道菜上。</p>
 */
public class PacketCookingRefresh {

    private final List<CookingRecipeMenu.Candidate> candidates;

    public PacketCookingRefresh(List<CookingRecipeMenu.Candidate> candidates) {
        this.candidates = candidates;
    }

    public static void encode(PacketCookingRefresh msg, FriendlyByteBuf buf) {
        CookingRecipeMenu.writeCandidates(buf, msg.candidates);
    }

    public static PacketCookingRefresh decode(FriendlyByteBuf buf) {
        return new PacketCookingRefresh(CookingRecipeMenu.readCandidates(buf));
    }

    public static void handle(PacketCookingRefresh msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.main.fast.pawnshop.trade.client.CookingRecipeScreen.onCandidatesUpdated(msg.candidates)));
        context.setPacketHandled(true);
    }
}
