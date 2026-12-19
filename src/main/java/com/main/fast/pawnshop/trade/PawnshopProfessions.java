package com.main.fast.pawnshop.trade;

import com.main.fast.pawnshop.item.TradeBadgeItem;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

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

    /** 玩家个人职业（玩家 NBT）。每个队员各选各的；队长的旧账本职业只用来兼容老存档。 */
    public static final String NBT_PROFESSION = "FastPawnshopProfession";

    /**
     * 一个营生：id 存进账本，{@code nameKey} / {@code tagKey} / {@code storyKey} / {@code perkKeys}
     * 都是翻译键（界面显示时按客户端语言解析）。
     *
     * <p>其余几项是营生界面的展示数据：{@code tagColor} 是名字右边小标签的颜色，
     * {@code icon} 是左边列表里的物品图标，{@code startingWallet} 是选定时打进店铺账户的初始星银。</p>
     */
    public record Profession(String id, String nameKey, String tagKey, int tagColor,
                             String icon, String storyKey, int startingWallet, List<String> perkKeys,
                             List<String> unlocks) {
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
                            "profession.fast.chef.perk.7"),
                    List.of("chef_kit")),
            new Profession("blacksmith", "profession.fast.blacksmith.name", "profession.fast.blacksmith.tag",
                    0xFFB05C3A, "tconstruct:seared_brick",
                    "profession.fast.blacksmith.story", 0,
                    List.of(
                            "profession.fast.blacksmith.perk.1",
                            "profession.fast.blacksmith.perk.2",
                            "profession.fast.blacksmith.perk.3",
                            "profession.fast.blacksmith.perk.4",
                            "profession.fast.blacksmith.perk.5"),
                    List.of("blacksmith_kit", "lumber")),
            new Profession("husbandry", "profession.fast.husbandry.name", "profession.fast.husbandry.tag",
                    0xFF7FA85A, "minecraft:wheat",
                    "profession.fast.husbandry.story", 0,
                    List.of(
                            "profession.fast.husbandry.perk.1",
                            "profession.fast.husbandry.perk.2",
                            "profession.fast.husbandry.perk.3"),
                    List.of("husbandry_kit")),
            new Profession("none", "profession.fast.none.name", "profession.fast.none.tag",
                    0xFFE0A75A, "minecraft:barrier",
                    "profession.fast.none.story", 0,
                    List.of(
                            "profession.fast.none.perk.1",
                            "profession.fast.none.perk.2",
                            "profession.fast.none.perk.3"),
                    List.of())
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
        String own = com.main.fast.pawnshop.PawnshopPlayerState.string(player, NBT_PROFESSION);
        if (!own.isEmpty()) {
            return own;
        }
        // 老存档兼容：单人 / 队长沿用账本上的旧职业；普通队员不继承，允许各自重选
        UUID owner = PawnshopTeams.owner(player);
        boolean inherits = owner == null
                || owner.equals(player.getUUID())
                || PawnshopTeams.members(player).size() <= 1;
        if (!inherits) {
            return "";
        }
        return StarSilver.account(player).profession;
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

        if (!professionOf(player.server, player).isEmpty()) {
            return null;
        }
        if (!consumeBadge(player)) {
            return null;
        }

        // 职业按玩家个人记录：队员各选各的，互不覆盖，也不会重置队伍星银
        com.main.fast.pawnshop.PawnshopPlayerState.setString(
                player, NBT_PROFESSION, profession.id());
        grant(player, profession);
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
        if (com.main.fast.pawnshop.PawnshopPlayerState.flag(player, "FastTradeBadge")) {
            return;
        }
        if (!professionOf(player.server, player).isEmpty()) {
            return;
        }
        com.main.fast.pawnshop.PawnshopPlayerState.setFlag(player, "FastTradeBadge");
        giveItem(player, new ItemStack(com.main.fast.registry.FastItems.TRADE_BADGE.get()));
    }

    /**
     * 营生的开局礼包：<b>只解锁赛钱箱里的项目</b>，物品由项目自己发
     * （{@code SaisenProjects.deliver}）—— 和花星银买走的是同一条路。
     *
     * <p>加新职业时只要在 {@link Profession#unlocks()} 里列项目 id，
     * 不用再在这里写一份物品清单。</p>
     */
    private static void grant(ServerPlayer player, Profession profession) {
        for (String projectId : profession.unlocks()) {
            com.main.fast.pawnshop.saisen.SaisenProjects.grantProject(player, projectId);
        }
        if ("none".equals(profession.id())) {
            // 空职业：没有营生项目，补一只接客铃（已经有就不再发）
            com.main.fast.pawnshop.trade.PawnshopBell.giveBell(player);
            player.sendSystemMessage(Component.translatable("message.fast.profession.none"));
        }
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
                com.main.fast.pawnshop.PawnshopPlayerState.clearFlag(player, "FastTradeBadge");
                return true;
            }
        }
        return false;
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
