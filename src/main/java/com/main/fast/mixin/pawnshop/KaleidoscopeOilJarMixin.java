package com.main.fast.mixin.pawnshop;

import com.main.fast.pawnshop.item.OilJarItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 让「一罐油脂」在炒锅上直接当油脂用。
 *
 * <p>森罗物语：厨房的 {@code PotBlockEntity#onPlaceOil} 只认三种输入：油脂物品（{@code TagMod.OIL}）、
 * 带油的锅铲、带油的油壶。一罐油脂都不属于，所以这里把传进去的 ItemStack 换成一份真油脂，
 * 让它走原版那条「放油 + 音效 + 粒子 + 进度 + 成就」的完整逻辑。</p>
 *
 * <p>换进去的是临时副本，原方法末尾的 {@code shrink(1)} 只会扣这个副本；
 * 玩家手里的罐子由我们提前 {@code hurtAndBreak(1)} 扣耐久，用完 100 次才会碎。</p>
 *
 * <p>目标类用字符串写，避免为一个 mixin 引入模组编译依赖；模组没装时 Mixin 只会 warn。</p>
 */
@Mixin(targets = "com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.PotBlockEntity")
public class KaleidoscopeOilJarMixin {

    @ModifyVariable(method = "onPlaceOil", at = @At("HEAD"), argsOnly = true, remap = false, require = 0)
    private ItemStack fast$swapOilJar(ItemStack stack, Level level, LivingEntity entity) {
        if (stack == null || !(stack.getItem() instanceof OilJarItem)) {
            return stack;
        }

        if (!level.isClientSide) {
            if (entity instanceof ServerPlayer serverPlayer) {
                stack.hurtAndBreak(1, serverPlayer, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));
            } else {
                stack.hurtAndBreak(1, entity, e -> {
                });
            }
        }

        Item oil = BuiltInRegistries.ITEM.get(new ResourceLocation("kaleidoscope_cookery", "oil"));
        if (oil == Items.AIR) {
            return stack;
        }
        // 临时副本：原方法会对它 shrink(1)，不会碰到玩家背包里的罐子
        return new ItemStack(oil, Math.max(1, stack.getCount()));
    }
}
