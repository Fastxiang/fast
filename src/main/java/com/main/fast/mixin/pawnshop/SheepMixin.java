package com.main.fast.mixin.pawnshop;

import com.main.fast.pawnshop.husbandry.Husbandry;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * 当铺里的羊重写剪毛规则：<b>每天 3 次</b>，剪完继续显示有毛，打烊后恢复。
 *
 * <p>原版剪一次就 {@code sheared=true}，要等吃草才长回来。这里用 ForgeData
 * 记当天次数：不满 3 次就把 sheared 抹回去，毛还在、还能继续剪；满 3 次才保持
 * 剪秃的样子，直到 {@link Husbandry#settleDay} 清零并恢复。</p>
 */
@Mixin(Sheep.class)
public abstract class SheepMixin {

    @Shadow
    public abstract void setSheared(boolean sheared);

    private Sheep fast$sheep() {
        return (Sheep) (Object) this;
    }

    private CompoundTag fast$data() {
        return ((net.minecraft.world.entity.Entity) (Object) this).getPersistentData();
    }

    @Inject(method = "readyForShearing", at = @At("HEAD"), cancellable = true)
    private void fast$husbandryShearable(CallbackInfoReturnable<Boolean> cir) {
        Sheep sheep = this.fast$sheep();
        if (!Husbandry.isShopLevel(sheep.level())) {
            return;
        }
        cir.setReturnValue(sheep.isAlive() && !sheep.isBaby()
                && this.fast$data().getInt(Husbandry.SHEAR_USES) < Husbandry.SHEARS_PER_DAY);
    }

    /** 剪刀右键（Forge 走 onSheared）与其它模组直接调 shear 的路径都记一次。 */
    @Inject(method = "onSheared", at = @At("TAIL"), remap = false)
    private void fast$husbandryOnSheared(Player player, ItemStack item, Level world, BlockPos pos, int fortune,
                                         CallbackInfoReturnable<List<ItemStack>> cir) {
        this.fast$husbandryCountShear();
    }

    private void fast$husbandryCountShear() {
        Sheep sheep = this.fast$sheep();
        if (sheep.level().isClientSide() || !Husbandry.isShopLevel(sheep.level())) {
            return;
        }
        CompoundTag data = this.fast$data();
        int uses = data.getInt(Husbandry.SHEAR_USES) + 1;
        data.putInt(Husbandry.SHEAR_USES, uses);
        // 没剪满 3 次就把「剪秃」状态抹掉，毛还在
        this.setSheared(uses >= Husbandry.SHEARS_PER_DAY);
    }
}
