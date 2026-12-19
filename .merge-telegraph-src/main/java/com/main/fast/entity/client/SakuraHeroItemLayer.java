package com.main.fast.entity.client;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
import com.main.fast.entity.BossPhantomHero;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * 昔日勇者的幻影 - 手持物品层。
 *
 * <p>原版 {@code ItemInHandLayer} 锚在<b>肩</b>，靠 {@code translate(..., -0.625)}
 * 里的 10/16 走到手的位置 —— 这个常量是按原版 12 像素长的胳膊算的。
 * 新模型的胳膊只有 7.36 像素，直接照抄会多走 4.65 像素；而且模型腕骨的枢轴
 * 比手掌网格偏外 2.63 像素。所以这里改成锚在模型自己的
 * {@code RightGrip} / {@code LeftGrip}（手掌中心，由转换脚本按网格算出来），
 * 再把原版减去「臂长」后剩下的那点偏移照抄。</p>
 */
@OnlyIn(Dist.CLIENT)
public final class SakuraHeroItemLayer
        extends RenderLayer<BossPhantomHero, SakuraHeroModel> {

    private final ItemInHandRenderer itemInHandRenderer;

    public SakuraHeroItemLayer(
            RenderLayerParent<BossPhantomHero, SakuraHeroModel> parent,
            ItemInHandRenderer itemInHandRenderer
    ) {
        super(parent);
        this.itemInHandRenderer = itemInHandRenderer;
    }

    @Override
    public void render(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            BossPhantomHero entity,
            float limbSwing,
            float limbSwingAmount,
            float partialTick,
            float ageInTicks,
            float netHeadYaw,
            float headPitch
    ) {
        boolean rightHanded = entity.getMainArm() == HumanoidArm.RIGHT;

        ItemStack mainHand = rightHanded ? entity.getMainHandItem() : entity.getOffhandItem();
        ItemStack offHand = rightHanded ? entity.getOffhandItem() : entity.getMainHandItem();

        if (mainHand.isEmpty() && offHand.isEmpty()) {
            return;
        }

        poseStack.pushPose();

        renderArmWithItem(
                entity,
                mainHand,
                ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                HumanoidArm.RIGHT,
                poseStack,
                buffer,
                packedLight
        );
        renderArmWithItem(
                entity,
                offHand,
                ItemDisplayContext.THIRD_PERSON_LEFT_HAND,
                HumanoidArm.LEFT,
                poseStack,
                buffer,
                packedLight
        );

        poseStack.popPose();
    }

    private void renderArmWithItem(
            BossPhantomHero entity,
            ItemStack stack,
            ItemDisplayContext context,
            HumanoidArm arm,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight
    ) {
        if (stack.isEmpty()) {
            return;
        }

        poseStack.pushPose();

        translateToGrip(arm, poseStack);

        // 与原版 ItemInHandLayer 相同的朝向；平移里去掉了 -0.625 那段「臂长」
        poseStack.mulPose(Axis.XP.rotationDegrees(-90.0F));
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));

        boolean left = arm == HumanoidArm.LEFT;
        poseStack.translate(left ? -1.0F / 16.0F : 1.0F / 16.0F, 0.125F, 0.0F);

        this.itemInHandRenderer.renderItem(
                entity,
                stack,
                context,
                left,
                poseStack,
                buffer,
                packedLight
        );

        poseStack.popPose();
    }

    private void translateToGrip(HumanoidArm arm, PoseStack poseStack) {
        BedrockPart grip = this.getParentModel().getGrip(arm);

        if (grip == null) {
            return;
        }

        Deque<BedrockPart> chain = new ArrayDeque<>();

        for (BedrockPart part = grip; part != null; part = part.getParent()) {
            chain.addFirst(part);
        }

        for (BedrockPart part : chain) {
            part.translateAndRotate(poseStack);
        }
    }
}
