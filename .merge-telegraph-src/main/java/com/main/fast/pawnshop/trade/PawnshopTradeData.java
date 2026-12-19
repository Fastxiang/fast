package com.main.fast.pawnshop.trade;

import com.main.fast.pawnshop.PawnshopStorage;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 当铺经营账本：每个队伍一份，和当铺其它存档一起存在当铺维度的
 * {@code data/fast_pawnshop_trade.dat}（旧版本在主世界的那份会自动迁过来）。
 *
 * <p>钱、客流计数、周租金、周需求全在这里。单人时队伍 id 就是玩家 UUID，
 * 和 FTB Teams 的 player team 一致；组队后队员读的是同一条账户。</p>
 */
public class PawnshopTradeData extends SavedData {

    private static final String dataName = "fast_pawnshop_trade";

    private final Map<UUID, Account> accounts = new HashMap<>();
    /** 整维重置的次数。玩家 NBT 里存一份，登录时对不上就补做一次重置清理（离线玩家也能覆盖）。 */
    private int epoch;

    public static class Account {
        /** 星银余额。 */
        public int wallet;
        /** 店铺吸引力：影响每日客流，欠租会掉。 */
        public int reputation;
        /** 营业日：玩家在床上睡醒时 +1，和世界时间无关。 */
        public int businessDay;
        /** 今天是否已经在讲台确认打烊；打烊后才允许上床睡觉，睡完进入下一天。 */
        public boolean closedToday;
        /** 今天是否已经按铃开业；睡醒后的新一天必须按铃才算开业，展示柜买家也在这时定死。 */
        public boolean openedToday;
        /** 今天是否已经用「出门」出过门（每天最多一次）。 */
        public boolean wentOutToday;
        /** 出门导致的下一天基础客流惩罚：睡觉结算时写入，过夜后对当天生效。 */
        public int customerPenalty;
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
        /** 是否已经买下店铺（房东不再上门，也不再收租）。 */
        public boolean houseOwned;
        /** 买下店铺时交给房东的钱，房契结算用。 */
        public int housePaid;
        /** 累计交给房东的房租，拒付时按这个结算。 */
        public int rentPaidTotal;
        /** 最近一次接待房东的营业日；收租日没接待过就不许打烊。 */
        public int landlordDay = -1;
        /** 最近一次接待雾雨魔理沙的营业日（兼容旧档，实际用 {@link #marisaNextDay}）。 */
        public int marisaDay = -1;
        /** 雾雨魔理沙下次上门的营业日；点「下周再来」就往后推 7 天。 */
        public int marisaNextDay = 4;
        /** 是否已经和魔理沙聊过（之后每次搭话只回一句短的）。 */
        public boolean marisaMet;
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
        /** 是否已经和灵梦聊过（之后每次搭话只回一句短的）。 */
        public boolean reimuMet;
        /** 初始礼包是否已经发过（只发一次）。 */
        public boolean professionGift;
        /**
         * 进行中的随机事件（{@code id,剩余天数} 用分号分隔）。
         *
         * <p>由 {@code PawnshopEvents.settleDay} 在睡觉过天时维护，涨跌幅体现在
         * {@code PawnshopPricing} 的隐藏规则上，不走价格修正行。</p>
         */
        public String activeEvents = "";
        /** 待触发的后续事件（{@code id,营业日} 用分号分隔）。 */
        public String pendingEvents = "";
        /** 是否来过钓池：来过之后渔具商第二天必定上门，之后每周固定来。 */
        public boolean visitedPond;
        /** 第一次来钓池的营业日（用来算渔具商每周固定到访的那一天）。 */
        public int pondVisitDay;
        /** 是否和渔具商说过话（决定首次推销还是隔天开场白）。 */
        public boolean fishingMerchantMet;
        /** 和渔具商最近一次搭话的营业日（同一天再点只走短台词）。 */
        public int fishingMerchantTalkDay;
        /** 是否和收购商说过话（决定首次推销还是常规台词）。 */
        public boolean acquirerMet;
        /** 今天已经来过的清仓客人数（每营业日最多 {@code PawnshopLiquidation.capPerDay} 位）。 */
        public int liquidationToday;
        /** 连续多少个营业日没出现清仓客人；满 3 天时下一位普通卖家保底换成清仓客人。 */
        public int liquidationAbsentDays;
        /** 开局首次低价清仓是否已经来过（只在第一家店开张时给一次）。 */
        public boolean liquidationOpeningDone;
        /** 收藏图鉴：曾经获得过的收藏品 id，卖掉也不会删。 */
        public final Set<String> collected = new HashSet<>();
        /** 展示套装：当前真的摆在同一座展示柜里集齐的系列 id，拿走一件就移除。 */
        public final Set<String> displayedSeries = new HashSet<>();

