package com.main.fast.mixin;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.main.fast.pawnshop.PawnshopTravel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 魂符使用后立刻同步当前维度的物品存档。
 *
 * <p>魂符（{@code touhou_little_maid:smart_slab}）是跨维度共享的同一份，
 * 在当铺里用掉之后当铺档必须马上没有它 —— 否则掉线/崩服后重进，
 * 存档里那份魂符会「复活」，变成刷魂符。</p>
 *
 * <p>HEAD 先记下附近女仆：RETURN 时多出来的就是这次放出来的。
 * 女仆的物品不认魂符里带的那份，而是按<b>放出来时所在的维度</b>取档：
 * 主世界用 {@code maidOrigins}、当铺用 {@code maidShopStates}；
 * 没有档才当作首次进入（当前状态 = 主世界档，当铺档空）。</p>
 *
 * <p>方法名必须写 SRG：{@code useOn} 是原版 {@code Item#useOn} 的重写，
 * 模组发布 jar 里被 reobf 成 {@code m_6225_}，写官方名在运行期找不到目标。</p>
 */
@Mixin(targets = "com.github.tartaricacid.touhoulittlemaid.item.ItemSmartSlab")
public class SmartSlabSyncMixin {

    @Inject(method = "m_6225_(Lnet/minecraft/world/item/context/UseOnContext;)Lnet/minecraft/world/InteractionResult;",
            at = @At("HEAD"), remap = false)
    private void fast$rememberMaids(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
        Player player = context.getPlayer();
        if (player instanceof ServerPlayer serverPlayer) {
            PawnshopTravel.debugSlot("魂符 useOn 进入", serverPlayer);
            PawnshopTravel.rememberMaids(serverPlayer);
        }
    }

    @Inject(method = "m_6225_(Lnet/minecraft/world/item/context/UseOnContext;)Lnet/minecraft/world/InteractionResult;",
            at = @At("RETURN"), remap = false)
    private void fast$syncAfterUse(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
        Player player = context.getPlayer();
        if (player instanceof ServerPlayer serverPlayer) {
            PawnshopTravel.afterSlabUse(serverPlayer);
        }
    }

    /**
     * 收起女仆时按所在维度更新她的档。
     *
     * <p>魂符只搬人，物品靠维度档：收起时不更新，主世界给她换的背包/放的东西
     * 会停在上一份旧档里，回主世界放出来就被覆盖没了。</p>
     */
    @Inject(method = "storeMaidData", at = @At("HEAD"), remap = false)
    private static void fast$rememberMaidState(ItemStack stack, EntityMaid maid, CallbackInfo ci) {
        PawnshopTravel.rememberMaidState(maid);
    }
}

