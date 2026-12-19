package com.main.fast.blade;

import com.main.fast.entity.BossMysteriousBlackCloakedSwordsman;

import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;

/**
 * 黑衣剑士的渲染器：玩家模型 + 双剑手持层。
 */
public final class BlackSwordsmanRenderer
        extends HumanoidMobRenderer<BossMysteriousBlackCloakedSwordsman, BlackSwordsmanModel> {

    public BlackSwordsmanRenderer(EntityRendererProvider.Context context) {
        super(context, new BlackSwordsmanModel(context.bakeLayer(ModelLayers.PLAYER)), 0.6F);
        this.addLayer(new TwinBladeHandLayer(this));
    }

    @Override
    public ResourceLocation getTextureLocation(BossMysteriousBlackCloakedSwordsman entity) {
        return entity.getSkinTexture();
    }
}