        public Account copy() {
            Account copy = new Account();
            copy.wallet = wallet;
            copy.reputation = reputation;
            copy.businessDay = businessDay;
            copy.closedToday = closedToday;
            copy.openedToday = openedToday;
            copy.wentOutToday = wentOutToday;
            copy.customerPenalty = customerPenalty;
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
            copy.houseOwned = houseOwned;
            copy.housePaid = housePaid;
            copy.rentPaidTotal = rentPaidTotal;
            copy.landlordDay = landlordDay;
            copy.marisaDay = marisaDay;
            copy.marisaNextDay = marisaNextDay;
            copy.marisaMet = marisaMet;
            copy.saisenBought = saisenBought;
            copy.saisenCustomerBonus = saisenCustomerBonus;
            copy.saisenGraceBought = saisenGraceBought;
            copy.saisenGraceDay = saisenGraceDay;
            copy.worksiteHammerDay = worksiteHammerDay;
            copy.reimuMet = reimuMet;
            copy.lastRent = lastRent;
            copy.profession = profession;
            copy.professionGift = professionGift;
            copy.activeEvents = activeEvents;
            copy.pendingEvents = pendingEvents;
            copy.visitedPond = visitedPond;
            copy.pondVisitDay = pondVisitDay;
            copy.fishingMerchantMet = fishingMerchantMet;
            copy.fishingMerchantTalkDay = fishingMerchantTalkDay;
            copy.acquirerMet = acquirerMet;
            copy.liquidationToday = liquidationToday;
            copy.liquidationAbsentDays = liquidationAbsentDays;
            copy.liquidationOpeningDone = liquidationOpeningDone;
            copy.collected.addAll(collected);
            copy.displayedSeries.addAll(displayedSeries);
            return copy;
        }
    }

    /** 测试用：清掉所有队伍的星银/客流/租金账本，并推进重置版本号。 */
    public void resetAll() {
        accounts.clear();
        epoch++;
        setDirty();
    }

    /** 当前整维重置版本号。 */
    public int epoch() {
        return epoch;
    }

    public static PawnshopTradeData get(MinecraftServer server) {
        return PawnshopStorage.get(server, dataName, PawnshopTradeData::load, PawnshopTradeData::new);
    }

