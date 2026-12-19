package com.main.fast.blade;

import com.main.fast.blade.TwinBladeMoves.Beat;
import com.main.fast.blade.TwinBladeMoves.Cut;
import com.main.fast.blade.TwinBladeMoves.Move;
import com.main.fast.entity.BossMysteriousBlackCloakedSwordsman;
import com.main.fast.skill.api.Area;
import com.main.fast.skill.api.BossTelegraph;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;

import static com.main.fast.blade.TwinBladeMoves.*;

/**
 * 神秘黑衣剑士的近战 AI。
 *
 * <p>出手节奏：贴身按四段连击打 A（横扫 / 上撩 / 突刺 / 十字），
 * 每段到 link 帧就接下一段，一轮打完回到第一段继续；
 * 够不着就贴上去再继续。两个四连击之后接星爆气流斩，打完重置连击重新开始。</p>
 *
 * <p>时间轴按动画的节拍表对齐：每次挥砍的判定落在动画的命中帧
 * （{@link TwinBladeMoves} 的 beat tick），红圈的读条在命中帧那一刻收掉，
 * 命中闪光只持续这一击的收刀帧数，动画进入收招阶段后场上不留任何圈和判定。</p>
 */
public class TwinBladeComboGoal extends Goal {

    /** 追人的最大距离，再远就交给目标选择，不硬追 */
    private static final double CHASE_RANGE = 24.0D;

    /** 进入这个距离就起手 A */
    private static final double ATTACK_RANGE = 3.35D;

    /** 星爆期间压到这个距离就不再往前挤 */
    private static final double STARBURST_STOP = 1.6D;

    /** 三档挥砍的判定距离（横扫 / 突刺 / 终结十字） */
    private static final float SLASH_REACH = 3.35F;
    private static final float THRUST_REACH = 3.65F;
    private static final float FINISHER_REACH = 3.8F;

    /** 判定半角，和距离配套（余弦阈值 0.38 / 0.86 / 0.18） */
    private static final float SLASH_HALF_ANGLE = (float) Math.toDegrees(Math.acos(0.38D));
    private static final float THRUST_HALF_ANGLE = (float) Math.toDegrees(Math.acos(0.86D));
    private static final float FINISHER_HALF_ANGLE = (float) Math.toDegrees(Math.acos(0.18D));

    /** 两个四连击（8 下 A）之后接星爆气流斩 */
    private static final int STARBURST_AFTER = 8;

    /** 两下 A 之间的收招间隔 */
    private static final int SLASH_REST = 5;

    /** 星爆打完后的整套冷却 / 被打断的冷却 */
    private static final int FINISH_COOLDOWN = 40;
    private static final int ABORT_COOLDOWN = 30;

    /** 红圈槽位：0 = 预警，1 = 命中闪光 */
    private static final int WARN_SLOT = 0;
    private static final int FLASH_SLOT = 1;

    private static final int WARNING_COLOR = BossTelegraph.WARNING;
    private static final int FLASH_COLOR = 0xFFFF2018;

    private enum Phase { CHASE, SLASH, REST, STARBURST }

    private final BossMysteriousBlackCloakedSwordsman boss;

    private Phase phase = Phase.CHASE;
    private float age;
    private long lastNanos;
    private int contact;
    /** 当前连击段：FIRST → 2(RISE) → 3(THRUST) → LAST(CROSS)，打完一轮回到 FIRST */
    private int comboMove = FIRST;
    private int slashCount;
    private int rest;
    private boolean running;

