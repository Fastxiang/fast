package com.main.fast.tconstruct.forge;

import com.main.fast.tconstruct.api.FastBlank;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.library.materials.definition.MaterialId;
import slimeknights.tconstruct.library.materials.definition.MaterialVariant;
import slimeknights.tconstruct.library.tools.nbt.MaterialNBT;
import slimeknights.tconstruct.library.tools.nbt.ToolStack;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

/**
 * 锻造引擎：概率表 + 摇一锤 + 材料词条。
 *
 * <p>概率照《铸剑纳贡》的骨架：</p>
 * <ul>
 *   <li>破碎率随锻造等级往上走（+1 约 1.8%，+10 约 46.7%，+30 封顶 72%）；</li>
 *   <li>剩下的部分按 损伤 9.6% : 不变 23.8% : 成功 57.2% : 大成功 9.4% 分；</li>
 *   <li>入神期间破碎率清零。</li>
 * </ul>
 *
 * <p>材料词条按相对（{@code *Rate}）或绝对百分点（{@code *Flat}）改这张表，最后归一化。</p>
 */
public final class Forge {

    /** 入神充能上限：满 10 之后由「下一锤」进入入神。 */
    public static final int insightMax = 10;

    /** 入神持续 4 秒（80 tick）。 */
    public static final int insightTicks = 80;

    /** 基准锤击间隔（tick）。 */
    public static final int baseCooldown = 18;

    /** 等级 -> 破碎率，按 ForgeTax 的手感取的采样点，中间线性插值。 */
    private static final int[] breakLevels = {0, 1, 2, 4, 7, 10, 15, 20, 25, 30};
    private static final float[] breakTable = {0.0F, 0.018F, 0.08F, 0.248F, 0.38F, 0.467F, 0.56F, 0.63F, 0.68F, 0.72F};

    /** 破碎以外四档的基准占比（损伤 / 不变 / 成功 / 大成功）。 */
    private static final float[] shares = {0.096F, 0.238F, 0.572F, 0.094F};

    /**
     * 材料词条：材料 -> 词条 -> 数值。
     *
     * <p>分两张表：主材料（工具第一件部件，头/刃/弓臂/甲片）和大副材料（手柄、绑定、握把这些）。
     * 同一块材料做副件时给的词条要弱得多 —— 否则木头做个手柄也能拿到「保护 +1」，
     * 一把工具三四个部件叠下来比主材料还猛。</p>
     */
    private static final Map<MaterialId, EnumMap<ForgePerk, Float>> marks = new HashMap<>();
    private static final Map<MaterialId, EnumMap<ForgePerk, Float>> secondaryMarks = new HashMap<>();

    private Forge() {
    }

    // ------------------------------------------------------------------ 词条

    /** 给某条匠魂材料挂「主材料」词条；同一材料同一词条多次注册会叠加。 */
    public static void mark(MaterialId material, ForgePerk perk, float value) {
        marks.computeIfAbsent(material, key -> new EnumMap<>(ForgePerk.class))
                .merge(perk, value, Float::sum);
    }

    /** 给某条匠魂材料挂「副材料」词条（手柄/绑定这些位置用）。 */
    public static void markSecondary(MaterialId material, ForgePerk perk, float value) {
        secondaryMarks.computeIfAbsent(material, key -> new EnumMap<>(ForgePerk.class))
                .merge(perk, value, Float::sum);
    }

    public static void clearMarks() {
        marks.clear();
        secondaryMarks.clear();
    }

    /**
     * 一件工具（或胚里那件工具）身上的全部词条，按材料叠加。
     *
     * <p>{@code MaterialNBT} 与 {@code ToolPartsHook.parts} 同序，第 0 件就是主部件
     * （镐头/剑刃/弓臂/甲片），走主材料表；其余部件走副材料表。</p>
     */
    public static Map<ForgePerk, Float> marksOf(ItemStack tool) {
        if ((marks.isEmpty() && secondaryMarks.isEmpty()) || tool.isEmpty()) {
            return Map.of();
        }
        ToolStack stack = ToolStack.from(tool);
        if (stack == null) {
            return Map.of();
        }
        return marksOf(stack.getMaterials());
    }

    /** 直接按材质表算（modifier 的 {@code addToolStats} 里拿不到 ItemStack，只有这个）。 */
    public static Map<ForgePerk, Float> marksOf(MaterialNBT materials) {
        EnumMap<ForgePerk, Float> out = new EnumMap<>(ForgePerk.class);
        if (marks.isEmpty() && secondaryMarks.isEmpty()) {
            return out;
        }
        for (int i = 0; i < materials.size(); i++) {
            MaterialVariant variant = materials.get(i);
            if (variant == null || variant.isUnknown()) {
                continue;
            }
            EnumMap<ForgePerk, Float> own = (i == 0 ? marks : secondaryMarks).get(variant.getId());
            if (own == null) {
                continue;
            }
            own.forEach((perk, value) -> out.merge(perk, value, Float::sum));
        }
        return out;
    }

