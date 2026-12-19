package com.main.fast.pawnshop.trade;

import com.main.fast.pawnshop.fishing.PawnshopPondTrip;
import com.main.fast.pawnshop.network.PawnshopNetwork;
import com.main.fast.registry.FastItems;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * 「出门」道具的发放、使用与过夜结算。
 *
 * <p>规则：</p>
 * <ul>
 *   <li>讲台打烊成功后发一张「出门」；</li>
 *   <li>只有打烊后能用，每天最多真正出门一次；</li>
 *   <li>出门后第二天基础客流 -1，睡觉时提示「你昨晚出门导致睡得太晚」；</li>
 *   <li>睡觉时还没用掉的「出门」自动从背包清除。</li>
 * </ul>
 *
 * <p>右键后在客户端弹出选项界面，选中具体活动（目前只有「池塘钓鱼」）后由
 * {@link #choosePond(ServerPlayer)} 执行传送与倒计时。</p>
 */
public final class PawnshopGoOut {

    private PawnshopGoOut() {
    }

    /** 打烊成功后发一张「出门」；背包满了就丢在脚边。 */
    public static void give(ServerPlayer player) {
        ItemStack stack = new ItemStack(FastItems.GO_OUT.get());
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    /** 玩家背包里还有没有「出门」。 */
    public static boolean has(ServerPlayer player) {
        return contains(player.getInventory().items) || contains(player.getInventory().offhand);
    }

    /** 能不能用：已打烊、今天还没出门。 */
    public static boolean canUse(ServerPlayer player) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        PawnshopLedger.ensure(player, account);
        if (!account.closedToday) {
            player.sendSystemMessage(Component.translatable(
                    "message.fast.pawnshop.go_out.only_after_close"));
            return false;
        }
        if (account.wentOutToday) {
            player.sendSystemMessage(Component.translatable(
                    "message.fast.pawnshop.go_out.already_used"));
            return false;
        }
        return true;
    }

    /**
     * 选项回调：旧版布尔选项接口，保留给后续可能的简单选项使用。
     *
     * @param correct 是否选中了「出门」那一项；只有正确选项才算使用
     */
    public static void handleChoice(ServerPlayer player, boolean correct) {
        if (!canUse(player)) {
            return;
        }
        if (correct) {
            markUsed(player);
        }
    }

    /** 「池塘钓鱼」：先去钓池，成功出发后才消耗「出门」。 */
    public static void choosePond(ServerPlayer player) {
        if (!canUse(player)) {
            return;
        }
        if (!com.main.fast.pawnshop.saisen.SaisenProjects.isUnlocked(
                StarSilver.account(player), "pond")) {
            player.sendSystemMessage(Component.translatable(
                    "message.fast.pawnshop.go_out.pond_locked"));
            return;
        }
        if (!PawnshopPondTrip.start(player)) {
            player.sendSystemMessage(Component.translatable(
                    "message.fast.pawnshop.go_out.pond_missing"));
            return;
        }
        markUsed(player);
    }

    /** 记一次出门：标记当天已出门，并消耗掉道具。 */
    public static void markUsed(ServerPlayer player) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        PawnshopLedger.ensure(player, account);
        account.wentOutToday = true;
        PawnshopTradeData.get(player.server).markDirty();
        remove(player);
    }

    /** 睡觉过天：没用掉的「出门」清除；用过则给下一天记基础客流 -1 并提示。 */
    public static void settleDay(ServerPlayer player, PawnshopTradeData.Account account) {
        boolean wentOut = account.wentOutToday;
        account.wentOutToday = false;
        account.customerPenalty = wentOut ? 1 : 0;
        remove(player);
        if (wentOut) {
            player.sendSystemMessage(Component.translatable(
                    "message.fast.pawnshop.go_out.sleep_penalty"));
        }
    }

    /**
     * 右键弹出多个选项。
     *
     * <p>选项界面在客户端 {@code PawnshopGoOutScreen}，选中后由
     * {@link #choosePond(ServerPlayer)} 执行具体活动。</p>
     */
    public static void openOptions(ServerPlayer player) {
        PawnshopNetwork.sendOpenGoOut(player);
    }

    /** 从背包（主背包 + 副手）里清除所有「出门」。 */
    public static void remove(ServerPlayer player) {
        removeFrom(player.getInventory().items);
        removeFrom(player.getInventory().offhand);
    }

    private static boolean contains(NonNullList<ItemStack> list) {
        for (ItemStack stack : list) {
            if (stack.is(FastItems.GO_OUT.get())) {
                return true;
            }
        }
        return false;
    }

    private static void removeFrom(NonNullList<ItemStack> list) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).is(FastItems.GO_OUT.get())) {
                list.set(i, ItemStack.EMPTY);
            }
        }
    }
}
