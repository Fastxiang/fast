package com.main.fast.mixin.chat;

import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.StringDecomposer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 让语言文件里的 § 颜色码跨过 %s 参数继续生效。
 *
 * <p>原版 {@code TranslatableContents} 会把译文按 %s 切成多段，每段各自从组件自身的样式
 * 重新开始解析 § 码；参数（如 %s 的数值）也是独立的 {@link FormattedText}。
 * 所以 "§e[当铺] 有%s个格子..." 只有 %s 之前是黄色，参数和后面的文字都会回到默认颜色，
 * 看起来就是“颜色和颜色代码对不上”。</p>
 *
 * <p>这里在 {@code visit} 时把上一段结束时生效的样式作为下一段/参数的父样式继续传递，
 * 让整条消息颜色连续；参数本身是 {@link Component}（如物品名）时保留它自己的样式，
 * 且不把它当作后续文字的基准色。</p>
 */
@Mixin(TranslatableContents.class)
public abstract class TranslatableLegacyStyleMixin {

    @Accessor("decomposedParts")
    abstract List<FormattedText> fast$decomposedParts();

    @Invoker("decompose")
    abstract void fast$decompose();

    @Inject(
            method = "visit(Lnet/minecraft/network/chat/FormattedText$StyledContentConsumer;Lnet/minecraft/network/chat/Style;)Ljava/util/Optional;",
            at = @At("HEAD"),
            cancellable = true
    )
    private <T> void fast$carryLegacyStyle(FormattedText.StyledContentConsumer<T> consumer, Style style,
                                           CallbackInfoReturnable<Optional<T>> cir) {
        fast$decompose();
        Style running = style;
        for (FormattedText part : fast$decomposedParts()) {
            boolean componentArg = part instanceof Component;
            Style base = running;
            Style[] end = {running};
            Optional<T> result = part.visit((partStyle, content) -> {
                // 与 Language#getVisualOrder 一样，按 § 码解析出这一段结束时的样式
                StringDecomposer.iterateFormatted(content, 0, partStyle, partStyle,
                        (index, charStyle, codePoint) -> {
                            end[0] = charStyle;
                            return true;
                        });
                return consumer.accept(partStyle, content);
            }, base);
            if (!componentArg) {
                running = end[0];
            }
            if (result.isPresent()) {
                cir.setReturnValue(result);
                return;
            }
        }
        cir.setReturnValue(Optional.empty());
    }
}