    public static PawnshopTradeData load(CompoundTag tag) {
        PawnshopTradeData data = new PawnshopTradeData();
        data.epoch = tag.getInt("epoch");
        ListTag list = tag.getList("accounts", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag one = list.getCompound(i);
            try {
                Account account = new Account();
                account.wallet = one.getInt("wallet");
                account.reputation = one.getInt("reputation");
                account.businessDay = one.getInt("businessDay");
                account.closedToday = one.getBoolean("closedToday");
                // 旧档没有 openedToday：营业日 > 0 说明当天已经在营业，按「已开业」迁移
                account.openedToday = one.contains("openedToday")
                        ? one.getBoolean("openedToday") : account.businessDay > 0;
                account.wentOutToday = one.getBoolean("wentOutToday");
                account.customerPenalty = one.getInt("customerPenalty");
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
                account.houseOwned = one.getBoolean("houseOwned");
                account.housePaid = one.getInt("housePaid");
                account.rentPaidTotal = one.getInt("rentPaidTotal");
                account.landlordDay = one.contains("landlordDay") ? one.getInt("landlordDay") : -1;
                account.marisaDay = one.contains("marisaDay") ? one.getInt("marisaDay") : -1;
                account.marisaNextDay = one.contains("marisaNextDay")
                        ? one.getInt("marisaNextDay") : 4;
                account.marisaMet = one.getBoolean("marisaMet");
                account.saisenBought = one.getString("saisenBought");
                account.saisenCustomerBonus = one.getInt("saisenCustomerBonus");
                account.saisenGraceBought = one.getInt("saisenGraceBought");
                account.saisenGraceDay = one.contains("saisenGraceDay")
                        ? one.getInt("saisenGraceDay") : -1;
                account.worksiteHammerDay = one.contains("worksiteHammerDay")
                        ? one.getInt("worksiteHammerDay") : -1;
                account.reimuMet = one.getBoolean("reimuMet");
                account.lastRent = one.getInt("lastRent");
                account.profession = one.getString("profession");
                account.professionGift = one.getBoolean("professionGift");
                account.activeEvents = one.getString("activeEvents");
                account.pendingEvents = one.getString("pendingEvents");
                account.visitedPond = one.getBoolean("visitedPond");
                account.pondVisitDay = one.getInt("pondVisitDay");
                account.fishingMerchantMet = one.getBoolean("fishingMerchantMet");
                account.fishingMerchantTalkDay = one.getInt("fishingMerchantTalkDay");
                account.acquirerMet = one.getBoolean("acquirerMet");
                account.liquidationToday = one.getInt("liquidationToday");
                account.liquidationAbsentDays = one.getInt("liquidationAbsentDays");
                account.liquidationOpeningDone = one.getBoolean("liquidationOpeningDone");
                account.collected.addAll(readStrings(one.getList("collected", Tag.TAG_STRING)));
                account.displayedSeries.addAll(readStrings(one.getList("displaySeries", Tag.TAG_STRING)));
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
            one.putBoolean("closedToday", account.closedToday);
            one.putBoolean("openedToday", account.openedToday);
            one.putBoolean("wentOutToday", account.wentOutToday);
            one.putInt("customerPenalty", account.customerPenalty);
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
            one.putBoolean("houseOwned", account.houseOwned);
            one.putInt("housePaid", account.housePaid);
            one.putInt("rentPaidTotal", account.rentPaidTotal);
            one.putInt("landlordDay", account.landlordDay);
            one.putInt("marisaDay", account.marisaDay);
            one.putInt("marisaNextDay", account.marisaNextDay);
            one.putBoolean("marisaMet", account.marisaMet);
            one.putString("saisenBought", account.saisenBought);
            one.putInt("saisenCustomerBonus", account.saisenCustomerBonus);
            one.putInt("saisenGraceBought", account.saisenGraceBought);
            one.putInt("saisenGraceDay", account.saisenGraceDay);
            one.putInt("worksiteHammerDay", account.worksiteHammerDay);
            one.putBoolean("reimuMet", account.reimuMet);
            one.putInt("lastRent", account.lastRent);
            one.putString("profession", account.profession);
            one.putBoolean("professionGift", account.professionGift);
            one.putString("activeEvents", account.activeEvents);
            one.putString("pendingEvents", account.pendingEvents);
            one.putBoolean("visitedPond", account.visitedPond);
            one.putInt("pondVisitDay", account.pondVisitDay);
            one.putBoolean("fishingMerchantMet", account.fishingMerchantMet);
            one.putInt("fishingMerchantTalkDay", account.fishingMerchantTalkDay);
            one.putBoolean("acquirerMet", account.acquirerMet);
            one.putInt("liquidationToday", account.liquidationToday);
            one.putInt("liquidationAbsentDays", account.liquidationAbsentDays);
            one.putBoolean("liquidationOpeningDone", account.liquidationOpeningDone);
            one.put("collected", writeStrings(account.collected));
            one.put("displaySeries", writeStrings(account.displayedSeries));
            list.add(one);
        }
        tag.put("accounts", list);
        tag.putInt("epoch", epoch);
        return tag;
    }

    /** 字符串集合 → NBT 列表（图鉴 / 展示套装用）。 */
    private static ListTag writeStrings(Set<String> values) {
        ListTag out = new ListTag();
        for (String value : values) {
            out.add(StringTag.valueOf(value));
        }
        return out;
    }

    private static Set<String> readStrings(ListTag list) {
        Set<String> out = new HashSet<>();
        for (int i = 0; i < list.size(); i++) {
            out.add(list.getString(i));
        }
        return out;
    }

    /** 取账户，没有就按队伍人数开一个；星银从 0 起，初始资金由营生在选定时发放。 */
    public Account account(UUID teamId, int members) {
        return account(teamId, members, null);
    }

    /**
     * 取队伍账本：队伍还没有档时，优先继承队长的旧账本 —— 营业日、星银、职业等
     * 全部以队长为准，避免组队后凭空从 0 开始。
     */
    public Account account(UUID teamId, int members, UUID ownerId) {
        Account account = accounts.get(teamId);
        if (account == null && ownerId != null) {
            // 把队长的旧账本整体挪到队伍 key 上（不能在两个 key 下留同一份，否则读档会变成两份）
            account = accounts.remove(ownerId);
            if (account != null) {
                accounts.put(teamId, account);
                setDirty();
            }
        }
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

    /** 删掉某个队伍/玩家的旧账本（组队合并时清掉普通队员的单人进度）。 */
    public void removeAccount(UUID teamId) {
        if (accounts.remove(teamId) != null) {
            setDirty();
        }
    }

    public Account peek(UUID teamId) {
        return accounts.get(teamId);
    }

    public void markDirty() {
        setDirty();
    }
}
