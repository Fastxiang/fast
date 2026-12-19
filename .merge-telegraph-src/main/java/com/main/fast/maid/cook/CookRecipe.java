package com.main.fast.maid.cook;

import com.main.fast.pawnshop.trade.PotRecipes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * 女仆手上那张「菜谱」解出来的做菜计划。
 *
 * <p>菜谱就是森罗的 {@code kaleidoscope_cookery:recipe_item}：右键锅能记录，记录过再右键就一键投料。
 * 它把投料清单直接写在 NBT 里（{@code RecipeRecord}/{@code input}），所以我们不用猜玩家想做什么，
 * 按 <b>菜谱记的那几样</b> 取料就行 —— 和玩家自己拿菜谱右键锅完全一致。</p>
 *
 * <p>载具（碗/盘）、烹饪时间、翻炒次数在菜谱里没有，要回查配方本体；查不到（比如 KubeJS 改过配方）
 * 就按「空手出锅 + 200 tick + 3 次翻炒」兜底，宁可多翻两下也不出「可疑炒菜」。</p>
 */
public record CookRecipe(List<ItemStack> inputs, ItemStack output, Ingredient carrier, int time, int stirFry) {

    private static final String RECORD_TAG = "RecipeRecord";
    private static final String INPUT_TAG = "input";
    private static final String OUTPUT_TAG = "output";
    private static final String TYPE_TAG = "type";
    private static final String POT_TYPE = "kaleidoscope_cookery:pot";

    /** 兜底参数：查不到配方本体时用。 */
    private static final int FALLBACK_TIME = 200;
    private static final int FALLBACK_STIR_FRY = 3;

    public boolean needsCarrier() {
        return this.carrier != null && !this.carrier.isEmpty();
    }

    /**
     * 这个物品能不能放进菜谱格。
     *
     * <p>只认「记录过、而且记的是炒锅」的菜谱 —— 空白菜谱和汤锅菜谱放进来女仆也没法做，
     * 不如挡在格外面。</p>
     */
    public static boolean isPotBook(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasTag()) {
            return false;
        }
        CompoundTag root = stack.getTagElement(RECORD_TAG);
        return root != null && POT_TYPE.equals(root.getString(TYPE_TAG));
    }

    /** 只读菜谱里记的产物（界面刷新用，不查配方表）。 */
    public static ItemStack outputOf(ItemStack book) {
        if (!isPotBook(book)) {
            return ItemStack.EMPTY;
        }
        CompoundTag root = book.getTagElement(RECORD_TAG);
        return root == null ? ItemStack.EMPTY : ItemStack.of(root.getCompound(OUTPUT_TAG));
    }

    /** 读菜谱物品，解出做菜计划；不是炒锅菜谱返回 null。 */
    public static CookRecipe read(Level level, ItemStack book) {
        if (!isPotBook(book)) {
            return null;
        }
        CompoundTag root = book.getTagElement(RECORD_TAG);
        if (root == null) {
            return null;
        }
        ListTag list = root.getList(INPUT_TAG, Tag.TAG_COMPOUND);
        List<ItemStack> inputs = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            ItemStack stack = ItemStack.of(list.getCompound(i));
            if (!stack.isEmpty()) {
                inputs.add(stack);
            }
        }
        if (inputs.isEmpty()) {
            return null;
        }
        ItemStack output = ItemStack.of(root.getCompound(OUTPUT_TAG));

        Ingredient carrier = Ingredient.EMPTY;
        int time = FALLBACK_TIME;
        int stirFry = FALLBACK_STIR_FRY;
        CookeryBridge.RecipeInfo info = CookeryBridge.info(findRecipe(level, inputs));
        if (info != null) {
            carrier = info.carrier() == null ? Ingredient.EMPTY : info.carrier();
            time = Math.max(info.time(), 1);
            stirFry = Math.max(info.stirFry(), 0);
        }
        return new CookRecipe(List.copyOf(inputs), output, carrier, time, stirFry);
    }

    /** 拿菜谱记的料回查炒锅配方本体，只为读载具/时间/翻炒次数。 */
    private static Recipe<?> findRecipe(Level level, List<ItemStack> inputs) {
        if (level == null || level.isClientSide) {
            return null;
        }
        SimpleContainer container = new SimpleContainer(9);
        int size = Math.min(inputs.size(), 9);
        for (int i = 0; i < size; i++) {
            container.setItem(i, inputs.get(i));
        }
        for (Recipe<?> recipe : level.getRecipeManager().getRecipes()) {
            if (!PotRecipes.isPot(recipe)) {
                continue;
            }
            if (matches(recipe, container, level)) {
                return recipe;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static boolean matches(Recipe<?> recipe, SimpleContainer container, Level level) {
        return ((Recipe<SimpleContainer>) recipe).matches(container, level);
    }

    /** 锅里还差哪几样（按物品计数扣掉已经投进去的）。 */
    public List<ItemStack> remaining(List<ItemStack> inPot) {
        List<ItemStack> left = new ArrayList<>();
        List<ItemStack> cooked = new ArrayList<>();
        for (ItemStack stack : inPot) {
            if (!stack.isEmpty()) {
                cooked.add(stack);
            }
        }
        for (ItemStack need : this.inputs) {
            boolean used = false;
            for (int i = 0; i < cooked.size(); i++) {
                ItemStack have = cooked.get(i);
                if (have.is(need.getItem()) && have.getCount() > 0) {
                    cooked.set(i, have.copyWithCount(have.getCount() - 1));
                    used = true;
                    break;
                }
            }
            if (!used) {
                left.add(need);
            }
        }
        return left;
    }
}
