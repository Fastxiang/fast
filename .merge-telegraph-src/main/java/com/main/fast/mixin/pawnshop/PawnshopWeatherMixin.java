package com.main.fast.mixin.pawnshop;

import com.main.fast.pawnshop.trade.PawnshopWeather;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 当铺维度 / 深蓝之境不再沿用原版的天气推进。
 *
 * <p>原版 {@code ServerLevel#advanceWeatherCycle} 读的是 {@code ServerLevelData} 里的天气，
 * 而非主世界维度通过 {@code DerivedLevelData} 转发主世界，所以主世界下雨时这些维度也会跟着下。
 * 这里改为走 {@link PawnshopWeather#tick(ServerLevel)}（当铺默认晴天、可用 API 切换；
 * 深蓝之境恒晴），其余维度保持原版。</p>
 */
@Mixin(ServerLevel.class)
public abstract class PawnshopWeatherMixin {

    @Inject(method = "advanceWeatherCycle", at = @At("HEAD"), cancellable = true)
    private void fast$pawnshopAdvanceWeather(CallbackInfo ci) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (PawnshopWeather.handles(self.dimension())) {
            PawnshopWeather.tick(self);
            ci.cancel();
        }
    }
}
