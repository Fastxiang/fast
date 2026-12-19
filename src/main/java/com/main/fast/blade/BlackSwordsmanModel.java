package com.main.fast.blade;

import com.main.fast.entity.BossMysteriousBlackCloakedSwordsman;
import com.main.fast_irons_spellbooks_addition.api.blade.BladeFrame;
import com.main.fast_irons_spellbooks_addition.api.blade.BladeMotion;
import com.main.fast_irons_spellbooks_addition.api.blade.BladeSkin;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

import com.main.fast_irons_spellbooks_addition.api.blade.BladeMotion.Grip;

import static com.main.fast.blade.TwinBladeRig.READY;

/**
 * 黑衣剑士的模型：躯干和两条手臂的姿势由 {@link TwinBladeRig} 直接驱动。
 *
 * <p>玩家版靠 PlayerAnimator 改骨骼，Boss 这边没有那层，
 * 所以把同一份 {@link BladeFrame} 写进 {@link ModelPart} 的欧拉角与枢轴位置。
 * 坐标系完全一致（手臂枢轴 {@code (-5*side, 2, 0)}），因此动作在两边长得一样。</p>
 */
public final class BlackSwordsmanModel extends HumanoidModel<BossMysteriousBlackCloakedSwordsman> {

    private BladeFrame frame = READY;

    private float mainSide = 1.0F;

    private Quaternionf mainShoulder = new Quaternionf();
    private Quaternionf offShoulder = new Quaternionf();
    private Vector3f mainSocket = new Vector3f();
    private Vector3f offSocket = new Vector3f();

    private int lastMove;
    private BladeFrame lastFrame = READY;
    private BladeFrame startFrame = READY;

    /** 每个实体一份客户端动画时钟（模型实例按实体类型共享，不能直接存字段） */
    private final Map<BossMysteriousBlackCloakedSwordsman, BladeClock> clocks = new WeakHashMap<>();

    /** 客户端动画时钟：起手时用服务端帧号对齐，之后按客户端自己的 tick 播放 */
    private static final class BladeClock {
        private int move;
        private int startTick;
        private float synced;

        private BladeClock(int move, int startTick, float synced) {
            this.move = move;
            this.startTick = startTick;
            this.synced = synced;
        }
    }

    public BlackSwordsmanModel(ModelPart root) {
        super(root);
    }

    BladeFrame frame() {
        return frame;
    }

    Quaternionf shoulder(int hand) {
        return hand == 0 ? mainShoulder : offShoulder;
    }

    Vector3f socket(int hand) {
        return hand == 0 ? mainSocket : offSocket;
    }

    float side() {
        return mainSide;
    }

    /**
     * 客户端动画时钟（和灾变一样的做法）。
     *
     * <p>服务端同步的只是「现在是第几帧、有没有换招」这一个锚点，
     * 真正的播放进度由客户端自己的 tick 推进：
     * 起手那一帧用服务端帧号把起点对齐，之后按 20 帧/秒匀速走，
     * 不追服务端 tick，所以服务端掉 TPS 时画面也不会变成慢放。</p>
     *
     * <p>服务端那边用真实时间推进判定（同样 50ms 一帧），
     * 两条时间轴都贴着真实时间走，动画和判定仍然是同步的。</p>
     */
    private float clientAge(BossMysteriousBlackCloakedSwordsman entity, int move, float partial) {
        float synced = entity.getBladeAge();
        BladeClock clock = this.clocks.get(entity);

        // 换招、或者同一式重新开始（同步帧号倒回 0）：用服务端帧号对齐起点
        if (clock == null || clock.move != move || synced + 0.5F < clock.synced) {
            clock = new BladeClock(move, entity.tickCount - Math.round(synced), synced);
            this.clocks.put(entity, clock);
        } else {
            clock.synced = synced;
        }

        return (entity.tickCount - clock.startTick) + partial;
    }

    @Override
    public void setupAnim(
            BossMysteriousBlackCloakedSwordsman entity,
            float limbSwing,
            float limbSwingAmount,
            float ageInTicks,
            float netHeadYaw,
            float headPitch
    ) {
        super.setupAnim(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);

        int move = entity.getBladeMove();

        // 换招时从上一帧起手，避免瞬间跳位
        if (move != lastMove) {
            startFrame = lastFrame;
            lastMove = move;
        }

        float partial = ageInTicks - entity.tickCount;
        float age = clientAge(entity, move, partial);
        frame = move == TwinBladeMoves.IDLE || age < 0.0F
                ? READY
                : TwinBladeRig.sample(move, age, startFrame);
        lastFrame = frame;

        mainSide = entity.getMainArm() == HumanoidArm.RIGHT ? 1.0F : -1.0F;

        float breath = Mth.sin(ageInTicks * 0.17F);
        mainSocket = BladeMotion.socket(mainSide, frame.pitch(), mainSide * frame.yaw(), mainSide * frame.roll());
        offSocket = BladeMotion.socket(-mainSide, frame.pitch(), mainSide * frame.yaw(), mainSide * frame.roll());

        mainShoulder = BladeMotion.arm(mainSide,
                BladeMotion.reach(frame.main(), mainSide, mainSocket, breath));
        offShoulder = BladeMotion.arm(-mainSide,
                BladeMotion.reach(frame.off(), -mainSide, offSocket, -breath));

        // 躯干跟着动作拧
        this.body.xRot = frame.pitch() * Mth.DEG_TO_RAD;
        this.body.yRot = mainSide * frame.yaw() * Mth.DEG_TO_RAD;
        this.body.zRot = mainSide * frame.roll() * Mth.DEG_TO_RAD;

        poseArm(this.rightArm, mainSocket, mainShoulder);
        poseArm(this.leftArm, offSocket, offShoulder);

        // 头不要跟着躯干一起翻，盯住目标
        this.head.xRot -= this.body.xRot * 0.4F;
        this.head.yRot -= this.body.yRot * 0.5F;
        this.hat.copyFrom(this.head);
    }

    /** 把枢轴挪到躯干旋转后的肩位，并写入手臂朝向 */
    private static void poseArm(ModelPart arm, Vector3f socket, Quaternionf shoulder) {
        arm.setPos(socket.x(), 2.0F + socket.y(), socket.z());

        var angles = BladeSkin.angles(shoulder);
        arm.xRot = angles.getX();
        arm.yRot = angles.getY();
        arm.zRot = angles.getZ();
    }

    Grip grip(int hand) {
        return frame.hand(hand);
    }
}
