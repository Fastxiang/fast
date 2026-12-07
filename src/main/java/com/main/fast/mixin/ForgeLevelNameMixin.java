package com.main.fast.mixin;

import com.main.fast.tconstruct.api.FastBlank;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import slimeknights.tconstruct.library.tools.item.ModifiableItem;

/**
 * 成品工具的名字后面挂「 +N」。
 *
 * <p>匠魂的 {@code ModifiableItem#m_7626_}（{@code getName}）把名字交给
 * {@code ToolNameHook.getName(definition, stack)} 算，是个静态 hook，没有事件也没有扩展点，
 * 想在名字上补字只能在这一层包一下。{@code +N} 只在身上有 {@code ForgeLevel} 时出现，
 * 所以没锻造过的工具、以及别的模组工具都不受影响。</p>
 *
 * <p>胚不经过这里 —— {@code BlankItem} 自己覆写了 {@code getName}。</p>
 */
@Mixin(ModifiableItem.class)
public class ForgeLevelNameMixin {

    @Inject(method = "m_7626_", at = @At("RETURN"), cancellable = true, remap = false)
    private void fast$appendForgeLevel(ItemStack stack, CallbackInfoReturnable<Component> cir) {
        int level = FastBlank.level(stack);
        if (level <= 0) {
            return;
        }
        Component base = cir.getReturnValue();
        if (base == null) {
            return;
        }
        cir.setReturnValue(Component.empty()
                .append(base)
                .append(Component.literal(" +" + level).withStyle(ChatFormatting.GOLD)));
    }
}
