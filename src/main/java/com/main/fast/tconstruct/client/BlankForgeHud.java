package com.main.fast.tconstruct.client;

import com.main.fast.Fast;
import com.main.fast.tconstruct.anvil.ForgeAnvilBlockEntity;
import com.main.fast.tconstruct.api.FastBlank;
import com.main.fast.tconstruct.forge.Forge;
import com.main.fast.tconstruct.forge.ForgePerk;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;
import java.util.Map;

/**
 * 准星指着铁砧上的胚时，在准星右边直接糊一小面板：锻造等级、入神、五档概率。
 *
 * <p>这些信息刻意不放进 tooltip —— tooltip 是拿在手里看的，摆上砧面以后玩家盯的是准星。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID, value = Dist.CLIENT)
public final class BlankForgeHud {

    private BlankForgeHud() {
    }

    @SubscribeEvent
    public static void render(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.player == null || minecraft.level == null) {
            return;
        }
        if (!(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }

        if (!(minecraft.level.getBlockEntity(hit.getBlockPos()) instanceof ForgeAnvilBlockEntity anvil)) {
            return;
        }
        ItemStack stack = anvil.stack();
        if (stack.isEmpty() || !FastBlank.isBlank(stack)) {
            return;
        }

        long now = minecraft.level.getGameTime();
        int level = FastBlank.level(stack);
        boolean insight = FastBlank.inInsight(stack, now);
        Map<ForgePerk, Float> marks = Forge.marksOf(FastBlank.resultOf(stack));
        Forge.Chances chances = Forge.chances(level, marks, insight);

        GuiGraphics graphics = event.getGuiGraphics();
        int x = graphics.guiWidth() / 2 + 20;
        int y = graphics.guiHeight() / 2 - 24;

        graphics.drawString(minecraft.font,
                Component.translatable("hud.fast.blank.level", level).withStyle(ChatFormatting.GOLD),
                x, y, 0xFFFFFF, true);

        Component insightLine = insight
                ? Component.translatable("hud.fast.blank.insight.active",
                        String.format(Locale.ROOT, "%.1f", Math.max(0L, FastBlank.insightEnd(stack) - now) / 20.0F))
                .withStyle(ChatFormatting.AQUA)
                : Component.translatable("hud.fast.blank.insight", FastBlank.charge(stack), Forge.insightMax)
                .withStyle(ChatFormatting.AQUA);
        graphics.drawString(minecraft.font, insightLine, x, y + 10, 0xFFFFFF, true);

        Component chanceLine = Component.translatable("hud.fast.blank.chances",
                percent(chances.broken()), percent(chances.damage()), percent(chances.hold()),
                percent(chances.success()), percent(chances.great()));
        graphics.drawString(minecraft.font, chanceLine, x, y + 20, 0xFFFFFF, true);

        if (FastBlank.protect(stack) > 0) {
            graphics.drawString(minecraft.font,
                    Component.translatable("hud.fast.blank.protect", FastBlank.protect(stack))
                            .withStyle(ChatFormatting.BLUE),
                    x, y + 30, 0xFFFFFF, true);
        }
    }

    private static String percent(float value) {
        return String.format(Locale.ROOT, "%.1f%%", value * 100.0F);
    }
}
