package com.main.fast.pawnshop.npc;

import com.main.fast.pawnshop.PawnshopReset;
import com.main.fast.pawnshop.trade.PawnshopLedger;
import com.main.fast.pawnshop.trade.PawnshopTradeData;
import com.main.fast.pawnshop.trade.StarSilver;
import com.main.fast.registry.FastItems;
import com.main.fast.shop.api.FastShop;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 房东：每经营周上门收一次房租。
 *
 * <p>照《深空当铺：可能是偷的》的收租规则，砍掉我们这套系统里没有的部分：</p>
 * <ul>
 *   <li><b>不当场扣钱</b>：跨周打烊时只是「记一笔待缴」，房东本人站到店门口，玩家得去对话；</li>
 *   <li><b>三个选项</b>：付租（星银够才亮）、宽限一周（开局送一次）、拒付（转欠款，声望 -2）；</li>
 *   <li><b>只涨不降</b>：每结算一次房租 ×1.05（小数舍去），付不付都涨 —— 拖一周下週更贵；</li>
 *   <li><b>没付就累积</b>：本周没结清的部分留在 {@code rentDue}，下週跟着新房租一起算；</li>
 *   <li><b>队列最后一位</b>：收租日名单末尾固定是「收购商 → 房东」（{@link com.main.fast.pawnshop.trade.PawnshopRoster}），
 *       房东没接待过就不许打烊。</li>
 * </ul>
 *
 * <p>原版还有「买下店铺（房契）」和「高利贷房貸」两条线；我们这套没有店面产权，
 * 留了 {@link SpecialNpc} 的选项机制，将来要加就是这里多返一个 option。</p>
 */
public final class LandlordNpc implements SpecialNpc {

    /** 注册 id。 */
    public static final String npcId = "landlord";
    /** 单例：行为无状态，状态全在账户里。 */
    public static final LandlordNpc INSTANCE = new LandlordNpc();

    /** 每次结算后房租的涨幅（百分比，照深空当铺普通难度）。 */
    public static final int rentGrowthPercent = 105;
    /** 买下店铺的价格。 */
    public static final int housePrice = 26000;

    /** 房东用的原版皮肤下标（见 {@code PawnshopCustomerSkins}）。 */
    private static final int skin = 0;

    private LandlordNpc() {
    }

    @Override
    public String id() {
        return npcId;
    }

    @Override
    public Component title(ServerPlayer player, SpecialNpcHost self) {
        return Component.translatable("npc.fast.landlord.title");
    }

    @Override
    public List<Component> lines(ServerPlayer player, SpecialNpcHost self) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        PawnshopLedger.ensure(player, account);
        List<Component> lines = new ArrayList<>();
        if (account.houseOwned) {
            lines.add(Component.translatable("npc.fast.landlord.line.bought"));
            return lines;
        }
        int week = Math.max(1, account.week);

        if (account.rentDue <= 0) {
            lines.add(Component.translatable("npc.fast.landlord.line.cleared_1", week));
            lines.add(Component.translatable("npc.fast.landlord.line.cleared_2"));
            return lines;
        }

