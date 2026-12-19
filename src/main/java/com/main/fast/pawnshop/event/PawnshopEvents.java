package com.main.fast.pawnshop.event;

import com.main.fast.pawnshop.network.PawnshopNetwork;
import com.main.fast.pawnshop.pricing.PawnshopPricing;
import com.main.fast.pawnshop.pricing.PriceContext;
import com.main.fast.pawnshop.pricing.PriceRule;
import com.main.fast.pawnshop.trade.PawnshopCategories;
import com.main.fast.pawnshop.trade.PawnshopTradeData;
import com.main.fast.pawnshop.trade.PawnshopTrader;
import com.main.fast.pawnshop.trade.StarSilver;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 当铺的随机事件系统。
 *
 * <p>每一天（睡觉过天时）有概率触发一个事件，事件只在<b>单个品类</b>上加减价，
 * 买和卖都吃同一个倍率。涨跌幅不显示在交易界面的「价格修正行（收购价那一栏）」，
 * 而是通过物品 tooltip 展示（见 {@code PawnshopCategoryTooltip}）。</p>
 *
 * <p>「组织讨伐末影龙」「核电站制作准备」是<b>先导事件</b>：它们出现后会随机在
 * 1~2 周内的一天必定触发后续（末影龙结果成功/失败各 50%，核电站爆炸固定），
 * 后续事件自身的涨跌幅见 {@link #defs}。</p>
 *
 * <p>状态按队伍保存在 {@link PawnshopTradeData.Account} 里，进当铺 / 过天时同步给客户端。</p>
 */
public final class PawnshopEvents {

    /** 一条事件定义。 */
    public record Def(String id, String nameKey, List<String> categories, float multiplier,
                      int minDays, int maxDays, String followUp) {
        /** 千分数：300 = +30%，-200 = -20%。 */
        public int permille() {
            return Math.round((multiplier - 1.0F) * 1000.0F);
        }

        /** 百分比整数（四舍五入）。 */
        public int percent() {
            return Math.round(permille() / 10.0F);
        }

        /** 带符号的百分比文本：+30 / -20。 */
        public String percentText() {
            int value = percent();
            return (value >= 0 ? "+" : "") + value;
        }
    }

    /** 进行中的事件：定义 id + 剩余天数（含当天）。 */
    public record Active(String id, int daysLeft) {
    }

    /** 待触发的后续事件：定义 id + 触发营业日。 */
    public record Pending(String id, int day) {
    }

    /** 末影龙结果占位 id：到了触发日再 50% 掷成功/失败。 */
    private static final String dragonResult = "dragon_result";
    /** 每天触发新事件的概率。 */
    private static final float dailyChance = 0.35F;
    /** 后续事件距离先导事件的最短/最长天数（1~2 周）。 */
    private static final int followUpMin = 7;
    private static final int followUpMax = 14;

    private static final Map<String, Def> defs = new LinkedHashMap<>();
    /** 可以随机抽到的事件。 */
    private static final List<String> randomPool = new ArrayList<>();
    /** 只能由先导事件带出来的结果事件。 */
    private static final List<String> chainOnly =
            List.of("dragon_success", "dragon_failure", "nuclear_explosion");

    static {
        add(new Def("material_shortage", "pawnshop.event.material_shortage",
                List.of(PawnshopCategories.material), 1.30F, 1, 2, null));
        add(new Def("material_abundance", "pawnshop.event.material_abundance",
                List.of(PawnshopCategories.material), 0.80F, 1, 3, null));
        add(new Def("dragon_crusade", "pawnshop.event.dragon_crusade",
                List.of(PawnshopCategories.weapon, PawnshopCategories.tool), 1.30F, 1, 1, dragonResult));
        add(new Def("dragon_success", "pawnshop.event.dragon_success",
                List.of(PawnshopCategories.weapon, PawnshopCategories.tool), 0.75F, 3, 3, null));
        add(new Def("dragon_failure", "pawnshop.event.dragon_failure",
                List.of(PawnshopCategories.weapon, PawnshopCategories.tool), 1.10F, 2, 2, null));
        add(new Def("nuclear_prepare", "pawnshop.event.nuclear_prepare",
                List.of(PawnshopCategories.mechanical), 1.15F, 1, 1, "nuclear_explosion"));
        add(new Def("nuclear_explosion", "pawnshop.event.nuclear_explosion",
                List.of(PawnshopCategories.mechanical), 1.30F, 2, 2, null));
    }

    private PawnshopEvents() {
    }

    private static void add(Def def) {
        defs.put(def.id(), def);
        if (!chainOnly.contains(def.id())) {
            randomPool.add(def.id());
        }
    }

    // ------------------------------------------------------------------
    // 定义查询
    // ------------------------------------------------------------------

    @Nullable
    public static Def def(String id) {
        return defs.get(id);
    }

    /** 事件影响品类的展示文本（如「武器/工具」）。 */
    public static String categoryLabel(Def def) {
        StringBuilder text = new StringBuilder();
        for (String category : def.categories()) {
            if (text.length() > 0) {
                text.append('/');
            }
            text.append(PawnshopCategories.display(category).getString());
        }
        return text.toString();
    }

    // ------------------------------------------------------------------
    // 状态读写
    // ------------------------------------------------------------------

    /** 进行中的事件。 */
    public static List<Active> active(PawnshopTradeData.Account account) {
        return parseActive(account == null ? "" : account.activeEvents);
    }

    /** 待触发的后续事件。 */
    public static List<Pending> pending(PawnshopTradeData.Account account) {
        return parsePending(account == null ? "" : account.pendingEvents);
    }

    /** 某件货命中的进行中事件。 */
    public static List<Active> affecting(List<Active> actives, List<String> categories) {
        List<Active> out = new ArrayList<>();
        if (actives == null || categories == null) {
            return out;
        }
        for (Active active : actives) {
            Def def = defs.get(active.id());
            if (def != null && intersects(def.categories(), categories)) {
                out.add(active);
            }
        }
        return out;
    }

    /** 这组事件对某个品类的合并倍率。 */
    public static float multiplierOf(List<Active> actives, List<String> categories) {
        float result = 1.0F;
        if (actives == null || categories == null) {
            return result;
        }
        for (Active active : actives) {
            Def def = defs.get(active.id());
            if (def != null && intersects(def.categories(), categories)) {
                result *= def.multiplier();
            }
        }
        return result;
    }

    // ------------------------------------------------------------------
    // 结算
    // ------------------------------------------------------------------

    /**
     * 营业日推进后结算随机事件：先扣旧事件的天数，再触发到期的后续，最后掷一次新事件。
     *
     * <p>由 {@code PawnshopLedger#endDay} 在 {@code businessDay++} 之后调用。</p>
     */
    public static void settleDay(ServerPlayer player, PawnshopTradeData.Account account) {
        RandomSource random = player.getRandom();
        List<Active> actives = active(account);
        List<Pending> pendings = pending(account);

        // 1) 旧事件过一天：剩 1 天的到期移除
        List<Active> kept = new ArrayList<>();
        for (Active active : actives) {
            if (active.daysLeft() > 1) {
                kept.add(new Active(active.id(), active.daysLeft() - 1));
            }
        }
        actives = kept;

        // 2) 到期的后续事件（必定出现）
        List<Pending> remaining = new ArrayList<>();
        for (Pending pending : pendings) {
            if (pending.day() > account.businessDay) {
                remaining.add(pending);
                continue;
            }
            String id = pending.id();
            if (dragonResult.equals(id)) {
                id = random.nextBoolean() ? "dragon_success" : "dragon_failure";
            }
            Active started = start(actives, id, random);
            if (started != null) {
                notifyStart(player, started);
            }
        }

        // 3) 掷一次新事件
        if (random.nextFloat() < dailyChance) {
            List<String> pool = eligible(actives, remaining);
            if (!pool.isEmpty()) {
                String id = pool.get(random.nextInt(pool.size()));
                Def def = defs.get(id);
                Active started = start(actives, id, random);
                if (started != null) {
                    if (def != null && def.followUp() != null) {
                        int delay = followUpMin + random.nextInt(followUpMax - followUpMin + 1);
                        remaining.add(new Pending(def.followUp(), account.businessDay + delay));
                    }
                    notifyStart(player, started);
                }
            }
        }

        account.activeEvents = encodeActive(actives);
        account.pendingEvents = encodePending(remaining);
        PawnshopTradeData.get(player.server).markDirty();
        PawnshopNetwork.sendEventsToTeam(player);
    }

    /** 加一条事件，持续时间按定义随机。 */
    @Nullable
    private static Active start(List<Active> actives, String id, RandomSource random) {
        Def def = defs.get(id);
        if (def == null) {
            return null;
        }
        int span = Math.max(1, def.maxDays() - def.minDays() + 1);
        Active active = new Active(id, def.minDays() + random.nextInt(span));
        actives.add(active);
        return active;
    }

    /** 今天可以随机抽到的事件：不重复、不和已有事件撞品类、先导事件不叠加。 */
    private static List<String> eligible(List<Active> actives, List<Pending> pendings) {
        List<String> pool = new ArrayList<>();
        for (String id : randomPool) {
            Def def = defs.get(id);
            if (def == null) {
                continue;
            }
            boolean taken = false;
            for (Active active : actives) {
                if (active.id().equals(id)) {
                    taken = true;
                    break;
                }
                Def other = defs.get(active.id());
                if (other != null && intersects(def.categories(), other.categories())) {
                    taken = true;
                    break;
                }
            }
            // 已经有后续事件在排队时，不再开新的先导链
            if (!taken && def.followUp() != null && !pendings.isEmpty()) {
                taken = true;
            }
            if (!taken) {
                pool.add(id);
            }
        }
        return pool;
    }

    private static boolean intersects(List<String> left, List<String> right) {
        for (String one : left) {
            if (right.contains(one)) {
                return true;
            }
        }
        return false;
    }

    private static void notifyStart(ServerPlayer player, Active active) {
        Def def = defs.get(active.id());
        if (def == null) {
            return;
        }
        player.sendSystemMessage(Component.translatable("message.fast.pawnshop.event.start",
                Component.translatable(def.nameKey()),
                Component.literal(categoryLabel(def)),
                Component.literal(def.percentText()),
                active.daysLeft()));
    }

    // ------------------------------------------------------------------
    // 价格接入
    // ------------------------------------------------------------------

    /**
     * 注册随机事件的价格规则。
     *
     * <p>规则对所有货生效，按货的品类算出倍率；{@link PriceRule#showInAdjustments()} 返回
     * false，所以交易界面的价格修正行不会列它 —— 涨幅改由 tooltip 展示。</p>
     */
    public static void registerRule() {
        PawnshopPricing.register(new PriceRule() {
            @Override
            public String id() {
                return "pawnshop_events";
            }

            @Override
            public boolean showInAdjustments() {
                return false;
            }

            @Override
            public float multiplier(PriceContext context, ItemStack stack) {
                PawnshopTradeData.Account account = accountOf(context);
                if (account == null) {
                    return 1.0F;
                }
                List<Active> actives = active(account);
                if (actives.isEmpty()) {
                    return 1.0F;
                }
                return multiplierOf(actives, PawnshopCategories.categoriesOf(levelOf(context), stack));
            }
        });
    }

    @Nullable
    private static PawnshopTradeData.Account accountOf(PriceContext context) {
        Player player = context.player();
        if (player instanceof ServerPlayer serverPlayer) {
            return StarSilver.account(serverPlayer);
        }
        if (context.npc() instanceof PawnshopTrader trader && !trader.teamId().isEmpty()) {
            MinecraftServer server = context.npc().level().getServer();
            if (server != null) {
                try {
                    return PawnshopTradeData.get(server).peek(UUID.fromString(trader.teamId()));
                } catch (IllegalArgumentException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    @Nullable
    private static Level levelOf(PriceContext context) {
        if (context.player() != null) {
            return context.player().level();
        }
        return context.npc() == null ? null : context.npc().level();
    }

    // ------------------------------------------------------------------
    // 序列化
    // ------------------------------------------------------------------

    private static List<Active> parseActive(String raw) {
        List<Active> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        for (String part : raw.split(";")) {
            int cut = part.lastIndexOf(',');
            if (cut <= 0) {
                continue;
            }
            String id = part.substring(0, cut);
            int days;
            try {
                days = Integer.parseInt(part.substring(cut + 1));
            } catch (NumberFormatException ignored) {
                continue;
            }
            if (days > 0 && defs.containsKey(id)) {
                out.add(new Active(id, days));
            }
        }
        return out;
    }

    private static String encodeActive(List<Active> actives) {
        StringBuilder text = new StringBuilder();
        for (Active active : actives) {
            if (text.length() > 0) {
                text.append(';');
            }
            text.append(active.id()).append(',').append(active.daysLeft());
        }
        return text.toString();
    }

    private static List<Pending> parsePending(String raw) {
        List<Pending> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        for (String part : raw.split(";")) {
            int cut = part.lastIndexOf(',');
            if (cut <= 0) {
                continue;
            }
            String id = part.substring(0, cut);
            int day;
            try {
                day = Integer.parseInt(part.substring(cut + 1));
            } catch (NumberFormatException ignored) {
                continue;
            }
            if (dragonResult.equals(id) || defs.containsKey(id)) {
                out.add(new Pending(id, day));
            }
        }
        return out;
    }

    private static String encodePending(List<Pending> pendings) {
        StringBuilder text = new StringBuilder();
        for (Pending pending : pendings) {
            if (text.length() > 0) {
                text.append(';');
            }
            text.append(pending.id()).append(',').append(pending.day());
        }
        return text.toString();
    }
}
