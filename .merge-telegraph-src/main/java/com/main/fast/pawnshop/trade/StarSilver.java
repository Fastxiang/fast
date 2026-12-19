package com.main.fast.pawnshop.trade;

import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * 星银：当铺街自己的货币，和主世界的金币完全隔离。
 *
 * <p>钱记在队伍账户上（{@link PawnshopTradeData.Account}），队员共用一本账；
 * 单人时队伍 id 就是玩家 UUID。所有数字都由「队伍人数」<b>线性</b>放大：
 * 基础值 × 人数（2 人 2 倍、6 人 6 倍），客流、租金、周需求三项用同一个倍率。</p>
 */
public final class StarSilver {

    /** 单位名。改这里就能换掉全模组的货币叫法。 */
    public static final String name = "星银";
    /** 展示符号。 */
    public static final String glyph = "✦";

    private StarSilver() {
    }

    public static UUID teamId(ServerPlayer player) {
        return PawnshopTeams.teamId(player);
    }

    public static PawnshopTradeData.Account account(ServerPlayer player) {
        UUID team = teamId(player);
        int members = PawnshopTeams.memberCount(player);
        // 队伍还没有账本时继承队长的（营业日/星银等以队长为准）
        return PawnshopTradeData.get(player.server).account(team, members, PawnshopTeams.owner(player));
    }

    public static int wallet(ServerPlayer player) {
        return account(player).wallet;
    }

    public static void add(ServerPlayer player, int amount) {
        if (amount == 0) {
            return;
        }
        PawnshopTradeData.Account account = account(player);
        account.wallet = Math.max(0, account.wallet + amount);
        PawnshopTradeData.get(player.server).markDirty();
    }

    public static boolean take(ServerPlayer player, int amount) {
        PawnshopTradeData.Account account = account(player);
        if (account.wallet < amount) {
            return false;
        }
        account.wallet -= amount;
        PawnshopTradeData.get(player.server).markDirty();
        return true;
    }

    /** 人数倍率：直接等于队伍人数（1 人 1 倍、2 人 2 倍、6 人 6 倍）。 */
    public static int scale(int members) {
        return Math.max(1, members);
    }

    public static int scale(ServerPlayer player) {
        return scale(PawnshopTeams.memberCount(player));
    }

    /** 每周租金（基础 500 × 人数）。 */
    public static int rent(ServerPlayer player) {
        return 500 * scale(player);
    }

    /** 每周需求额（基础 500 成交额 × 人数）。 */
    public static int weeklyQuota(ServerPlayer player) {
        return 500 * scale(player);
    }

    public static String format(int amount) {
        return glyph + " " + amount;
    }
}
