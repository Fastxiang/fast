package com.main.fast.pawnshop.trade;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 当铺经营账本：每个队伍一份，存在主世界 {@code data/fast_pawnshop_trade.dat}。
 *
 * <p>钱、客流计数、周租金、周需求全在这里。单人时队伍 id 就是玩家 UUID，
 * 和 FTB Teams 的 player team 一致；组队后队员读的是同一条账户。</p>
 */
public class PawnshopTradeData extends SavedData {

    private static final String dataName = "fast_pawnshop_trade";

    private final Map<UUID, Account> accounts = new HashMap<>();

    public static class Account {
        /** 星银余额。 */
        public int wallet;
        /** 店铺吸引力：影响每日客流，欠租会掉。 */
        public int reputation;
        /** 营业日：玩家右键讲台打烊时 +1，和世界时间无关。 */
        public int businessDay;
        /** 旧档字段，保留读档兼容，不再使用。 */
        public int lastDay = -1;
        /** 今天已经接待的顾客数。 */
        public int customersToday;
        /** 旧档字段：早期版本卖家单独计数，现在卖家占普通顾客名额，不再使用。 */
        public int sellersToday;
        /**
         * 今天的客人名单（{@link PawnshopRoster} 的类型常量序列）。
         *
         * <p>照深空当铺「开门时就把今天的客人定好」：名单在当天第一次按铃时生成并存档，
         * 之后中途往展示柜里加牌子要等<b>次日</b>才生效，不会让正在排队的名单错位。</p>
         */
        public int[] roster = new int[0];
        /** 名单对应的营业日；不等于 {@link #businessDay} 时表示需要重算。 */
        public int rosterDay = -1;
        /**
         * 今天的<b>展示柜商品买家</b>（照深空当铺：不占普通顾客名额，属于额外客源）。
         *
         * <p>按展示柜里有货的品类各来一位，当天开门时定死；和 {@link #roster} 一样，
         * 中途改展示柜要等次日生效。</p>
         */
        public int[] extraBuyers = new int[0];
        /** 额外买家今天已经接待了几位。 */
        public int extraBuyersToday;
        /** 额外买家名单对应的营业日。 */
        public int extraDay = -1;
        /** 当前经营周（世界日 / 7）。 */
        public int week = -1;
        /** 本周成交额（租金与需求按这个算）。 */
        public int weekDone;
        /** 本周需求：物品 id + 数量 + 已完成。 */
        public String demandItem = "";
        public int demandCount;
        public int demandDone;
        /** 已经交过租的周。 */
        public int rentPaidWeek = -1;
        /** 欠租累计；下次有收入先扣。 */
        public int debt;
        /** 本周房租（每结算一次 ×1.05，照深空当铺「只涨不降」）。 */
        public int rentAmount;
        /** 这期待缴总额（上期没结清的会累积进来，房东上门收的就是它）。 */
        public int rentDue;
        /** 还剩几次房租宽限（开局送一次，用掉不再恢复）。 */
        public int rentGrace;
        /** 最近一次接待房东的营业日；收租日没接待过就不许打烊。 */
        public int landlordDay = -1;
        /** 最近一次接待雾雨魔理沙的营业日（兼容旧档，实际用 {@link #marisaNextDay}）。 */
        public int marisaDay = -1;
        /** 雾雨魔理沙下次上门的营业日；点「下周再来」就往后推 7 天。 */
        public int marisaNextDay = 4;
        /** 租金最近一次扣款额，给账本界面显示。 */
        public int lastRent;
        /** 队伍选的营生（职业）id，空串表示还没选。 */
        public String profession = "";
        /**
         * 赛钱箱里买过的一次性项目 id（逗号分隔）。
         *
         * <p>纯粹是「已买过」的标记，不改职业：职业仍由 {@link #profession} 单值决定，
         * 赛钱箱买的职业包只是补发开局工具，已选该职业的默认算已解锁、不重复发。</p>
         */
        public String saisenBought = "";
        /** 赛钱箱「招徕客源」买了几次：每日基础客流加成。 */
        public int saisenCustomerBonus;
        /** 赛钱箱「租金宽限」买过几次（用来算下一次的价格和冷却）。 */
        public int saisenGraceBought;
        /** 上次买租金宽限的营业日，-1 表示没买过。 */
        public int saisenGraceDay = -1;
        /** 最近一次从工头手里买扩建锤的营业日（每周只卖一把，-1 表示没买过）。 */
        public int worksiteHammerDay = -1;
        /** 是否已经和灵梦见过面（首次见面她会塞一张御札当联系方式）。 */
        public boolean reimuMet;
        /** 灵梦本周的到场判定对应哪个经营周；换周才重掷。 */
        public int reimuWeek = -1;
        /** 本周灵梦来不来（钱包超过 500 才会参与掷骰）。 */
        public boolean reimuThisWeek;
        /** 本周灵梦来的那一天（营业日），避开收租日。 */
        public int reimuDay = -1;
        /** 初始礼包是否已经发过（只发一次）。 */
        public boolean professionGift;

