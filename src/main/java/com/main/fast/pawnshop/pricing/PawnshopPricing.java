package com.main.fast.pawnshop.pricing;

import com.main.fast.pawnshop.trade.PawnshopCategories;
import com.main.fast.pawnshop.trade.PawnshopGuest;
import com.main.fast.pawnshop.trade.PawnshopPrices;
import com.main.fast.pawnshop.trade.PawnshopTrader;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 当铺的「动态价格」层：基础价 × 规则倍率。
 *
 * <p>基础价永远只来自 {@link PawnshopPrices}（价表 + 配方推导），这一层只负责叠加
 * <b>场合性的涨跌幅</b>：特殊 NPC（收购商压价）、特殊事件（周末市集、缺货涨价）、
 * 特殊职业（某个营生的买家多给一点）。要加一条就 {@link #register}，
 * 不用去交易结算里到处改。</p>
 *
 * <p>规则是乘算且顺序无关；{@link #adjusted} 保证结果至少 1（不会因为打折变成白送）。</p>
 */
public final class PawnshopPricing {

    private static final Map<String, PriceRule> rules = new LinkedHashMap<>();

    private PawnshopPricing() {
    }

    /** 注册一条规则（同 id 覆盖）。 */
    public static void register(PriceRule rule) {
        if (rule != null && rule.id() != null && !rule.id().isEmpty()) {
            rules.put(rule.id(), rule);
        }
    }

    public static void unregister(String id) {
        rules.remove(id);
    }

    /** 当前生效的规则快照（调试 / 账本界面用）。 */
    public static List<PriceRule> rules() {
        return new ArrayList<>(rules.values());
    }

    /** 全部规则叠加后的倍率（没有规则命中就是 1.0）。 */
    public static float multiplier(PriceContext context, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 1.0F;
        }
        float result = 1.0F;
        for (PriceRule rule : rules.values()) {
            if (rule.applies(context, stack)) {
                result *= rule.multiplier(context, stack);
            }
        }
        return result;
    }

    /** 把一个基础价按规则换算成实价。 */
    public static int adjusted(int base, PriceContext context, ItemStack stack) {
        if (base <= 0) {
            return 0;
        }
        float multiplier = multiplier(context, stack);
        if (multiplier == 1.0F) {
            return base;
        }
        return Math.max(1, Math.round(base * multiplier));
    }

    /** 单件实价（基础价来自价表，查不到价返回 0）。 */
    public static int unitPrice(@Nullable Player player, @Nullable PawnshopTrader trader,
                                ItemStack stack, PriceSide side) {
        int base = PawnshopPrices.priceOf(stack);
        if (base <= 0) {
            return 0;
        }
        return adjusted(base, contextOf(player, trader, side), stack);
    }

    /** 一叠的实价（单价 × 数量）。 */
    public static int stackPrice(@Nullable Player player, @Nullable PawnshopTrader trader,
                                 ItemStack stack, PriceSide side) {
        return unitPrice(player, trader, stack, side) * Math.max(0, stack.getCount());
    }

    /** 一整批货的实价合计（卖家货架 / 批发价用）。 */
    public static int totalPrice(@Nullable Player player, @Nullable PawnshopTrader trader,
                                 List<ItemStack> stacks, PriceSide side) {
        int total = 0;
        for (ItemStack stack : stacks) {
            if (stack != null && !stack.isEmpty()) {
                total += stackPrice(player, trader, stack, side);
            }
        }
        return total;
    }

    /** 从「交易对面是谁」拼出上下文。 */
    public static PriceContext contextOf(@Nullable Player player, @Nullable PawnshopTrader trader,
                                         PriceSide side) {
        return contextOf(player, trader, trader == null ? "" : trader.category(), side);
    }

    /**
     * 清仓客人的整批报价：<b>基础价合计 × 清仓倍率</b>。
     *
     * <p>只读 {@link PawnshopPrices#priceOf}（旧货用的是它自己的基础参考价），
     * <b>不调用 {@code JunkPools#roll}</b> —— 旧货开箱后能出什么、值多少，成箱之前谁都不知道，
     * 报价绝不能提前读那些随机产物。</p>
     *
     * <p>也不叠 {@link #rules()} 里的场合规则：清仓倍率本身就是这位客人一口价，
     * 再乘一层会让需求表里的 0.55~1.50 区间失真。</p>
     *
     * @param ratePercent 报价倍率百分数（55 = 0.55 倍）
     */
    public static int liquidationQuote(List<ItemStack> stacks, int ratePercent) {
        if (stacks == null || stacks.isEmpty()) {
            return 0;
        }
        int base = 0;
        for (ItemStack stack : stacks) {
            if (stack != null && !stack.isEmpty()) {
                base += PawnshopPrices.priceOf(stack) * Math.max(0, stack.getCount());
            }
        }
        if (base <= 0) {
            return 0;
        }
        return Math.max(1, Math.round(base * Math.max(1, ratePercent) / 100.0F));
    }

    /**
     * 同上，但品类由调用方指定。
     *
     * <p>客户端的 NPC 实体拿不到 {@code category}（这个字段没同步），交易界面必须用
     * {@code ContainerData} 里同步过的品类来拼上下文，否则「任意」类收购商的折扣规则不命中，
     * 界面上就不会显示「-15% (收购价)」。</p>
     */
    public static PriceContext contextOf(@Nullable Player player, @Nullable PawnshopTrader trader,
                                         String category, PriceSide side) {
        if (trader == null) {
            return new PriceContext(player, null, "", category, side);
        }
        String npcId = trader.entity() instanceof PawnshopGuest guest ? guest.specialId() : "";
        return new PriceContext(player, trader.entity(), npcId, category, side);
    }

    /** 内置规则（在 {@code Fast} 初始化里调一次）。 */
    public static void bootstrap() {
        // 收购商（友商）：什么都收，但只肯给市场价的 85% —— 给交不上房租的人一条砸锅卖铁的活路
        register(PriceRule.simple("acquirer_discount", "gui.fast.pawnshop.price.acquirer", 0.85F,
                (context, stack) -> context.selling()
                        && PawnshopCategories.any.equals(context.category())));
    }

    /**
     * UI 展示用的一条价格修正：名字 + 倍率。
     *
     * <p>界面按 {@link #adjustments} 逐条渲染「-15% (收购价)」这种模块，不再只给一个净幅度。</p>
     */
    public record PriceAdjustment(String label, float multiplier) {
        /** 千分数：-150 = 压价 15%。 */
        public int permille() {
            return Math.round((multiplier - 1.0F) * 1000.0F);
        }
    }

    /** 当前上下文里每条生效规则的展示条目（只保留真正有涨跌的）。 */
    public static List<PriceAdjustment> adjustments(PriceContext context, ItemStack stack) {
        List<PriceAdjustment> list = new ArrayList<>();
        if (stack == null || stack.isEmpty()) {
            return list;
        }
        for (PriceRule rule : rules.values()) {
            // 随机事件这类改由 tooltip 展示的规则，不列进收购价那一栏
            if (!rule.showInAdjustments() || !rule.applies(context, stack)) {
                continue;
            }
            float multiplier = rule.multiplier(context, stack);
            int permille = Math.round((multiplier - 1.0F) * 1000.0F);
            if (permille != 0) {
                list.add(new PriceAdjustment(rule.label().getString(), multiplier));
            }
        }
        return list;
    }
}
