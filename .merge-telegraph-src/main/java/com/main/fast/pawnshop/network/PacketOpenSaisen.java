package com.main.fast.pawnshop.network;

import com.main.fast.pawnshop.client.SaisenScreen;
import com.main.fast.pawnshop.saisen.SaisenProjects;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 服务端 -&gt; 客户端：打开 / 刷新灵梦的赛钱箱界面。
 *
 * <p>带「项目 id + 状态 + 现价」三样，客户端拿 {@link SaisenProjects#all} 的名字/说明自己画。
 * 状态和价格一律服务端算，客户端不猜。</p>
 */
public class PacketOpenSaisen {

    private final List<SaisenProjects.Entry> entries;
    private final int wallet;
    private final String message;

    public PacketOpenSaisen(List<SaisenProjects.Entry> entries, int wallet, String message) {
        this.entries = entries == null ? List.of() : entries;
        this.wallet = wallet;
        this.message = message == null ? "" : message;
    }

    public static void encode(PacketOpenSaisen msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entries.size());
        for (SaisenProjects.Entry entry : msg.entries) {
            buf.writeUtf(entry.id(), 32);
            buf.writeVarInt(entry.state().ordinal());
            buf.writeVarInt(entry.price());
        }
        buf.writeVarInt(msg.wallet);
        buf.writeUtf(msg.message);
    }

    public static PacketOpenSaisen decode(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        List<SaisenProjects.Entry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String id = buf.readUtf(32);
            SaisenProjects.State state = SaisenProjects.State.values()[buf.readVarInt()];
            entries.add(new SaisenProjects.Entry(id, state, buf.readVarInt()));
        }
        return new PacketOpenSaisen(entries, buf.readVarInt(), buf.readUtf());
    }

    public static void handle(PacketOpenSaisen msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> SaisenScreen.accept(msg.entries, msg.wallet, msg.message)));
        context.setPacketHandled(true);
    }
}
