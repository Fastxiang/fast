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
            new Project("water", "gui.fast.saisen.category.facility",
                    "gui.fast.saisen.project.water.name",
                    "gui.fast.saisen.project.water.desc",
                    "just_sink:sink", 200, false, 0),
            new Project("lumber", "gui.fast.saisen.category.industry",
                    "gui.fast.saisen.project.lumber.name",
                    "gui.fast.saisen.project.lumber.desc",
                    "minecraft:oak_log", 200, false, 0),
            new Project("husbandry_kit", "gui.fast.saisen.category.industry",
                    "gui.fast.saisen.project.husbandry_kit.name",
                    "gui.fast.saisen.project.husbandry_kit.desc",
                    "minecraft:wheat", 500, false, 0),
            new Project("worksite", "gui.fast.saisen.category.facility",
                    "gui.fast.saisen.project.worksite.name",
                    "gui.fast.saisen.project.worksite.desc",
                    "fast:expansion_hammer", 700, false, 0),
            new Project("pond", "gui.fast.saisen.category.facility",
                    "gui.fast.saisen.project.pond.name",
                    "gui.fast.saisen.project.pond.desc",
                    "minecraft:fishing_rod", 600, false, 0)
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

    /**
     * 花星银买过的一次性项目 id。
     *
     * <p>只用于「供过几次」这类统计；<b>判断某个项目是否解锁请用
     * {@link #isUnlocked(PawnshopTradeData.Account, String)}</b>，
     * 单纯读这份清单会漏掉营生开局自带的项目。</p>
     */
    public static Set<String> purchased(PawnshopTradeData.Account account) {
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

    /**
     * 营生开局解锁的项目（厨师 → 厨师行当、铁匠 → 铸剑行）。
     *
     * <p>新存档在选营生时就会写进 {@code saisenBought}；这里只是给老存档兜底 ——
     * 营生表的 {@code unlocks} 是唯一来源，加新职业不用改这个类。</p>
     */
    private static boolean grantedByProfession(PawnshopTradeData.Account account, String projectId) {
        if (account == null || account.profession.isEmpty()) {
            return false;
        }
        PawnshopProfessions.Profession profession = PawnshopProfessions.of(account.profession);
        return profession != null && profession.unlocks().contains(projectId);
    }

    /**
     * 统一的「项目是否已解锁」查询 —— 赛钱箱买过，或者营生开局自带。
     *
     * <p>所有系统（名单、工头、原木商人、矿行……）判断项目有没有，都只调这一个方法。
     * 不要自己读 {@code saisenBought} 或比对职业表：营生只负责在 {@code unlocks} 里
     * 声明项目 id，解锁结果统一从 {@link #grantProject} 走，判定统一从这里走。</p>
     */
    public static boolean isUnlocked(PawnshopTradeData.Account account, String projectId) {
        if (account == null || projectId == null || projectId.isEmpty()) {
            return false;
        }
        return grantedByProfession(account, projectId) || purchased(account).contains(projectId);
    }

    /** 项目当前状态（职业自带的厨师包 / 铸剑行也算已拥有）。 */
    public static State stateOf(PawnshopTradeData.Account account, Project project) {
        if (!project.repeatable() && isUnlocked(account, project.id())) {
            return State.OWNED;
        }
        if (!project.requires().isEmpty() && !isUnlocked(account, project.requires())) {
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
        PawnshopTradeData.Account account = StarSilver.account(player);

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

        // 效果统一走 deliver —— 营生开局送的也是这一份，物品只有一处实现
        if (!deliver(player, project, account)) {
            StarSilver.add(player, price);
            return BuyResult.UNKNOWN;
        }
        if (!project.repeatable()) {
            unlock(account, project.id());
        }
        data.markDirty();
        return BuyResult.OK;
    }

    /**
     * 把一个项目记成已解锁（只写账本，不扣钱、不发东西）。
     */
    public static void unlock(PawnshopTradeData.Account account, String projectId) {
        if (account == null || projectId == null || projectId.isEmpty()) {
            return;
        }
        Set<String> set = purchased(account);
        if (set.add(projectId)) {
            account.saisenBought = String.join(",", set);
        }
    }

    /**
     * 营生开局：直接把这个项目记成已解锁，并把奖励发了（不扣星银）。
     *
     * <p>营生表里每个职业只声明 {@code unlocks} 清单，物品全由这里发 ——
     * 和花星银买走的是同一条路，不会再出现「营生礼包」和「赛钱箱奖励」两套清单对不上的情况。</p>
     */
    public static void grantProject(ServerPlayer player, String projectId) {
        Project project = of(projectId);
        if (project == null) {
            return;
        }
        PawnshopTradeData data = PawnshopTradeData.get(player.server);
        PawnshopTradeData.Account account = StarSilver.account(player);
        deliver(player, project, account);
        unlock(account, projectId);
        data.markDirty();
    }

    /**
     * 发一个项目的奖励：不扣钱、不写账本。
     *
     * <p>营生开局（{@link #grantProject}）和赛钱箱购买（{@link #buy}）都走这里，
     * 物品只有这一份实现。加新项目时在 {@code all} 里写一条、在这里加一个 case 就行。</p>
     *
     * @return {@code false} 表示这件事没做成（比如工坊没地方建），调用方负责退钱
     */
    public static boolean deliver(ServerPlayer player, Project project,
                                  PawnshopTradeData.Account account) {
        switch (project.id()) {
            case "chef_kit" -> {
                giveItem(player, item("kaleidoscope_cookery:kitchen_shovel", 1));
                giveItem(player, item("kaleidoscope_cookery:pot", 1));
                giveItem(player, item("minecraft:campfire", 1));
                giveItem(player, item("minecraft:flint_and_steel", 1));
                giveItem(player, item("minecraft:bowl", 64));
                giveItem(player, new net.minecraft.world.item.ItemStack(
                        com.main.fast.registry.FastItems.OIL_JAR.get()));
                giveItem(player, new net.minecraft.world.item.ItemStack(
                        com.main.fast.registry.FastItems.INGREDIENT_PACK.get(), 5));
                giveItem(player, new net.minecraft.world.item.ItemStack(
                        com.main.fast.registry.FastItems.COOKING_RECIPE_BOOK.get()));
                // 厨师牌：放进展示柜，卖家就会变成上门卖食材的厨师
                giveItem(player, new net.minecraft.world.item.ItemStack(
                        com.main.fast.registry.FastItems.CHEF_SIGN.get()));
            }
            case "blacksmith_kit" -> {
                // 基础三件套 + 部件箱
                giveItem(player, item("tconstruct:crafting_station", 1));
                giveItem(player, item("tconstruct:part_builder", 1));
                giveItem(player, item("tconstruct:tinker_station", 1));
                giveItem(player, item("tconstruct:part_chest", 1));

                // 砧子与耗材
                giveItem(player, item("minecraft:anvil", 1));
                giveItem(player, item("minecraft:oak_planks", 20));
                giveItem(player, item("tconstruct:pattern", 20));
            }
            case "husbandry_kit" -> {
                // 畜牧行当：2 只羊、2 只猪（装在 Mob Lassos 的金套索里）+ 一批饲料
                giveItem(player, com.main.fast.pawnshop.husbandry.Husbandry.lasso(
                        net.minecraft.world.entity.EntityType.SHEEP));
                giveItem(player, com.main.fast.pawnshop.husbandry.Husbandry.lasso(
                        net.minecraft.world.entity.EntityType.SHEEP));
                giveItem(player, com.main.fast.pawnshop.husbandry.Husbandry.lasso(
                        net.minecraft.world.entity.EntityType.PIG));
                giveItem(player, com.main.fast.pawnshop.husbandry.Husbandry.lasso(
                        net.minecraft.world.entity.EntityType.PIG));
                giveItem(player, item("minecraft:carrot", 20));
                giveItem(player, item("minecraft:wheat", 20));
                giveItem(player, item("minecraft:oak_fence", 64));
                giveItem(player, item("minecraft:oak_fence_gate", 1));
                giveItem(player, item("minecraft:shears", 1));
            }
            case "customer" -> account.saisenCustomerBonus++;
            case "grace" -> {
                account.rentGrace++;
                account.saisenGraceBought++;
                account.saisenGraceDay = account.businessDay;
            }
            case "water" -> {
                giveItem(player, item("just_sink:sink", 1));
                giveItem(player, item("minecraft:bucket", 1));
            }
            // 山中木行：只标记解锁，原木商人由 SaisenProjects.isUnlocked 判定
            case "lumber" -> {
            }
            // 夜钓水塘：只标记解锁，出门界面的池塘入口由 PawnshopGoOut 判定
            case "pond" -> {
            }
            case "worksite" -> {
                // 地是当场划的：贴图失败就当作没做成，钱由调用方退
                net.minecraft.core.BlockPos anchor =
                        com.main.fast.pawnshop.worksite.WorksiteBuilder.create(player);
                if (anchor == null) {
                    player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                            "message.fast.saisen.worksite_failed"));
                    return false;
                }
                player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                        "message.fast.saisen.worksite_ok"));
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    /** 按 id 造一件物品；模组没装就返回空。 */
    private static net.minecraft.world.item.ItemStack item(String id, int count) {
        net.minecraft.world.item.Item item =
                net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                        new net.minecraft.resources.ResourceLocation(id));
        return item == net.minecraft.world.item.Items.AIR
                ? net.minecraft.world.item.ItemStack.EMPTY
                : new net.minecraft.world.item.ItemStack(item, count);
    }

    private static void giveItem(ServerPlayer player, net.minecraft.world.item.ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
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
