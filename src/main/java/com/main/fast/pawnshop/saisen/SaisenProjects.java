package com.main.fast.pawnshop.saisen;

import com.main.fast.pawnshop.trade.PawnshopProfessions;
import com.main.fast.pawnshop.trade.PawnshopTradeData;
import com.main.fast.pawnshop.trade.StarSilver;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 灵梦的赛钱箱：照《深空当铺》王尔德人脉网的形态做的「项目解锁」表。
 *
 * <p>王尔德那套的几个关键点，这里都照搬：</p>
 * <ul>
 *   <li><b>项目分栏</b>（产业与供货 / 店铺设施 / 宽限与许可），每项有价格和状态；</li>
 *   <li><b>一次性项目买过就一直算已解锁</b>，不能再买；</li>
 *   <li><b>可重复项目</b>（租金宽限）有冷却，价格逐次上浮；</li>
 *   <li><b>职业开局已解锁对应项目</b>：选了厨师的队伍，赛钱箱里的「厨师行当」直接算已拥有，
 *       不卖、也不再发一份礼包（对应王尔德原文「无须再买该节点；不重复发放网络购买物资」）。</li>
 * </ul>
 *
 * <p>货币直接用当铺的星银（赛钱箱收的就是香火钱），不另造一套恩惠点数。</p>
 */
public final class SaisenProjects {

    /**
     * 一个项目。
     *
     * @param id          存进账本的 id
     * @param categoryKey 分栏标题的翻译键
     * @param nameKey     项目名的翻译键
     * @param descKey     一句话说明的翻译键
     * @param icon        列表里显示的物品图标 id
     * @param price       基础价格（可重复项目的价格另算）
     * @param repeatable  能不能重复买
     * @param cooldownDay 重复购买冷却（营业日），0 表示没有冷却
     */
    public record Project(String id, String categoryKey, String nameKey, String descKey, String icon,
                          int price, boolean repeatable, int cooldownDay, String requires) {

        /** 没有前置的项目。 */
        public Project(String id, String categoryKey, String nameKey, String descKey, String icon,
                       int price, boolean repeatable, int cooldownDay) {
            this(id, categoryKey, nameKey, descKey, icon, price, repeatable, cooldownDay, "");
        }
    }

    /** 一个项目当前的状态。 */
    public enum State {
        /** 已经拥有（买过，或职业开局自带）。 */
        OWNED,
        /** 可以买。 */
        BUYABLE,
        /** 冷却还没过。 */
        COOLDOWN,
        /** 前置项目还没买。 */
        LOCKED,
        /** 星银不够。 */
        NO_MONEY
    }

    /** 一次投钱的结果。 */
    public enum BuyResult {
        OK, OWNED, COOLDOWN, NO_MONEY, UNKNOWN
    }

    /** 项目清单。以后加项目往这里塞一条，界面和存档自动跟上。 */
    public static final List<Project> all = List.of(
            new Project("chef_kit", "gui.fast.saisen.category.industry",
                    "gui.fast.saisen.project.chef_kit.name",
                    "gui.fast.saisen.project.chef_kit.desc",
                    "kaleidoscope_cookery:pot", 500, false, 0),
            new Project("blacksmith_kit", "gui.fast.saisen.category.industry",
                    "gui.fast.saisen.project.blacksmith_kit.name",
                    "gui.fast.saisen.project.blacksmith_kit.desc",
                    "tconstruct:seared_brick", 500, false, 0),
            new Project("mineral_merchant", "gui.fast.saisen.category.industry",
                    "gui.fast.saisen.project.mineral_merchant.name",
                    "gui.fast.saisen.project.mineral_merchant.desc",
                    "minecraft:raw_iron", 800, false, 0, "blacksmith_kit"),
            new Project("customer", "gui.fast.saisen.category.facility",
                    "gui.fast.saisen.project.customer.name",
                    "gui.fast.saisen.project.customer.desc",
                    "minecraft:bell", 800, false, 0),
            new Project("grace", "gui.fast.saisen.category.license",
                    "gui.fast.saisen.project.grace.name",
                    "gui.fast.saisen.project.grace.desc",
                    "minecraft:paper", 600, true, 14),
            new Project("water", "gui.fast.saisen.category.industry",
                    "gui.fast.saisen.project.water.name",
                    "gui.fast.saisen.project.water.desc",
                    "just_sink:sink", 200, false, 0),
            new Project("create_intro", "gui.fast.saisen.category.industry",
                    "gui.fast.saisen.project.create_intro.name",
                    "gui.fast.saisen.project.create_intro.desc",
                    "create:cogwheel", 800, false, 0),
            new Project("lumber", "gui.fast.saisen.category.industry",
                    "gui.fast.saisen.project.lumber.name",
                    "gui.fast.saisen.project.lumber.desc",
                    "minecraft:oak_log", 200, false, 0),
            new Project("worksite", "gui.fast.saisen.category.industry",
                    "gui.fast.saisen.project.worksite.name",
                    "gui.fast.saisen.project.worksite.desc",
                    "fast:expansion_hammer", 1500, false, 0)
    );

    private SaisenProjects() {
    }

    public static Project of(String id) {
        for (Project project : all) {
            if (project.id().equals(id)) {
                return project;
            }
        }
        return null;
    }

    /** 已经买过的一次性项目 id。 */
    public static Set<String> bought(PawnshopTradeData.Account account) {
        Set<String> set = new LinkedHashSet<>();
        if (account == null) {
            return set;
        }
        for (String part : account.saisenBought.split(",")) {
            String id = part.trim();
            if (!id.isEmpty()) {
                set.add(id);
            }
        }
        return set;
    }

