package com.main.fast.pawnshop.npc;

import com.main.fast.pawnshop.network.PawnshopNetwork;
import com.main.fast.pawnshop.trade.PawnshopTradeData;
import com.main.fast.pawnshop.trade.StarSilver;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * 博丽灵梦：博丽神社的巫女，每个经营周的第 3 天固定上门（第 3、10、17… 天）。
 *
 * <p>她带的是<b>赛钱箱</b>：往箱子里投香火钱，就能解锁开局没选的营生（职业）。
 * 「职业只是开局解锁」—— 开局营生牌换来的那一项仍然照旧，赛钱箱负责补齐其它路线，
 * 已解锁的不会重复卖、不会重复发礼包（见 {@link PawnshopProfessions#unlockFromSaisen}）。</p>
 *
 * <p>为什么是赛钱箱：灵梦的设定就是「神社没什么参拜客、香火钱匮乏、不会放过任何一个赚钱的机会」，
 * 二创里的「贪财赛钱箱型」更是她的招牌。深空当铺的王尔德人脉网也是「花钱解锁本职业之外的路线」，
 * 这里把这套机制搬到赛钱箱上。</p>
 *
 * <p>她每周第 3 天固定上门：第一次见面顺手把赛钱箱交给你，摆进店里就能用；
 * 之后照常每周来，随时可以再聊。</p>
 */
public final class ShrineMaidenNpc implements SpecialNpc {

    /** 注册 id。 */
    public static final String npcId = "reimu";
    /** 单例。 */
    public static final ShrineMaidenNpc INSTANCE = new ShrineMaidenNpc();

    /** 女仆模型 id（TLM 内置的博丽灵梦）。 */
    public static final String modelId = "touhou_little_maid:hakurei_reimu";

    private ShrineMaidenNpc() {
    }

    @Override
    public String id() {
        return npcId;
    }

    @Override
    public Component title(ServerPlayer player, SpecialNpcHost self) {
        return Component.translatable("npc.fast.reimu.title");
    }

    @Override
    public void onOpen(ServerPlayer player, SpecialNpcHost self) {
        // 第一次见面就把赛钱箱交出去：之后玩家不用再等灵梦上山也能开箱
        PawnshopTradeData.Account account = StarSilver.account(player);
        if (account.reimuMet) {
            return;
        }
        account.reimuMet = true;
        PawnshopTradeData.get(player.server).markDirty();
        com.main.fast.pawnshop.block.SaisenBoxBlock.giveIfMissing(player);
        player.sendSystemMessage(Component.translatable("message.fast.reimu.first_meet"));
    }

    @Override
    public List<Component> lines(ServerPlayer player, SpecialNpcHost self) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("npc.fast.reimu.line.intro"));
        lines.add(Component.translatable("npc.fast.reimu.line.box_1"));
        lines.add(Component.translatable("npc.fast.reimu.line.box_2"));
        lines.add(Component.translatable("npc.fast.reimu.line.wallet", StarSilver.format(account.wallet)));
        return lines;
    }

    @Override
    public boolean repeatVisit(ServerPlayer player, SpecialNpcHost self) {
        // 见过面之后就不再把整套开场白重念一遍
        return StarSilver.account(player).reimuMet;
    }

    @Override
    public List<Component> repeatLines(ServerPlayer player, SpecialNpcHost self) {
        int helped = com.main.fast.pawnshop.saisen.SaisenProjects.purchased(StarSilver.account(player)).size();
        return List.of(Component.translatable("npc.fast.reimu.line.repeat", helped));
    }

    @Override
    public List<SpecialNpcOption> options(ServerPlayer player, SpecialNpcHost self) {
        boolean hasSomething = !com.main.fast.pawnshop.saisen.SaisenProjects.all.isEmpty();
        return List.of(
                new SpecialNpcOption("saisen",
                        Component.translatable("npc.fast.reimu.option.saisen"),
                        hasSomething
                                ? Component.translatable("npc.fast.reimu.hint.saisen")
                                : Component.translatable("npc.fast.reimu.hint.saisen_empty"),
                        hasSomething),
                SpecialNpcOption.of("leave", Component.translatable("npc.fast.option.leave"))
        );
    }

    @Override
    public void onChoose(ServerPlayer player, SpecialNpcHost self, String optionId) {
        if ("saisen".equals(optionId)) {
            com.mojang.logging.LogUtils.getLogger().info("[fast] reimu sendSaisen");
            PawnshopNetwork.sendSaisen(player);
            return;
        }
        self.leave();
    }

    /** 「打开赛钱箱」自己会开界面，别再回推对话把赛钱箱顶掉。 */
    @Override
    public boolean closesDialog(String optionId) {
        return "saisen".equals(optionId);
    }
}
