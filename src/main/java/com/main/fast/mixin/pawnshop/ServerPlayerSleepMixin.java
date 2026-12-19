package com.main.fast.mixin.pawnshop;

import com.mojang.datafixers.util.Either;
import com.main.fast.pawnshop.PawnshopLayout;
import com.main.fast.pawnshop.PawnshopManager;
import com.main.fast.pawnshop.trade.PawnshopDayCycle;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.ForgeEventFactory;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/**
 * 当铺里「打烊后随时能睡」。
 *
 * <p>原版 {@code ServerPlayer#startSleepInBed} 的流程（1.20.1 源码）：</p>
 * <pre>
 * if (!this.level().dimensionType().natural()) return NOT_POSSIBLE_HERE;   // 当铺 natural=true，通过
 * ...
 * this.setRespawnPosition(...);
 * if (!ForgeEventFactory.fireSleepingTimeCheck(this, optAt)) return NOT_POSSIBLE_NOW;  // ← 只卡这里
 * ... 检查附近怪物 ...
 * Either&lt;...&gt; either = super.startSleepInBed(pos)...
 * </pre>
 * <p>所以白天不能睡的唯一门槛就是 {@code fireSleepingTimeCheck}（内部是
 * {@code SleepingTimeCheckEvent} + {@code level.isDay()}）。这里只对
 * <b>当铺维度、自己槽位里的床</b> 返回 true，主世界和别的店保持原版。</p>
 *
 * <p>第二处注入在方法 RETURN：睡眠真正成功时 {@link Either#right()} 才有值，
 * 此时交给 {@link PawnshopDayCycle#onSlept} 过天（营业日 +1、动物过夜结算）。</p>
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerSleepMixin {

    @Redirect(
            method = "startSleepInBed",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/event/ForgeEventFactory;fireSleepingTimeCheck(Lnet/minecraft/world/entity/player/Player;Ljava/util/Optional;)Z",
                    remap = false
            )
    )
    private boolean fast$pawnshopSleepAnyTime(Player player, Optional<BlockPos> sleepingLocation) {
        if (PawnshopLayout.dimension.equals(player.level().dimension())
                && sleepingLocation.isPresent()
                && player instanceof ServerPlayer serverPlayer) {
            int slot = PawnshopManager.slotOf(serverPlayer);
            if (slot >= 0 && PawnshopLayout.inSlot(sleepingLocation.get(), slot)) {
                return true;
            }
        }
        return ForgeEventFactory.fireSleepingTimeCheck(player, sleepingLocation);
    }

    @Inject(method = "startSleepInBed", at = @At("RETURN"))
    private void fast$pawnshopSlept(BlockPos pos,
                                    CallbackInfoReturnable<Either<Player.BedSleepingProblem, Unit>> cir) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        Either<Player.BedSleepingProblem, Unit> result = cir.getReturnValue();
        if (result != null && result.right().isPresent()) {
            PawnshopDayCycle.onSlept(self, pos);
        }
    }
}
