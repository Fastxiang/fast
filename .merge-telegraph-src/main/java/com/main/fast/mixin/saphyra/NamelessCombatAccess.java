package com.main.fast.mixin.saphyra;

import com.hp.saphyrareborn.boss.nameless.NamelessCombat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * 只给 {@link com.main.fast.compat.saphyra.NamelessCombatTweaks} 用的访问器：
 * NamelessCombat 的锚点字段和几个私有判定辅助方法原样暴露给 fast，
 * 不复制任何伤害/粒子公式，行为改动仍然只有“何时调用哪个原方法”。
 */
@Mixin(value = NamelessCombat.class, remap = false)
public interface NamelessCombatAccess {

    @Accessor("anchorX")
    double fast$getAnchorX();

    @Accessor("anchorX")
    void fast$setAnchorX(double value);

    @Accessor("anchorY")
    double fast$getAnchorY();

    @Accessor("anchorY")
    void fast$setAnchorY(double value);

    @Accessor("anchorZ")
    double fast$getAnchorZ();

    @Accessor("anchorZ")
    void fast$setAnchorZ(double value);

    @Accessor("anchorYaw")
    float fast$getAnchorYaw();

    @Accessor("anchorYaw")
    void fast$setAnchorYaw(float value);

    @Accessor("phase2")
    boolean fast$isPhase2();

    @Invoker("lockAnchor")
    void fast$lockAnchor();

    @Invoker("anchorPos")
    Vec3 fast$anchorPos();

    @Invoker("hitAround")
    void fast$hitAround(ServerLevel level, Vec3 center, double radius, double multiplier, double rot);

    @Invoker("hitRing")
    void fast$hitRing(ServerLevel level, Vec3 center, double innerRadius, double outerRadius,
                      double multiplier, double rot);

    @Invoker("detonateGroundRing")
    void fast$detonateGroundRing(ServerLevel level, double innerR, double outerR, double pillarR,
                                 int pillarCount, double multiplier, double rot, int slamTicks, float pitch);

    @Invoker("sound")
    void fast$sound(ServerLevel level, String id, SoundSource source, float volume, float pitch);

    @Invoker("fireWaveFan")
    void fast$fireWaveFan(ServerLevel level, int count, double spreadDeg);

    @Invoker("throwRotRain")
    void fast$throwRotRain(ServerLevel level);

    @Invoker("finishOrRepeat")
    void fast$finishOrRepeat(ServerLevel level, boolean aborted);
}
