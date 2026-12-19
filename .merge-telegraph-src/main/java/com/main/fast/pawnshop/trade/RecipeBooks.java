package com.main.fast.pawnshop.trade;

import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;

/**
 * 森罗物语「菜谱」物品的薄封装：判断空白、写配方。
 *
 * <p>菜谱本身就是 {@code kaleidoscope_cookery:recipe_item} —— 空白菜谱右键锅会记录食材，
 * 记录过的再右键锅就按记录一键投料。这里跳过「手动记录」，直接把它写成指定的炒锅配方。</p>
 *
 * <p>{@code RecipeItem#setRecipe} / {@code RecipeItem#hasRecipe} 和 {@code RecipeRecord}
 * 都是模组内部 API，走反射调用，免得为它加编译依赖。没装森罗物语时全部安全返回。</p>
 */
public final class RecipeBooks {

    private static final Logger logger = LogUtils.getLogger();
    /** {@code RecipeRecord} 的 type 字段：炒锅。 */
    private static final ResourceLocation potType = new ResourceLocation("kaleidoscope_cookery", "pot");

    private static boolean itemResolved;
    private static Item recipeItem = Items.AIR;
    private static Class<?> recipeItemClass;
    private static Class<?> recordClass;
    private static Constructor<?> recordConstructor;
    private static Method hasRecipe;
    private static Method setRecipe;
    private static Method getRecipe;
    private static Method recordOutput;

    private RecipeBooks() {
    }

    /** 是不是森罗的菜谱物品（空白或有记录都算）。按注册名判断，不依赖缓存和反射。 */
    public static boolean isRecipeItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return key != null
                && "kaleidoscope_cookery".equals(key.getNamespace())
                && "recipe_item".equals(key.getPath());
    }

    /** 是不是可以先写字的空白菜谱。 */
    public static boolean isBlank(ItemStack stack) {
        if (!isRecipeItem(stack)) {
            return false;
        }
        Method method = hasRecipeMethod();
        if (method == null) {
            return false;
        }
        try {
            return !(Boolean) method.invoke(null, stack);
        } catch (Throwable e) {
            return false;
        }
    }

    /**
     * 已经记录过的菜谱对应哪道菜；空白菜谱返回空。
     *
     * <p>用来在目录里把「手上已经有菜谱的菜」顶到最前面 —— 玩家多半是在补料准备做它。</p>
     */
    public static ItemStack outputOf(ItemStack book) {
        if (!isRecipeItem(book)) {
            return ItemStack.EMPTY;
        }
        Method getter = getRecipeMethod();
        Method output = recordOutputMethod();
        if (getter == null || output == null) {
            return ItemStack.EMPTY;
        }
        try {
            Object record = getter.invoke(null, book);
            if (record == null) {
                return ItemStack.EMPTY;
            }
            Object value = output.invoke(record);
            return value instanceof ItemStack stack ? stack : ItemStack.EMPTY;
        } catch (Throwable e) {
            return ItemStack.EMPTY;
        }
    }

    /**
     * 生成一份记录好配方的菜谱。
     *
     * @param output 菜谱对应的最终产物
     * @param picks  投料清单（背包里实际有的那种优先，右键锅会按它扣料）
     * @param flex   是不是 flex 炒锅配方
     */
    public static ItemStack record(ItemStack output, List<ItemStack> picks, boolean flex) {
        Item item = recipeItem();
        if (item == Items.AIR || output == null || output.isEmpty() || picks == null || picks.isEmpty()) {
            return ItemStack.EMPTY;
        }
        Constructor<?> constructor = recordConstructor();
        Method writer = setRecipeMethod();
        if (constructor == null || writer == null) {
            return ItemStack.EMPTY;
        }
        try {
            Object record = constructor.newInstance(List.copyOf(picks), output.copy(), potType, flex);
            ItemStack book = new ItemStack(item);
            writer.invoke(null, book, record);
            return book;
        } catch (Throwable e) {
            logger.warn("[fast] 写炒锅菜谱失败", e);
            return ItemStack.EMPTY;
        }
    }

    private static Item recipeItem() {
        if (!itemResolved) {
            itemResolved = true;
            Item found = BuiltInRegistries.ITEM.get(
                    new ResourceLocation("kaleidoscope_cookery", "recipe_item"));
            recipeItem = found == null ? Items.AIR : found;
        }
        return recipeItem;
    }

    private static Class<?> recipeItemClass() {
        if (recipeItemClass == null) {
            try {
                recipeItemClass = Class.forName(
                        "com.github.ysbbbbbb.kaleidoscopecookery.item.RecipeItem");
            } catch (Throwable ignored) {
                // 没装森罗
            }
        }
        return recipeItemClass;
    }

    private static Method hasRecipeMethod() {
        if (hasRecipe == null) {
            Class<?> owner = recipeItemClass();
            if (owner != null) {
                try {
                    hasRecipe = owner.getMethod("hasRecipe", ItemStack.class);
                } catch (Throwable ignored) {
                    // 换版本方法改名就当作不支持
                }
            }
        }
        return hasRecipe;
    }

    private static Method setRecipeMethod() {
        if (setRecipe == null) {
            Class<?> owner = recipeItemClass();
            Class<?> record = recordClass();
            if (owner != null && record != null) {
                try {
                    setRecipe = owner.getMethod("setRecipe", ItemStack.class, record);
                } catch (Throwable ignored) {
                    // 同上
                }
            }
        }
        return setRecipe;
    }

    private static Class<?> recordClass() {
        if (recordClass == null) {
            try {
                recordClass = Class.forName(
                        "com.github.ysbbbbbb.kaleidoscopecookery.item.RecipeItem$RecipeRecord");
            } catch (Throwable ignored) {
                // 没装森罗
            }
        }
        return recordClass;
    }

    private static Constructor<?> recordConstructor() {
        if (recordConstructor == null) {
            Class<?> record = recordClass();
            if (record != null) {
                try {
                    recordConstructor = record.getDeclaredConstructor(
                            List.class, ItemStack.class, ResourceLocation.class, boolean.class);
                } catch (Throwable ignored) {
                    // 同上
                }
            }
        }
        return recordConstructor;
    }

    private static Method getRecipeMethod() {
        if (getRecipe == null) {
            Class<?> owner = recipeItemClass();
            if (owner != null) {
                try {
                    getRecipe = owner.getMethod("getRecipe", ItemStack.class);
                } catch (Throwable ignored) {
                    // 同上
                }
            }
        }
        return getRecipe;
    }

    private static Method recordOutputMethod() {
        if (recordOutput == null) {
            Class<?> record = recordClass();
            if (record != null) {
                try {
                    recordOutput = record.getMethod("output");
                } catch (Throwable ignored) {
                    // 同上
                }
            }
        }
        return recordOutput;
    }
}
