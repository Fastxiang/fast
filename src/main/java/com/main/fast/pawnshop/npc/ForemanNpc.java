package com.main.fast.pawnshop.npc;

import com.main.fast.pawnshop.trade.PawnshopTradeData;
import com.main.fast.pawnshop.trade.StarSilver;
import com.main.fast.pawnshop.worksite.Worksite;
import com.main.fast.pawnshop.worksite.WorksiteAccess;
import com.main.fast.registry.FastItems;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 工头 · 石铁山：「零号工场」的地皮管事，每个经营周的第 5 天上门（第 5、12、19… 天）。
 *
 * <p>他只做一件事：卖<b>扩建锤</b>，一把 {@value #hammerPrice} 星银，每次上门只带一把。
 * 锤子用来把玩家那块 50×50 作业区往一个方向再接一块 —— 地是工头划的，扩张也归他管。
 * 工头本身是特殊 NPC：不占普通客流名额、不走交易界面，右键是对话。</p>
 *
 * <p>他只在玩家从赛钱箱买过「开辟工作区域」之后才会出现在名单里
 * （见 {@link com.main.fast.pawnshop.trade.PawnshopRoster}）—— 没地的人找他也没用。</p>
 */
public final class ForemanNpc implements SpecialNpc {

    /** 注册 id。 */
    public static final String npcId = "foreman";
    /** 单例：行为无状态，状态全在账户里。 */
    public static final ForemanNpc INSTANCE = new ForemanNpc();

    /** 一把扩建锤的价钱（固定，不随行情浮动）。 */
    public static final int hammerPrice = 1000;

    /** 原版皮肤下标（见 {@code PawnshopCustomerSkins}），生成为 {@link com.main.fast.pawnshop.trade.PawnshopGuest} 用。 */
    public static final int skin = 4;

    private ForemanNpc() {
    }

    @Override
    public String id() {
        return npcId;
    }

    @Override
    public Component title(ServerPlayer player, SpecialNpcHost self) {
        return Component.translatable("npc.fast.foreman.title");
    }

    @Override
    public List<Component> lines(ServerPlayer player, SpecialNpcHost self) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        Worksite worksite = WorksiteAccess.of(player);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("npc.fast.foreman.line.intro"));
        if (worksite == null) {
            lines.add(Component.translatable("npc.fast.foreman.line.no_worksite"));
            return lines;
        }
        lines.add(Component.translatable("npc.fast.foreman.line.plots", worksite.size()));
        lines.add(Component.translatable("npc.fast.foreman.line.hammer", StarSilver.format(hammerPrice)));
        if (boughtToday(account)) {
            lines.add(Component.translatable("npc.fast.foreman.line.sold"));
        }
        lines.add(Component.translatable("npc.fast.foreman.line.wallet", StarSilver.format(account.wallet)));
        return lines;
    }

    @Override
    public List<SpecialNpcOption> options(ServerPlayer player, SpecialNpcHost self) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        Worksite worksite = WorksiteAccess.of(player);
        if (worksite == null) {
            return List.of(
                    new SpecialNpcOption("saisen",
                            Component.translatable("npc.fast.foreman.option.saisen"),
                            Component.translatable("npc.fast.foreman.hint.saisen"), true),
                    SpecialNpcOption.of("leave", Component.translatable("npc.fast.option.leave"))
            );
        }
        boolean sold = boughtToday(account);
        boolean affordable = account.wallet >= hammerPrice;
        return List.of(
                new SpecialNpcOption("buy",
                        Component.translatable("npc.fast.foreman.option.buy", StarSilver.format(hammerPrice)),
                        sold
                                ? Component.translatable("npc.fast.foreman.hint.sold")
                                : (affordable
                                        ? Component.translatable("npc.fast.foreman.hint.buy")
                                        : Component.translatable("npc.fast.hint.not_enough")),
                        !sold && affordable),
                new SpecialNpcOption("go",
                        Component.translatable("npc.fast.foreman.option.go"),
                        Component.translatable("npc.fast.foreman.hint.go"), true),
                SpecialNpcOption.of("leave", Component.translatable("npc.fast.option.leave"))
        );
    }

    @Override
    public void onChoose(ServerPlayer player, SpecialNpcHost self, String optionId) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        switch (optionId) {
            case "buy" -> {
                if (boughtToday(account)) {
                    player.sendSystemMessage(Component.translatable("message.fast.foreman.sold"));
                    return;
                }
                if (!StarSilver.take(player, hammerPrice)) {
                    player.sendSystemMessage(Component.translatable(
                            "message.fast.foreman.not_enough", StarSilver.format(hammerPrice)));
                    return;
                }
                ItemStack hammer = new ItemStack(FastItems.EXPANSION_HAMMER.get());
                if (!player.getInventory().add(hammer)) {
                    player.drop(hammer, false);
                }
                account.worksiteHammerDay = account.businessDay;
                PawnshopTradeData.get(player.server).markDirty();
                player.sendSystemMessage(Component.translatable("message.fast.foreman.buy_ok"));
            }
            case "go" -> WorksiteAccess.teleportToWorksite(player);
            case "saisen" -> com.main.fast.pawnshop.network.PawnshopNetwork.sendSaisen(player);
            default -> self.leave();
        }
    }

    /** 「去我的工场」会把人传走、赛钱箱会开新界面，这两种都别再回推对话。 */
    @Override
    public boolean closesDialog(String optionId) {
        return "go".equals(optionId) || "saisen".equals(optionId);
    }

    /** 这一周的锤子是不是已经卖给他了。 */
    private static boolean boughtToday(PawnshopTradeData.Account account) {
        return account.worksiteHammerDay == account.businessDay;
    }
}
