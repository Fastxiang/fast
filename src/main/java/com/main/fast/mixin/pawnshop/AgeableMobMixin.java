package com.main.fast.mixin.pawnshop;

import com.main.fast.pawnshop.husbandry.Husbandry;

import net.minecraft.world.entity.AgeableMob;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 当铺维度里的动物不按原版 20 分钟计时，统一等每天打烊结算（{@link Husbandry#settleDay}）。
 *
 * <p>原版 {@code AgeableMob#aiStep}（仅服务端）每 tick 做两件事：</p>
 * <pre>
 * int i = this.getAge();
 * if (i &lt; 0)      { ++i; this.setAge(i); }   // 幼崽长大
 * else if (i &gt; 0) { --i; this.setAge(i); }   // 繁殖冷却
 * </pre>
 * <p>这里在 {@code aiStep} 之前把年龄按住：幼崽固定在 -2，每 tick 被原版加到 -1 就又压回去，
 * 永远到不了 0；成年动物冷却固定在 24000，每 tick 被减一后又补回来。
 * 打烊结算时 {@code setBaby(false)} / {@code setAge(0)} 才会真正翻篇。</p>
 */
@Mixin(AgeableMob.class)
public abstract class AgeableMobMixin {

    @Inject(method = "aiStep", at = @At("HEAD"))
    private void fast$husbandryDailyAge(CallbackInfo ci) {
        AgeableMob self = (AgeableMob) (Object) this;
        if (self.level().isClientSide() || !Husbandry.isShopLevel(self.level())) {
            return;
        }

        int age = self.getAge();
        if (age < 0) {
            // 新生是 -24000，也要立刻按住，否则 20 分钟后会自然长大
            if (age != -2) {
                self.setAge(-2);
            }
        } else if (age > 0) {
            // 繁殖冷却（原版 6000）留到下次打烊
            self.setAge(24000);
        }
    }
}
