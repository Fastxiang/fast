package com.main.fast.mixin.saphyra;

import com.hp.saphyrareborn.boss.nameless.NamelessCombat;
import com.hp.saphyrareborn.boss.nameless.NamelessSkill;
import com.hp.saphyrareborn.entity.NamelessEntity;
import com.main.fast.compat.saphyra.NamelessCombatTweaks;
import com.main.fast.compat.saphyra.NamelessProjectileLocks;
import com.main.fast.compat.saphyra.NamelessTelegraph;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 无名守门人（Saphyra Reborn 的 {@link NamelessCombat}）的行为改写 + 全部伤害判定的范围预警挂点。
 *
 * <p>行为改写只有两处，都是把原版 tick 方法在 HEAD 替换成 {@link NamelessCombatTweaks} 的版本：
 * 跳劈 FLOAT 改为“起跳后锁定落点红圈 1.5 秒再瞬移落刀”，三连环 GROUND 改为第一环之后停 1 秒再爆后两环。
 * 其余只读战斗状态、在动作时间轴上通知 {@link NamelessTelegraph} 发 {@code BossTelegraph} 包。
 * 方法名/字段名都是 saphyra 自己的非混淆名，所以整个 mixin 用 remap = false。</p>
 */
@Mixin(value = NamelessCombat.class, remap = false)
public abstract class NamelessCombatMixin {

    @Shadow
    @Final
    private NamelessEntity boss;

    @Shadow
    private NamelessSkill skill;

    @Shadow
    private int skillTick;

    @Shadow
    private boolean phase2;

    @Shadow
    private double anchorX;

    @Shadow
    private double anchorY;

    @Shadow
    private double anchorZ;

    @Shadow
    private float anchorYaw;

    @Shadow
    private double rotDirX;

    @Shadow
    private double rotDirZ;

    @Unique
    private float fast$savedYRot;

    @Unique
    private boolean fast$yawLocked;

    @Unique
    private NamelessCombat fast$self() {
        return (NamelessCombat) (Object) this;
    }

    /** 新起手（含 repeats 的每一轮重放）：清掉上一轮的技能预警，按技能布置起手预警。 */
    @Unique
    @Inject(method = "begin", at = @At("RETURN"), remap = false)
    private void fast$onBegin(ServerLevel level, CallbackInfo ci) {
        NamelessTelegraph.onBegin(fast$self(), boss, skill, phase2);
    }

    /** 每个技能帧结算完毕（伤害判定已发生、anchor/rotDir 已写入）后同步本帧的预警与命中闪光。 */
    @Unique
    @Inject(method = "tickSkill", at = @At("RETURN"), remap = false)
    private void fast$onSkillTick(ServerLevel level, CallbackInfo ci) {
        NamelessTelegraph.onSkillTick(fast$self(), boss, skill, skillTick, phase2,
                anchorX, anchorY, anchorZ, anchorYaw, rotDirX, rotDirZ);
    }

    /** 技能被打断、破盾、转阶段或被玩家死亡重置时的统一清理入口。 */
    @Unique
    @Inject(method = "cancelSkill", at = @At("RETURN"), remap = false)
    private void fast$onCancelSkill(CallbackInfo ci) {
        NamelessTelegraph.onSkillCleared(fast$self(), boss);
    }

    /** 技能自然结束（skill 已置空）时清掉剩余技能预警；还有 repeats 时 begin 已处理过。 */
    @Unique
    @Inject(method = "finishOrRepeat", at = @At("RETURN"), remap = false)
    private void fast$onFinishOrRepeat(ServerLevel level, boolean aborted, CallbackInfo ci) {
        if (skill == null) NamelessTelegraph.onSkillCleared(fast$self(), boss);
    }

    /** 玩家死亡后 resetFight：技能预警和飞行中的剑波一起清空。 */
    @Unique
    @Inject(method = "resetFight", at = @At("RETURN"), remap = false)
    private void fast$onResetFight(CallbackInfo ci) {
        NamelessTelegraph.onReset(fast$self(), boss);
    }

