package com.main.fast.maid.cook;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 森罗物语「炒锅」的薄包装（反射，不加编译依赖）。
 *
 * <p>只碰官方 {@code api.blockentity.IPot} 上那几个方法，和模组自己做菜时走的是同一条路：
 * 放油 {@code onPlaceOil}、投料 {@code addIngredient}、翻炒 {@code onShovelHit}、出锅 {@code takeOutProduct}。
 * 这样音效、粒子、成就、品质评定、载具消耗全部由森罗自己处理，我们只负责「什么时候按哪个」。</p>
 *
 * <p>配方那边读 {@code PotRecipe} / {@code FlexPotRecipe} 的同名访问器
 * （{@code carrier()} / {@code stirFryCount()} / {@code time()}），两者都是 record，字段名一致。</p>
 *
 * <p>没装森罗物语时 {@link #available()} 为 false，全部调用安全返回。</p>
 */
public final class CookeryBridge {

    public static final String MODID = "kaleidoscope_cookery";

    /** 油脂物品标签（森罗 {@code TagMod.OIL}）。 */
    public static final TagKey<Item> OIL = ItemTags.create(new ResourceLocation(MODID, "oil"));
    /** 锅铲标签（森罗 {@code TagMod.KITCHEN_SHOVEL}）。 */
    public static final TagKey<Item> KITCHEN_SHOVEL = ItemTags.create(new ResourceLocation(MODID, "kitchen_shovel"));

    /** 与 {@code IPot} 的状态常量对齐。 */
    public static final int PUT_INGREDIENT = 0;
    public static final int COOKING = 1;
    public static final int FINISHED = 2;
    public static final int BURNT = 3;

    /** 炒锅方块状态里的「有油」标记。 */
    private static final String HAS_OIL_PROPERTY = "has_oil";

    private static final Map<Class<?>, PotMethods> potCache = new HashMap<>();
    private static final Map<Class<?>, RecipeMethods> recipeCache = new HashMap<>();

    private static boolean shovelResolved;
    private static Item shovelItem = net.minecraft.world.item.Items.AIR;

    private CookeryBridge() {
    }

    /**
     * 一把「空锅铲」。
     *
     * <p>森罗的出锅/翻炒在物品层只是拿锅铲当交互媒介：{@code PotBlockEntity#takeOutWithoutCarrier}
     * 只判 {@code stack.is(TagMod.KITCHEN_SHOVEL)}，{@code onShovelHit} 连判都不判，
     * 真正拦人的是玩家侧的 {@code KitchenShovelItem#onItemUseFirst}（要求<b>蹲下</b>再取）。
     * 女仆不是 Player，复现不了「蹲下右键」，也不该因为背包里没铲子就整锅菜拿不出来，
     * 所以没铲子时借这一把调接口 —— 不消耗、不进背包，纯粹当工具栈传参。</p>
     */
    public static ItemStack virtualShovel() {
        if (!shovelResolved) {
            shovelResolved = true;
            Item found = net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .get(new ResourceLocation(MODID, "kitchen_shovel"));
            shovelItem = found == null ? net.minecraft.world.item.Items.AIR : found;
        }
        return shovelItem == net.minecraft.world.item.Items.AIR
                ? ItemStack.EMPTY
                : new ItemStack(shovelItem);
    }

    public static boolean available() {
        return ModList.get().isLoaded(MODID);
    }

    /** 炒锅方块实体包一层；不是炒锅返回 null。 */
    public static Pot pot(BlockEntity entity) {
        if (entity == null) {
            return null;
        }
        PotMethods methods = potCache.computeIfAbsent(entity.getClass(), PotMethods::resolve);
        return methods == null ? null : new Pot(entity, methods);
    }

    /** 糖/锅有没有油。找不到这个属性（不是炒锅）返回 null。 */
    public static BooleanProperty hasOilProperty(BlockState state) {
        if (state == null) {
            return null;
        }
        for (Property<?> property : state.getProperties()) {
            if (HAS_OIL_PROPERTY.equals(property.getName()) && property instanceof BooleanProperty oil) {
                return oil;
            }
        }
        return null;
    }

    /** 读配方里的载具 / 烹饪时间 / 翻炒次数；读不到返回 null（当普通炒锅配方兜底）。 */
    public static RecipeInfo info(Recipe<?> recipe) {
        if (recipe == null) {
            return null;
        }
        RecipeMethods methods = recipeCache.computeIfAbsent(recipe.getClass(), RecipeMethods::resolve);
        return methods == null ? null : methods.read(recipe);
    }

    /** 炒锅上的一层操作，全部转成反射调用。 */
    public static final class Pot {

        private final BlockEntity entity;
        private final PotMethods methods;

        private Pot(BlockEntity entity, PotMethods methods) {
            this.entity = entity;
            this.methods = methods;
        }

        public BlockEntity entity() {
            return this.entity;
        }

        public boolean hasHeatSource(Level level) {
            return this.methods.hasHeatSource(this.entity, level);
        }

        public int status() {
            return this.methods.status(this.entity);
        }

        /** 锅里已经投进去的料（回读用，用来判断还差哪几样）。 */
        public List<ItemStack> inputs() {
            return this.methods.inputs(this.entity);
        }

        public boolean placeOil(Level level, LivingEntity user, ItemStack stack) {
            return this.methods.placeOil(this.entity, level, user, stack);
        }

        public boolean addIngredient(Level level, LivingEntity user, ItemStack stack) {
            return this.methods.addIngredient(this.entity, level, user, stack);
        }

        public void shovelHit(Level level, LivingEntity user, ItemStack stack) {
            this.methods.shovelHit(this.entity, level, user, stack);
        }

        public boolean takeOutProduct(Level level, LivingEntity user, ItemStack stack) {
            return this.methods.takeOutProduct(this.entity, level, user, stack);
        }
    }

    /** 配方的载具（空 = 不需要碗，出锅用锅铲）。 */
    public record RecipeInfo(Ingredient carrier, int time, int stirFry) {
        public boolean needsCarrier() {
            return this.carrier != null && !this.carrier.isEmpty();
        }
    }

    // ---------------- 反射细节 ----------------

    private record PotMethods(Method hasHeatSource, Method status, Method inputs,
                              Method placeOil, Method addIngredient, Method shovelHit, Method takeOutProduct) {

        static PotMethods resolve(Class<?> type) {
            // 只认炒锅方块实体本身，别的厨房设备（汤锅、蒸笼、砧板）一律不接
            if (!type.getName().endsWith("PotBlockEntity")) {
                return null;
            }
            try {
                return new PotMethods(
                        type.getMethod("hasHeatSource", Level.class),
                        type.getMethod("getStatus"),
                        type.getMethod("getInputs"),
                        type.getMethod("onPlaceOil", Level.class, LivingEntity.class, ItemStack.class),
                        type.getMethod("addIngredient", Level.class, LivingEntity.class, ItemStack.class),
                        type.getMethod("onShovelHit", Level.class, LivingEntity.class, ItemStack.class),
                        type.getMethod("takeOutProduct", Level.class, LivingEntity.class, ItemStack.class)
                );
            } catch (Throwable ignored) {
                // 换版本方法改名就当作不支持
                return null;
            }
        }

        boolean hasHeatSource(BlockEntity entity, Level level) {
            try {
                return (Boolean) this.hasHeatSource.invoke(entity, level);
            } catch (Throwable ignored) {
                return false;
            }
        }

        int status(BlockEntity entity) {
            try {
                return (Integer) this.status.invoke(entity);
            } catch (Throwable ignored) {
                return PUT_INGREDIENT;
            }
        }

        @SuppressWarnings("unchecked")
        List<ItemStack> inputs(BlockEntity entity) {
            try {
                return (List<ItemStack>) this.inputs.invoke(entity);
            } catch (Throwable ignored) {
                return List.of();
            }
        }

        boolean placeOil(BlockEntity entity, Level level, LivingEntity user, ItemStack stack) {
            try {
                return (Boolean) this.placeOil.invoke(entity, level, user, stack);
            } catch (Throwable ignored) {
                return false;
            }
        }

        boolean addIngredient(BlockEntity entity, Level level, LivingEntity user, ItemStack stack) {
            try {
                return (Boolean) this.addIngredient.invoke(entity, level, user, stack);
            } catch (Throwable ignored) {
                return false;
            }
        }

        void shovelHit(BlockEntity entity, Level level, LivingEntity user, ItemStack stack) {
            try {
                this.shovelHit.invoke(entity, level, user, stack);
            } catch (Throwable ignored) {
                // 翻炒失败不影响后续
            }
        }

        boolean takeOutProduct(BlockEntity entity, Level level, LivingEntity user, ItemStack stack) {
            try {
                return (Boolean) this.takeOutProduct.invoke(entity, level, user, stack);
            } catch (Throwable ignored) {
                return false;
            }
        }
    }

    private record RecipeMethods(Method carrier, Method time, Method stirFry) {

        static RecipeMethods resolve(Class<?> type) {
            try {
                return new RecipeMethods(
                        type.getMethod("carrier"),
                        type.getMethod("time"),
                        type.getMethod("stirFryCount")
                );
            } catch (Throwable ignored) {
                return null;
            }
        }

        RecipeInfo read(Recipe<?> recipe) {
            try {
                Ingredient carrier = (Ingredient) this.carrier.invoke(recipe);
                return new RecipeInfo(carrier, (Integer) this.time.invoke(recipe), (Integer) this.stirFry.invoke(recipe));
            } catch (Throwable ignored) {
                return null;
            }
        }
    }
}
