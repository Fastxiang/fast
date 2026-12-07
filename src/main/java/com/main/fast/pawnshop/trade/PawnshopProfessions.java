package com.main.fast.pawnshop.trade;

import com.main.fast.pawnshop.item.TradeBadgeItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.UUID;

/**
 * 店铺营生（职业）：用「营生牌」挑一个，<b>选定后不能更改</b>，同时发一份初始工具与初始资金。
 *
 * <p>营生按<b>队伍</b>记在 {@link PawnshopTradeData.Account} 上，队员共用一个；
 * 选定一次即定下（{@code profession} 非空就拒绝再选），礼包与初始资金也只发一次（{@code professionGift}）。</p>
 *
 * <p>灵梦的赛钱箱里有「厨师行当」这一项：开局已经选了厨师的队伍默认算已解锁，
 * 不会再卖、也不会重复发礼包（见 {@link com.main.fast.pawnshop.saisen.SaisenProjects}）。</p>
 */
public final class PawnshopProfessions {

    /**
     * 一个营生：id 存进账本，{@code nameKey} / {@code tagKey} / {@code storyKey} / {@code perkKeys}
     * 都是翻译键（界面显示时按客户端语言解析）。
     *
     * <p>其余几项是营生界面的展示数据：{@code tagColor} 是名字右边小标签的颜色，
     * {@code icon} 是左边列表里的物品图标，{@code startingWallet} 是选定时打进店铺账户的初始星银。</p>
     */
    public record Profession(String id, String nameKey, String tagKey, int tagColor,
                             String icon, String storyKey, int startingWallet, List<String> perkKeys) {
    }

    /** 当前可选的营生。以后加新职业往这里塞一条就行。 */
    public static final List<Profession> all = List.of(
            new Profession("chef", "profession.fast.chef.name", "profession.fast.chef.tag",
                    0xFFA9C96B, "kaleidoscope_cookery:pot",
                    "profession.fast.chef.story", 0,
                    List.of(
                            "profession.fast.chef.perk.1",
                            "profession.fast.chef.perk.2",
                            "profession.fast.chef.perk.3",
                            "profession.fast.chef.perk.4",
                            "profession.fast.chef.perk.5",
                            "profession.fast.chef.perk.6",
                            "profession.fast.chef.perk.7")),
            new Profession("blacksmith", "profession.fast.blacksmith.name", "profession.fast.blacksmith.tag",
                    0xFFB05C3A, "tconstruct:seared_brick",
                    "profession.fast.blacksmith.story", 0,
                    List.of(
                            "profession.fast.blacksmith.perk.1",
                            "profession.fast.blacksmith.perk.2",
                            "profession.fast.blacksmith.perk.3",
                            "profession.fast.blacksmith.perk.4",
                            "profession.fast.blacksmith.perk.5")),
            new Profession("none", "profession.fast.none.name", "profession.fast.none.tag",
                    0xFFE0A75A, "minecraft:barrier",
                    "profession.fast.none.story", 0,
                    List.of(
                            "profession.fast.none.perk.1",
                            "profession.fast.none.perk.2",
                            "profession.fast.none.perk.3"))
    );

    private PawnshopProfessions() {
    }

    public static Profession of(String id) {
        for (Profession profession : all) {
            if (profession.id().equals(id)) {
                return profession;
            }
        }
        return null;
    }

    public static String professionOf(MinecraftServer server, ServerPlayer player) {
        PawnshopTradeData.Account account = PawnshopTradeData.get(server)
                .peek(PawnshopTeams.teamId(player));
        return account == null ? "" : account.profession;
    }

    /**
     * 选定营生：消耗一张营生牌，写进账本，同时发初始资金与初始礼包。
     *
     * <p>营生<b>只能选一次</b>：账本里已经有营生就直接拒绝，牌也不收。</p>
     *
     * @return 选中的营生；id 不认识、已经选过、或手上没有营生牌返回 null
     */
    public static Profession choose(ServerPlayer player, String id) {
        Profession profession = of(id);
        if (profession == null) {
            return null;
        }

        PawnshopTradeData data = PawnshopTradeData.get(player.server);
        UUID team = PawnshopTeams.teamId(player);
        PawnshopTradeData.Account account = data.account(team, PawnshopTeams.memberCount(player));
        if (!account.profession.isEmpty() || account.professionGift) {
            return null;
        }
        if (!consumeBadge(player)) {
            return null;
        }

        account.profession = profession.id();
        account.professionGift = true;
        account.wallet = profession.startingWallet();
        grant(player, profession);
        data.markDirty();
        return profession;
    }

