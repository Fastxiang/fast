package com.main.fast.pawnshop.trade;

import com.main.fast.pawnshop.PawnshopReset;
import com.main.fast.pawnshop.network.PawnshopNetwork;
import com.main.fast.registry.FastItems;
import com.main.fast.shop.api.FastShop;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * 房契结算：交付房东的钱 ÷ 2 + 额外星银的 5%，折算成主世界钱币。
 *
 * <p>确认后消耗房契、加钱，并重置当铺维度结算。</p>
 */
public final class HouseDeedSettlement {

    private HouseDeedSettlement() {
    }

    /** 打开结算页面（服务端算好数字再发给客户端）。 */
    public static boolean open(ServerPlayer player) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        if (!account.houseOwned) {
            player.sendSystemMessage(Component.translatable("message.fast.house_deed.invalid"));
            return false;
        }
        int paid = account.housePaid;
        int extra = account.wallet;
        int extraCut = extra * 10 / 100;
        int total = paid / 2 + extraCut;
        PawnshopNetwork.sendOpenHouseDeed(player, paid, extra, extraCut, total);
        return true;
    }

    /** 客户端点「确认交割」后执行。 */
    public static void confirm(ServerPlayer player) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        if (!account.houseOwned) {
            player.sendSystemMessage(Component.translatable("message.fast.house_deed.invalid"));
            return;
        }
        int paid = account.housePaid;
        int extra = account.wallet;
        int total = paid / 2 + extra * 10 / 100;

        if (!consumeDeed(player)) {
            player.sendSystemMessage(Component.translatable("message.fast.house_deed.missing"));
            return;
        }

        FastShop.addMoney(player, total);
        // 房契交割：只重置本队伍的当铺，不影响其他队伍
        PawnshopReset.resetTeam(player);
        player.sendSystemMessage(Component.translatable(
                "message.fast.house_deed.settled", total));
    }

    /** 从背包/副手扣一张房契。 */
    private static boolean consumeDeed(ServerPlayer player) {
        ItemStack deed = new ItemStack(FastItems.HOUSE_DEED.get());
        for (int i = 0; i < player.getInventory().items.size(); i++) {
            ItemStack stack = player.getInventory().items.get(i);
            if (ItemStack.isSameItemSameTags(stack, deed)) {
                stack.shrink(1);
                player.getInventory().setChanged();
                return true;
            }
        }
        for (int i = 0; i < player.getInventory().offhand.size(); i++) {
            ItemStack stack = player.getInventory().offhand.get(i);
            if (ItemStack.isSameItemSameTags(stack, deed)) {
                stack.shrink(1);
                player.getInventory().setChanged();
                return true;
            }
        }
        return false;
    }
}
