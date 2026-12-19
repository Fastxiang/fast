package com.main.fast.mixin.create;

import com.main.fast.pawnshop.junk.create.JunkCreateBridge;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 动力锯在 {@code SawBlockEntity#applyRecipe()} 里直接调 {@code CuttingRecipe#rollResults()}，
 * 不经过 {@code RecipeApplier}，所以单独在这里把方块实体所在的 Level 交给
 * {@link JunkCreateBridge}，保证随机源是本维度的 {@code ServerLevel.random}。
 */
@Mixin(targets = "com.simibubi.create.content.kinetics.saw.SawBlockEntity", remap = false)
public abstract class CreateSawBlockEntityMixin {

    @Inject(method = "applyRecipe", at = @At("HEAD"), remap = false)
    private void fast$captureLevel(CallbackInfo ci) {
        JunkCreateBridge.accept(((BlockEntity) (Object) this).getLevel(), ItemStack.EMPTY);
    }

    @Inject(method = "applyRecipe", at = @At("RETURN"), remap = false)
    private void fast$clearLevel(CallbackInfo ci) {
        JunkCreateBridge.clear();
    }
}
