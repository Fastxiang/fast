package com.main.fast.mixin.pawnshop;

import com.main.fast.pawnshop.PawnshopLayout;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;

import net.puffish.skillsmod.api.reward.RewardUpdateContext;
import net.puffish.skillsmod.reward.builtin.AttributeReward;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.UUID;

/**
 * 当铺维度里技能属性奖励不生效。
 *
 * <p>puffish 的属性奖励就是按奖励次数给玩家挂若干条属性修饰符（UUID 固定）。
 * 在原版 {@code update} 之前拦一道：玩家在当铺维度时，把这条奖励的修饰符全部摘掉
 * 并取消原逻辑，这样无论技能怎么刷新都不会在当铺里生效。离开当铺时
 * {@code PawnshopSkills.refresh} 再走一次原逻辑，修饰符按原样挂回。</p>
 */
@Mixin(value = AttributeReward.class, remap = false)
public abstract class PuffishAttributeRewardMixin {

    @Shadow
    @Final
    private List<UUID> uuids;

    @Shadow
    @Final
    private Attribute attribute;

    @Inject(method = "update", at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$disableInPawnshop(RewardUpdateContext context, CallbackInfo ci) {
        ServerPlayer player = context.getPlayer();
        if (player == null || !PawnshopLayout.dimension.equals(player.level().dimension())) {
            return;
        }
        AttributeInstance instance = player.getAttribute(this.attribute);
        if (instance != null) {
            for (UUID uuid : this.uuids) {
                instance.removeModifier(uuid);
            }
        }
        ci.cancel();
    }
}