        public Account copy() {
            Account copy = new Account();
            copy.wallet = wallet;
            copy.reputation = reputation;
            copy.businessDay = businessDay;
            copy.lastDay = lastDay;
            copy.customersToday = customersToday;
            copy.sellersToday = sellersToday;
            copy.roster = roster.clone();
            copy.rosterDay = rosterDay;
            copy.extraBuyers = extraBuyers.clone();
            copy.extraBuyersToday = extraBuyersToday;
            copy.extraDay = extraDay;
            copy.week = week;
            copy.weekDone = weekDone;
            copy.demandItem = demandItem;
            copy.demandCount = demandCount;
            copy.demandDone = demandDone;
            copy.rentPaidWeek = rentPaidWeek;
            copy.debt = debt;
            copy.rentAmount = rentAmount;
            copy.rentDue = rentDue;
            copy.rentGrace = rentGrace;
            copy.landlordDay = landlordDay;
            copy.marisaDay = marisaDay;
            copy.marisaNextDay = marisaNextDay;
            copy.saisenBought = saisenBought;
            copy.saisenCustomerBonus = saisenCustomerBonus;
            copy.saisenGraceBought = saisenGraceBought;
            copy.saisenGraceDay = saisenGraceDay;
            copy.worksiteHammerDay = worksiteHammerDay;
            copy.reimuMet = reimuMet;
            copy.reimuWeek = reimuWeek;
            copy.reimuThisWeek = reimuThisWeek;
            copy.reimuDay = reimuDay;
            copy.lastRent = lastRent;
            copy.profession = profession;
            copy.professionGift = professionGift;
            return copy;
        }
    }

    /** 测试用：清掉所有队伍的星银/客流/租金账本。 */
    public void resetAll() {
        accounts.clear();
        setDirty();
    }

