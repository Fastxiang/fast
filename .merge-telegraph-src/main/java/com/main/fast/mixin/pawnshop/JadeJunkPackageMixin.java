package com.main.fast.mixin.pawnshop;

import com.main.fast.pawnshop.junk.JunkItem;
import com.simibubi.create.content.logistics.box.PackageEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import snownee.jade.api.Accessor;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.view.ClientViewGroup;
import snownee.jade.api.view.ItemView;
import snownee.jade.api.view.ViewGroup;

import java.util.List;

/**
 * Jade（Jade Addons 的 Create 支持）默认会把 Create 包裹里的物品摆成物品格。
 * 旧货生成的包裹拆开前不显示内容物，只显示一个写着「？？？」的格子。
 *
 * <p>把文字放进 {@link ItemView#text}，Jade 会按物品数量那一档字号绘制，
 * 和物品格同高；用 title 的话会被缩到 0.5 倍，太小。</p>
 *
 * <p>目标类在 Jade Addons 里，不是必装模组，所以用 {@link Pseudo}：
 * 没装 Jade Addons 时整个 mixin 直接跳过，不会因为找不到目标类崩溃。</p>
 */
@Pseudo
@Mixin(targets = "snownee.jade.addon.create.PackageProvider", remap = false)
public class JadeJunkPackageMixin {

    @Inject(method = "getClientGroups", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void fast$hideContents(Accessor<?> accessor, List<ViewGroup<ItemStack>> groups,
                                   CallbackInfoReturnable<List<ClientViewGroup<ItemView>>> cir) {
        if (!(accessor instanceof EntityAccessor entityAccessor)) {
            return;
        }
        if (!(entityAccessor.getEntity() instanceof PackageEntity packageEntity)) {
            return;
        }
        CompoundTag tag = packageEntity.box.getTag();
        if (tag == null || !tag.getBoolean(JunkItem.PACKAGE_TAG)) {
            return;
        }
        ClientViewGroup<ItemView> group = new ClientViewGroup<>(
                List.of(new ItemView(packageEntity.box, "？？？")));
        cir.setReturnValue(List.of(group));
    }
}