    /** 某个项目现在的实际价格（租金宽限会随着购买次数上涨）。 */
    public static int priceOf(PawnshopTradeData.Account account, Project project) {
        if ("grace".equals(project.id())) {
            return project.price() + 200 * Math.max(0, account.saisenGraceBought);
        }
        return project.price();
    }

    /** 项目当前状态（职业自带的厨师包也算已拥有）。 */
    public static State stateOf(PawnshopTradeData.Account account, Project project) {
        if ("chef_kit".equals(project.id())) {
            // 王尔德那条规则：职业开局已经解锁对应节点 —— 不再卖、也不重复发物资
            if ("chef".equals(account.profession)) {
                return State.OWNED;
            }
        }
        if ("blacksmith_kit".equals(project.id()) && "blacksmith".equals(account.profession)) {
            return State.OWNED;
        }
        if (!project.repeatable() && bought(account).contains(project.id())) {
            return State.OWNED;
        }
        if (!project.requires().isEmpty() && !bought(account).contains(project.requires())) {
            return State.LOCKED;
        }
        if (project.repeatable() && project.cooldownDay() > 0
                && account.saisenGraceDay >= 0
                && account.businessDay - account.saisenGraceDay < project.cooldownDay()) {
            return State.COOLDOWN;
        }
        return account.wallet >= priceOf(account, project) ? State.BUYABLE : State.NO_MONEY;
    }

    /** 整理一份给界面用的清单（服务端算好状态再下发）。 */
    public static List<Entry> entries(PawnshopTradeData.Account account) {
        List<Entry> list = new ArrayList<>(all.size());
        for (Project project : all) {
            list.add(new Entry(project.id(), stateOf(account, project), priceOf(account, project)));
        }
        return list;
    }

    /** 界面清单的一行：id + 状态 + 现价。 */
    public record Entry(String id, State state, int price) {
    }

    /**
     * 投香火钱买一个项目。
     *
     * <p>先查状态再扣钱：已拥有 / 冷却中 / 钱不够都直接返回，不会误扣。</p>
     */
    public static BuyResult buy(ServerPlayer player, String id) {
        Project project = of(id);
        if (project == null) {
            return BuyResult.UNKNOWN;
        }
        PawnshopTradeData data = PawnshopTradeData.get(player.server);
        PawnshopTradeData.Account account = data.account(com.main.fast.pawnshop.trade.PawnshopTeams.teamId(player),
                com.main.fast.pawnshop.trade.PawnshopTeams.memberCount(player));

        State state = stateOf(account, project);
        if (state == State.OWNED) {
            return BuyResult.OWNED;
        }
        if (state == State.COOLDOWN) {
            return BuyResult.COOLDOWN;
        }
        if (state == State.LOCKED) {
            return BuyResult.UNKNOWN;
        }
        int price = priceOf(account, project);
        if (!StarSilver.take(player, price)) {
            return BuyResult.NO_MONEY;
        }

        switch (project.id()) {
            case "chef_kit" -> PawnshopProfessions.grantById(player, "chef");
            case "blacksmith_kit" -> PawnshopProfessions.grantById(player, "blacksmith");
            case "customer" -> account.saisenCustomerBonus++;
            case "grace" -> {
                account.rentGrace++;
                account.saisenGraceBought++;
                account.saisenGraceDay = account.businessDay;
            }
            case "water" -> {
                giveItem(player, "just_sink:sink", 1);
                giveItem(player, "minecraft:bucket", 1);
            }
            case "create_intro" -> {
                giveItem(player, "create:shaft", 64);
                giveItem(player, "create:cogwheel", 64);
                giveItem(player, "create:large_cogwheel", 64);
                giveItem(player, "create:mechanical_press", 1);
                giveItem(player, "create:mechanical_saw", 1);
                giveItem(player, "create:mechanical_mixer", 1);
                giveItem(player, "create:basin", 3);
                giveItem(player, "create:depot", 3);
            }
            // wood：只标记解锁，机械商/伐木工由 saisenBought 判定
            case "lumber" -> {
            }
            case "worksite" -> {
                // 地是当场划的：贴图失败就把香火钱退回去，不让玩家花钱买空气
                net.minecraft.core.BlockPos anchor =
                        com.main.fast.pawnshop.worksite.WorksiteBuilder.create(player);
                if (anchor == null) {
                    StarSilver.add(player, price);
                    player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                            "message.fast.saisen.worksite_failed"));
                    return BuyResult.UNKNOWN;
                }
                player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                        "message.fast.saisen.worksite_ok"));
            }
            default -> {
                // 新项目忘了写效果时至少别白扣钱
                StarSilver.add(player, price);
                return BuyResult.UNKNOWN;
            }
        }

        if (!project.repeatable()) {
            Set<String> set = bought(account);
            if (set.add(project.id())) {
                account.saisenBought = String.join(",", set);
            }
        }
        data.markDirty();
        return BuyResult.OK;
    }

    /** 按 id 发物品；模组没装（物品不存在）就跳过。 */
    private static void giveItem(ServerPlayer player, String id, int count) {
        net.minecraft.world.item.Item item =
                net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                        new net.minecraft.resources.ResourceLocation(id));
        if (item == net.minecraft.world.item.Items.AIR) {
            return;
        }
        net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(item, count);
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }
}
