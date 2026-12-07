package com.main.fast.tconstruct.api;

import com.main.fast.registry.FastItems;
import com.main.fast.tconstruct.BlankItem;
import com.main.fast.tconstruct.forge.Forge;
import com.main.fast.tconstruct.forge.ForgePerk;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.nbt.ToolStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 胚的数据层：胚里那件成品、锻造等级、入神充能、保护次数。
 *
 * <p>NBT：</p>
 * <ul>
 *   <li>{@code BlankResult} —— 成型后要吐出来的那件工具（完整 NBT，材质/属性/名字都在里面）；</li>
 *   <li>{@code ForgeLevel} —— 锻造等级（+N），决定破碎率；</li>
 *   <li>{@code InsightCharge} —— 入神充能 0~10，满 10 由下一锤进状态；</li>
 *   <li>{@code InsightEnd} —— 入神结束的 gameTime，0 表示不在入神；</li>
 *   <li>{@code Protect} —— 还能顶掉几次破碎；</li>
 *   <li>{@code FirstDamageUsed} —— 「第一次损坏改成大成功」用过没有；</li>
 *   <li>{@code ForgeStrikes} —— 累计敲了多少锤（只给 tooltip 看）。</li>
 * </ul>
 *
 * <p>概率与词条在 {@link Forge}，对外注册口在 {@code FastForge}。</p>
 */
public final class FastBlank {

    private static final String resultKey = "BlankResult";
    private static final String levelKey = "ForgeLevel";
    private static final String chargeKey = "InsightCharge";
    private static final String insightEndKey = "InsightEnd";
    private static final String protectKey = "Protect";
    private static final String firstDamageKey = "FirstDamageUsed";
    private static final String strikesKey = "ForgeStrikes";
    private static final String partsKey = "BlankParts";

    /**
     * 锻造等级在成品上落成的匠魂词条：{@code fast:forge_level}，level = 锻造等级。
     * 数据侧（{@code tinkering/modifiers/forge_level.json}）用 {@code stat_boost} 每级给
     * {@code tconstruct:attack_damage} 乘 5%，所以这里只管把等级打上去，伤害由匠魂自己算。
     */
    public static final ModifierId forgeLevelModifier =
            new ModifierId(new ResourceLocation("fast", "forge_level"));

    /** 材料词条里的「成型后 +?近战 / +?% 近战」，落成这条 modifier（同样只改武器攻击力）。 */
    public static final ModifierId forgeAttackModifier =
            new ModifierId(new ResourceLocation("fast", "forge_attack"));

    private static final Map<String, Predicate<ItemStack>> extraBlankable = new LinkedHashMap<>();

    private FastBlank() {
    }

    // ------------------------------------------------------------------ 造胚 / 读胚

    /** 把一件成品工具包成胚。成品为空时返回空。 */
    public static ItemStack create(ItemStack result) {
        return create(result, List.of());
    }

    /**
     * 把成品包成胚，并把这一炉投进去的零件记在 {@code BlankParts} 上，
     * 好让「损坏返还全部材料」那类词条真的能还东西。
     */
    public static ItemStack create(ItemStack result, List<ItemStack> parts) {
        if (result.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack blank = new ItemStack(FastItems.BLANK.get());
        CompoundTag tag = blank.getOrCreateTag();
        tag.put(resultKey, result.copy().save(new CompoundTag()));
        tag.putInt(levelKey, 0);
        tag.putInt(chargeKey, 0);
        tag.putInt(protectKey, Math.round(Forge.marksOf(result).getOrDefault(ForgePerk.protect, 0.0F)));
        tag.putInt(strikesKey, 0);

        ListTag stored = new ListTag();
        for (ItemStack part : parts) {
            if (!part.isEmpty()) {
                stored.add(part.copy().save(new CompoundTag()));
            }
        }
        if (!stored.isEmpty()) {
            tag.put(partsKey, stored);
        }
        return blank;
    }

    /** 造这颗胚时投进去的零件（没记就是空表）。 */
    public static List<ItemStack> parts(ItemStack blank) {
        CompoundTag tag = blank.getTag();
        if (tag == null || !tag.contains(partsKey, Tag.TAG_LIST)) {
            return List.of();
        }
        ListTag stored = tag.getList(partsKey, Tag.TAG_COMPOUND);
        List<ItemStack> parts = new ArrayList<>(stored.size());
        for (int i = 0; i < stored.size(); i++) {
            ItemStack part = ItemStack.of(stored.getCompound(i));
            if (!part.isEmpty()) {
                parts.add(part);
            }
        }
        return parts;
    }

    public static boolean isBlank(ItemStack stack) {
        return stack.getItem() instanceof BlankItem;
    }

    /** 胚将来要变成的那件工具；不是胚 / 数据损坏时返回空。 */
    public static ItemStack resultOf(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(resultKey, Tag.TAG_COMPOUND)) {
            return ItemStack.EMPTY;
        }
        return ItemStack.of(tag.getCompound(resultKey));
    }

