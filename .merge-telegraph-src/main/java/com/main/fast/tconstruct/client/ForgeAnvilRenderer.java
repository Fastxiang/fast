package com.main.fast.tconstruct.client;

import com.main.fast.tconstruct.anvil.ForgeAnvilBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 砧面上那件胚的渲染。
 *
 * <p>照森罗物语 {@code PotBlockEntityRender} 的路子：{@code BlockEntityRenderer} + 直接从 BE
 * 读数据 + {@code ItemRenderer#renderStatic}，注册在 {@code EntityRenderersEvent.RegisterRenderers}。
 * 状态由 BE 同步，这里不管谁摆的、谁敲的，画的就是当前那一份。</p>
 *
 * <p>弹跳：{@code strikeTime} 是上一次落锤的 gameTime，向后 6 tick 内抬升并翻转一点，
 * 和之前手写渲染的曲线一致。</p>
 */
public class ForgeAnvilRenderer implements BlockEntityRenderer<ForgeAnvilBlockEntity> {

    private final BlockEntityRendererProvider.Context context;

    public ForgeAnvilRenderer(BlockEntityRendererProvider.Context context) {
        this.context = context;
    }

    @Override
    public void render(ForgeAnvilBlockEntity anvil, float partialTick, PoseStack pose,
                       MultiBufferSource buffer, int light, int overlay) {
        ItemStack stack = anvil.stack();
        if (stack.isEmpty() || anvil.getLevel() == null) {
            return;
        }
        BlockState state = anvil.getBlockState();
        if (!(state.getBlock() instanceof AnvilBlock)) {
            return;
        }

        float sinceImpact = (anvil.getLevel().getGameTime() - anvil.strikeTime()) + partialTick;
        float bounce = sinceImpact >= 0.0F && sinceImpact < 6.0F
                ? Mth.abs(Mth.sin(sinceImpact * 1.18F)) * (1.0F - sinceImpact / 6.0F)
                : 0.0F;

        pose.pushPose();
        pose.translate(0.5, 1.0, 0.5);
        // 砧面朝向跟着铁砧的 FACING 转 90°（和之前手写渲染里的判断一致）
        pose.mulPose(Axis.YP.rotationDegrees(
                state.getValue(AnvilBlock.FACING).getAxis() == Direction.Axis.X ? 90.0F : 0.0F));
        pose.translate(0.0, bounce * 0.065F + 0.030F, 0.0);
        pose.mulPose(Axis.XP.rotationDegrees(-bounce * 4.5F));
        pose.mulPose(Axis.YP.rotationDegrees(-45.0F));
        pose.mulPose(Axis.XP.rotationDegrees(90.0F));
        pose.scale(0.68F, 0.68F, 0.68F);

        context.getItemRenderer().renderStatic(stack, ItemDisplayContext.NONE, light,
                OverlayTexture.NO_OVERLAY, pose, buffer, anvil.getLevel(), anvil.getBlockPos().hashCode());

        pose.popPose();
    }
}
