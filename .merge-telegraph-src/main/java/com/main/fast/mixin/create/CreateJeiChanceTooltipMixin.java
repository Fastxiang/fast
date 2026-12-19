package com.main.fast.mixin.create;

import com.main.fast.pawnshop.junk.create.JunkJeiTags;
import com.simibubi.create.content.processing.recipe.ProcessingOutput;
import mezz.jei.api.gui.ingredient.IRecipeSlotRichTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Create 的 JEI 概率提示统一由 {@code CreateRecipeCategory#addStochasticTooltip(ProcessingOutput)} 生成，
 * 动力锯与鼓风机多产物页面都走它。
 *
 * <p>这里在概率提示之后追加一行「数量 a~b（随机）」，顺序和处理台 JEI 一致；
 * 用普通文本而不是物品 lore，避免被原版强制渲染成斜体。</p>
 *
 * <p>只有带 {@link JunkJeiTags} 标记的展示栈才会追加，其他 Create 配方不受影响。</p>
 */
@Mixin(targets = "com.simibubi.create.compat.jei.category.CreateRecipeCategory", remap = false)
public class CreateJeiChanceTooltipMixin {

    @Inject(method = "addStochasticTooltip", at = @At("RETURN"), cancellable = true, remap = false)
    private static void fast$appendRange(ProcessingOutput output,
                                          CallbackInfoReturnable<IRecipeSlotRichTooltipCallback> cir) {
        ItemStack stack = output.getStack();
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(JunkJeiTags.MIN)) {
            return;
        }
        int min = tag.getInt(JunkJeiTags.MIN);
        int max = tag.getInt(JunkJeiTags.MAX);

        IRecipeSlotRichTooltipCallback original = cir.getReturnValue();
        if (original == null) {
            return;
        }
        cir.setReturnValue((slotView, tooltip) -> {
            original.onRichTooltip(slotView, tooltip);
            tooltip.add(Component.translatableWithFallback("jei.fast.junk.range",
                    "数量 %s~%s（随机）", min, max).withStyle(ChatFormatting.GRAY));
        });
    }
}