        lines.add(Component.translatable("npc.fast.landlord.line.due",
                week, StarSilver.format(account.rentDue)));
        lines.add(Component.translatable("npc.fast.landlord.line.wallet", StarSilver.format(account.wallet)));
        if (account.debt > 0) {
            lines.add(Component.translatable("npc.fast.landlord.line.debt", StarSilver.format(account.debt)));
        }
        if (account.rentGrace > 0) {
            lines.add(Component.translatable("npc.fast.landlord.line.grace"));
        } else {
            lines.add(Component.translatable("npc.fast.landlord.line.no_grace"));
        }
        return lines;
    }

    @Override
    public List<SpecialNpcOption> options(ServerPlayer player, SpecialNpcHost self) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        PawnshopLedger.ensure(player, account);
        if (account.houseOwned) {
            return List.of(SpecialNpcOption.of("leave", Component.translatable("npc.fast.option.leave")));
        }
        // 钱够 2W6 时多一个「买下房子」：买完房东就不再来了
        List<SpecialNpcOption> options = new ArrayList<>();
        if (account.wallet >= housePrice) {
            options.add(new SpecialNpcOption("buy_house",
                    Component.translatable("npc.fast.landlord.option.buy_house",
                            StarSilver.format(housePrice)),
                    Component.translatable("npc.fast.landlord.hint.buy_house"), true));
        }
        if (account.rentDue <= 0) {
            options.add(SpecialNpcOption.of("leave", Component.translatable("npc.fast.option.leave")));
            return options;
        }
        options.add(new SpecialNpcOption("pay",
                Component.translatable("npc.fast.landlord.option.pay", StarSilver.format(account.rentDue)),
                account.wallet >= account.rentDue
                        ? Component.empty()
                        : Component.translatable("npc.fast.hint.not_enough"),
                account.wallet >= account.rentDue));
        options.add(new SpecialNpcOption("grace",
                Component.translatable("npc.fast.landlord.option.grace"),
                account.rentGrace > 0
                        ? Component.translatable("npc.fast.landlord.hint.grace_ok")
                        : Component.translatable("npc.fast.landlord.hint.no_grace"),
                account.rentGrace > 0));
        options.add(new SpecialNpcOption("refuse",
                Component.translatable("npc.fast.landlord.option.refuse"),
                Component.translatable("npc.fast.landlord.hint.refuse"), true));
        return options;
    }

    @Override
    public void onChoose(ServerPlayer player, SpecialNpcHost self, String optionId) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        PawnshopLedger.ensure(player, account);
        int due = account.rentDue;

        switch (optionId) {
            case "buy_house" -> {
                if (account.houseOwned) {
                    self.leave();
                    return;
                }
                if (account.wallet < housePrice) {
                    player.sendSystemMessage(Component.translatable(
                            "message.fast.landlord.not_enough", StarSilver.format(housePrice)));
                    return;
                }
                if (!StarSilver.take(player, housePrice)) {
                    player.sendSystemMessage(Component.translatable(
                            "message.fast.landlord.not_enough", StarSilver.format(housePrice)));
                    return;
                }
                account.houseOwned = true;
                account.housePaid = housePrice;
                account.rentDue = 0;
                account.debt = 0;
                PawnshopTradeData.get(player.server).markDirty();
                ItemStack deed = new ItemStack(FastItems.HOUSE_DEED.get());
                if (!player.getInventory().add(deed)) {
                    player.drop(deed, false);
                }
                player.sendSystemMessage(Component.translatable("npc.fast.landlord.line.bought"));
                self.leave();
            }
            case "pay" -> {
                if (due <= 0) {
                    player.sendSystemMessage(Component.translatable("message.fast.landlord.cleared"));
                    self.leave();
                    return;
                }
                if (!StarSilver.take(player, due)) {
                    player.sendSystemMessage(Component.translatable(
                            "message.fast.landlord.not_enough", StarSilver.format(due)));
                    return;
                }
                account.rentDue = 0;
                account.lastRent = due;
                account.rentPaidWeek = account.week;
                account.rentPaidTotal += due;
                PawnshopTradeData.get(player.server).markDirty();
                player.sendSystemMessage(Component.translatable(
                        "message.fast.landlord.paid", StarSilver.format(due)));
                self.leave();
            }
            case "grace" -> {
                if (account.rentGrace <= 0) {
                    player.sendSystemMessage(Component.translatable("message.fast.landlord.no_grace"));
                    return;
                }
                account.rentGrace--;
                PawnshopTradeData.get(player.server).markDirty();
                player.sendSystemMessage(Component.translatable(
                        "message.fast.landlord.grace", StarSilver.format(due)));
                self.leave();
            }
            case "refuse" -> {
                if (due <= 0) {
                    self.leave();
                    return;
                }
                // 拒付不再扣声望：房东直接收回店铺，按「交过的租子 ÷ 2 + 星银的 10%」折算
                int paid = account.rentPaidTotal;
                int extra = account.wallet;
                int total = paid / 2 + extra * 10 / 100;
                account.rentDue = 0;
                account.debt = 0;
                PawnshopTradeData.get(player.server).markDirty();
                FastShop.addMoney(player, total);
                player.sendSystemMessage(Component.translatable(
                        "message.fast.landlord.refused_settle", total));
                self.leave();
                PawnshopReset.resetTeam(player);
                return;
            }
            default -> self.leave();
        }

        // 只要他走了就算「今天接待过」——收租日打烊的门禁认这个标记（拒付 / 宽限 / 付清都算）
        if (self.isRemoved()) {
            account.landlordDay = account.businessDay;
            PawnshopTradeData.get(player.server).markDirty();
        }
    }

}
