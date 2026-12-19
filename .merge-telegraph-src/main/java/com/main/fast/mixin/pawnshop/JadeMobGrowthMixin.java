package com.main.fast.mixin.pawnshop;

import com.main.fast.pawnshop.husbandry.Husbandry;

import net.minecraft.world.entity.AgeableMob;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import snownee.jade.api.EntityAccessor;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

/**
 * Jade 自带的「生长中」倒计时对当铺动物不适用：当铺里按营业日结算。
 * 在当铺维度里直接不显示这段默认提示，改由 {@code FastJadeInfo} 显示畜牧状态。
 */
@Mixin(targets = "snownee.jade.addon.vanilla.MobGrowthProvider", remap = false)
public abstract class JadeMobGrowthMixin {

    @Inject(method = "appendTooltip", at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$hideShopGrowth(ITooltip tooltip, EntityAccessor accessor, IPluginConfig config,
                                     CallbackInfo ci) {
        if (accessor.getEntity() instanceof AgeableMob mob && Husbandry.isShopLevel(mob.level())) {
            ci.cancel();
        }
    }
}
