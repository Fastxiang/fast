package com.main.fast.pawnshop.npc;

import com.main.fast.pawnshop.network.PacketOpenSpecialNpc;
import com.main.fast.pawnshop.network.PawnshopNetwork;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;

/**
 * 特殊 NPC 的对话会话：服务端拼场景 → 推给客户端 → 客户端选 → 服务端执行再回推。
 *
 * <p>这里只管「开门、关门、刷新」，具体说什么、能点什么全在 {@link SpecialNpc} 实现里。
 * 壳有两种（原版皮肤 / 女仆模型），统一按 {@link SpecialNpcHost} 处理。</p>
 *
 * <p>玩家选完之后如果 NPC 还在，就再推一次场景（选项可能变了，比如钱刚花完）；
 * NPC 已经走了就发一个关闭包，客户端把界面收掉。</p>
 */
public final class SpecialNpcSession {

    private SpecialNpcSession() {
    }

    /** 打开对话界面（右键特殊 NPC）。 */
    public static void open(ServerPlayer player, SpecialNpcHost npc) {
        SpecialNpc behavior = SpecialNpcRegistry.get(npc.specialId());
        if (behavior == null) {
            player.sendSystemMessage(Component.translatable(
                    "message.fast.pawnshop.npc_unregistered", npc.specialId()));
            return;
        }
        behavior.onOpen(player, npc);
        fillStock(player, npc, behavior);
        send(player, npc, behavior);
    }

    /** 客户端点了某个选项；执行完按 NPC 是否还在决定「刷新」还是「关闭」。 */
    public static void choose(ServerPlayer player, int entityId, String optionId) {
        Entity entity = player.level().getEntity(entityId);
        if (!(entity instanceof SpecialNpcHost npc) || !npc.isSpecialNpc()) {
            close(player);
            return;
        }
        SpecialNpc behavior = SpecialNpcRegistry.get(npc.specialId());
        if (behavior == null) {
            close(player);
            return;
        }
        // 站得太远（比如被传送走）就不认这次点击
        if (entity.distanceToSqr(player) > 64.0D) {
            close(player);
            return;
        }
        String chosen = optionId == null ? "" : optionId;
        behavior.onChoose(player, npc, chosen);
        // 选项自己打开了别的界面（赛钱箱）：只关对话，别再推场景把它顶掉
        if (behavior.closesDialog(chosen)) {
            close(player);
            return;
        }
        if (entity.isRemoved()) {
            close(player);
        } else {
            send(player, npc, behavior);
        }
    }

    /** 有货要卖的特殊 NPC（武器匠这类）在第一次搭话时把货摆上，卖掉不补。 */
    private static void fillStock(ServerPlayer player, SpecialNpcHost npc, SpecialNpc behavior) {
        if (!(npc instanceof com.main.fast.pawnshop.trade.PawnshopGuest guest)) {
            return;
        }
        boolean empty = guest.shelf().stream().allMatch(net.minecraft.world.item.ItemStack::isEmpty);
        if (!empty) {
            return;
        }
        java.util.List<net.minecraft.world.item.ItemStack> goods = behavior.goods(player, npc);
        if (!goods.isEmpty()) {
            guest.setStock(goods);
        }
    }

    private static void send(ServerPlayer player, SpecialNpcHost npc, SpecialNpc behavior) {
        List<Component> lines = new ArrayList<>(behavior.lines(player, npc));
        List<SpecialNpcOption> options = new ArrayList<>(behavior.options(player, npc));
        PawnshopNetwork.channel.send(
                net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player),
                new PacketOpenSpecialNpc(npc.getId(),
                        behavior.title(player, npc),
                        lines, options, false));
    }

    private static void close(ServerPlayer player) {
        PawnshopNetwork.channel.send(
                net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player),
                new PacketOpenSpecialNpc(-1, Component.empty(), List.of(), List.of(), true));
    }
}
