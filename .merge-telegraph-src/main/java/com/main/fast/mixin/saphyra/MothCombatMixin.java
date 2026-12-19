package com.main.fast.mixin.saphyra;

import com.hp.saphyrareborn.boss.moth.MothCombat;
import com.hp.saphyrareborn.boss.moth.MothSkill;
import com.hp.saphyrareborn.entity.MothbossEntity;
import com.main.fast.compat.saphyra.MothTelegraph;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 象牙恶魔全部判定的红圈挂点；不修改任何伤害或时间轴。 */
@Mixin(value = MothCombat.class, remap = false)
public abstract class MothCombatMixin {
    @Shadow @Final private MothbossEntity boss;
    @Shadow private MothSkill skill;
    @Shadow private int skillTick;
    @Shadow private int clock;
    @Shadow private boolean phase2;
    @Shadow private int counterTick;
    @Shadow private double dirX;
    @Shadow private double dirZ;

    @Unique private MothSkill fast$skillBefore;
    @Unique private int fast$tickBefore;

    @Unique
    private MothCombat fast$self() {
        return (MothCombat) (Object) this;
    }

    /** 死亡后不再有 tickSkill，主动撤掉固定的落雷圈/通道预警。 */
    @Inject(method = "tick", at = @At("HEAD"), remap = false)
    private void fast$onTickHead(CallbackInfo ci) {
        if (!boss.isAlive()) MothTelegraph.onReset(fast$self(), boss);
    }

    /** clock 在 tick 开头自增，tickStrikes 在 skillTick 之前执行。 */
    @Inject(method = "tickStrikes", at = @At("HEAD"), remap = false)
    private void fast$beforeStrikes(ServerLevel level, CallbackInfo ci) {
        if (boss.isAlive()) MothTelegraph.onClock(fast$self(), boss, clock);
    }

    @Inject(method = "scheduleBolt", at = @At("RETURN"), remap = false)
    private void fast$afterScheduleBolt(ServerLevel level, double x, double y, double z, int delay,
                                       double radius, double height, double multiplier, double grief,
                                       CallbackInfo ci) {
        MothTelegraph.onStrikeScheduled(fast$self(), boss, clock, x, y, z, delay, radius);
    }

    @Inject(method = "spawnStormWave", at = @At("RETURN"), remap = false)
    private void fast$afterSpawnWave(ServerLevel level, float yawDeg, double multiplier,
                                     double grief, CallbackInfo ci) {
        MothTelegraph.onWaveSpawned(fast$self(), boss, yawDeg);
    }

    /** tickSkill 内部的 finish() 会在 RETURN 前把 skill 置空，所以 HEAD 先保存技能与本次 t。 */
    @Inject(method = "tickSkill", at = @At("HEAD"), remap = false)
    private void fast$beforeSkill(ServerLevel level, CallbackInfo ci) {
        fast$skillBefore = skill;
        fast$tickBefore = skillTick + 1;
    }

    @Inject(method = "tickSkill", at = @At("RETURN"), remap = false)
    private void fast$afterSkill(ServerLevel level, CallbackInfo ci) {
        MothTelegraph.onSkillTick(fast$self(), boss, fast$skillBefore, fast$tickBefore,
                phase2, counterTick, dirX, dirZ, skill);
    }

    @Inject(method = "cancelSkill", at = @At("RETURN"), remap = false)
    private void fast$afterCancel(CallbackInfo ci) {
        MothTelegraph.onSkillCancelled(fast$self(), boss);
    }

    @Inject(method = "resetFight", at = @At("RETURN"), remap = false)
    private void fast$afterReset(CallbackInfo ci) {
        MothTelegraph.onReset(fast$self(), boss);
    }
}
