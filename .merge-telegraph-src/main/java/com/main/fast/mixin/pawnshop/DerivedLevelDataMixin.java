package com.main.fast.mixin.pawnshop;

import com.main.fast.pawnshop.trade.PawnshopTime;
import net.minecraft.world.level.storage.DerivedLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 让当铺维度拥有独立的昼夜时间。
 *
 * <p>原版 1.20.1 的非主世界维度统一使用 {@link DerivedLevelData}，它的
 * {@code getDayTime} 直接返回主世界时间、{@code setDayTime} 是空实现，
 * 所以不拦截的话当铺永远跟着主世界昼夜走。</p>
 *
 * <p>这里只拦当铺那一份 {@code DerivedLevelData}（用
 * {@link PawnshopTime#isPawnshopData(Object)} 按实例同一性判断），
 * 读写都转给 {@link PawnshopTime}；主世界和其它维度仍然走原版逻辑。</p>
 */
@Mixin(DerivedLevelData.class)
public abstract class DerivedLevelDataMixin {

    @Inject(method = "getDayTime", at = @At("HEAD"), cancellable = true)
    private void fast$pawnshopGetDayTime(CallbackInfoReturnable<Long> cir) {
        if (PawnshopTime.isPawnshopData(this)) {
            cir.setReturnValue(PawnshopTime.dayTime());
        }
    }

    @Inject(method = "setDayTime", at = @At("HEAD"), cancellable = true)
    private void fast$pawnshopSetDayTime(long time, CallbackInfo ci) {
        if (PawnshopTime.isPawnshopData(this)) {
            PawnshopTime.setDayTime(time);
            ci.cancel();
        }
    }
}
