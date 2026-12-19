package com.main.fast.mixin.saphyra;

import com.hp.saphyrareborn.boss.puppet.PuppetCombat;
import com.hp.saphyrareborn.boss.puppet.PuppetSkill;
import com.hp.saphyrareborn.entity.PuppetOfYivaNemorEntity;
import com.main.fast.compat.saphyra.PuppetTelegraph;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 伊瓦的傀儡全部判定的红圈挂点；不改动原版伤害、时序或实体行为。 */
@Mixin(value = PuppetCombat.class, remap = false)
public abstract class PuppetCombatMixin {
    @Shadow @Final private PuppetOfYivaNemorEntity boss;
    @Shadow private PuppetSkill skill;
    @Shadow private int skillTick;
    @Shadow private boolean phase2;
    @Shadow private boolean fourthLanded;
    @Shadow private double dirX;
    @Shadow private double dirZ;
    @Shadow private double originX;
    @Shadow private double originY;
    @Shadow private double originZ;
    @Shadow private double crossX;
    @Shadow private double crossY;
    @Shadow private double crossZ;

    @Unique private PuppetSkill fast$skillBefore;
    @Unique private int fast$tickBefore;

    @Unique
    private PuppetCombat fast$self() {
        return (PuppetCombat) (Object) this;
    }

    @Inject(method = "tick", at = @At("HEAD"), remap = false)
    private void fast$onTickHead(CallbackInfo ci) {
        if (!boss.isAlive()) PuppetTelegraph.onReset(fast$self(), boss);
    }

    @Inject(method = "spawnInfernoWave", at = @At("RETURN"), remap = false)
    private void fast$afterSpawnWave(ServerLevel level, float yawDeg, double multiplier,
                                     double rotting, CallbackInfo ci) {
        PuppetTelegraph.onWaveSpawned(fast$self(), boss, yawDeg);
    }

    /** tickSkill 的收尾会把 skill 置空，先保存本帧真正结算的技能与 tick。 */
    @Inject(method = "tickSkill", at = @At("HEAD"), remap = false)
    private void fast$beforeSkill(ServerLevel level, LivingEntity target, CallbackInfo ci) {
        fast$skillBefore = skill;
        fast$tickBefore = skillTick + 1;
    }

    @Inject(method = "tickSkill", at = @At("RETURN"), remap = false)
    private void fast$afterSkill(ServerLevel level, LivingEntity target, CallbackInfo ci) {
        PuppetTelegraph.onSkillTick(fast$self(), boss, fast$skillBefore, fast$tickBefore,
                phase2, fourthLanded, dirX, dirZ, originX, originY, originZ,
                crossX, crossY, crossZ, skill);
    }

    @Inject(method = "cancelSkill", at = @At("RETURN"), remap = false)
    private void fast$afterCancel(CallbackInfo ci) {
        PuppetTelegraph.onSkillCancelled(fast$self(), boss);
    }

    @Inject(method = "resetFight", at = @At("RETURN"), remap = false)
    private void fast$afterReset(CallbackInfo ci) {
        PuppetTelegraph.onReset(fast$self(), boss);
    }
}
