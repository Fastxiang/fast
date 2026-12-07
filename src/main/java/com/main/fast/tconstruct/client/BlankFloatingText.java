package com.main.fast.tconstruct.client;

import com.main.fast.Fast;
import com.main.fast.tconstruct.forge.ForgeOutcome;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * 敲锤的飘字：每锤在砧面上方浮一个结果（破碎 / 损伤 / 不变 / 成功 / 大成功！）。
 *
 * <p>不走粒子也不走实体，纯客户端渲染：{@link #accept} 往表里塞一条，每帧按剩余寿命
 * 算上浮量和透明度，对着相机画朝向镜头的一行字。比伤害漂浮数字大一号（0.042 格/像素），
 * 大成功额外带个「！」并且加粗。</p>
 *
 * <p>结果由服务端写进铁砧的方块实体（{@code ForgeAnvilBlockEntity#markStruck}），
 * 同步回来后由 {@code BlankForgeClient#resolvePendingStrike} 弹字 —— 只给敲的人自己看。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID, value = Dist.CLIENT)
public final class BlankFloatingText {

    /** 一条字活 900ms，够看清但不会糊一屏。 */
    private static final long life = 900L;

    /** 上浮总高度（格）。 */
    private static final double rise = 0.62;

    /** 字号：伤害数字一般是 0.025，这里刻意放大一圈。 */
    private static final float scale = 0.042F;

    private static final List<Pop> active = new ArrayList<>();

    private BlankFloatingText() {
    }

    private record Pop(double x, double y, double z, Component text, int color, long born) {
    }

    /** 某次敲击的结果飘字。 */
    public static void accept(BlockPos pos, ForgeOutcome outcome) {
        if (outcome == null) {
            return;
        }
        MutableComponent text = Component.translatable(outcome.langKey());
        if (outcome == ForgeOutcome.great) {
            text = text.append(Component.literal("！"));
        }
        text = text.withStyle(ChatFormatting.BOLD);

        active.add(new Pop(pos.getX() + 0.5, pos.getY() + 1.34, pos.getZ() + 0.5,
                text, colorOf(outcome), System.currentTimeMillis()));
    }

    private static int colorOf(ForgeOutcome outcome) {
        return switch (outcome) {
            case broken -> 0xFF5555;
            case damage -> 0xFFA500;
            case hold -> 0xAAAAAA;
            case success -> 0x6DFF6D;
            case great -> 0xFFD700;
        };
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || active.isEmpty()) {
            return;
        }

        long now = System.currentTimeMillis();
        active.removeIf(pop -> now - pop.born() > life);
        if (active.isEmpty()) {
            return;
        }

        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffer = minecraft.renderBuffers().bufferSource();
        Font font = minecraft.font;

        for (Pop pop : active) {
            float t = (now - pop.born()) / (float) life;
            // 前 55% 上浮，后 45% 淡出
            double lift = rise * Math.min(1.0F, t / 0.55F);
            float alpha = t > 0.55F ? Math.max(0.0F, 1.0F - (t - 0.55F) / 0.45F) : 1.0F;
            int color = ((int) (alpha * 255.0F) & 255) << 24 | (pop.color() & 0xFFFFFF);
            int background = ((int) (alpha * 0.22F * 255.0F) & 255) << 24;

            pose.pushPose();
            pose.translate(pop.x() - cam.x, pop.y() - cam.y + lift, pop.z() - cam.z);
            pose.mulPose(camera.rotation());
            pose.scale(-scale, -scale, scale);
            Matrix4f matrix = pose.last().pose();
            float half = font.width(pop.text()) / 2.0F;
            font.drawInBatch(pop.text(), -half, 0.0F, color, false, matrix, buffer,
                    Font.DisplayMode.SEE_THROUGH, background, 0xF000F0);
            pose.popPose();
        }
        buffer.endBatch();
    }
}