    /** 单条材料自己挂的词条（tooltip 一条一条写效果用）。{@code primary} = 它在这件工具上是主部件。 */
    public static Map<ForgePerk, Float> marksOfMaterial(MaterialId id, boolean primary) {
        EnumMap<ForgePerk, Float> own = (primary ? marks : secondaryMarks).get(id);
        return own == null ? Map.of() : own;
    }

    public static Map<ForgePerk, Float> marksOfMaterial(MaterialId id) {
        return marksOfMaterial(id, true);
    }

    public static boolean has(Map<ForgePerk, Float> perks, ForgePerk perk) {
        Float value = perks.get(perk);
        return value != null && value > 0.0F;
    }

    // ------------------------------------------------------------------ 概率表

    public record Chances(float broken, float damage, float hold, float success, float great) {

        public float of(ForgeOutcome outcome) {
            return switch (outcome) {
                case broken -> broken;
                case damage -> damage;
                case hold -> hold;
                case success -> success;
                case great -> great;
            };
        }
    }

    public static float baseBreakChance(int level) {
        if (level <= breakLevels[0]) {
            return breakTable[0];
        }
        int last = breakLevels.length - 1;
        if (level >= breakLevels[last]) {
            return breakTable[last];
        }
        for (int i = 1; i <= last; i++) {
            if (level <= breakLevels[i]) {
                float span = breakLevels[i] - breakLevels[i - 1];
                float t = (level - breakLevels[i - 1]) / span;
                return Mth.lerp(t, breakTable[i - 1], breakTable[i]);
            }
        }
        return breakTable[last];
    }

    /**
     * 算出当前这一锤的五档概率。
     *
     * @param level   当前锻造等级
     * @param perks   材料词条
     * @param insight 是否在入神状态（破碎清零）
     */
    public static Chances chances(int level, Map<ForgePerk, Float> perks, boolean insight) {
        float base = baseBreakChance(level);
        float broken = insight ? 0.0F
                : base * (1.0F + rate(perks, ForgePerk.breakRate)) + flat(perks, ForgePerk.breakFlat);
        broken = Mth.clamp(broken, 0.0F, 0.95F);

        ForgeOutcome[] others = {ForgeOutcome.damage, ForgeOutcome.hold, ForgeOutcome.success, ForgeOutcome.great};
        ForgePerk[] rates = {ForgePerk.damageRate, ForgePerk.holdRate, ForgePerk.successRate, ForgePerk.greatRate};
        ForgePerk[] flats = {ForgePerk.damageFlat, ForgePerk.holdFlat, ForgePerk.successFlat, ForgePerk.greatFlat};

        double[] weights = new double[4];
        double sum = 0.0;
        for (int i = 0; i < 4; i++) {
            double weight = shares[i] * (1.0 + rate(perks, rates[i])) + flat(perks, flats[i]);
            weights[i] = Math.max(0.0, weight);
            sum += weights[i];
        }
        if (sum <= 1.0e-6) {
            weights = new double[]{shares[0], shares[1], shares[2], shares[3]};
            sum = 1.0;
        }

        float rest = 1.0F - broken;
        float[] out = new float[4];
        for (int i = 0; i < 4; i++) {
            out[i] = (float) (rest * weights[i] / sum);
        }
        // 四档加起来补足剩下的百分之几，避免浮点抖出 0.999
        out[3] += rest - (out[0] + out[1] + out[2] + out[3]);
        return new Chances(broken, out[0], out[1], out[2], out[3]);
    }

    /** 摇一锤。 */
    public static ForgeOutcome roll(RandomSource random, Chances chances) {
        float point = random.nextFloat();
        float acc = chances.broken();
        if (point < acc) {
            return ForgeOutcome.broken;
        }
        acc += chances.damage();
        if (point < acc) {
            return ForgeOutcome.damage;
        }
        acc += chances.hold();
        if (point < acc) {
            return ForgeOutcome.hold;
        }
        acc += chances.success();
        if (point < acc) {
            return ForgeOutcome.success;
        }
        return ForgeOutcome.great;
    }

    // ------------------------------------------------------------------ 一锤的实际结算

    /**
     * 敲一锤的结果。
     *
     * @param outcome      实际判定（可能已被保护 / 唯一词条改写）
     * @param stack        敲完之后砧面上那件东西（{@code empty} 表示碎了）
     * @param enteredInsight 这一锤是否触发了入神
     */
    public record Strike(ForgeOutcome outcome, ItemStack stack, boolean enteredInsight, List<ItemStack> refund) {
        public Strike(ForgeOutcome outcome, ItemStack stack, boolean enteredInsight) {
            this(outcome, stack, enteredInsight, List.of());
        }