    /**
     * 按 id 发一份该营生的开局礼包（赛钱箱里买「厨师行当」走这条）。
     *
     * <p>只发东西，<b>不改</b> {@code profession} —— 职业仍在开局定死，赛钱箱是补工具。</p>
     */
    public static boolean grantById(ServerPlayer player, String id) {
        Profession profession = of(id);
        if (profession == null) {
            return false;
        }
        grant(player, profession);
        return true;
    }

    /** 第一次进店时塞一张营生牌到背包；已经定下营生的不再发。 */
    public static void giveBadge(ServerPlayer player) {
        if (player.getPersistentData().getBoolean("FastTradeBadge")) {
            return;
        }
        if (!professionOf(player.server, player).isEmpty()) {
            return;
        }
        player.getPersistentData().putBoolean("FastTradeBadge", true);
        giveItem(player, new ItemStack(com.main.fast.registry.FastItems.TRADE_BADGE.get()));
    }

    /** 各营生的初始工具。 */
    private static void grant(ServerPlayer player, Profession profession) {
        if ("chef".equals(profession.id())) {
            giveItem(player, item("kaleidoscope_cookery:kitchen_shovel", 1));
            giveItem(player, item("kaleidoscope_cookery:pot", 1));
            giveItem(player, item("minecraft:campfire", 1));
            giveItem(player, item("minecraft:flint_and_steel", 1));
            giveItem(player, item("minecraft:bowl", 64));
            giveItem(player, new ItemStack(com.main.fast.registry.FastItems.OIL_JAR.get()));
            giveItem(player, new ItemStack(com.main.fast.registry.FastItems.INGREDIENT_PACK.get(), 5));
            giveItem(player, new ItemStack(com.main.fast.registry.FastItems.COOKING_RECIPE_BOOK.get()));
            // 厨师牌：放进展示柜，卖家就会变成上门卖食材的厨师
            giveItem(player, new ItemStack(com.main.fast.registry.FastItems.CHEF_SIGN.get()));
            return;
        }
        if ("blacksmith".equals(profession.id())) {
            // 基础三件套 + 部件箱
            giveItem(player, item("tconstruct:crafting_station", 1));
            giveItem(player, item("tconstruct:part_builder", 1));
            giveItem(player, item("tconstruct:tinker_station", 1));
            giveItem(player, item("tconstruct:part_chest", 1));

            // 砧子与耗材
            giveItem(player, item("minecraft:anvil", 1));
            giveItem(player, item("minecraft:oak_planks", 20));
            giveItem(player, item("tconstruct:pattern", 20));

            // 开局自带原木商人（赛钱箱里那一项直接算已拥有）
            unlockSaisen(player, "lumber");
            return;
        }
        // 空职业：没有工具，但补一只接客铃（已经有就不再发）
        com.main.fast.pawnshop.trade.PawnshopBell.giveBell(player);
        player.sendSystemMessage(Component.translatable("message.fast.profession.none"));
    }

    /**
     * 消耗一张营生牌。发牌标记一并清掉。
     *
     * @return 背包里有牌并成功扣掉时返回 true
     */
    private static boolean consumeBadge(ServerPlayer player) {
        net.minecraft.world.entity.player.Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.getItem() instanceof TradeBadgeItem) {
                stack.shrink(1);
                if (stack.isEmpty()) {
                    inventory.setItem(i, ItemStack.EMPTY);
                }
                player.getPersistentData().remove("FastTradeBadge");
                return true;
            }
        }
        return false;
    }

    /** 直接把某个赛钱箱项目记成已解锁（职业开局礼包用）。 */
    private static void unlockSaisen(ServerPlayer player, String projectId) {
        PawnshopTradeData data = PawnshopTradeData.get(player.server);
        PawnshopTradeData.Account account = data.account(
                PawnshopTeams.teamId(player), PawnshopTeams.memberCount(player));
        java.util.Set<String> unlocked = new java.util.LinkedHashSet<>(
                com.main.fast.pawnshop.saisen.SaisenProjects.bought(account));
        if (unlocked.add(projectId)) {
            account.saisenBought = String.join(",", unlocked);
            data.markDirty();
        }
    }

    private static ItemStack item(String id, int count) {
        Item item = BuiltInRegistries.ITEM.get(new ResourceLocation(id));
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, count);
    }

    private static void giveItem(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    /** 营生牌物品自己用得上：判断手上是不是它。 */
    public static boolean isBadge(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof TradeBadgeItem;
    }
}
