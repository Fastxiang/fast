package com.main.fast.pawnshop.trade;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.HashSet;
import java.util.Set;

/**
 * 森罗物语「炒锅」配方判定（反射，不加编译依赖）。
 *
 * <p>判据和森罗自己做菜时一致：{@code PotBlockEntity#startCooking} 直接读
 * {@code ModRecipes.POT_RECIPE} / {@code FLEX_POT_RECIPE} 再交给
 * {@code RecipeManager#getRecipeFor(type, ...)}。这里反射拿同一批 {@link RecipeType} 实例，
 * 直接比较引用，不经过 {@code BuiltInRegistries.RECIPE_TYPE} 的 key 查找。</p>
 *
 * <p>汤锅（stockpot）不算炒锅：它除了食材还要汤底，是另一个字段。磨、砧板、蒸笼、茶壶、
 * 晾晒架、米饭碗也都在同一个包里，用包名前缀匹配会把石墨这类配方一起收进来，所以只认
 * 两个实现类名。</p>
 */
public final class PotRecipes {

    /** 森罗物语的配方类包名。 */
    private static final String cookingPackage = "com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.";

    /** 炒锅的两个实现类（普通 + flex）。 */
    private static final Set<String> potClasses = Set.of(
            cookingPackage + "PotRecipe",
            cookingPackage + "FlexPotRecipe"
    );

    /** 反射失败时按注册表 key 兜底。 */
    private static final Set<String> potKeys = Set.of(
            "kaleidoscope_cookery:pot",
            "kaleidoscope_cookery:flex_pot"
    );

    /** 森罗 {@code ModRecipes} 里的两个静态字段。 */
    private static final String[] potFields = {
            "POT_RECIPE", "FLEX_POT_RECIPE"
    };

    private static Set<RecipeType<?>> potTypes;
    private static RecipeType<?> flexPotType;
    private static boolean flexResolved;

    private PotRecipes() {
    }

    /** 是不是炒锅配方（普通或 flex）。 */
    public static boolean isPot(Recipe<?> recipe) {
        if (recipe == null) {
            return false;
        }
        if (types().contains(recipe.getType())) {
            return true;
        }
        if (potClasses.contains(recipe.getClass().getName())) {
            return true;
        }
        ResourceLocation key = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
        return key != null && potKeys.contains(key.toString());
    }

    /** 是不是 flex 炒锅配方 —— 写菜谱时要记进 {@code RecipeRecord#flexRecipe}。 */
    public static boolean isFlex(Recipe<?> recipe) {
        if (recipe == null) {
            return false;
        }
        RecipeType<?> flex = flexType();
        if (flex != null && recipe.getType() == flex) {
            return true;
        }
        return recipe.getClass().getName().endsWith("FlexPotRecipe");
    }

    /** 反射拿到的锅配方类型（普通 + flex）。 */
    public static Set<RecipeType<?>> types() {
        if (potTypes != null) {
            return potTypes;
        }
        Set<RecipeType<?>> found = new HashSet<>();
        Class<?> modRecipes = modRecipesClass();
        if (modRecipes != null) {
            for (String name : potFields) {
                Object value = fieldValue(modRecipes, name);
                if (value instanceof RecipeType<?> type) {
                    found.add(type);
                }
            }
        }
        potTypes = found;
        return found;
    }

    private static Class<?> modRecipesClass() {
        try {
            return Class.forName("com.github.ysbbbbbb.kaleidoscopecookery.init.ModRecipes");
        } catch (Throwable ignored) {
            // 没装森罗物语
            return null;
        }
    }

    private static Object fieldValue(Class<?> owner, String name) {
        try {
            java.lang.reflect.Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(null);
        } catch (Throwable ignored) {
            // 换版本字段改名就跳过
            return null;
        }
    }

    /** flex 锅的配方类型实例，反射失败返回 null。 */
    private static RecipeType<?> flexType() {
        if (flexResolved) {
            return flexPotType;
        }
        flexResolved = true;
        Class<?> modRecipes = modRecipesClass();
        if (modRecipes != null) {
            Object value = fieldValue(modRecipes, "FLEX_POT_RECIPE");
            if (value instanceof RecipeType<?> type) {
                flexPotType = type;
            }
        }
        return flexPotType;
    }
}