        public boolean destroyed() {
            return stack.isEmpty();
        }
    }

    /** 结算一锤：摇结果、套保护与唯一词条、改等级/入神。 */
    public static Strike strike(ItemStack placed, Map<ForgePerk, Float> perks, long now, RandomSource random) {
        int level = FastBlank.level(placed);
        boolean insight = FastBlank.inInsight(placed, now);
        ForgeOutcome outcome = roll(random, chances(level, perks, insight));

        if (outcome == ForgeOutcome.broken) {
            int protect = FastBlank.protect(placed);
            if (protect > 0) {
                // 保护次数顶掉一次破碎
                ItemStack after = placed.copy();
                FastBlank.setProtect(after, protect - 1);
                FastBlank.setLevel(after, Math.max(0, level - 1));
                return finish(after, ForgeOutcome.damage, perks, now, false);
            }
            if (has(perks, ForgePerk.neverBreak)) {
                return finish(placed.copy(), ForgeOutcome.hold, perks, now, true);
            }
            if (has(perks, ForgePerk.firstDamageGreat) && !FastBlank.firstDamageUsed(placed)) {
                ItemStack after = placed.copy();
                FastBlank.setFirstDamageUsed(after);
                FastBlank.setLevel(after, level + 2);
                return finish(after, ForgeOutcome.great, perks, now, true);
            }
            if (has(perks, ForgePerk.breakRefund)) {
                // 零件清单在造胚时就记在 BlankParts 上了，这里原样退回去
                return new Strike(ForgeOutcome.broken, ItemStack.EMPTY, false, FastBlank.parts(placed));
            }
            return new Strike(ForgeOutcome.broken, ItemStack.EMPTY, false);
        }

        ItemStack after = placed.copy();
        switch (outcome) {
            case damage -> FastBlank.setLevel(after, Math.max(0, level - 1));
            case success -> FastBlank.setLevel(after, level + 1);
            case great -> FastBlank.setLevel(after, level + 2);
            default -> {
            }
        }
        return finish(after, outcome, perks, now, true);
    }

    /** 写完等级之后统一处理入神充能。 */
    private static Strike finish(ItemStack after, ForgeOutcome outcome, Map<ForgePerk, Float> perks, long now,
                                 boolean gainCharge) {
        if (has(perks, ForgePerk.noInsight)) {
            FastBlank.setCharge(after, 0);
            FastBlank.setInsightEnd(after, 0L);
            return new Strike(outcome, after, false);
        }

        long end = FastBlank.insightEnd(after);
        if (end > 0L) {
            if (now < end) {
                // 还在入神窗口里：不攒充能，也绝不碎（破碎率已经是 0）
                return new Strike(outcome, after, false);
            }
            // 入神刚结束：收掉状态、按词条返还充能，然后这一锤照常攒充能
            // （以前这里直接 return，导致「结束后的第一锤」白敲，充能不动）
            FastBlank.setInsightEnd(after, 0L);
            FastBlank.setCharge(after, Math.round(perks.getOrDefault(ForgePerk.insightRefund, 0.0F)));
        }

        if (!gainCharge) {
            return new Strike(outcome, after, false);
        }

        int gain = 1 + Math.round(perks.getOrDefault(ForgePerk.insightPerStrike, 0.0F));
        int charge = FastBlank.charge(after) + gain;
        if (charge >= insightMax) {
            FastBlank.setCharge(after, 0);
            FastBlank.setInsightEnd(after, now + insightTicks);
            return new Strike(outcome, after, true);
        }
        FastBlank.setCharge(after, charge);
        return new Strike(outcome, after, false);
    }

    // ------------------------------------------------------------------ 工具方法

    public static float rate(Map<ForgePerk, Float> perks, ForgePerk perk) {
        return perks.getOrDefault(perk, 0.0F) / 100.0F;
    }

    public static float flat(Map<ForgePerk, Float> perks, ForgePerk perk) {
        return perks.getOrDefault(perk, 0.0F) / 100.0F;
    }

    /** 一锤之间的间隔（tick），敲击速度词条越多越快。 */
    public static int cooldown(Map<ForgePerk, Float> perks, boolean insight) {
        float speed = Math.max(0.0F, perks.getOrDefault(ForgePerk.strikeSpeed, 0.0F)) / 100.0F;
        int base = Math.max(4, Math.round(baseCooldown / (1.0F + speed)));
        // 入神期间锤得更快：剩下的冷却砍半（最低 2 tick）
        return insight ? Math.max(2, Math.round(base * 0.5F)) : base;
    }

    public static int cooldown(Map<ForgePerk, Float> perks) {
        return cooldown(perks, false);
    }

    @Nullable
    public static ItemStack toolOf(ItemStack blank) {
        ItemStack tool = FastBlank.resultOf(blank);
        return tool.isEmpty() ? null : tool;
    }
}
