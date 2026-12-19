package com.main.fast.mixin.pawnshop;

import com.main.fast.pawnshop.trade.PawnshopWeather;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 当铺维度 / 深蓝之境创建、登录时不要继承主世界的降雨状态。
 *
 * <p>原版 {@code Level#prepareWeather} 在 {@code ServerLevel} 构造末尾调用，
 * 读的是转发给主世界的那份 {@code levelData}：只要主世界在下雨，维度的
 * {@code rainLevel} 会直接置 1，玩家传送进去就会看到下雨。这里按
 * {@link PawnshopWeather} 自己的状态初始化（当铺默认晴天，深蓝之境恒晴）。</p>
 */
@Mixin(Level.class)
public abstract class PawnshopPrepareWeatherMixin {

    @Inject(method = "prepareWeather", at = @At("HEAD"), cancellable = true)
    private void fast$pawnshopPrepareWeather(CallbackInfo ci) {
        Level self = (Level) (Object) this;
        if (PawnshopWeather.handles(self.dimension())) {
            self.rainLevel = PawnshopWeather.currentRain(self.dimension()) ? 1.0F : 0.0F;
            self.thunderLevel = PawnshopWeather.currentThunder(self.dimension()) ? 1.0F : 0.0F;
            ci.cancel();
        }
    }
}