    /** 每 tick 先处理到期的延迟投射物出手；一旦死亡/被移除就撤掉所有仍在倒计时的预警。 */
    @Unique
    @Inject(method = "tick", at = @At("HEAD"), remap = false)
    private void fast$onTickHead(CallbackInfo ci) {
        if (boss.isAlive()) {
            NamelessProjectileLocks.tick(fast$self(), boss, (NamelessCombatAccess) (Object) this);
        } else {
            NamelessTelegraph.onDeath(fast$self(), boss);
        }
    }

    /**
     * 投射物出手前拦截：
     * ONCE 的 t22 剑波被取消并排到锁定圈走满 30t 后（t30）再发；
     * DOUBLE_ONCE / SUPER / FLOAT / SHIELD 的剑波在出手前把 Boss 朝向临时改成锁定方向。
     * 我方延迟释放（emitting）时原样放行。
     */
    @Unique
    @Inject(method = "fireWaveFan", at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$beforeWaveFan(ServerLevel level, int count, double spreadDeg, CallbackInfo ci) {
        NamelessProjectileLocks.WaveFanDecision decision = NamelessProjectileLocks.beforeWaveFan(
                fast$self(), boss, skill, skillTick, level, count, spreadDeg);
        if (decision.cancel()) {
            ci.cancel();
        } else if (decision.overrideYaw()) {
            fast$savedYRot = boss.getYRot();
            fast$yawLocked = true;
            boss.setYRot(decision.yaw());
        }
    }

    /** fireWaveFan 返回后恢复 Boss 原朝向；锁定朝向只影响这一轮剑波的发射方向。 */
    @Unique
    @Inject(method = "fireWaveFan", at = @At("RETURN"), remap = false)
    private void fast$afterWaveFan(ServerLevel level, int count, double spreadDeg, CallbackInfo ci) {
        if (fast$yawLocked) {
            fast$yawLocked = false;
            boss.setYRot(fast$savedYRot);
        }
        NamelessProjectileLocks.afterWaveFan(fast$self(), boss);
    }

    /** 腐雨弹幕也统一延后到“锁定圈出现后 1.5 秒”再执行原版 throwRotRain。 */
    @Unique
    @Inject(method = "throwRotRain", at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$beforeThrowRotRain(ServerLevel level, CallbackInfo ci) {
        if (NamelessProjectileLocks.suppressRotRain(fast$self())) ci.cancel();
    }

    // ---------------------------------------------------------------
    // 招式改写
    // ---------------------------------------------------------------

    /** 跳劈：HEAD 取消原版 tickFloat（原版在 t21 会朝目标改速度追踪），换成固定落点红圈 1.5 秒后落刀。 */
    @Unique
    @Inject(method = "tickFloat", at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$tickFloat(ServerLevel level, int t, CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(NamelessCombatTweaks.tickFloat(fast$self(), boss,
                (NamelessCombatAccess) (Object) this, level, t));
    }

    /** 三连环：HEAD 取消原版 tickGround，按新时间轴调用原版 detonateGroundRing。 */
    @Unique
    @Inject(method = "tickGround", at = @At("HEAD"), cancellable = true, remap = false)
    private void fast$tickGround(ServerLevel level, int t, CallbackInfo ci) {
        NamelessCombatTweaks.tickGround(fast$self(), boss, (NamelessCombatAccess) (Object) this, level, t);
        ci.cancel();
    }

    /**
     * 原版 tickSkill 在 skillTick >= duration/repeatInterval 时会调用 finishOrRepeat。
     * FLOAT 的枚举 duration 只有 30t，而新跳劈要到 t57 才收招，所以这里把它在该帧的收尾调用挡到 t57；
     * 其它技能、以及 FLOAT 被中止（aborted=true）或已到 t57 时，都原样调用原版 finishOrRepeat。
     */
    @Unique
    @Redirect(
            method = "tickSkill",
            at = @At(value = "INVOKE",
                    target = "Lcom/hp/saphyrareborn/boss/nameless/NamelessCombat;finishOrRepeat(Lnet/minecraft/server/level/ServerLevel;Z)V"),
            remap = false
    )
    private void fast$delayFloatFinish(NamelessCombat self, ServerLevel level, boolean aborted) {
        if (!aborted && skill == NamelessSkill.FLOAT && skillTick < NamelessCombatTweaks.FLOAT_END_TICK) {
            return;
        }
        ((NamelessCombatAccess) (Object) this).fast$finishOrRepeat(level, aborted);
    }
}
