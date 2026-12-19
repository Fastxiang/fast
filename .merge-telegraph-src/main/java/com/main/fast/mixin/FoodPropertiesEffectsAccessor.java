package com.main.fast.mixin;

import com.mojang.datafixers.util.Pair;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodProperties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 直接拿到 {@link FoodProperties} 内部的效果表（可变 ArrayList）。
 *
 * <p>原版 {@code getEffects()} 每次都把 Supplier 实例化成新的 {@link MobEffectInstance}
 * 再包一层新 List，改不到源数据；这里要的是那份源 List 本身，
 * 用来把森罗食物上的「饱腹代偿」原地替换成农夫乐事的「滋养」。</p>
 *
 * <p>之所以不用字段反射：{@code effects} 在运行期是 SRG 名（{@code f_38728_}），
 * 开发环境是 official 名，两边不一致；走 Mixin accessor 由 refmap 统一处理。</p>
 */
@Mixin(FoodProperties.class)
public interface FoodPropertiesEffectsAccessor {

    @Accessor("effects")
    List<Pair<Supplier<MobEffectInstance>, Float>> fast$effects();
}
