package com.main.fast.entity.client;

import com.main.fast.entity.BossPhantomHero;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 昔日勇者的幻影 - 渲染器。
 *
 * <p>模型换成 Blockbench 的「樱花旅人」Bedrock 几何（见 {@link SakuraHeroModel}），
 * 动作沿用原来的 {@link PhantomHeroModel}（原版人形 + playerAnimator）。
 * 物品不再由原版 {@code ItemInHandLayer} 定位，改用 {@link SakuraHeroItemLayer}
 * 跟手骨，否则剑 / 弓会浮在新模型手的下方。</p>
 */
@OnlyIn(Dist.CLIENT)
public class PhantomHeroRenderer
        extends MobRenderer<BossPhantomHero, SakuraHeroModel> {

    public PhantomHeroRenderer(EntityRendererProvider.Context context) {
        super(context, new SakuraHeroModel(), 0.5F);

        this.addLayer(new SakuraHeroItemLayer(this, context.getItemInHandRenderer()));
    }

    @Override
    public ResourceLocation getTextureLocation(BossPhantomHero entity) {
        return entity.getSkinTexture();
    }
}