    // ------------------------------------------------------------------ 胚化哪些产出

    /** 这件产出要不要变成胚：默认只认匠魂工具，别的一律放过。 */
    public static boolean shouldBlank(ItemStack result) {
        if (result.isEmpty() || isBlank(result)) {
            return false;
        }
        for (Predicate<ItemStack> predicate : extraBlankable.values()) {
            if (predicate.test(result)) {
                return true;
            }
        }
        return result.getItem() instanceof IModifiable;
    }

    /** 除了匠魂工具之外还想胚化的产出（例如别家模组的自造工具）。 */
    public static void registerBlankable(String id, Predicate<ItemStack> predicate) {
        extraBlankable.put(id, predicate);
    }

    // ------------------------------------------------------------------ 锻造状态

    public static int level(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : tag.getInt(levelKey);
    }

    public static void setLevel(ItemStack stack, int value) {
        stack.getOrCreateTag().putInt(levelKey, Math.max(0, value));
    }

    public static int charge(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : tag.getInt(chargeKey);
    }

    public static void setCharge(ItemStack stack, int value) {
        stack.getOrCreateTag().putInt(chargeKey, Math.max(0, value));
    }

    public static long insightEnd(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0L : tag.getLong(insightEndKey);
    }

    public static void setInsightEnd(ItemStack stack, long value) {
        stack.getOrCreateTag().putLong(insightEndKey, Math.max(0L, value));
    }

    public static boolean inInsight(ItemStack stack, long now) {
        long end = insightEnd(stack);
        return end > 0L && now < end;
    }

    public static int protect(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : tag.getInt(protectKey);
    }

    public static void setProtect(ItemStack stack, int value) {
        stack.getOrCreateTag().putInt(protectKey, Math.max(0, value));
    }

    public static void addProtect(ItemStack stack, int value) {
        setProtect(stack, protect(stack) + value);
    }

    public static boolean firstDamageUsed(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.getBoolean(firstDamageKey);
    }

    public static void setFirstDamageUsed(ItemStack stack) {
        stack.getOrCreateTag().putBoolean(firstDamageKey, true);
    }

    public static int strikes(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : tag.getInt(strikesKey);
    }

    public static void addStrike(ItemStack stack) {
        stack.getOrCreateTag().putInt(strikesKey, strikes(stack) + 1);
    }

    // ------------------------------------------------------------------ 成型

    /**
     * 成型：把胚换成成品。
     *
     * <p>锻造等级落成匠魂自己的词条 {@code fast:forge_level}（等级 = 锻造值），效果由数据侧的
     * {@code stat_boost} 算 —— 每级给 {@code tconstruct:attack_damage} 乘 5%，
     * 所以「50 攻 13 级 = 50 × (1 + 0.65)」这种口子直接走匠魂属性，不用我们再补伤害。</p>
     *
     * <p>{@code ForgeFlat} / {@code ForgePercent} 只剩材料词条自带的负面（成型后 +? 近战），
     * 由 {@code FastForge.Combat} 在伤害结算时补。</p>
     */
    public static ItemStack form(ServerPlayer player, ItemStack blank) {
        ItemStack result = resultOf(blank);
        if (result.isEmpty()) {
            return ItemStack.EMPTY;
        }

        Map<ForgePerk, Float> perks = Forge.marksOf(result);
        int level = level(blank);

        ToolStack tool = ToolStack.from(result);
        if (tool != null) {
            boolean changed = false;
            // 等级落成匠魂自己的词条：显示「锻造等级 +N」，每级 +5% 武器本身攻击力
            if (level > 0) {
                tool.addModifier(forgeLevelModifier, level);
                changed = true;
            }
            // 材料词条的成型加成同样只改武器攻击力，走另一条 modifier
            float flat = perks.getOrDefault(ForgePerk.formedAttackFlat, 0.0F);
            float percent = perks.getOrDefault(ForgePerk.formedAttackPercent, 0.0F);
            if (flat != 0.0F || percent != 0.0F) {
                tool.addModifier(forgeAttackModifier, 1);
                changed = true;
            }
            if (changed) {
                result = tool.updateStack(result);
            }
        }

        // 成品也记住自己锻到几级，物品名后面那个 +N 读的就是它
        result.getOrCreateTag().putInt(levelKey, level);
        return result;
    }

}
