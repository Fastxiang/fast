package com.main.fast.pawnshop.trade.client;

import com.main.fast.entity.client.PhantomHeroLayers;
import com.main.fast.pawnshop.trade.PawnshopCustomerSkins;
import com.main.fast.pawnshop.trade.PawnshopGuest;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 原版皮肤客人的渲染器：{@link PlayerModel} + 64×64 默认皮肤。
 *
 * <p>模型复用 {@link PhantomHeroLayers#bake(float, float)} 烘焙的玩家网格（原版厚度 0.5 / 0.25）：
 * 原版 {@code PlayerModel} 的第二层（外套 / 袖子 / 裤腿）挂在 root 上，{@code HumanoidModel}
 * 的 {@code renderToBuffer} 只画 {@code headParts + bodyParts}，直接拿 {@code ModelLayers.PLAYER}
 * 用会整个第二层不显示 —— 必须用那份「把第二层挂到身体部件下」的烘焙结果。</p>
 */
@OnlyIn(Dist.CLIENT)
public class PawnshopGuestRenderer extends MobRenderer<PawnshopGuest, PlayerModel<PawnshopGuest>> {

    public PawnshopGuestRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(PhantomHeroLayers.bake(0.5F, 0.25F), false), 0.45F);
    }

    @Override
    public ResourceLocation getTextureLocation(PawnshopGuest entity) {
        return PawnshopCustomerSkins.textureOf(entity.skin());
    }
}
