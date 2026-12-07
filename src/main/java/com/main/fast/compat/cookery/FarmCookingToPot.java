package com.main.fast.compat.cookery;

import com.main.fast.Fast;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Unit;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

/**
 * 把农夫乐事烹饪锅（{@code farmersdelight:cooking}）的配方换成森罗物语炒锅（{@code kaleidoscope_cookery:pot}）的配方。
 *
 * <p>只在服务端做：RecipeManager 重载完成后，把每条 cooking 配方按同 id 重新构造成一条
 * {@code PotRecipe}，整表 {@code replaceRecipes}。服务端随后会把整份配方表通过
 * {@code ClientboundUpdateRecipesPacket} 同步给客户端，所以 JEI / REI / EMI 的显示自动跟着变，
 * 农夫烹饪锅因为一条 cooking 配方都不剩，自然做不了菜。</p>
 *
 * <p>森罗的类没有加编译依赖，按本项目对第三方模组的惯例走反射；
 * 只用到 PotRecipe 的公开构造器和农夫配方的两个 getter，都是稳定 API。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class FarmCookingToPot {

    private static final Logger logger = LogUtils.getLogger();

    private static final ResourceLocation cookingTypeId = new ResourceLocation("farmersdelight", "cooking");
    private static final ResourceLocation potTypeId = new ResourceLocation("kaleidoscope_cookery", "pot");

    /** 炒锅配方的翻炒次数，与森罗自带配方保持一致。 */
    private static final int stirFryCount = 3;

    private static Constructor<?> potConstructor;
    private static boolean potConstructorResolved;
    private static Method cookTimeGetter;
    private static boolean cookTimeGetterResolved;
    private static Method outputContainerGetter;
    private static boolean outputContainerGetterResolved;

    private FarmCookingToPot() {
    }

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        if (!ModList.get().isLoaded("farmersdelight") || !ModList.get().isLoaded("kaleidoscope_cookery")) {
            return;
        }
        event.addListener(new PotRecipeReloadListener(event.getServerResources()));
    }

    private static final class PotRecipeReloadListener implements PreparableReloadListener {

        private final ReloadableServerResources resources;

        private PotRecipeReloadListener(ReloadableServerResources resources) {
            this.resources = resources;
        }

        @Override
        public CompletableFuture<Void> reload(PreparationBarrier barrier, ResourceManager resourceManager,
                                              ProfilerFiller preparationsProfiler, ProfilerFiller reloadProfiler,
                                              Executor backgroundExecutor, Executor gameExecutor) {
            // Forge 的监听器排在原版之后，等所有 prepare 完成再动 RecipeManager，此时配方已解析好。
            return barrier.wait(Unit.INSTANCE)
                    .thenRunAsync(() -> convert(this.resources.getRecipeManager()), gameExecutor);
        }
    }

    private static void convert(RecipeManager manager) {
        Constructor<?> constructor = potConstructor();
        if (constructor == null) {
            return;
        }

        List<Recipe<?>> recipes = new ArrayList<>();
        int converted = 0;
        int failed = 0;

        for (Recipe<?> recipe : manager.getRecipes()) {
            if (!isFarmCooking(recipe)) {
                recipes.add(recipe);
                continue;
            }
            Recipe<?> potRecipe = toPotRecipe(recipe, constructor);
            if (potRecipe == null) {
                failed++;
                recipes.add(recipe);
                continue;
            }
            recipes.add(potRecipe);
            converted++;
        }

        if (converted == 0) {
            if (failed > 0) {
                logger.warn("[fast] 农夫乐事烹饪配方转换失败 {} 条，保持原样", failed);
            }
            return;
        }

        manager.replaceRecipes(recipes);
        logger.info("[fast] 农夫乐事烹饪配方已转为森罗炒锅配方：{} 条（失败 {} 条）", converted, failed);
    }

    private static boolean isFarmCooking(Recipe<?> recipe) {
        ResourceLocation typeId = ForgeRegistries.RECIPE_TYPES.getKey(recipe.getType());
        return cookingTypeId.equals(typeId);
    }

    private static Recipe<?> toPotRecipe(Recipe<?> recipe, Constructor<?> constructor) {
        try {
            int time = cookTime(recipe);
            ItemStack container = outputContainer(recipe);
            Ingredient carrier = container.isEmpty() ? Ingredient.EMPTY : Ingredient.of(container);
            ItemStack result = recipe.getResultItem(RegistryAccess.EMPTY);
            List<Ingredient> ingredients = new ArrayList<>(recipe.getIngredients());
            Object pot = constructor.newInstance(recipe.getId(), time, stirFryCount, carrier, ingredients, result);
            return (Recipe<?>) pot;
        } catch (Throwable throwable) {
            logger.warn("[fast] 转换配方 {} 失败：{}", recipe.getId(), throwable.toString());
            return null;
        }
    }

    /** 农夫配方的烹饪时间；取不到时按农夫默认的 200 tick。 */
    private static int cookTime(Recipe<?> recipe) {
        if (!cookTimeGetterResolved) {
            cookTimeGetterResolved = true;
            try {
                cookTimeGetter = recipe.getClass().getMethod("getCookTime");
            } catch (NoSuchMethodException ignored) {
                cookTimeGetter = null;
            }
        }
        if (cookTimeGetter == null) {
            return 200;
        }
        try {
            Object value = cookTimeGetter.invoke(recipe);
            if (value instanceof Integer ticks && ticks > 0) {
                return ticks;
            }
        } catch (Throwable ignored) {
        }
        return 200;
    }

    /** 农夫配方指定的盛装容器（汤类的碗、填馅南瓜的南瓜）；没有则返回空栈。 */
    private static ItemStack outputContainer(Recipe<?> recipe) {
        if (!outputContainerGetterResolved) {
            outputContainerGetterResolved = true;
            try {
                outputContainerGetter = recipe.getClass().getMethod("getOutputContainer");
            } catch (NoSuchMethodException ignored) {
                outputContainerGetter = null;
            }
        }
        if (outputContainerGetter == null) {
            return ItemStack.EMPTY;
        }
        try {
            Object value = outputContainerGetter.invoke(recipe);
            if (value instanceof ItemStack stack) {
                return stack;
            }
        } catch (Throwable ignored) {
        }
        return ItemStack.EMPTY;
    }

    private static Constructor<?> potConstructor() {
        if (!potConstructorResolved) {
            potConstructorResolved = true;
            try {
                Class<?> potRecipe = Class.forName("com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.PotRecipe");
                potConstructor = potRecipe.getConstructor(
                        ResourceLocation.class, int.class, int.class, Ingredient.class, List.class, ItemStack.class);
            } catch (Throwable throwable) {
                logger.warn("[fast] 找不到森罗炒锅配方类，跳过烹饪配方转换：{}", throwable.toString());
                potConstructor = null;
            }
        }
        return potConstructor;
    }
}
