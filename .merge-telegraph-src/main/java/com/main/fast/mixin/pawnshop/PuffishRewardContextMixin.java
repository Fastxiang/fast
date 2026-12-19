package com.main.fast.mixin.pawnshop;

import com.main.fast.pawnshop.PawnshopLayout;

import net.minecraft.server.level.ServerPlayer;

import net.puffish.skillsmod.impl.rewards.RewardUpdateContextImpl;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 当铺维度里技能奖励全部按 0 次结算。
 *
 * <p>puffish 的每一种奖励（属性、tag、计分板、指令、点数）刷新时都读
 * {@code RewardUpdateContext#getCount()}：次数为 0 就会把之前挂上的修饰符 / tag /
 * 计分板分数撤掉，等价于「技能在这里没解锁」，而不会动玩家真正的技能解锁数据。
 * 所以这里只拦次数，不用逐个奖励类型去写一遍。</p>
 *
 * <p>离开当铺后由 {@code PawnshopSkills.refresh} 按真实次数刷新一次，原效果全部回来。</p>
 */
@Mixin(value = RewardUpdateContextImpl.class, remap = false)
public abstract class PuffishRewardContextMixin {

    @Shadow
    @Final
    private ServerPlayer player;

    @Inject(method = "getCount", at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$zeroCountInPawnshop(CallbackInfoReturnable<Integer> cir) {
        if (this.player != null
                && PawnshopLayout.dimension.equals(this.player.level().dimension())) {
            cir.setReturnValue(0);
        }
    }
}
