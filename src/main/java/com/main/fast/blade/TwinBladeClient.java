package com.main.fast.blade;

import net.minecraftforge.client.event.ModelEvent;
import com.main.fast.Fast;
import com.main.fast_irons_spellbooks_addition.api.blade.BladeArmRenderer;
import com.main.fast_irons_spellbooks_addition.api.blade.BladeFrame;
import com.main.fast_irons_spellbooks_addition.api.blade.BladeRigLayer;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.joml.Vector3f;

import com.main.fast_irons_spellbooks_addition.api.blade.BladeMotion.Grip;
import static com.main.fast.blade.TwinBladeMoves.*;
import static com.main.fast.blade.TwinBladeRig.*;

/**
 * 双剑的第一/第三人称表现。
 *
 * <p>服务端只负责「第几式、第几 tick」，刀的位置与朝向全部由 {@link TwinBladeRig} 现算，
 * 骨骼与手臂渲染交给前置模组的统一实现（{@code api.blade}），
 * 因此同一个动作在玩家手上和黑衣剑士身上长出来的轨迹完全一致。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID, value = Dist.CLIENT)
public final class TwinBladeClient {

    /** 双剑第一人称握把的显示缩放 */
    static final float VIEW_SCALE = 0.40F;

    private static final Map<UUID, Playback> PLAYBACK = new HashMap<>();
    private static ClientLevel observedLevel;
    private static boolean attackHeld, useHeld;

    private TwinBladeClient() {
    }

    /** 双剑的姿态来源：两手各一把 + Playback 的当前帧 */
    static final BladeRigLayer.Source TWIN_SOURCE = new BladeRigLayer.Source() {
        @Override
        public boolean active(AbstractClientPlayer player) {
            return canAnimate(player);
        }

        @Override
        public BladeFrame frame(AbstractClientPlayer player, float partial) {
            return frameOf(player, partial);
        }

        /** 双剑模型第三人称只走 display 缩放，不叠 thirdPersonRest */
        @Override
        public boolean compensateThirdPersonRest() {
            return false;
        }

        /** 双剑原本的呼吸频率是 0.17 */
        @Override
        public float breathRate() {
            return 0.17F;
        }
    };

    static void acceptPose(BladeNetwork.TwinPose pose) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        observe(level);
        if (pose.move() == IDLE) {
            PLAYBACK.remove(pose.player());
            return;
        }
        long now = level.getGameTime();
        Playback last = PLAYBACK.get(pose.player());
        BladeFrame from = pose.previous() == IDLE ? READY
                : last != null && last.move == pose.previous()
                        ? TwinBladeRig.sample(last.move, pose.previousAge(), last.from)
                        : TwinBladeRig.sample(pose.previous(), pose.previousAge(), READY);
        PLAYBACK.put(pose.player(), new Playback(pose.move(), now - pose.age(), from));
    }

    private static void observe(ClientLevel level) {
        if (observedLevel == level) return;
        observedLevel = level;
        PLAYBACK.clear();
        attackHeld = useHeld = false;
    }

    static boolean canAnimate(AbstractClientPlayer player) {
        return player.isAlive() && !player.isSpectator() && !player.isSwimming() && !player.isFallFlying()
                && !player.isSleeping() && !player.isUsingItem() && !AnvilForgeClient.isAnimating(player)
                && TwinBladeItem.hasPair(player);
    }

    private static BladeFrame frameOf(AbstractClientPlayer player, float partial) {
        if (player.level() != observedLevel) return READY;
        Playback pose = PLAYBACK.get(player.getUUID());
        return pose == null ? READY
                : TwinBladeRig.sample(pose.move, player.level().getGameTime() - pose.start + partial, pose.from);
    }

    // ---------------------------------------------------------------- 输入

    @SubscribeEvent
    public static void input(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || !canAnimate(mc.player)) return;

        boolean attack = event.isAttack();
        if (!attack && !event.isUseItem()) return;

        event.setCanceled(true);
        event.setSwingHand(false);

        if (!attack && event.getHand() != InteractionHand.MAIN_HAND) return;
        if (attack ? attackHeld : useHeld) return;

        if (attack) {
            attackHeld = true;
        } else {
            useHeld = true;
        }
        BladeNetwork.twinInput(!attack);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        observe(mc.level);
        if (!mc.options.keyAttack.isDown()) attackHeld = false;
        if (!mc.options.keyUse.isDown()) useHeld = false;
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        PLAYBACK.values().removeIf(pose -> now - pose.start >= of(pose.move).duration() + 4);
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        observe(null);
    }

    // ---------------------------------------------------------------- 第一人称

    @SubscribeEvent
    public static void renderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !canAnimate(player)) return;

        ItemStack held = player.getItemInHand(event.getHand());
        if (!event.getItemStack().is(held.getItem())) return;

        int hand = event.getHand() == InteractionHand.MAIN_HAND ? 0 : 1;
        HumanoidArm arm = hand == 0 ? player.getMainArm() : player.getMainArm().getOpposite();
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float partial = event.getPartialTick();
        float breath = Mth.sin((player.tickCount + partial) * 0.17F + hand * 1.4F);

        Grip grip = frameOf(player, partial).hand(hand);
        Vector3f palm = new Vector3f(side * grip.x(), grip.y() + breath * 0.008F, grip.z());

        event.setCanceled(true);
        PoseStack matrices = event.getPoseStack();
        matrices.pushPose();
        try {
            if (!player.isInvisible()) {
                BladeArmRenderer.render(matrices, event.getMultiBufferSource(), event.getPackedLight(),
                        player, arm, palm);
            }
            matrices.translate(palm.x(), palm.y(), palm.z());
            matrices.mulPose(grip.rotation(side));
            matrices.scale(VIEW_SCALE, VIEW_SCALE, VIEW_SCALE);
            mc.getEntityRenderDispatcher().getItemInHandRenderer().renderItem(player, held,
                    ItemDisplayContext.NONE, arm == HumanoidArm.LEFT, matrices,
                    event.getMultiBufferSource(), event.getPackedLight());
        } finally {
            matrices.popPose();
        }
    }

    private record Playback(int move, long start, BladeFrame from) {
    }

    // ---------------------------------------------------------------- MOD 总线


    @Mod.EventBusSubscriber(modid = Fast.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {

        private ModEvents() {
        }

        /** 双剑与（前置的）大剑共用同一个几何加载器 */
        @SubscribeEvent
        public static void registerGeometryLoaders(ModelEvent.RegisterGeometryLoaders event) {
            event.register("twin_blade", new TwinBladeGeometry.Loader());
        }

        /** 双剑的第三人称姿态层挂到玩家动画栈（layer 51，大剑在前置里占 50） */
        @SubscribeEvent
        public static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess.REGISTER_ANIMATION_EVENT
                    .register((player, stack) -> stack.addAnimLayer(51, new BladeRigLayer(player, TWIN_SOURCE))));
        }
    }
}
