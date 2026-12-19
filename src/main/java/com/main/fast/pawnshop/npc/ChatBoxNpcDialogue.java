package com.main.fast.pawnshop.npc;

import com.zhenshiz.chatbox.utils.chatbox.ChatBoxCommandUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.List;

/**
 * 特殊 NPC 的 ChatBox 对话框。
 *
 * <p>数据包里的 {@code fast:npc} 是一个「壳」：16 条空台词，每一条开头都挂一个
 * {@code start → fast_npc} 事件。真正的名字 / 台词 / 选项由服务端按 {@link SpecialNpc}
 * 的当前状态动态推过去，这样钱包、房租这些每回合都会变的信息不用拆成几十份 JSON。</p>
 *
 * <p>翻页不用额外按钮：ChatBox 自己处理「点一下把没打完的字补全，再点一下进下一句」，
 * 只有当前有选项时才会停下来。每进一句会触发 shell 里的 start 事件，服务端据此把这一句
 * 的台词（最后一页还有选项）发过来。</p>
 *
 * <p>选项点击用自定义事件 {@code fast_npc}：ChatBox 内置的 {@code command} 事件要求命令原文
 * 出现在对话 JSON 里（防注入校验），动态选项永远过不了。</p>
 */
public final class ChatBoxNpcDialogue {

    /** 对话数据包 id（对应 {@code data/fast/chatbox/dialogues/npc.json}）。 */
    public static final ResourceLocation dialogueId = new ResourceLocation("fast", "npc");

    /** 壳里那一组的名字。 */
    public static final String group = "start";

    /** 自定义点击事件名（客户端注册成空实现，服务端路由回 NPC 会话）。 */
    public static final String eventType = "fast_npc";

    /** 超出该组长度就会让 ChatBox 关掉对话框。 */
    private static final int closeIndex = 1 << 20;

    /** 本次会话是不是「再次搭话」：是的话只说一句短台词。 */
    private static final java.util.Map<java.util.UUID, Boolean> repeatVisits = new java.util.HashMap<>();

    private ChatBoxNpcDialogue() {
    }

    /** 在模组初始化时注册点击事件（客户端空实现 + 服务端路由）。 */
    public static void register() {
        ChatBoxCommandUtil.registerComponentEvent(eventType,
                (component, value) -> {
                    // 客户端不用做事，事件由 EventExecutor 自动转发给服务端
                    com.mojang.logging.LogUtils.getLogger()
                            .info("[fast] chatbox click fired on client: {}", value);
                },
                true,
                (player, value) -> SpecialNpcSession.handleClick(player, value));
        com.mojang.logging.LogUtils.getLogger()
                .info("[fast] chatbox npc click event registered: {}", eventType);
    }

    /** 打开对话：跳到第一句，剩下的交给该句的 start 事件。 */
    public static void show(ServerPlayer player, SpecialNpcHost npc, boolean repeat) {
        repeatVisits.put(player.getUUID(), repeat);
        ChatBoxCommandUtil.serverSkipDialogues(player, dialogueId, group, 0, targets(npc));
    }

    /**
     * 发送某一页：最后一页附带选项，其余页面只有台词。
     *
     * <p>台词最后设置——ChatBox 在打字结束（ON_END）时才把选项显示出来，
     * 先摆好选项再上台词，动态加的选项才点得动。</p>
     */
    public static void sendPage(ServerPlayer player, SpecialNpcHost npc, SpecialNpc behavior, int page) {
        List<Component> lines = Boolean.TRUE.equals(repeatVisits.get(player.getUUID()))
                ? behavior.repeatLines(player, npc)
                : behavior.lines(player, npc);
        if (page < 0) {
            page = 0;
        }
        if (page >= lines.size()) {
            close(player);
            return;
        }
        boolean last = page == lines.size() - 1;

        com.mojang.logging.LogUtils.getLogger().info(
                "[fast] npc page {} / {} (last={}, npc={})", page, lines.size(), last, npc.specialId());
        ChatBoxCommandUtil.serverClearChatOption(player);
        if (last) {
            List<SpecialNpcOption> options = behavior.options(player, npc);
            for (SpecialNpcOption option : options) {
                addOption(player, json(option.label()),
                        "o;" + npc.specialId() + ";" + option.id(),
                        tooltip(option.hint()));
            }
            // 不可点的选项在 ChatBox 里是「上锁」样式；真正的校验仍在服务端 onChoose 里
            for (int i = 0; i < options.size(); i++) {
                SpecialNpcOption option = options.get(i);
                if (!option.enabled()) {
                    ChatBoxCommandUtil.serverSetChatOption(player, i,
                            json(option.label()), tooltip(option.hint()), true, false);
                }
            }
            // 所有对话都额外给一个「取消」：只关对话框、不赶人，关了还能再聊
            addOption(player, json(Component.translatable("npc.fast.common.cancel")), "c", "");
        }
        ChatBoxCommandUtil.serverSetDialogBox(player,
                json(behavior.title(player, npc)), json(lines.get(page)));
    }

    /** 选完选项、NPC 还在：重刷最后一页的台词和选项（钱数可能变了）。 */
    public static void refresh(ServerPlayer player, SpecialNpcHost npc, SpecialNpc behavior) {
        sendPage(player, npc, behavior, behavior.lines(player, npc).size() - 1);
    }

    /** 关掉对话框（把索引跳到组尾之外，客户端会自行 close）。 */
    public static void close(ServerPlayer player) {
        repeatVisits.remove(player.getUUID());
        ChatBoxCommandUtil.serverSkipDialogues(player, dialogueId, group, closeIndex, List.<Entity>of(player));
    }

    private static void addOption(ServerPlayer player, String text, String value, String tooltip) {
        ChatBoxCommandUtil.serverAddChatOption(player, text, "this", tooltip, eventType, value);
    }

    /** 对话目标（立绘 / 占位符 / start 事件定位 NPC 用）。 */
    private static List<Entity> targets(SpecialNpcHost npc) {
        return npc instanceof Entity entity ? List.of(entity) : List.of();
    }

    /** 组件 -> ChatBox 台词用的 JSON 字符串（翻译键由客户端按玩家语言解析）。 */
    private static String json(Component component) {
        return Component.Serializer.toJson(component == null ? Component.empty() : component);
    }

    /**
     * 选项 tooltip：ChatBox 的 tooltip 是纯字符串，会在客户端过一次 {@code RenderUtil.translated}。
     * 所以无参翻译键直接给 key 就行；带参数的没法走翻译模板，退回服务端拼好的文本。
     */
    private static String tooltip(Component hint) {
        if (hint == null) {
            return "";
        }
        if (hint.getSiblings().isEmpty()
                && hint.getContents() instanceof TranslatableContents translatable
                && translatable.getArgs().length == 0) {
            return translatable.getKey();
        }
        return hint.getString();
    }
}
