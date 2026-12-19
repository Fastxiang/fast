package com.main.fast.pawnshop.network;

import com.main.fast.pawnshop.client.AltarPreviewHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 服务端 -&gt; 客户端：祭坛结构预览的「显示 / 收起」。
 *
 * <p>照帕秋莉手册的做法：结构在<b>第一次请求时一次发全</b>（四个朝向各一组，坐标相对锚点），
 * 之后客户端跟随准星只换锚点、不再问服务端 —— 转身也不用重新请求。</p>
 */
public class PacketAltarPreview {

    /** 一个朝向的一组方块：相对锚点的位置 + 方块状态 id。 */
    public record Group(int direction, List<BlockPos> cells, List<Integer> states) {
    }

    private final boolean clear;
    private final List<Group> groups;
    private final String message;

    public PacketAltarPreview(boolean clear, List<Group> groups, String message) {
        this.clear = clear;
        this.groups = groups == null ? List.of() : groups;
        this.message = message == null ? "" : message;
    }

    public static void encode(PacketAltarPreview msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.clear);
        if (msg.clear) {
            buf.writeUtf(msg.message);
            return;
        }
        buf.writeVarInt(msg.groups.size());
        for (Group group : msg.groups) {
            buf.writeVarInt(group.direction());
            buf.writeVarInt(group.cells().size());
            for (int i = 0; i < group.cells().size(); i++) {
                buf.writeBlockPos(group.cells().get(i));
                buf.writeVarInt(i < group.states().size() ? group.states().get(i) : 0);
            }
        }
        buf.writeUtf(msg.message);
    }

    public static PacketAltarPreview decode(FriendlyByteBuf buf) {
        boolean clear = buf.readBoolean();
        if (clear) {
            return new PacketAltarPreview(true, List.of(), buf.readUtf());
        }
        int groupCount = buf.readVarInt();
        List<Group> groups = new ArrayList<>(groupCount);
        for (int g = 0; g < groupCount; g++) {
            int direction = buf.readVarInt();
            int count = buf.readVarInt();
            List<BlockPos> cells = new ArrayList<>(count);
            List<Integer> states = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                cells.add(buf.readBlockPos());
                states.add(buf.readVarInt());
            }
            groups.add(new Group(direction, cells, states));
        }
        return new PacketAltarPreview(false, groups, buf.readUtf());
    }

    public static void handle(PacketAltarPreview msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> AltarPreviewHandler.accept(msg.clear, msg.groups, msg.message)));
        context.setPacketHandled(true);
    }
}
