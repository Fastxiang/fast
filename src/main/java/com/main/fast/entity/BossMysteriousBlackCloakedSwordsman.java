package com.main.fast.entity;

import com.main.fast.blade.TwinBladeComboGoal;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsTargetGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * 神秘黑衣剑士。
 *
 * <p>手执阐释者与逐暗者（桐人双剑）：先贴近玩家打一记横扫（A 一下），
 * 够不着就继续靠近再 A，A 满四下接星爆气流斩；星爆整套边走边砍，一路压向玩家。
 * 出手节奏与玩家版共用 {@code TwinBladeMoves}，客户端渲染直接复用
 * {@code TwinBladeRig} 的刀轨迹，所以动作不需要另外写一套。</p>
 *
 * <p>每一击的地面红圈由 {@code BossTelegraph} 按这一击的真实判定
 * （距离 + 夹角）下发，圈的范围就是实际打得到的范围。</p>
 *
 * <p>招式状态（{@link #getBladeMove()} / {@link #getBladeAge()}）走 {@link SynchedEntityData}，
 * 客户端渲染器每帧按这两个值采样姿态，不另开网络包。</p>
 */
public class BossMysteriousBlackCloakedSwordsman extends FastBossEntity {

    /**
     * 双手武器只用于渲染与掉落，实体本身不真正持有物品。
     *
     * <p>原版 {@code HumanoidMobRenderer} 自带一层手持物渲染，
     * 双剑的姿态由自定义 layer 精确控制；真让实体拿物品会和那层打架。</p>
     */
    public static final EntityDataAccessor<Integer> DATA_MOVE =
            SynchedEntityData.defineId(BossMysteriousBlackCloakedSwordsman.class, EntityDataSerializers.INT);

    /** 这一式当前播放到第几帧（服务端的招式年龄），客户端直接用它采样姿态 */
    public static final EntityDataAccessor<Float> DATA_AGE =
            SynchedEntityData.defineId(BossMysteriousBlackCloakedSwordsman.class, EntityDataSerializers.FLOAT);

    /** 整套连段（两套普攻 + 星爆）之间的冷却 */
    public int comboAttackCooldown = 0;

    public BossMysteriousBlackCloakedSwordsman(
            EntityType<? extends PathfinderMob> type,
            Level level
    ) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_MOVE, 0);
        this.entityData.define(DATA_AGE, 0.0F);
    }

    public int getBladeMove() {
        return this.entityData.get(DATA_MOVE);
    }

    /**
     * 这一式已经播到第几帧。
     *
     * <p>由服务端每 tick 写入，客户端渲染直接拿它采样，
     * 不再用「客户端 gameTime - 起始 gameTime」——
     * 客户端时间按客户端 tick 走，服务端掉 TPS 时会跑快，
     * 动画会比服务端的判定先结束。</p>
     */
    public float getBladeAge() {
        return this.entityData.get(DATA_AGE);
    }

    public void setBladePose(int move) {
        this.entityData.set(DATA_MOVE, move);
        this.entityData.set(DATA_AGE, 0.0F);
    }

    public void setBladeAge(float age) {
        this.entityData.set(DATA_AGE, age);
    }

    @Override
    public ResourceLocation getSkinTexture() {
        return ResourceLocation.fromNamespaceAndPath(
                "fast",
                "textures/entity/mysterious_black_cloaked_swordsman.png"
        );
    }

    @Override
    protected void registerGoals() {

        this.goalSelector.addGoal(0, new FloatGoal(this));

        // 近战 AI 优先级最高：贴身后 A，A 够四下接星爆气流斩
        this.goalSelector.addGoal(1, new TwinBladeComboGoal(this));

        // 连段冷却期间继续贴身
        this.goalSelector.addGoal(2, new MoveTowardsTargetGoal(this, 1.0D, 6.0F));

        this.goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 16.0F));

        this.goalSelector.addGoal(4, new RandomLookAroundGoal(this));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));

        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override
    public void tick() {
        super.tick();

        if (comboAttackCooldown > 0) {
            comboAttackCooldown--;
        }
    }

    @Override
    protected void dropCustomDeathLoot(
            net.minecraft.world.damagesource.DamageSource source,
            int looting,
            boolean recentlyHit
    ) {
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        this.spawnAtLocation(new ItemStack(com.main.fast.blade.BladeRegistry.ELUCIDATOR.get()));
        this.spawnAtLocation(new ItemStack(com.main.fast.blade.BladeRegistry.DARK_REPULSER.get()));
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 700.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.28D)
                .add(Attributes.ATTACK_DAMAGE, 20.0D)
                .add(Attributes.ARMOR, 15.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.6D)
                .add(Attributes.FOLLOW_RANGE, 40.0D);
    }
}
