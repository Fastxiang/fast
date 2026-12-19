package com.main.fast.mixin.pawnshop;

import com.main.fast.pawnshop.PawnshopLayout;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

import net.puffish.skillsmod.client.SkillsClientMod;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;

/**
 * 当铺维度禁用技能树界面。
 *
 * <p>K 键、{@code /skills} 命令、服务端发的打开界面包，最后都汇到
 * {@code SkillsClientMod#openScreen}，在入口处直接取消即可；K 键本身再拦一道，
 * 界面万一已经开着就顺手关掉。</p>
 */
@Mixin(value = SkillsClientMod.class, remap = false)
public abstract class PuffishSkillsScreenMixin {

    @Inject(method = "openScreen", at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$blockInPawnshop(Optional<ResourceLocation> categoryId, CallbackInfo ci) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null
                && PawnshopLayout.dimension.equals(minecraft.player.level().dimension())) {
            ci.cancel();
        }
    }

    @Inject(method = "onOpenKeyPress", at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$blockKeyInPawnshop(CallbackInfo ci) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null
                || !PawnshopLayout.dimension.equals(minecraft.player.level().dimension())) {
            return;
        }
        if (minecraft.screen != null
                && "net.puffish.skillsmod.client.gui.SkillsScreen"
                        .equals(minecraft.screen.getClass().getName())) {
            minecraft.setScreen(null);
        }
        ci.cancel();
    }
}
