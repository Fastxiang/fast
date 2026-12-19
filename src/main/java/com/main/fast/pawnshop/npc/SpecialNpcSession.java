package com.main.fast.pawnshop.npc;

import com.zhenshiz.chatbox.utils.chatbox.ChatBoxCommandUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 特殊 NPC 的对话会话：服务端拼场景 → 交给 ChatBox → 玩家点选项 → 服务端执行再刷新。
 *
 * <p>界面全部由 {@link ChatBoxNpcDialogue} 负责；这里只管「定位 NPC、翻页、关门、刷新」。
 * 壳有两种（原版皮肤 / 女仆模型），统一按 {@link SpecialNpcHost} 处理。</p>
 *
 * <p>玩家选完之后如果 NPC 还在，就重刷最后一页（选项可能变了，比如钱刚花完）；
 * NPC 已经走了就关掉对话框。</p>
 */
public final class SpecialNpcSession {

    /** 每位玩家最近一次搭话的 NPC id：翻页事件里没有实体上下文时用来兜底。 */
    private static final Map<UUID, String> lastNpc = new HashMap<>();

    private SpecialNpcSession() {
    }

    /** 打开对话界面（右键特殊 NPC），从第一句开始。 */
    public static void open(ServerPlayer player, SpecialNpcHost npc) {
        SpecialNpc behavior = SpecialNpcRegistry.get(npc.specialId());
        if (behavior == null) {
            player.sendSystemMessage(Component.translatable(
                    "message.fast.pawnshop.npc_unregistered", npc.specialId()));
            return;
        }
        boolean repeat = behavior.repeatVisit(player, npc);
        behavior.onOpen(player, npc);
        fillStock(player, npc, behavior);
        lastNpc.put(player.getUUID(), npc.specialId());
        ChatBoxNpcDialogue.show(player, npc, repeat);
    }

    /**
     * ChatBox 自定义点击事件（{@code fast_npc}）的入口。
     *
     * <p>{@code s;<页码>}：进入第几页台词（由 shell 每句的 start 事件触发）；
     * {@code o;<NPC id>;<选项 id>}：选中某个选项。</p>
     */
    public static void handleClick(ServerPlayer player, String value) {
        com.mojang.logging.LogUtils.getLogger()
                .info("[fast] npc click on server from {}: {}", player.getGameProfile().getName(), value);
        if ("c".equals(value)) {
            // 取消：只关对话框，NPC 不走，可以再右键重新聊
            ChatBoxNpcDialogue.close(player);
            return;
        }
        String[] parts = value == null ? new String[0] : value.split(";", 3);
        if (parts.length < 2) {
            ChatBoxNpcDialogue.close(player);
            return;
        }
        if ("s".equals(parts[0])) {
            SpecialNpcHost npc = findCurrent(player);
            SpecialNpc behavior = npc == null ? null : SpecialNpcRegistry.get(npc.specialId());
            if (npc == null || behavior == null) {
                ChatBoxNpcDialogue.close(player);
                return;
            }
            int page;
            try {
                page = Integer.parseInt(parts[1]);
            } catch (NumberFormatException e) {
                page = 0;
            }
            ChatBoxNpcDialogue.sendPage(player, npc, behavior, page);
            return;
        }
        if ("o".equals(parts[0]) && parts.length == 3) {
            SpecialNpcHost npc = findNpc(player, parts[1]);
            SpecialNpc behavior = SpecialNpcRegistry.get(parts[1]);
            if (npc == null || behavior == null) {
                ChatBoxNpcDialogue.close(player);
                return;
            }
            resolve(player, npc, behavior, parts[2]);
            return;
        }
        ChatBoxNpcDialogue.close(player);
    }

