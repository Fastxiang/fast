package com.main.fast.blade;

import net.minecraft.util.Mth;
import com.main.fast_irons_spellbooks_addition.api.blade.BladeFrame;
import static com.main.fast_irons_spellbooks_addition.api.blade.BladeMotion.*;
import static com.main.fast.blade.TwinBladeMoves.*;

/** The two hands have their own local right-handed tracks. Mirror once at render time. */
final class TwinBladeRig {
    private static final Grip MAIN_READY = grip(.53,-.57,-1.00, 68,52,-42);
    private static final Grip OFF_READY = grip(.49,-.63,-.91, 105,29,-66);
    static final BladeFrame READY = BladeFrame.dual(MAIN_READY, OFF_READY, 3, 8, -3);
    private static final Grip MAIN_CHARGE = grip(.32,-.41,-1.02,-39,-69,-12);
    private static final Grip OFF_CHARGE = grip(.30,-.49,-.82,-42,-75,10);
    private static final Grip HIGH = grip(.58,-.23,-.80,72,79,-30);
    private static final Grip LOW = grip(.61,-.71,-.83,-17,58,-16);

    private record Stroke(Arc arc, Grip coil, Grip contact, Grip follow) {
        Grip play(float age, float load, float hit, float end) {
            if (age < hit) return arc.swing(coil, contact, (age-load)/(hit-load), false);
            return arc.swing(contact, follow, (age-hit)/(end-hit), true);
        }
    }
    private static Stroke sweep(int plane, int wind, int contact, int finish,
            double x, double y, double z, double hx, double hy, double hz, double ex, double ey, double ez) {
        Arc arc = new Arc(plane, wind, contact, finish);
        return new Stroke(arc, arc.pose(x,y,z,wind), arc.pose(hx,hy,hz,contact), arc.pose(ex,ey,ez,finish));
    }

    private static final Stroke[] CUTS = {
        sweep(16, 99, 3,-93, .72,-.22,-.78, .14,-.39,-1.20, -.26,-.56,-.93),
        sweep(24,-88,-5,106, -.24,-.61,-.91, .23,-.40,-1.19, .74,-.13,-.82),
        sweep(-58,68, 0,-109, .59,-.74,-.84, .27,-.41,-1.18, .02,.11,-.84),
        sweep(61,121, 5,-71, .51,.13,-.75, .18,-.32,-1.22, -.09,-.70,-.95),
        sweep(-14,26,-6,-8, .49,-.47,-.63, .17,-.32,-1.36, .14,-.35,-1.40),
        sweep(43,112,-5,-81, .64,.09,-.74, .15,-.27,-1.27, -.17,-.63,-1.09)
    };
    // Cross at different depths, not with both hilts in the same place.
    private static final Stroke CROSS_OFF = sweep(46,103,-7,-74, .64,-.06,-.81, .16,-.47,-1.04, -.16,-.76,-.83);
    // The accelerated section leaves barely one tick for each hand to re-cock. Land
    // the descending stroke outside and the rising stroke inside, ready for the return.
    private static final Stroke FAST_DROP = sweep(-52,-100,-2,61, .04,.08,-.84, .23,-.31,-1.16, .58,-.64,-.90);
    private static final Stroke FAST_RISE = sweep(-40,64,0,-91, .58,-.68,-.90, .26,-.42,-1.18, -.14,-.12,-.91);
    private static final Stroke FAST_IN = sweep(4,83,3,-93, .68,-.35,-.82, .16,-.41,-1.21, -.24,-.50,-.94);
    private static final Stroke FAST_STAB = sweep(16,52,-6,-8, .61,-.36,-.69, .17,-.32,-1.36, .14,-.35,-1.40);

    private static Stroke stroke(Beat beat, int hand) {
        if (beat.finisher() && hand == 1) return CROSS_OFF;
        if (beat.tick() == 33) return FAST_DROP;
        if (beat.tick() == 35) return FAST_RISE;
        if (beat.tick() == 37) return FAST_IN;
        if (beat.tick() == 43) return FAST_STAB;
        return CUTS[beat.cut().ordinal()];
    }

