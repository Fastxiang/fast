package com.main.fast.pawnshop.trade.client;

import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.EntityMaidRenderer;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.IGeoEntity;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.IGeoEntityRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * 女仆型客人的渲染器：女仆渲染器 + 自己接 YSM 分支。
 *
 * <p>原版皮肤那条路走 {@link PawnshopGuestRenderer}，和这里完全分开。</p>
 *
 * <p>女仆渲染器的 YSM 渲染器只在<b>构造那一刻</b>从
 * {@code EntityMaidRenderer.YSM_ENTITY_MAID_RENDERER} 抓一次，构造早于 YSM 填工厂时字段就是
 * 永久 null，模型数据全同步对了也只会画默认女仆皮。所以这里在真正要画的时候再取一次。</p>
 *
 * <p>取的是父类自己的 {@code ysmMaidRenderer} 字段（普通女仆用的就是它），不新建实例 ——
 * YSM 的工厂 lambda 会 {@code putstatic} 覆盖它的渲染器单例，两个实例会抢同一份渲染状态，
 * 结果是模型解析成功却一个像素都画不出来。字段为空时再反射调父类的
 * {@code initYsmModelRenderer(Context)} 补初始化一次，那时 YSM 一定已经加载完。</p>
 */
@OnlyIn(Dist.CLIENT)
public class PawnshopCustomerRenderer extends EntityMaidRenderer {

    private final EntityRendererProvider.Context context;

    /** 懒取的 YSM 女仆渲染器；null 表示还没取到（YSM 未装或尚未初始化）。 */
    private IGeoEntityRenderer<Mob> ysmRenderer;
    private boolean ysmResolved;

    public PawnshopCustomerRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.context = context;
    }

    @Override
    public void render(Mob entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        if (entity instanceof EntityMaid maid && maid.isYsmModel()) {
            IGeoEntityRenderer<Mob> renderer = ysmRenderer();
            if (renderer != null && PawnshopYsmBridge.present(maid)) {
                IGeoEntity geo = renderer.getGeoEntity(entity);
                geo.setYsmModel(maid.getYsmModelId(), maid.getYsmModelTexture());
                if (maid.roamingVars != null) {
                    geo.updateRoamingVars(maid.roamingVars);
                }
                renderer.geoRender(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
                return;
            }
        }
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    @SuppressWarnings("unchecked")
    private IGeoEntityRenderer<Mob> ysmRenderer() {
        if (ysmResolved) {
            return ysmRenderer;
        }
        try {
            Field field = EntityMaidRenderer.class.getDeclaredField("ysmMaidRenderer");
            field.setAccessible(true);
            IGeoEntityRenderer<Mob> found = (IGeoEntityRenderer<Mob>) field.get(this);
            if (found == null) {
                Method init = EntityMaidRenderer.class.getDeclaredMethod(
                        "initYsmModelRenderer", EntityRendererProvider.Context.class);
                init.setAccessible(true);
                init.invoke(this, context);
                found = (IGeoEntityRenderer<Mob>) field.get(this);
            }
            ysmRenderer = found;
            ysmResolved = found != null;
        } catch (Throwable ignored) {
            // 父类字段改名就退回默认皮
        }
        return ysmRenderer;
    }
}
