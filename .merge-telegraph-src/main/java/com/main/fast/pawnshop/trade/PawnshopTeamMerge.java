package com.main.fast.pawnshop.trade;

import com.main.fast.pawnshop.PawnshopLayout;
import com.main.fast.pawnshop.PawnshopManager;
import com.main.fast.pawnshop.PawnshopReset;
import com.main.fast.pawnshop.PawnshopSavedData;
import com.main.fast.registry.FastItems;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.UUID;

/**
 * 组队合并：营业日 / 星银 / 店铺全部以队长为准。
 *
 * <p>非队长成员一旦换到自己没参与过的队伍，就当作「重新开始」：</p>
 * <ul>
 *   <li>删掉他单人时期的旧店铺建筑与其中的内容（不掉落）；</li>
 *   <li>删掉他单人时期的旧账本（星银 / 营业日）；</li>
 *   <li>收回接客铃、退筑魔镐、床、营生牌等当铺初始道具；</li>
 *   <li>清掉他的个人职业和一次性发放标记，进队长店铺后会重新领一遍并重新选职业。</li>
 * </ul>
 *
 * <p>只处理「换队伍」的那一次：结算完把队伍 id 记进玩家 NBT，之后再进同一支队伍不会重复清。</p>
 */
public final class PawnshopTeamMerge {

    /** 上次完成合并结算时的队伍 id。 */
    public static final String NBT_LAST_TEAM = "FastPawnshopTeam";

    private PawnshopTeamMerge() {
    }

    /** 使用契约时调用；队伍没变就什么都不做。 */
    public static void reconcile(ServerPlayer player) {
        UUID team = PawnshopTeams.teamId(player);
        String stored = com.main.fast.pawnshop.PawnshopPlayerState.string(player, NBT_LAST_TEAM);
        if (stored.equals(team.toString())) {
            return;
        }
        com.main.fast.pawnshop.PawnshopPlayerState.setString(player, NBT_LAST_TEAM, team.toString());

        UUID owner = PawnshopTeams.owner(player);
        if (owner == null) {
            owner = player.getUUID();
        }
        // 队伍账本继承队长的营业日 / 星银（队长旧账本迁到队伍 key）
        PawnshopTradeData.get(player.server).account(team, PawnshopTeams.memberCount(player), owner);

        // 单人，或自己就是队长：不需要清理自己的店和进度
        if (PawnshopTeams.members(player).size() <= 1 || player.getUUID().equals(owner)) {
            return;
        }
        resetJoiningMember(player, team, owner);
    }

    private static void resetJoiningMember(ServerPlayer player, UUID team, UUID owner) {
        PawnshopSavedData saved = PawnshopSavedData.get(player.server);
        // 先解析出队伍最终使用的槽位（队长优先），再判断该队员的旧店是不是被队伍采用了
        int teamSlot = saved.assignSlotForTeam(team, PawnshopTeams.members(player), owner);
        int oldSlot = saved.slotOf(player.getUUID());
        boolean deleting = oldSlot >= 0 && oldSlot != teamSlot;
        boolean inShop = PawnshopLayout.dimension.equals(player.level().dimension());

        // 先收回初始道具、清个人职业与一次性标记（作用于玩家当前背包）
        resetStarter(player);

        if (inShop && deleting) {
            // 人还站在自己的旧店里：先挪到队长的店；队长还没建店就送回主世界，然后再拆旧店
            String style = saved.styleOf(teamSlot);
            if (style != null && !style.isEmpty()) {
                PawnshopManager.enter(player);
            } else {
                PawnshopManager.leave(player);
            }
        }

        if (deleting) {
            PawnshopReset.clearSingleSlot(player.server, oldSlot);
            saved.clearStyle(oldSlot);
        }
        saved.removePlayerSlot(player.getUUID());

        // 单人旧账本作废：星银 / 营业日都从队长账本重新开始
        if (!player.getUUID().equals(owner) && !player.getUUID().equals(team)) {
            PawnshopTradeData.get(player.server).removeAccount(player.getUUID());
        }
    }

    /**
     * FTB Teams 离队回调：变成单人后队长的店不动；如果人还站在队伍当铺里，
     * 先送回主世界，避免留在一个不属于自己的店铺里。
     */
    public static void onLeftTeam(ServerPlayer player) {
        com.main.fast.pawnshop.PawnshopPlayerState.setString(
                player, NBT_LAST_TEAM, PawnshopTeams.teamId(player).toString());
        if (PawnshopLayout.dimension.equals(player.level().dimension())) {
            PawnshopManager.leave(player);
        }
    }

    /** 收回当铺初始道具、清掉个人职业与一次性标记；进队长店铺后会重新发放。 */
    private static void resetStarter(ServerPlayer player) {
        com.main.fast.pawnshop.PawnshopPlayerState.clearFlag(player, PawnshopProfessions.NBT_PROFESSION);
        com.main.fast.pawnshop.PawnshopPlayerState.clearFlag(player, "FastTradeBadge");
        com.main.fast.pawnshop.PawnshopPlayerState.clearFlag(player, "FastPawnshopBell");
        com.main.fast.pawnshop.PawnshopPlayerState.clearFlag(player, "FastShopHammer");
        com.main.fast.pawnshop.PawnshopPlayerState.clearFlag(player, "FastPawnshopBed");

        removeStarter(player.getInventory().items);
        removeStarter(player.getInventory().offhand);
        stripStarterFromSavedShop(player);
    }

    private static void removeStarter(NonNullList<ItemStack> list) {
        for (int i = 0; i < list.size(); i++) {
            if (isStarterItem(list.get(i))) {
                list.set(i, ItemStack.EMPTY);
            }
        }
    }

    /** 当铺背包快照里也可能存着这些初始道具，一并摘掉，避免进店后重复发一份。 */
    private static void stripStarterFromSavedShop(ServerPlayer player) {
        PawnshopSavedData saved = PawnshopSavedData.get(player.server);
        CompoundTag shop = saved.shopStateOf(player.getUUID());
        if (shop == null || !shop.contains("Inventory", Tag.TAG_LIST)) {
            return;
        }
        ListTag inventory = shop.getList("Inventory", Tag.TAG_COMPOUND);
        for (int i = inventory.size() - 1; i >= 0; i--) {
            if (isStarterItem(ItemStack.of(inventory.getCompound(i)))) {
                inventory.remove(i);
            }
        }
        saved.setShopState(player.getUUID(), shop);
    }

    private static boolean isStarterItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        if (item == FastItems.TRADE_BADGE.get() || item == FastItems.SHOP_HAMMER.get()
                || item == Items.RED_BED) {
            return true;
        }
        // 接客铃：Create 桌面铃或原版钟
        ItemStack bell = PawnshopBell.bellItem();
        return !bell.isEmpty() && item == bell.getItem();
    }
}
