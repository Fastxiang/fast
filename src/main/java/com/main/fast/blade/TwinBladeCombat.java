package com.main.fast.blade;

import com.main.fast.Fast;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import java.util.Comparator;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import static com.main.fast.blade.TwinBladeMoves.*;

@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class TwinBladeCombat {
    private static final Map<ServerPlayer, State> STATES = new WeakHashMap<>();
    private static final ResourceKey<DamageType> TWIN_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, Fast.id("twin_blades"));
    private static final DustParticleOptions BLACK_LIGHT = new DustParticleOptions(new Vector3f(0.57F, 0.68F, 1.0F), 0.73F);
    private static final DustParticleOptions GREEN_LIGHT = new DustParticleOptions(new Vector3f(0.23F, 1.0F, 0.83F), 0.73F);

    private static boolean canWield(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !player.isFallFlying() && !player.isSleeping()
                && !player.isSwimming() && !player.isUsingItem() && TwinBladeItem.hasPair(player);
    }

    static void request(ServerPlayer player, boolean starburst) {
        if (!canWield(player) || MagicData.getPlayerMagicData(player).isCasting()) return;
        State state = STATES.computeIfAbsent(player, key -> new State());
        if (!state.matches(player)) {
            state.move = state.previous = IDLE;
            state.comboUntil = -1;
            state.main = player.getMainHandItem();
            state.off = player.getOffhandItem();
        }
        int now = player.tickCount;
        if (now == state.lastInput) return;
        state.lastInput = now;
        if (starburst) {
            if (state.move == STARBURST || player.getCooldowns().isOnCooldown(BladeRegistry.ELUCIDATOR.get())
                    || player.getCooldowns().isOnCooldown(BladeRegistry.DARK_REPULSER.get())) return;
            if (state.move != IDLE && state.age(player) < of(state.move).link()) {
                if (state.age(player) >= 2) state.queued = STARBURST;
                return;
            }
            begin(player, state, STARBURST);
        } else if (state.move == IDLE) {
            begin(player, state, now <= state.comboUntil ? state.next : FIRST);
        } else if (state.move < STARBURST && state.queued != STARBURST && state.age(player) >= 2) {
            if (state.move < LAST && state.age(player) >= of(state.move).link()) begin(player, state, next(state.move));
            else state.queued = next(state.move);
        }
    }

    private static void begin(ServerPlayer player, State state, int move) {
        state.previous = state.move;
        state.previousAge = state.age(player);
        state.move = move;
        state.start = player.tickCount;
        state.queued = IDLE;
        state.contacts = 0;
        state.comboUntil = -1;
        if (move == STARBURST) {
            player.getCooldowns().addCooldown(BladeRegistry.ELUCIDATOR.get(), SPECIAL_COOLDOWN);
            player.getCooldowns().addCooldown(BladeRegistry.DARK_REPULSER.get(), SPECIAL_COOLDOWN);
            player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9F, 0.65F);
        }
        player.resetAttackStrengthTicker();
        sync(player, state, null);
    }

    @SubscribeEvent
    public static void cancelVanillaAttack(AttackEntityEvent event) {
        if (TwinBladeItem.hasPair(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        State state = STATES.get(player);
        if (state == null) return;
        if (!canWield(player) || !state.matches(player) || MagicData.getPlayerMagicData(player).isCasting()) {
            STATES.remove(player);
            if (state.move != IDLE) {
                state.move = state.previous = IDLE;
                sync(player, state, null);
            }
            return;
        }
        if (state.move == IDLE) {
            if (player.tickCount > state.comboUntil) STATES.remove(player);
            return;
        }
        Move move = of(state.move);
        int age = state.age(player);
        while (state.contacts < move.beats().size() && age >= move.beats().get(state.contacts).tick()) {
            Beat beat = move.beats().get(state.contacts++);
            strike(player, state, beat);
            if (!TwinBladeItem.hasPair(player)) {
                state.move = state.previous = IDLE;
                STATES.remove(player);
                sync(player, state, null);
                return;
            }
        }
        if (state.queued != IDLE && age >= move.link()) {
            begin(player, state, state.queued);
        } else if (age >= move.duration()) {
            state.next = next(state.move);
            state.comboUntil = state.move < LAST ? player.tickCount + 12 : -1;
            if (state.comboUntil < 0) STATES.remove(player);
            state.move = state.previous = IDLE;
            sync(player, state, null);
        }
    }

    @SubscribeEvent
    public static void track(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer watcher && event.getTarget() instanceof ServerPlayer target) {
            State state = STATES.get(target);
            if (state != null && state.move != IDLE) sync(target, state, watcher);
        }
    }

    private static void sync(ServerPlayer player, State state, ServerPlayer watcher) {
        BladeNetwork.syncTwin(player, state.move, state.age(player), state.previous, state.previousAge, watcher);
    }

    private static void strike(ServerPlayer player, State state, Beat beat) {
        boolean special = state.move == STARBURST;
        boolean finisher = beat.finisher();
        boolean thrust = beat.cut() == Cut.THRUST;
        ItemStack blade = beat.hand() == 0 ? state.main : state.off;
        Vec3 facing = Vec3.directionFromRotation(0, player.getYRot());
        double reach = finisher ? 3.8 : thrust ? 3.65 : 3.35;
        double arc = finisher ? 0.18 : thrust ? 0.86 : 0.38;
        playEffect(player, state, beat, facing, special);
        var targets = player.level().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(reach, 1.15, reach), target -> canHit(player, target, facing, reach, arc));
        targets.sort(Comparator.comparingDouble(player::distanceToSqr));
        // The timed strikes use their own cooldown tag rather than resetting a target's global timer.
        DamageSource source = new DamageSource(player.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(TWIN_DAMAGE), player);
        float base = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
        float scale = finisher ? (special ? 1.0F : 1.18F) : special ? 0.28F : thrust ? 1.0F : 0.87F;
        int hits = 0;
        for (LivingEntity target : targets) {
            if (hits >= (special && !finisher ? 2 : 4) || blade.isEmpty()) break;
            float enchantment = EnchantmentHelper.getDamageBonus(blade, target.getMobType());
            float damage = (base + enchantment) * scale * (hits == 0 ? 1 : 0.70F);
            if (!target.hurt(source, damage)) continue;
            hits++;
            if (finisher || !special) {
                target.knockback(finisher ? 0.7 : 0.15, player.getX() - target.getX(), player.getZ() - target.getZ());
                EnchantmentHelper.doPostHurtEffects(target, player);
                EnchantmentHelper.doPostDamageEffects(player, target);
            }
        }
        if (hits > 0) {
            blade.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(beat.hand() == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND));
            if (finisher) {
                ItemStack other = beat.hand() == 0 ? state.off : state.main;
                other.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(beat.hand() == 0 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND));
            }
        }
    }

    private static void playEffect(ServerPlayer player, State state, Beat beat, Vec3 facing, boolean special) {
        float pitch = beat.finisher() ? 0.63F : (special ? 1.25F : 1.0F) + (beat.hand() == 0 ? -0.12F : 0.13F);
        player.level().playSound(null, player.blockPosition(), beat.finisher() ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.PLAYERS, beat.finisher() ? 1.0F : special ? 0.46F : 0.65F, pitch);
        float side = (player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1) * (beat.hand() == 0 ? 1 : -1);
        bladeArc(player, facing, beat, beat.hand(), side, bladeColor(beat.hand() == 0 ? state.main : state.off), special);
        if (beat.finisher()) {
            bladeArc(player, facing, beat, 1 - beat.hand(), -side, bladeColor(beat.hand() == 0 ? state.off : state.main), special);
            Vec3 center = player.position().add(facing.scale(1.7)).add(0, 1.18, 0);
            player.serverLevel().sendParticles(ParticleTypes.CRIT, center.x, center.y, center.z, 14, 0.34, 0.25, 0.29, 0.14);
            player.serverLevel().sendParticles(ParticleTypes.SWEEP_ATTACK, center.x, center.y, center.z, 1, 0, 0, 0, 0);
        }
    }

    /**
     * 双剑命中判定：目标必须在自己面前的一条窄扇区里。
     *
     * <p>判定条件与原「大剑集」的 {@code GreatswordCombat.canHit} 一致，
     * 大剑那边整条链路已经在前置模组，这里只保留双剑用得到的一份。</p>
     */
    static boolean canHit(ServerPlayer player, LivingEntity target, Vec3 facing, double reach, double arc) {
        if (target == player || !target.isAlive() || target.isSpectator() || !target.isAttackable()
                || player.isAlliedTo(target) || !player.hasLineOfSight(target)) return false;
        if (target instanceof net.minecraft.world.entity.player.Player other && !player.canHarmPlayer(other)) return false;
        if (target instanceof net.minecraft.world.entity.TamableAnimal pet && pet.isOwnedBy(player)) return false;
        if (Math.abs(target.getBoundingBox().getCenter().y - player.getBoundingBox().getCenter().y)
                > 1.45 + target.getBbHeight() * 0.5) return false;
        double x = target.getX() - player.getX();
        double z = target.getZ() - player.getZ();
        double distance = Math.sqrt(x * x + z * z);
        return distance <= reach + target.getBbWidth() * 0.25 && x * facing.x + z * facing.z >= distance * arc;
    }

    private static DustParticleOptions bladeColor(ItemStack stack) {
        return stack.getItem() instanceof TwinBladeItem blade && blade.darkRepulser ? GREEN_LIGHT : BLACK_LIGHT;
    }

    private static void bladeArc(ServerPlayer player, Vec3 facing, Beat beat, int hand, float side, DustParticleOptions dust, boolean special) {
        Vec3 right = facing.cross(new Vec3(0, 1, 0));
        int count = beat.finisher() ? 15 : special ? 9 : 11;
        for (int i = 0; i < count; ++i) {
            Vector3f p = TwinBladeRig.trail(beat, hand, side, i / (float) (count - 1));
            Vec3 point = player.position().add(facing.scale(-p.z())).add(right.scale(p.x())).add(0, p.y(), 0);
            player.serverLevel().sendParticles(dust, point.x, point.y, point.z, 1, 0.018, 0.018, 0.018, 0.0);
        }
    }

    private static final class State {
        private ItemStack main = ItemStack.EMPTY, off = ItemStack.EMPTY;
        private int move, previous, previousAge, start, queued, contacts, next;
        private int comboUntil = -1, lastInput = -1;
        private int age(ServerPlayer player) { return move == IDLE ? 0 : player.tickCount - start; }
        private boolean matches(ServerPlayer player) { return main == player.getMainHandItem() && off == player.getOffhandItem(); }
    }

    private TwinBladeCombat() {}
}