    static BladeFrame sample(int id, float age, BladeFrame start) {
        if (id == IDLE || age >= of(id).duration()) return READY;
        if (id == STARBURST) return starburst(age, start);
        Move move = of(id);
        Beat beat = move.beats().get(0);
        float hit = beat.tick();
        float load = hit - (beat.finisher() ? 3.2F : 2.55F);
        float end = hit + (beat.finisher() ? 3.4F : 2.7F);
        float recover = ease((age - end)/(move.duration()-end));
        float side = beat.hand() == 0 ? 1 : -1;
        Grip a = comboHand(0,start.main(),beat,age,load,end,recover);
        Grip b = comboHand(1,start.off(),beat,age,load,end,recover);
        float prep = ease(age/load);
        float release = ease((age-load)/(hit+.8F-load));
        float pitch = beat.finisher() ? Mth.lerp(release,-13,22) : Mth.lerp(release,id == 2 ? 11 : -5,id == 2 ? -6 : id == 3 ? 16 : 9);
        float yaw = beat.finisher() ? Mth.lerp(release,-9,5) : side*Mth.lerp(release,22,-24);
        float roll = side*Mth.lerp(release,-8,7);
        return BladeFrame.dual(a,b,body(start.pitch(),pitch,READY.pitch(),prep,recover),
                body(start.yaw(),yaw,READY.yaw(),prep,recover),body(start.roll(),roll,READY.roll(),prep,recover));
    }

    private static float body(float start, float peak, float rest, float prep, float recover) {
        return Mth.lerp(recover, Mth.lerp(prep,start,peak), rest);
    }

    private static Grip comboHand(int hand, Grip start, Beat beat, float age, float load, float end, float recover) {
        Grip rest = READY.hand(hand);
        if (beat.hand() != hand && !beat.finisher()) {
            Grip guard = beat.cut() == Cut.IN ? LOW : HIGH;
            return start.blend(guard,ease(age/(load+.8F))).blend(rest,recover);
        }
        Stroke s = stroke(beat,hand);
        if (age < load) return start.blend(s.coil,ease(age/load));
        return s.play(age,load,beat.tick(),end).blend(rest,recover);
    }

    private static BladeFrame starburst(float age, BladeFrame start) {
        Grip main = flurryHand(0,age,start.main(),MAIN_CHARGE);
        Grip off = flurryHand(1,age,start.off(),OFF_CHARGE);
        float pitch = -5, yaw = 0, roll = 0;
        for (Beat beat : of(STARBURST).beats()) {
            float delta = age-beat.tick();
            float side = beat.hand() == 0 ? 1 : -1;
            if (beat.finisher()) {
                float lift = ease((delta+7)/4);
                float drive = ease((delta+3)/3.8F);
                pitch += lift*Mth.lerp(drive,-11,30);
                yaw += lift*Mth.lerp(drive,-8,6);
                roll += lift*Mth.lerp(drive,-6,5);
            } else {
                float weight = delta < .5F ? ease((delta+2.5F)/3) : ease((3.5F-delta)/3);
                float twist = beat.cut() == Cut.OUT ? 19 : -19;
                yaw += side*twist*weight;
                roll -= side*twist*.34F*weight;
                pitch += (beat.cut() == Cut.RISE ? -4 : beat.cut() == Cut.THRUST ? 18 : 11)*weight;
            }
        }
        float prep = ease(age/4.6F), settle = ease((age-58.4F)/5.6F);
        return BladeFrame.dual(main,off,body(start.pitch(),pitch,READY.pitch(),prep,settle),
                body(start.yaw(),yaw,READY.yaw(),prep,settle),body(start.roll(),roll,READY.roll(),prep,settle));
    }

    private static Grip flurryHand(int hand, float age, Grip start, Grip charge) {
        if (age < 4.6F) return start.blend(charge,ease(age/4.6F));
        Grip previous = charge;
        float last = 4.6F;
        for (Beat beat : of(STARBURST).beats()) {
            if (beat.hand() != hand && !beat.finisher()) continue;
            Stroke s = stroke(beat,hand);
            float hit = beat.tick();
            float span = beat.finisher() ? 3.2F : hit < 33 ? 2.02F : 1.48F;
            float load = hit-span, end = hit+span;
            if (age < load) {
                // Give the final X its own high catch before both blades accelerate.
                if (beat.finisher()) {
                    float catchAt = load-1.15F;
                    if (age < catchAt) return previous.blend(HIGH,ease((age-last)/(catchAt-last)));
                    return HIGH.blend(s.coil,ease((age-catchAt)/(load-catchAt)));
                }
                return previous.blend(s.coil,ease((age-last)/(load-last)));
            }
            if (age < end) return s.play(age,load,hit,end);
            last = end;
            previous = s.follow;
        }
        return previous.blend(READY.hand(hand),ease((age-last)/(of(STARBURST).duration()-last)));
    }

    // Sample the actual hilt and blade, rather than drawing an unrelated sine-wave slash.
    static org.joml.Vector3f trail(Beat beat, int hand, float side, float u) {
        Stroke s = stroke(beat,hand);
        Grip g = s.play(u,0,.5F,1);
        float length = beat.cut() == Cut.THRUST ? .38F+.82F*u : 1.14F;
        return new org.joml.Vector3f(0,length,0).rotate(g.rotation(side))
                .add(side*g.x()*.68F, 1.48F+g.y()*.82F, g.z()*.65F);
    }

    private TwinBladeRig() {}
}
