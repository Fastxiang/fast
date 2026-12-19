package com.main.fast.mixin.saphyra;

import com.hp.saphyrareborn.procedures.PlayerJoinedWorldProcedure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 删掉 Saphyra Reborn 的开局送礼与开场剧情。
 *
 * <p>原版逻辑全部集中在 {@code PlayerJoinedWorldProcedure#onPlayerLoggedIn}：
 * <ol>
 *   <li>给第一次进服的玩家塞一个「赤日徽记」（{@code SIGIL_OF_THE_RED_SUN}）；</li>
 *   <li>在聊天栏弹出开场引导 {@code text.saphyra_reborn.story.join_clocktower}。</li>
 * </ol>
 * 在入口直接取消后，两件事都不会发生；其余进度变量同步、Boss 战和物品获取都不受影响。
 * 该事件处理器是 saphyra 自己的非混淆类，因此整个 mixin 用 remap = false。</p>
 */
@Mixin(value = PlayerJoinedWorldProcedure.class, remap = false)
public abstract class PlayerJoinedWorldProcedureMixin {

    @Inject(method = "onPlayerLoggedIn", at = @At("HEAD"), cancellable = true, remap = false)
    private static void fast$skipStarterGiftAndStory(CallbackInfo ci) {
        ci.cancel();
    }
}
