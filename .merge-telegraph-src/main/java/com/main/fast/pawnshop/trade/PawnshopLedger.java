package com.main.fast.pawnshop.trade;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 当铺的营业日历。
 *
 * <p>和深空当铺一样<b>不看世界时间</b>：一天什么时候结束由玩家说了算 —— 右键店里的
 * 讲台（账本）打烊，营业日 +1、客流重置；满 7 个营业日收一次租、换一条周需求。
 * 这样玩家睡不睡觉、挂不挂机都不会白送或白扣。</p>
 */
public final class PawnshopLedger {

    private PawnshopLedger() {
    }

    /** 今天是不是收租日，且房东还没接待。 */
    public static boolean rentPending(PawnshopTradeData.Account account) {
        return !account.houseOwned
                && PawnshopRoster.isRentDay(account.businessDay)
                && account.landlordDay < account.businessDay;
    }

    /**
     * 讲台确认打烊：只标记「今天已打烊」，<b>不推进营业日</b>。
     *
     * <p>真正过天在上床睡觉时由 {@link #endDay} 执行，这样「讲台结算 → 睡觉 → 第二天开张」
     * 的顺序固定下来，按铃也只会在睡醒后的新一天生效。</p>
     *
     * @return 是否成功打烊（收租日没接待房东会失败）
     */
    public static boolean closeShop(ServerPlayer player) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        ensure(player, account);
        if (account.closedToday) {
            player.sendSystemMessage(Component.translatable(
                    "message.fast.pawnshop.ledger.already_closed"));
            return false;
        }
        if (!account.openedToday) {
            player.sendSystemMessage(Component.translatable(
                    "message.fast.pawnshop.ledger.not_open"));
            return false;
        }
        // 收租日：房东没接待过就不许打烊
        if (rentPending(account)) {
            player.sendSystemMessage(Component.translatable("message.fast.pawnshop.ledger.rent_day"));
            return false;
        }
        account.closedToday = true;
        PawnshopTradeData.get(player.server).markDirty();
        // 打烊后发一张「出门」：右键出门，第二天基础客流 -1，睡觉前没用掉会被清除
        PawnshopGoOut.give(player);
        // 打烊后当铺维度切到黑夜，等上床睡醒再切回白天
        if (player.level() instanceof net.minecraft.server.level.ServerLevel level) {
            PawnshopTime.setNight(level);
        }
        player.sendSystemMessage(Component.translatable("message.fast.pawnshop.ledger.closed"));
        return true;
    }

    /** 睡觉过天：营业日 +1、重置客流；跨周时结算租金并换需求。 */
    public static void endDay(ServerPlayer player) {
        PawnshopTradeData data = PawnshopTradeData.get(player.server);
        PawnshopTradeData.Account account = StarSilver.account(player);
        // 新档第一次过天时先开张：不补这一步，week 会从 -1 直接跳到 0，第一晚就白结算一次房租
        ensure(player, account);
        // 只有讲台确认打烊后才允许过天（床那边也会拦，这里是双保险）
        if (!account.closedToday || rentPending(account)) {
            return;
        }
        // 睡觉前没用掉的「出门」清除；用过则给新的一天记基础客流 -1 并提示
        PawnshopGoOut.settleDay(player, account);
        int scale = StarSilver.scale(player);

        // 打烊时还留在店里的客人，睡一觉后自行离开（discard 不走死亡掉落）
        PawnshopCustomerSpawner.dismissWaiting(player);

        int served = account.customersToday;
        // 清仓客人：今天来过就重新计数，没来就累计「缺席天数」（满 3 天触发保底）
        account.liquidationAbsentDays = account.liquidationToday > 0
                ? 0 : account.liquidationAbsentDays + 1;
        account.liquidationToday = 0;
        account.businessDay++;
        account.closedToday = false;
        account.openedToday = false;
        account.customersToday = 0;
        account.sellersToday = 0;
        // 畜牧业：幼崽长大、繁殖冷却清零、羊的羊毛恢复，都跟着睡觉过天走
        com.main.fast.pawnshop.husbandry.Husbandry.settleDay(player);
        // 名单按营业日生成，过天后作废，次日开门重算（含展厅里的厨师牌判定与展示柜买家）
        account.roster = new int[0];
        account.rosterDay = -1;
        account.extraBuyers = new int[0];
        account.extraBuyersToday = 0;
        account.extraDay = -1;

        net.minecraft.network.chat.MutableComponent message =
                Component.translatable("message.fast.pawnshop.ledger.day", account.businessDay, served);

        int week = account.businessDay / 7;
        if (week != account.week) {
            int previous = account.week;
            int previousDone = account.weekDone;
            account.week = week;
            account.weekDone = 0;
            account.demandDone = 0;

            if (previous >= 0) {
                int quota = 500 * scale;
                if (previousDone < quota) {
                    account.reputation = Math.max(0, account.reputation - 1);
                } else {
                    account.reputation = Math.min(10, account.reputation + 1);
                }
            }

            List<String> tags = PawnshopCategories.tradeable();
            account.demandItem = tags.get(player.getRandom().nextInt(tags.size()));
            account.demandCount = 2 * scale + player.getRandom().nextInt(2 * scale + 1);

            // 房租：<b>不当场扣</b>，照深空当铺改成房东上门收。
            // 每次结算都涨（付不付都涨），这期没结清的部分累积进 rentDue，下次一起算。
            // 买下店铺后房东不再来，也不再产生新房租。
            if (!account.houseOwned) {
                if (account.rentAmount <= 0) {
                    account.rentAmount = StarSilver.rent(player);
                }
                account.rentDue += account.rentAmount;
                account.lastRent = account.rentAmount;
                account.rentAmount = Math.max(1, account.rentAmount
                        * com.main.fast.pawnshop.npc.LandlordNpc.rentGrowthPercent / 100);
                message.append(Component.translatable("message.fast.pawnshop.ledger.rent",
                        StarSilver.format(account.rentDue)));
            }
            message.append(Component.translatable("message.fast.pawnshop.ledger.demand",
                    PawnshopCategories.display(account.demandItem), account.demandCount));
        }

        data.markDirty();
        // 新的一天掷随机事件：旧事件扣天数、到期的后续必定触发、再随机可能冒出新事件
        com.main.fast.pawnshop.event.PawnshopEvents.settleDay(player, account);
        // 睡醒进入新一天：当铺维度回到白天
        if (player.level() instanceof net.minecraft.server.level.ServerLevel level) {
            PawnshopTime.setDay(level);
        }
        player.sendSystemMessage(message);
    }

    /** 保证账户已经开张（第一次进店时初始化营业日与首周需求）。 */
    public static void ensure(ServerPlayer player, PawnshopTradeData.Account account) {
        if (account.businessDay > 0) {
            return;
        }
        int scale = StarSilver.scale(player);
        account.businessDay = 1;
        account.closedToday = false;
        account.openedToday = false;
        account.wentOutToday = false;
        account.customerPenalty = 0;
        account.week = 0;
        account.customersToday = 0;
        account.sellersToday = 0;
        account.weekDone = 0;
        account.demandDone = 0;
        account.roster = new int[0];
        account.rosterDay = -1;
        account.extraBuyers = new int[0];
        account.extraBuyersToday = 0;
        account.extraDay = -1;
        account.liquidationToday = 0;
        account.liquidationAbsentDays = 0;
        account.liquidationOpeningDone = false;

        List<String> tags = PawnshopCategories.tradeable();        account.demandItem = tags.get(player.getRandom().nextInt(tags.size()));
        account.demandCount = 2 * scale + player.getRandom().nextInt(2 * scale + 1);
        PawnshopTradeData.get(player.server).markDirty();
    }

    /**
     * 今日还能接待几位 —— <b>普通顾客名额剩余 + 展示柜额外买家剩余</b>。
     *
     * <p><b>唯一口径</b>：名额内 = {@code dailyLimit - customersToday}，额外买家 =
     * {@code extras.length - extraBuyersToday}，两段相加就是界面上的「还剩 N 位」。
     * 之前这里和 {@link #dailyLimit} 各写一套算法，才出现「显示 2 位、实际来了 5 位」。</p>
     */
    public static int customersLeft(ServerPlayer player) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        ensure(player, account);
        int quota = Math.max(0, dailyLimit(player) - account.customersToday);
        int extras = Math.max(0, PawnshopRoster.extras(player).length - account.extraBuyersToday);
        return quota + extras;
    }

    public static int customersToday(ServerPlayer player) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        ensure(player, account);
        return account.customersToday;
    }

    /** 今天已经接待的总客人数（名额内 + 展示柜额外买家），召唤下一位时按它取名单下标。 */
    public static int totalServed(ServerPlayer player) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        ensure(player, account);
        return account.customersToday + account.extraBuyersToday;
    }

    /**
     * 每天的<b>普通顾客名额</b>（占名额的那部分，展示柜买家不算在内）。
     *
     * <p>照深空当铺：名额从基础值往上加，满配 5~6 位。我们没有「店铺吸引力」，用营业日代替成长曲线：
     * <b>开局 4 位，每满 14 天 +1，上限 6</b>，再乘队伍人数（{@link StarSilver#scale}）。</p>
     *
     * <p>展示柜商品买家不占这个名额，见 {@link PawnshopRoster#extras(ServerPlayer)}。</p>
     */
    public static int dailyLimit(ServerPlayer player) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        ensure(player, account);
        return baseCustomers(player) * StarSilver.scale(player);
    }

    /** 不带队伍人数的名额档位（4~6，赛钱箱买的「招徕客源」再往上加）。 */
    public static int baseCustomers(ServerPlayer player) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        ensure(player, account);
        int day = Math.max(1, account.businessDay);
        int base = Math.min(6, 4 + (day - 1) / 14);
        int bonus = Math.max(0, account.saisenCustomerBonus) - Math.max(0, account.customerPenalty);
        return Math.max(0, base + bonus);
    }

    /** 记一位客人：{@code extra} = 展示柜商品买家（不占名额，单独计数）。 */
    public static void countCustomer(ServerPlayer player, int kind, boolean extra) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        ensure(player, account);
        if (extra) {
            account.extraBuyersToday++;
        } else {
            account.customersToday++;
            if (kind == PawnshopCustomer.SELLER) {
                account.sellersToday++;
            }
        }
        PawnshopTradeData.get(player.server).markDirty();
    }

    /** 记一笔成交：累加本周流水，并推进周需求。 */
    public static void record(ServerPlayer player, int amount, ItemStack goods) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        ensure(player, account);
        account.weekDone += amount;
        if (!account.demandItem.isEmpty() && goods != null && !goods.isEmpty()) {
            if (PawnshopCategories.inGroup(player.level(), account.demandItem, goods)) {
                account.demandDone += goods.getCount();
                if (account.demandDone >= account.demandCount && account.demandCount > 0) {
                    int reward = 100 * StarSilver.scale(player);
                    account.wallet += reward;
                    account.demandItem = "";
                    player.sendSystemMessage(Component.translatable(
                            "message.fast.pawnshop.demand_done", StarSilver.format(reward)));
                }
            }
        }
        PawnshopTradeData.get(player.server).markDirty();
    }

    public static void payDebt(ServerPlayer player) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        if (account.debt <= 0) {
            return;
        }
        int pay = Math.min(account.debt, account.wallet);
        account.wallet -= pay;
        account.debt -= pay;
        account.rentPaidTotal += pay;
        PawnshopTradeData.get(player.server).markDirty();
    }
}
