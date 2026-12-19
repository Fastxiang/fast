package com.main.fast.mixin.pawnshop;

import com.main.fast.pawnshop.husbandry.Husbandry;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 当铺里的幼崽不吃饭。
 *
 * <p>原版 {@code Animal#mobInteract} 的幼崽分支：</p>
 * <pre>
 * if (this.isBaby()) {
 *     this.usePlayerItem(player, hand, itemstack);          // 扣食物
 *     this.ageUp(getSpeedUpSecondsWhenFeeding(-i), true);   // 按剩余年龄加速
 *     return InteractionResult.sidedSuccess(this.level().isClientSide);
 * }
 * </pre>
 * <p>当铺里幼崽年龄被 {@code AgeableMobMixin} 固定在 -2，加速秒数算出来是 0，
 * 场面效果是「食物白扣、幼崽不长」。这里在方法入口原样返回幼崽喂食的结果，
 * 但跳过扣食物和 {@code ageUp} —— 幼崽统一等打烊结算长大（{@link Husbandry#settleDay}）。</p>
 */
@Mixin(Animal.class)
public abstract class AnimalMobInteractMixin {

    @Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
    private void fast$husbandryNoBabyFood(Player player, InteractionHand hand,
                                          CallbackInfoReturnable<InteractionResult> cir) {
        Animal self = (Animal) (Object) this;
        if (!Husbandry.isShopLevel(self.level())) {
            return;
        }
        if (!self.isBaby()) {
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        if (!self.isFood(stack)) {
            return;
        }
        cir.setReturnValue(InteractionResult.sidedSuccess(self.level().isClientSide()));
    }
}
