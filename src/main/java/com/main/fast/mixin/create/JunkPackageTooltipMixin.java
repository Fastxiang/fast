package com.main.fast.mixin.create;

import com.main.fast.pawnshop.junk.JunkItem;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * 旧货生成的 Create 包裹：拆开前不显示内容物。
 *
 * <p>Create 的 {@code PackageItem#appendHoverText} 会把包裹里的前几件物品直接列出来，
 * JEI 等界面悬停物品时同样走这个方法。带 {@link JunkItem#PACKAGE_TAG} 标记的包裹
 * 这里直接取消原逻辑，只留一行问号。</p>
 *
 * <p>目标方法在 Create 生产包里是 SRG 名 {@code m_7373_}（{@code Item#appendHoverText} 的覆写），
 * 所以不能用可读名，也不能开 remap。</p>
 */
@Mixin(targets = "com.simibubi.create.content.logistics.box.PackageItem", remap = false)
public class JunkPackageTooltipMixin {

    @Inject(method = "m_7373_", at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$hideContents(ItemStack stack, Level level, List<Component> tooltip,
                                   TooltipFlag flag, CallbackInfo ci) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.getBoolean(JunkItem.PACKAGE_TAG)) {
            return;
        }
        tooltip.add(Component.translatable("tooltip.fast.junk_package.unknown"));
        ci.cancel();
    }
}