    public TwinBladeComboGoal(BossMysteriousBlackCloakedSwordsman boss) {
        this.boss = boss;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    // ---------------------------------------------------------------
    // Goal 生命周期
    // ---------------------------------------------------------------

    @Override
    public boolean canUse() {
        if (!running && boss.comboAttackCooldown > 0) return false;

        LivingEntity target = boss.getTarget();
        if (target == null || !target.isAlive()) return false;

        return boss.distanceToSqr(target) <= CHASE_RANGE * CHASE_RANGE;
    }

    @Override
    public boolean canContinueToUse() {
        if (!running) return false;

        LivingEntity target = boss.getTarget();
        if (target == null || !target.isAlive()) return false;

        return boss.distanceToSqr(target) <= CHASE_RANGE * CHASE_RANGE;
    }

    @Override
    public void start() {
        running = true;
        phase = Phase.CHASE;
        age = 0;
        contact = 0;
        slashCount = 0;
        rest = 0;
        comboMove = FIRST;
        boss.setBladePose(IDLE);
        boss.getNavigation().stop();
    }

    @Override
    public void stop() {
        boss.setBladePose(IDLE);
        BossTelegraph.clear(boss);
        // finishStarburst 已经设好冷却时不要往回改
        if (boss.comboAttackCooldown <= 0) boss.comboAttackCooldown = ABORT_COOLDOWN;
        running = false;
        phase = Phase.CHASE;
        age = 0;
        contact = 0;
        slashCount = 0;
        rest = 0;
        comboMove = FIRST;
    }

    // ---------------------------------------------------------------
    // 主循环
    // ---------------------------------------------------------------

    @Override
    public void tick() {
        LivingEntity target = boss.getTarget();
        if (target == null || !target.isAlive()) return;

        switch (phase) {
            case CHASE -> {
                if (boss.distanceTo(target) <= ATTACK_RANGE) beginSlash();
                else chase(target, ATTACK_RANGE * 0.9D, 1.0D, 8);
            }
            case SLASH -> {
                boss.getNavigation().stop();
                tickSlash(target);
            }
            case REST -> tickRest(target);
            case STARBURST -> tickStarburst(target);
        }

        // 红圈用的是视线朝向，双剑用的是身体朝向：统一成同一个角度
        if (phase != Phase.CHASE) faceTarget(target);
    }

    /**
     * 身体转向玩家，并把头也锁到同一个角度。
     *
     * <p>不调用 {@code LookControl#setLookAt}：那会把头单独拧向目标，
     * 导致「头朝向的红圈」和「身体朝向的刀」对不上。</p>
     */
    private void faceTarget(LivingEntity target) {
        double dx = target.getX() - boss.getX();
        double dz = target.getZ() - boss.getZ();
        if (dx * dx + dz * dz < 1.0E-4D) return;

        float wanted = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float yaw = Mth.approachDegrees(boss.getYRot(), wanted, 30.0F);
        boss.setYRot(yaw);
        boss.yBodyRot = yaw;
        boss.yHeadRot = yaw;
    }

    // ---------------------------------------------------------------
    // 单次 A
    // ---------------------------------------------------------------

    private void beginSlash() {
        phase = Phase.SLASH;
        age = 0;
        lastNanos = System.nanoTime();
        contact = 0;

        boss.getNavigation().stop();
        boss.setBladePose(comboMove);

        // 读条时长 = 到命中帧的帧数，圈在命中那一刻正好收掉
        Beat beat = of(comboMove).beats().get(0);
        preview(beat, beat.tick());
    }

    private void tickSlash(LivingEntity target) {
        advance();

        Move move = of(comboMove);
        Beat beat = move.beats().get(0);

        if (contact == 0 && age >= beat.tick()) {
            contact = 1;
            playStrikeSound(beat, false);
            strike(beat, false);
            flash(beat);
        }

        // 和玩家连击一样，到 link 帧就能接下一段
        if (age >= move.link()) endSlash(target);
    }

    /** 这一段 A 打完：记录连击、换下一段，满两轮连击就接星爆 */
    private void endSlash(LivingEntity target) {
        boss.setBladePose(IDLE);

        slashCount++;
        comboMove = next(comboMove);

        if (slashCount >= STARBURST_AFTER) {
            beginStarburst();
            return;
        }

        if (boss.distanceTo(target) <= ATTACK_RANGE) {
            beginSlash();
        } else {
            phase = Phase.REST;
            rest = SLASH_REST;
        }
    }

    /** 收招；还够得着就接着 A，够不着就重新贴上去 */
    private void tickRest(LivingEntity target) {
        if (boss.distanceTo(target) > ATTACK_RANGE) chase(target, ATTACK_RANGE * 0.9D, 1.0D, 8);
        else boss.getNavigation().stop();

        if (rest > 0) {
            rest--;
            return;
        }

        if (boss.distanceTo(target) <= ATTACK_RANGE) beginSlash();
        else phase = Phase.CHASE;
    }

    // ---------------------------------------------------------------
    // 星爆气流斩
    // ---------------------------------------------------------------

    private void beginStarburst() {
        phase = Phase.STARBURST;
        age = 0;
        lastNanos = System.nanoTime();
        contact = 0;

        boss.setBladePose(STARBURST);
        boss.level().playSound(null, boss.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.HOSTILE, 1.2F, 0.55F);

        Beat first = of(STARBURST).beats().get(0);
        preview(first, first.tick());
    }

    private void tickStarburst(LivingEntity target) {
        // 边走边砍：一边挥一边往玩家身上压
        chase(target, STARBURST_STOP, 1.0D, 4);

        advance();

        List<Beat> beats = of(STARBURST).beats();
        while (contact < beats.size() && age >= beats.get(contact).tick()) {
            Beat beat = beats.get(contact++);

            // 判定、音效、闪光都落在动画的命中帧
            playStrikeSound(beat, true);
            strike(beat, true);
            flash(beat);

            // 下一击的圈从现在开始铺，读条正好在它自己的命中帧结束
            if (contact < beats.size()) {
                Beat next = beats.get(contact);
                preview(next, next.tick() - beat.tick());
            }
        }

        if (age >= of(STARBURST).duration()) finishStarburst();
    }

    private void finishStarburst() {
        boss.setBladePose(IDLE);
        BossTelegraph.clear(boss);
        boss.comboAttackCooldown = FINISH_COOLDOWN;
        slashCount = 0;
        comboMove = FIRST;
        running = false;
        phase = Phase.CHASE;
    }

    /**
     * 推进这一式的播放进度。
     *
     * <p>服务端用真实时间推进（50ms = 一帧），而不是每个 tick +1：
     * 客户端动画按客户端 tick 走，服务端掉 TPS 时如果还用 tick 计数，
     * 动画会比判定快、收招后判定还在；反过来锁到 tick 又会被拖成慢放。</p>
     *
     * <p>暂停/长时间卡顿不追帧，避免整段动画被一次跳过。</p>
     */
    private void advance() {
        long now = System.nanoTime();
        float delta = (now - lastNanos) / 50_000_000.0F;
        lastNanos = now;

        if (delta > 10.0F) delta = 1.0F;
        age += Mth.clamp(delta, 0.0F, 3.0F);
        boss.setBladeAge(age);
    }

    // ---------------------------------------------------------------
    // 追击
    // ---------------------------------------------------------------

    private void chase(LivingEntity target, double stop, double speed, int interval) {
        if (boss.distanceTo(target) <= stop) {
            boss.getNavigation().stop();
            return;
        }
        if (boss.getNavigation().isDone() || boss.tickCount % interval == 0) {
            boss.getNavigation().moveTo(target, speed);
        }
    }

    // ---------------------------------------------------------------
    // 伤害判定：与红圈同一块扇形
    // ---------------------------------------------------------------

    private void strike(Beat beat, boolean special) {
        float reach = reachOf(beat);
        float center = centerOf(beat);
        float half = halfAngleOf(beat);
        float yaw = boss.getYHeadRot();
        Vec3 origin = boss.position();
        double centerY = boss.getBoundingBox().getCenter().y;

        List<LivingEntity> victims = boss.level().getEntitiesOfClass(
                LivingEntity.class,
                boss.getBoundingBox().inflate(reach, 3.0D, reach),
                candidate -> candidate != boss
                        && candidate.isAlive()
                        && (candidate instanceof Player || candidate instanceof OwnableEntity));

        victims.sort(Comparator.comparingDouble(boss::distanceToSqr));

        float scale = beat.finisher() ? (special ? 1.0F : 1.18F)
                : special ? 0.28F : beat.cut() == Cut.THRUST ? 1.0F : 0.87F;
        float damage = (float) boss.getAttributeValue(Attributes.ATTACK_DAMAGE) * scale;
        int maxHits = special && !beat.finisher() ? 2 : 4;
        int hits = 0;

        for (LivingEntity victim : victims) {
            if (hits >= maxHits) break;

            double dx = victim.getX() - origin.x;
            double dz = victim.getZ() - origin.z;
            double distance = Math.hypot(dx, dz);
            if (distance > reach) continue;

            // 和红圈同一个扇形：以 Boss 朝向为 0 度，中心 center、半角 half
            double local = Math.toDegrees(Math.atan2(dx, dz)) + yaw;
            if (Math.abs(Mth.wrapDegrees(local - center)) > half) continue;

            if (Math.abs(victim.getBoundingBox().getCenter().y - centerY)
                    > 1.45D + victim.getBbHeight() * 0.5D) continue;

            if (!victim.hurt(boss.damageSources().mobAttack(boss), damage)) continue;

            hits++;
            if (beat.finisher() || !special) {
                victim.knockback(beat.finisher() ? 0.7D : 0.15D,
                        origin.x - victim.getX(), origin.z - victim.getZ());
            }
        }
    }

    private void playStrikeSound(Beat beat, boolean special) {
        boss.level().playSound(null, boss.blockPosition(),
                beat.finisher() ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.HOSTILE,
                beat.finisher() ? 1.0F : special ? 0.45F : 0.7F,
                beat.finisher() ? 0.62F : (special ? 1.3F : 1.0F) + (beat.hand() == 0 ? -0.1F : 0.12F));
    }

    // ---------------------------------------------------------------
    // 红圈：时间轴跟着动画节拍
    // ---------------------------------------------------------------

    /** 预警：读条 = 到这一击命中帧的帧数，命中那一刻正好收圈 */
    private void preview(Beat beat, int windup) {
        int ticks = Math.max(1, windup);
        BossTelegraph.show(boss, WARN_SLOT, true, boss.position(), -centerOf(beat),
                area(beat), ticks, ticks, WARNING_COLOR);
    }

    /** 命中闪光：只覆盖这一击的收刀帧，收完就没了 */
    private void flash(Beat beat) {
        int ticks = Math.max(2, Math.round(followOf(beat)));
        BossTelegraph.show(boss, FLASH_SLOT, true, boss.position(), -centerOf(beat),
                area(beat), 0, ticks, FLASH_COLOR);
    }

    private static Area area(Beat beat) {
        return Area.sector(reachOf(beat), halfAngleOf(beat));
    }

    private static float reachOf(Beat beat) {
        if (beat.finisher()) return FINISHER_REACH;
        return beat.cut() == Cut.THRUST ? THRUST_REACH : SLASH_REACH;
    }

    private static float halfAngleOf(Beat beat) {
        if (beat.finisher()) return FINISHER_HALF_ANGLE;
        return beat.cut() == Cut.THRUST ? THRUST_HALF_ANGLE : SLASH_HALF_ANGLE;
    }

    /** 扇形中心取动画命中帧的剑尖方向，命中帧刀朝哪、圈就朝哪 */
    private static float centerOf(Beat beat) {
        if (beat.finisher()) {
            return (angleAt(beat, 0) + angleAt(beat, 1)) * 0.5F;
        }
        return angleAt(beat, beat.hand());
    }

    private static float angleAt(Beat beat, int hand) {
        float side = hand == 0 ? 1.0F : -1.0F;
        Vector3f tip = TwinBladeRig.trail(beat, hand, side, 0.5F);
        return (float) Math.toDegrees(Math.atan2(-tip.x(), -tip.z()));
    }

    /** 动画收刀帧数：闪光只持续这么久 */
    private static float followOf(Beat beat) {
        if (beat.finisher()) return 3.2F;
        return beat.tick() < 33 ? 2.02F : 1.48F;
    }
}
