package com.main.fast.entity.client;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.AbstractBedrockEntityModel;
import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
import com.main.fast.entity.BossPhantomHero;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * 昔日勇者的幻影 - 樱花旅人模型（Bedrock 几何）。
 *
 * <p><b>为什么不用原版 {@code HumanoidModel}：</b>这套模型的贴图是
 * Blockbench 的「逐面上色」UV（每个面在 1024x1024 图上各自占一块矩形），
 * 而 1.20.1 的 {@code ModelPart.Cube} 只支持箱式 UV（{@code CubeDefinition}
 * 没有逐面 UV），硬塞会整脸糊掉。女仆模组自带的
 * {@code simplebedrockmodel} 正好是逐面 UV 的渲染器，项目本来就依赖女仆，
 * 所以直接借它的 {@link AbstractBedrockEntityModel} 来读同一份 Bedrock
 * 几何 JSON（由 {@code tools/bbmodel_to_bedrock.py} 从 .bbmodel 转出）。</p>
 *
 * <p><b>动画怎么复用：</b>动作还是原来那套 —— {@link PhantomHeroModel}
 * （原版人形 + playerAnimator）继续算姿势，只是不再画自己的网格；每帧把
 * head / body / rightArm / leftArm / rightLeg / leftLeg 六个部件的旋转和位移
 * 抄到同名 Bedrock 骨骼上。玩家的持枪 / 持弓 / 两个三连击动画都是写这六个
 * 部件的，所以一行动画代码都不用改。</p>
 *
 * <p>骨骼名对应关系（见转换脚本）：模型原作者的左右是反的，
 * 转换时已全局互换，所以这里 {@code rightArm} 就是角色右手。</p>
 */
@OnlyIn(Dist.CLIENT)
public final class SakuraHeroModel extends AbstractBedrockEntityModel<BossPhantomHero> {

    private final PhantomHeroModel rig;

    /** 各部件烘焙时的静止位移，用来把动画位移换算成骨骼 offset */
    private final Map<String, PartPose> rest = new HashMap<>();

    public SakuraHeroModel() {
        super(openGeometry());

        this.rig = new PhantomHeroModel(PhantomHeroLayers.bake());

        capture("head", this.rig.head);
        capture("body", this.rig.body);
        capture("rightArm", this.rig.rightArm);
        capture("leftArm", this.rig.leftArm);
        capture("rightLeg", this.rig.rightLeg);
        capture("leftLeg", this.rig.leftLeg);
    }

    private void capture(String boneName, ModelPart part) {
        this.rest.put(boneName, PartPose.offset(part.x, part.y, part.z));
    }

    /**
     * 几何从 mod 自己的 jar 里读，不走 {@code ResourceManager}：
     * 渲染器是在客户端初始化阶段构造的，那时资源包还没准备好；
     * 而且这个 JSON 是随 jar 发布的固定资源，不需要被资源包覆盖。
     */
    private static InputStream openGeometry() {
        InputStream stream = SakuraHeroModel.class
                .getResourceAsStream("/assets/fast/geo/entity/phantom_sakura.json");

        if (stream == null) {
            throw new IllegalStateException("缺少模型几何：assets/fast/geo/entity/phantom_sakura.json");
        }

        return stream;
    }

    @Override
    public void setupAnim(
            BossPhantomHero entity,
            float limbSwing,
            float limbSwingAmount,
            float ageInTicks,
            float netHeadYaw,
            float headPitch
    ) {
        // 原来的全部逻辑：原版姿势 + 举盾 / 拉弓 + playerAnimator 两套三连击
        this.rig.setupAnim(
                entity,
                limbSwing,
                limbSwingAmount,
                ageInTicks,
                netHeadYaw,
                headPitch
        );

        sync("head", this.rig.head);
        sync("body", this.rig.body);
        sync("rightArm", this.rig.rightArm);
        sync("leftArm", this.rig.leftArm);
        sync("rightLeg", this.rig.rightLeg);
        sync("leftLeg", this.rig.leftLeg);
    }

    /**
     * 把人形部件的姿势抄到 Bedrock 骨骼。
     *
     * <p>两边都是「y 朝下、rotateZYX」的同一套空间（女仆的加载器已经做过
     * {@code 24 - y} 转换），所以旋转数值可以直接照抄，只有位移要减掉静止值。</p>
     */
    private void sync(String boneName, ModelPart part) {
        BedrockPart bone = this.modelMap.get(boneName);

        if (bone == null) {
            return;
        }

        bone.xRot = part.xRot;
        bone.yRot = part.yRot;
        bone.zRot = part.zRot;

        PartPose pose = this.rest.get(boneName);

        if (pose != null) {
            bone.offsetX = (part.x - pose.x) / 16.0F;
            bone.offsetY = (part.y - pose.y) / 16.0F;
            bone.offsetZ = (part.z - pose.z) / 16.0F;
        }
    }

    /**
     * 手持物品的挂点（手掌中心）。
     *
     * <p>模型作者的腕骨枢轴在 x = ±5.42，但手掌网格其实在 x = ±2.79
     * （手臂网格竖直，骨链却往外斜），直接挂腕骨会让武器飘到手掌外侧。
     * 转换脚本按手掌 cube 的包围盒中心补了一根 {@code RightGrip} / {@code LeftGrip}，
     * 这里只认它 —— 偏移全部来自模型数据，代码里不写死任何像素值。</p>
     */
    public BedrockPart getGrip(HumanoidArm arm) {
        return this.modelMap.get(arm == HumanoidArm.RIGHT ? "RightGrip" : "LeftGrip");
    }
}
