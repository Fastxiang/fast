package com.main.fast.pawnshop.junk.create;

import com.main.fast.Fast;
import com.simibubi.create.content.processing.recipe.ProcessingRecipeSerializer;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 旧货机械处理的配方序列化器注册（原型）。
 *
 * <p>只注册 serializer，不新建 RecipeType：子类沿用 Create 内置的 SPLASHING / CUTTING，
 * 机器才会按内置类型查到这些配方。</p>
 */
public final class JunkCreateRecipes {

    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, Fast.MODID);

    public static final RegistryObject<RecipeSerializer<?>> JUNK_SPLASHING =
            SERIALIZERS.register("junk_splashing",
                    () -> new ProcessingRecipeSerializer<JunkSplashingRecipe>(JunkSplashingRecipe::new));

    public static final RegistryObject<RecipeSerializer<?>> JUNK_CUTTING =
            SERIALIZERS.register("junk_cutting",
                    () -> new ProcessingRecipeSerializer<JunkCuttingRecipe>(JunkCuttingRecipe::new));

    private JunkCreateRecipes() {
    }

    public static void register(IEventBus bus) {
        SERIALIZERS.register(bus);
    }
}
