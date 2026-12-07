package com.main.fast.pawnshop.network;

import com.main.fast.pawnshop.client.SpecialNpcScreen;
import com.main.fast.pawnshop.npc.SpecialNpcOption;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 服务端 -&gt; 客户端：打开 / 刷新 / 关闭特殊 NPC 的对话界面。
 *
 * <p>一个包三种用途，靠 {@code close} 区分：</p>
 * <ul>
 *   <li>首次右键：带 entityId + 标题 + 台词 + 选项；</li>
 *   <li>选完按钮 NPC 还在：原样再发一次，界面整体换成新场景；</li>
 *   <li>NPC 已经走了 / 不合法：{@code close = true}，客户端只关界面。</li>
 * </ul>
 *
 * <p>文本一律以 {@link Component} 传输，让客户端用自己的语言解析翻译键。</p>
 */
public class PacketOpenSpecialNpc {

    private final int entityId;
    private final Component title;
    private final List<Component> lines;
    private final List<SpecialNpcOption> options;
    private final boolean close;

    public PacketOpenSpecialNpc(int entityId, Component title, List<Component> lines,
                                List<SpecialNpcOption> options, boolean close) {
        this.entityId = entityId;
        this.title = title == null ? Component.empty() : title;
        this.lines = lines == null ? List.of() : lines;
        this.options = options == null ? List.of() : options;
        this.close = close;
    }

    public static void encode(PacketOpenSpecialNpc msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeBoolean(msg.close);
        if (msg.close) {
            return;
        }
        buf.writeUtf(Component.Serializer.toJson(msg.title));
        buf.writeVarInt(msg.lines.size());
        for (Component line : msg.lines) {
            buf.writeUtf(Component.Serializer.toJson(line));
        }
        buf.writeVarInt(msg.options.size());
        for (SpecialNpcOption option : msg.options) {
            buf.writeUtf(option.id());
            buf.writeUtf(Component.Serializer.toJson(option.label()));
            buf.writeUtf(Component.Serializer.toJson(option.hint()));
            buf.writeBoolean(option.enabled());
        }
    }

    public static PacketOpenSpecialNpc decode(FriendlyByteBuf buf) {
        int entityId = buf.readVarInt();
        boolean close = buf.readBoolean();
        if (close) {
            return new PacketOpenSpecialNpc(entityId, Component.empty(), List.of(), List.of(), true);
        }
        Component title = readComponent(buf);
        int lineCount = buf.readVarInt();
        List<Component> lines = new ArrayList<>(lineCount);
        for (int i = 0; i < lineCount; i++) {
            lines.add(readComponent(buf));
        }
        int optionCount = buf.readVarInt();
        List<SpecialNpcOption> options = new ArrayList<>(optionCount);
        for (int i = 0; i < optionCount; i++) {
            String id = buf.readUtf();
            Component label = readComponent(buf);
            Component hint = readComponent(buf);
            options.add(new SpecialNpcOption(id, label, hint, buf.readBoolean()));
        }
        return new PacketOpenSpecialNpc(entityId, title, lines, options, false);
    }

    /** 读一条文本；解析失败时退回空组件，别让整包炸掉。 */
    private static Component readComponent(FriendlyByteBuf buf) {
        String json = buf.readUtf();
        Component component = Component.Serializer.fromJson(json);
        return component == null ? Component.empty() : component;
    }

    public static void handle(PacketOpenSpecialNpc msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> SpecialNpcScreen.accept(msg.entityId, msg.title, msg.lines, msg.options, msg.close)));
        context.setPacketHandled(true);
    }
}
