package com.main.fast.mixin.create;

import com.main.fast.pawnshop.junk.create.JunkCreateBridge;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * 鼓风机水洗走 {@code RecipeApplier.applyRecipeOn(Level, ItemStack, Recipe, boolean)}，
 * 这里把 Level 交给 {@link JunkCreateBridge}，让 {@code rollResults(...)} 能拿到
 * 服务端本维度的 {@code ServerLevel.random}，不再退回主世界随机源。
 *
 * <p>Create 未安装时目标类不会加载，mixin 也就不会应用。</p>
 */
@Mixin(targets = "com.simibubi.create.foundation.recipe.RecipeApplier", remap = false)
public class CreateRecipeApplierMixin {

    private static final String APPLY =
            "applyRecipeOn(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;"
                    + "Lnet/minecraft/world/item/crafting/Recipe;Z)Ljava/util/List;";

    @Inject(method = APPLY, at = @At("HEAD"), remap = false)
    private static void fast$captureLevel(Level level, ItemStack stack, Recipe<?> recipe, boolean maxOne,
                                          CallbackInfoReturnable<List<ItemStack>> cir) {
        JunkCreateBridge.accept(level, stack);
    }

    @Inject(method = APPLY, at = @At("RETURN"), remap = false)
    private static void fast$clearLevel(Level level, ItemStack stack, Recipe<?> recipe, boolean maxOne,
                                        CallbackInfoReturnable<List<ItemStack>> cir) {
        JunkCreateBridge.clear();
    }
}
