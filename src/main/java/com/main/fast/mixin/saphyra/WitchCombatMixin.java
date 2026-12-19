package com.main.fast.mixin.saphyra;

import com.hp.saphyrareborn.boss.witch.WitchCombat;
import com.hp.saphyrareborn.boss.witch.WitchSkill;
import com.hp.saphyrareborn.entity.WitchbossEntity;
import com.main.fast.compat.saphyra.WitchTelegraph;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 萨菲拉全部判定的红圈挂点；一/二阶段共用，不改动原版战斗逻辑。 */
@Mixin(value = WitchCombat.class, remap = false)
public abstract class WitchCombatMixin {
    @Shadow @Final private WitchbossEntity boss;
    @Shadow private WitchSkill skill;
    @Shadow private int skillTick;
    @Shadow private boolean phase2;
    @Shadow private double anchorX;
    @Shadow private double anchorY;
    @Shadow private double anchorZ;
    @Shadow private float anchorYaw;
    @Shadow private double dirX;
    @Shadow private double dirZ;

    @Unique private WitchSkill fast$skillBefore;
    @Unique private int fast$tickBefore;

    @Unique
    private WitchCombat fast$self() {
        return (WitchCombat) (Object) this;
    }

    @Inject(method = "tick", at = @At("HEAD"), remap = false)
    private void fast$onTickHead(CallbackInfo ci) {
        if (!boss.isAlive()) WitchTelegraph.onReset(fast$self(), boss);
    }

    @Inject(method = "fireCrescentFan", at = @At("RETURN"), remap = false)
    private void fast$afterCrescentFan(ServerLevel level, Vec3 origin, float baseYaw, int count,
                                       double spreadDeg, CallbackInfo ci) {
        WitchTelegraph.onCrescentFan(fast$self(), boss, origin, baseYaw, count, spreadDeg);
    }

    @Inject(method = "fireRadialCrescents", at = @At("RETURN"), remap = false)
    private void fast$afterRadialCrescents(ServerLevel level, Vec3 origin, float startYaw,
                                           int count, CallbackInfo ci) {
        WitchTelegraph.onCrescentRadial(fast$self(), boss, origin, startYaw, count);
    }

    /** tickSkill 收尾可能把 skill 置空，先保存本帧技能与 tick。 */
    @Inject(method = "tickSkill", at = @At("HEAD"), remap = false)
    private void fast$beforeSkill(ServerLevel level, LivingEntity target, CallbackInfo ci) {
        fast$skillBefore = skill;
        fast$tickBefore = skillTick + 1;
    }

    @Inject(method = "tickSkill", at = @At("RETURN"), remap = false)
    private void fast$afterSkill(ServerLevel level, LivingEntity target, CallbackInfo ci) {
        WitchTelegraph.onSkillTick(fast$self(), boss, fast$skillBefore, fast$tickBefore,
                phase2, anchorX, anchorY, anchorZ, anchorYaw, dirX, dirZ, skill);
    }

    @Inject(method = "cancelSkill", at = @At("RETURN"), remap = false)
    private void fast$afterCancel(CallbackInfo ci) {
        WitchTelegraph.onSkillCancelled(fast$self(), boss);
    }

    @Inject(method = "resetFight", at = @At("RETURN"), remap = false)
    private void fast$afterReset(CallbackInfo ci) {
        WitchTelegraph.onReset(fast$self(), boss);
    }
}
