package com.main.fast.blade;

import com.main.fast.entity.BossMysteriousBlackCloakedSwordsman;
import com.main.fast_irons_spellbooks_addition.api.blade.BladeSkin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;

import com.main.fast_irons_spellbooks_addition.api.blade.BladeMotion.Grip;

/**
 * 把阐释者与逐暗者画到黑衣剑士手上。
 *
 * <p>姿势链路和玩家第三人称完全一致：手臂 → 原版手腕 → 手掌偏移 → 双剑修正旋转 → 物品模型。
 * 修正旋转直接用前置模组的 {@link BladeSkin#wrist}，所以人和 Boss 的刀在同一招下指向同一个方向。</p>
 */
public final class TwinBladeHandLayer
        extends RenderLayer<BossMysteriousBlackCloakedSwordsman, BlackSwordsmanModel> {

    public TwinBladeHandLayer(RenderLayerParent<BossMysteriousBlackCloakedSwordsman, BlackSwordsmanModel> parent) {
        super(parent);
    }

    @Override
    public void render(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            BossMysteriousBlackCloakedSwordsman entity,
            float limbSwing,
            float limbSwingAmount,
            float partialTick,
            float ageInTicks,
            float netHeadYaw,
            float headPitch
    ) {
        BlackSwordsmanModel model = this.getParentModel();
        float side = model.side();

        renderBlade(poseStack, buffer, packedLight, entity, model,
                HumanoidArm.RIGHT, 0, side, ELUCIDATOR());

        renderBlade(poseStack, buffer, packedLight, entity, model,
                HumanoidArm.LEFT, 1, -side, DARK_REPULSER());
    }

    private static ItemStack mainBlade;
    private static ItemStack offBlade;

    private static ItemStack ELUCIDATOR() {
        if (mainBlade == null) mainBlade = new ItemStack(BladeRegistry.ELUCIDATOR.get());
        return mainBlade;
    }

    private static ItemStack DARK_REPULSER() {
        if (offBlade == null) offBlade = new ItemStack(BladeRegistry.DARK_REPULSER.get());
        return offBlade;
    }

    private static void renderBlade(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            BossMysteriousBlackCloakedSwordsman entity,
            BlackSwordsmanModel model,
            HumanoidArm arm,
            int hand,
            float side,
            ItemStack stack
    ) {
        Grip grip = model.grip(hand);
        Quaternionf shoulder = model.shoulder(hand);
        Quaternionf wrist = BladeSkin.wristPlain(grip, side, shoulder);

        poseStack.pushPose();
        try {
            model.translateToHand(arm, poseStack);
            poseStack.mulPose(BladeSkin.VANILLA_WRIST);
            poseStack.translate(side / 16.0F, 0.125F, -0.625F);
            poseStack.mulPose(wrist);

            net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(
                    stack,
                    arm == HumanoidArm.LEFT
                            ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                            : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                    packedLight,
                    OverlayTexture.NO_OVERLAY,
                    poseStack,
                    buffer,
                    entity.level(),
                    entity.getId()
            );
        } finally {
            poseStack.popPose();
        }
    }
}