    /** 旧客户端界面的选项包（界面已换成 ChatBox，这里保留兼容）。 */
    public static void choose(ServerPlayer player, int entityId, String optionId) {
        Entity entity = player.level().getEntity(entityId);
        if (!(entity instanceof SpecialNpcHost npc) || !npc.isSpecialNpc()) {
            ChatBoxNpcDialogue.close(player);
            return;
        }
        SpecialNpc behavior = SpecialNpcRegistry.get(npc.specialId());
        if (behavior == null) {
            ChatBoxNpcDialogue.close(player);
            return;
        }
        // 站得太远（比如被传送走）就不认这次点击
        if (entity.distanceToSqr(player) > 64.0D) {
            ChatBoxNpcDialogue.close(player);
            return;
        }
        resolve(player, npc, behavior, optionId);
    }

    /** 选中一个选项之后的统一收尾。 */
    private static void resolve(ServerPlayer player, SpecialNpcHost npc, SpecialNpc behavior, String optionId) {
        String chosen = optionId == null ? "" : optionId;
        // 选项自己打开了别的界面（赛钱箱 / 交易 / 传送）：先把 ChatBox 关掉，
        // 下一 tick 再执行——否则关闭包可能比新界面晚到客户端，把刚开的界面又关掉。
        boolean closes = behavior.closesDialog(chosen);
        com.mojang.logging.LogUtils.getLogger()
                .info("[fast] npc choose {} on {} (closes={})", chosen, npc.specialId(), closes);
        if (closes) {
            // 直接执行，不先关 ChatBox：新界面会把它替换掉。
            // 先发关闭再开界面时，关闭包有可能比开界面晚到，把刚开的界面又关掉。
            // 下次搭话时 serverSkipDialogues 会重新把 ChatBox 设为当前界面，不用靠这里的关闭。
            behavior.onChoose(player, npc, chosen);
            return;
        }
        behavior.onChoose(player, npc, chosen);
        if (npc.isRemoved()) {
            ChatBoxNpcDialogue.close(player);
        } else {
            // 回到最后一页：不用把整段台词重听一遍
            ChatBoxNpcDialogue.refresh(player, npc, behavior);
        }
    }

    /** 当前对话目标（翻页事件没有实体上下文时先看 ChatBox 记下的目标，再退回最近一次搭话的 id）。 */
    private static SpecialNpcHost findCurrent(ServerPlayer player) {
        for (Entity entity : ChatBoxCommandUtil.serverGetChatTargets(player)) {
            if (entity instanceof SpecialNpcHost host && host.isSpecialNpc()
                    && entity.distanceToSqr(player) <= 64.0D) {
                return host;
            }
        }
        String id = lastNpc.get(player.getUUID());
        return id == null ? null : findNpc(player, id);
    }

    /** 按 id 找玩家附近的那位特殊 NPC。 */
    private static SpecialNpcHost findNpc(ServerPlayer player, String npcId) {
        String id = npcId == null ? "" : npcId;
        for (Entity entity : ChatBoxCommandUtil.serverGetChatTargets(player)) {
            if (entity instanceof SpecialNpcHost host && host.isSpecialNpc()
                    && id.equals(host.specialId()) && entity.distanceToSqr(player) <= 64.0D) {
                return host;
            }
        }
        SpecialNpcHost best = null;
        double bestDistance = 64.0D;
        for (Entity entity : player.level().getEntities(player, player.getBoundingBox().inflate(8.0D))) {
            if (entity instanceof SpecialNpcHost host && host.isSpecialNpc() && id.equals(host.specialId())) {
                double distance = entity.distanceToSqr(player);
                if (distance <= bestDistance) {
                    bestDistance = distance;
                    best = host;
                }
            }
        }
        return best;
    }

    /** 有货要卖的特殊 NPC（武器匠这类）在第一次搭话时把货摆上，卖掉不补。 */
    private static void fillStock(ServerPlayer player, SpecialNpcHost npc, SpecialNpc behavior) {
        if (!(npc instanceof com.main.fast.pawnshop.trade.PawnshopTrader trader)) {
            return;
        }
        boolean empty = trader.shelf().stream().allMatch(net.minecraft.world.item.ItemStack::isEmpty);
        if (!empty) {
            return;
        }
        List<net.minecraft.world.item.ItemStack> goods = behavior.goods(player, npc);
        if (!goods.isEmpty()) {
            trader.setStock(goods);
        }
    }
}