    public static PawnshopTradeData get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(PawnshopTradeData::load, PawnshopTradeData::new, dataName);
    }

    public static PawnshopTradeData load(CompoundTag tag) {
        PawnshopTradeData data = new PawnshopTradeData();
        ListTag list = tag.getList("accounts", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag one = list.getCompound(i);
            try {
                Account account = new Account();
                account.wallet = one.getInt("wallet");
                account.reputation = one.getInt("reputation");
                account.businessDay = one.getInt("businessDay");
                account.lastDay = one.getInt("lastDay");
                account.customersToday = one.getInt("customersToday");
                account.sellersToday = one.getInt("sellersToday");
                account.roster = one.getIntArray("roster");
                account.rosterDay = one.contains("rosterDay") ? one.getInt("rosterDay") : -1;
                account.extraBuyers = one.getIntArray("extraBuyers");
                account.extraBuyersToday = one.getInt("extraBuyersToday");
                account.extraDay = one.contains("extraDay") ? one.getInt("extraDay") : -1;
                account.week = one.getInt("week");
                account.weekDone = one.getInt("weekDone");
                account.demandItem = one.getString("demandItem");
                account.demandCount = one.getInt("demandCount");
                account.demandDone = one.getInt("demandDone");
                account.rentPaidWeek = one.getInt("rentPaidWeek");
                account.debt = one.getInt("debt");
                account.rentAmount = one.getInt("rentAmount");
                account.rentDue = one.getInt("rentDue");
                // 老档没有这两个字段：当作「本周已结、宽限还留着」
                account.rentGrace = one.contains("rentGrace") ? one.getInt("rentGrace") : 1;
                account.landlordDay = one.contains("landlordDay") ? one.getInt("landlordDay") : -1;
                account.marisaDay = one.contains("marisaDay") ? one.getInt("marisaDay") : -1;
                account.marisaNextDay = one.contains("marisaNextDay")
                        ? one.getInt("marisaNextDay") : 4;
                account.saisenBought = one.getString("saisenBought");
                account.saisenCustomerBonus = one.getInt("saisenCustomerBonus");
                account.saisenGraceBought = one.getInt("saisenGraceBought");
                account.saisenGraceDay = one.contains("saisenGraceDay")
                        ? one.getInt("saisenGraceDay") : -1;
                account.worksiteHammerDay = one.contains("worksiteHammerDay")
                        ? one.getInt("worksiteHammerDay") : -1;
                account.reimuMet = one.getBoolean("reimuMet");
                account.reimuWeek = one.contains("reimuWeek") ? one.getInt("reimuWeek") : -1;
                account.reimuThisWeek = one.getBoolean("reimuThisWeek");
                account.reimuDay = one.contains("reimuDay") ? one.getInt("reimuDay") : -1;
                account.lastRent = one.getInt("lastRent");
                account.profession = one.getString("profession");
                account.professionGift = one.getBoolean("professionGift");
                data.accounts.put(UUID.fromString(one.getString("team")), account);
            } catch (Exception ignored) {
                // 单条损坏不影响其它队伍
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Map.Entry<UUID, Account> entry : accounts.entrySet()) {
            Account account = entry.getValue();
            CompoundTag one = new CompoundTag();
            one.putString("team", entry.getKey().toString());
            one.putInt("wallet", account.wallet);
            one.putInt("reputation", account.reputation);
            one.putInt("businessDay", account.businessDay);
            one.putInt("lastDay", account.lastDay);
            one.putInt("customersToday", account.customersToday);
            one.putInt("sellersToday", account.sellersToday);
            one.putIntArray("roster", account.roster == null ? new int[0] : account.roster);
            one.putInt("rosterDay", account.rosterDay);
            one.putIntArray("extraBuyers", account.extraBuyers == null ? new int[0] : account.extraBuyers);
            one.putInt("extraBuyersToday", account.extraBuyersToday);
            one.putInt("extraDay", account.extraDay);
            one.putInt("week", account.week);
            one.putInt("weekDone", account.weekDone);
            one.putString("demandItem", account.demandItem);
            one.putInt("demandCount", account.demandCount);
            one.putInt("demandDone", account.demandDone);
            one.putInt("rentPaidWeek", account.rentPaidWeek);
            one.putInt("debt", account.debt);
            one.putInt("rentAmount", account.rentAmount);
            one.putInt("rentDue", account.rentDue);
            one.putInt("rentGrace", account.rentGrace);
            one.putInt("landlordDay", account.landlordDay);
            one.putInt("marisaDay", account.marisaDay);
            one.putInt("marisaNextDay", account.marisaNextDay);
            one.putString("saisenBought", account.saisenBought);
            one.putInt("saisenCustomerBonus", account.saisenCustomerBonus);
            one.putInt("saisenGraceBought", account.saisenGraceBought);
            one.putInt("saisenGraceDay", account.saisenGraceDay);
            one.putInt("worksiteHammerDay", account.worksiteHammerDay);
            one.putBoolean("reimuMet", account.reimuMet);
            one.putInt("reimuWeek", account.reimuWeek);
            one.putBoolean("reimuThisWeek", account.reimuThisWeek);
            one.putInt("reimuDay", account.reimuDay);
            one.putInt("lastRent", account.lastRent);
            one.putString("profession", account.profession);
            one.putBoolean("professionGift", account.professionGift);
            list.add(one);
        }
        tag.put("accounts", list);
        return tag;
    }

    /** 取账户，没有就按队伍人数开一个；星银从 0 起，初始资金由营生在选定时发放。 */
    public Account account(UUID teamId, int members) {
        Account account = accounts.get(teamId);
        if (account == null) {
            account = new Account();
            account.wallet = 0;
            account.reputation = 1;
            account.rentGrace = 1;
            accounts.put(teamId, account);
            setDirty();
        }
        return account;
    }

    public Account peek(UUID teamId) {
        return accounts.get(teamId);
    }

    public void markDirty() {
        setDirty();
    }
}
