package com.main.fast.blade;

import com.main.fast_irons_spellbooks_addition.api.blade.BladeSkin;
import com.main.fast_irons_spellbooks_addition.registry.FastItemRegistry;
import com.main.fast_irons_spellbooks_addition.api.blade.BladeArmRenderer;
import com.main.fast.Fast;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.kosmx.playerAnim.api.TransformType;
import dev.kosmx.playerAnim.api.layered.IAnimation;
import dev.kosmx.playerAnim.core.util.Vec3f;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import com.main.fast_irons_spellbooks_addition.api.blade.BladeMotion;
import com.main.fast_irons_spellbooks_addition.api.blade.BladeMotion.Grip;
import static com.main.fast_irons_spellbooks_addition.api.blade.BladeMotion.grip;

/** Local presentation only: no inventory edits, block entities, recipes or packets. */
@Mod.EventBusSubscriber(modid = Fast.MODID, value = Dist.CLIENT)
public final class AnvilForgeClient {
    private static final int PLACE_CONTACT = 6;
    private static final int STRIKE_CONTACT = 10;
    private static final float GREAT_SCALE = 0.42F;
    private static final MultiBufferSource.BufferSource DISPLAY_BUFFER = MultiBufferSource.immediate(new BufferBuilder(256));
    private static Preview preview;
    private static Action action;
    private static ClientLevel localLevel;
    private static LocalPlayer layerOwner;
    private static final PlayerPose PLAYER_POSE = new PlayerPose();
    private static boolean attackHeld;
    private static boolean forgeUseHeld;

    private AnvilForgeClient() {}

    static boolean isAnimating(net.minecraft.world.entity.LivingEntity player) {
        return player == layerOwner && action != null && localLevel == player.level();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void handleInput(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || player.isSpectator() || mc.screen != null) return;
        syncContext(level, player);
        // Forge uses this event for both the press and the continued mining loop.
        boolean newPress = event.isAttack() && !attackHeld;
        if (event.isAttack()) attackHeld = true;
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        BlockPos pos = hit.getBlockPos();
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof AnvilBlock)) return;
        boolean here = preview != null && preview.pos.equals(pos);
        if (event.isUseItem() && event.getHand() == InteractionHand.MAIN_HAND) {
            if (forgeUseHeld) {
                consume(event);
                return;
            }
            ItemStack held = player.getMainHandItem();
            if (here && (player.isShiftKeyDown() || held.isEmpty())) {
                consume(event);
                forgeUseHeld = true;
                preview = null;
                action = null;
            } else if (held.is(FastItemRegistry.GREATSWORD.get()) || held.is(Items.DIAMOND_SWORD)) {
                consume(event);
                forgeUseHeld = true;
                if (action != null) return;
                ItemStack display = held.copy();
                display.setCount(1);
                preview = new Preview(pos.immutable(), display, state.getValue(AnvilBlock.FACING).getAxis());
                start(player, level, false);
            }
        } else if (event.isAttack() && here) {
            consume(event);
            if (newPress && action == null && preview.visible && !player.isUsingItem()) start(player, level, true);
        }
    }

    private static void consume(InputEvent.InteractionKeyMappingTriggered event) {
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    private static void start(LocalPlayer player, ClientLevel level, boolean strike) {
        if (layerOwner != player) {
            if (layerOwner != null) PlayerAnimationAccess.getPlayerAnimLayer(layerOwner).removeLayer(PLAYER_POSE);
            PlayerAnimationAccess.getPlayerAnimLayer(player).addAnimLayer(60, PLAYER_POSE);
            layerOwner = player;
        }
        action = new Action(preview, level.getGameTime(), strike);
    }

    private static void syncContext(ClientLevel level, LocalPlayer player) {
        if (localLevel != level || (layerOwner != null && layerOwner != player)) {
            clear();
            localLevel = level;
        }
    }

    private static void clear() {
        if (layerOwner != null) PlayerAnimationAccess.getPlayerAnimLayer(layerOwner).removeLayer(PLAYER_POSE);
        layerOwner = null;
        localLevel = null;
        action = null;
        preview = null;
        attackHeld = false;
        forgeUseHeld = false;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (level == null || player == null) return;
        syncContext(level, player);
        if (event.phase == TickEvent.Phase.START) {
            if (!mc.options.keyAttack.isDown()) attackHeld = false;
            if (!mc.options.keyUse.isDown()) forgeUseHeld = false;
            return;
        }
        if (preview == null) return;
        var state = level.getBlockState(preview.pos);
        if (!level.hasChunkAt(preview.pos) || !(state.getBlock() instanceof AnvilBlock)
                || state.getValue(AnvilBlock.FACING).getAxis() != preview.axis) {
            preview = null;
            action = null;
            return;
        }
        Action current = action;
        if (current == null) return;
        long age = level.getGameTime() - current.start;
        if (!current.contact && age >= (current.strike ? STRIKE_CONTACT : PLACE_CONTACT)) {
            current.contact = true;
            if (current.strike) {
                current.preview.lastImpact = current.start + STRIKE_CONTACT;
                strikeEffects(level, current.preview);
            } else {
                current.preview.visible = true;
                Vec3 top = current.preview.top();
                level.playLocalSound(top.x, top.y, top.z, SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.27F, 1.35F, false);
            }
        }
        if (age >= current.duration()) action = null;
    }

    private static void strikeEffects(ClientLevel level, Preview at) {
        Vec3 top = at.top().add(0, at.great() ? 0.12 : 0.046, 0);
        var random = level.random;
        level.playLocalSound(top.x, top.y, top.z, SoundEvents.ANVIL_HIT, SoundSource.BLOCKS,
                0.84F, 0.83F + random.nextFloat() * 0.17F, false);
        for (int i = 0; i < 12; i++) {
            double angle = random.nextDouble() * Mth.TWO_PI;
            double speed = 0.08 + random.nextDouble() * 0.12;
            level.addParticle(i % 4 == 0 ? ParticleTypes.SMALL_FLAME : ParticleTypes.ELECTRIC_SPARK,
                    top.x, top.y, top.z, Math.cos(angle) * speed, 0.035 + random.nextDouble() * 0.09, Math.sin(angle) * speed);
        }
    }

    @SubscribeEvent
    public static void renderAnvil(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
        Preview current = preview;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || level != localLevel || current == null || !current.visible) return;
        Vec3 origin = current.top();
        Vec3 camera = event.getCamera().getPosition();
        if (camera.distanceToSqr(origin) > 64.0 * 64.0) return;
        float sinceImpact = (level.getGameTime() - current.lastImpact) + event.getPartialTick();
        float bounce = sinceImpact >= 0.0F && sinceImpact < 6.0F
                ? Mth.abs(Mth.sin(sinceImpact * 1.18F)) * (1.0F - sinceImpact / 6.0F) : 0.0F;
        int light = LevelRenderer.getLightColor(level, current.pos.above());
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            pose.translate(origin.x - camera.x, origin.y - camera.y, origin.z - camera.z);
            pose.mulPose(Axis.YP.rotationDegrees(current.axis == Direction.Axis.X ? 90 : 0));
            pose.translate(0.0F, bounce * 0.065F + (current.great() ? 0.077F : 0.030F), 0.0F);
            pose.mulPose(Axis.XP.rotationDegrees(-bounce * 4.5F));
            if (current.great()) {
                // This model is centered on its grip, with its blade extending along local +Y.
                pose.translate(0.0F, 0.0F, -0.53F);
                pose.mulPose(Axis.XP.rotationDegrees(90.0F));
                pose.scale(GREAT_SCALE, GREAT_SCALE, GREAT_SCALE);
            } else {
                pose.mulPose(Axis.YP.rotationDegrees(-45.0F));
                pose.mulPose(Axis.XP.rotationDegrees(90.0F));
                pose.scale(0.68F, 0.68F, 0.68F);
            }
            Minecraft.getInstance().getItemRenderer().renderStatic(current.stack, ItemDisplayContext.NONE,
                    light, OverlayTexture.NO_OVERLAY, pose, DISPLAY_BUFFER, level, current.pos.hashCode());
        } finally {
            pose.popPose();
            DISPLAY_BUFFER.endBatch();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void renderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        Action current = action;
        LocalPlayer player = mc.player;
        if (current == null || player == null || player != layerOwner || mc.level != localLevel
                || event.getHand() != InteractionHand.MAIN_HAND) return;
        float age = current.age(event.getPartialTick());
        if (age < 0 || age >= current.duration()) return;

        event.setCanceled(true);
        HumanoidArm arm = player.getMainArm();
        boolean left = arm == HumanoidArm.LEFT;
        float side = left ? -1.0F : 1.0F;
        Vec3 target = current.preview.top();
        var camera = mc.gameRenderer.getMainCamera();
        Vec3 delta = target.subtract(camera.getPosition());
        var cameraLeft = camera.getLeftVector();
        var cameraUp = camera.getUpVector();
        var cameraForward = camera.getLookVector();
        float depth = cameraForward.dot((float) delta.x, (float) delta.y, (float) delta.z);
        float lateral = -cameraLeft.dot((float) delta.x, (float) delta.y, (float) delta.z);
        float height = cameraUp.dot((float) delta.x, (float) delta.y, (float) delta.z);
        // Aim in view space without stretching the arm to the full block-interaction range.
        float aimX = depth > 0.25F ? Mth.clamp(lateral / depth * 0.98F, -0.40F, 0.40F) : 0.0F;
        float aimY = depth > 0.25F ? Mth.clamp(height / depth, -0.62F, 0.27F) : -0.28F;
        Grip pose = gesturePose(current, age, aimX * side, aimY);
        Vector3f palm = new Vector3f(side * pose.x(), pose.y(), pose.z());
        PoseStack matrices = event.getPoseStack();
        matrices.pushPose();
        try {
            if (!player.isInvisible()) BladeArmRenderer.render(matrices, event.getMultiBufferSource(), event.getPackedLight(), player, arm, palm);
            // A brief empty palm makes the visual hand-off readable. Inventory is never touched.
            if (!current.strike && age >= PLACE_CONTACT && age < 10.0F) return;
            ItemStack stack = current.strike ? player.getMainHandItem() : current.preview.stack;
            if (stack.isEmpty()) return;
            matrices.translate(palm.x(), palm.y(), palm.z());
            matrices.mulPose(pose.rotation(side));
            ItemDisplayContext display = left ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
            if (stack.is(Items.DIAMOND_SWORD)) {
                display = ItemDisplayContext.NONE;
                matrices.scale(.78F, .78F, .78F);
                matrices.mulPose(Axis.ZP.rotationDegrees(45));
                matrices.translate(.27F, .27F, 0);
            } else if (stack.getItem() instanceof TwinBladeItem) {
                display = ItemDisplayContext.NONE;
                matrices.scale(.40F, .40F, .40F);
            }
            mc.getEntityRenderDispatcher().getItemInHandRenderer().renderItem(player, stack, display, left, matrices,
                    event.getMultiBufferSource(), event.getPackedLight());
        } finally {
            matrices.popPose();
        }
    }

    private static final BladeMotion.Arc HAMMER = new BladeMotion.Arc(73, 128, 11, 34);
    private static final Grip DIP = grip(.45,-.67,-.93,58,27,-18);
    private static final Grip RAISED = HAMMER.pose(.40,.18,-.74,HAMMER.wind());
    private static final Grip WITHDRAW = grip(.57,-.86,-.80,31,40,-27);
    /** 待机握把（原 GreatswordRig.CARRY 的握持位，大剑动作已随物品移到前置） */
    private static final Grip HOLD = grip(.43,-.54,-.97, 69,44,-40);

    private static Grip gesturePose(Action current, float age, float x, float y) {
        Grip idle = HOLD;
        if (!current.strike) {
            Grip turn = grip(.39,-.34,-.92, 4,-38,-18);
            Grip setDown = grip(x+.32,y-.15,-1.14,-19,-64,-9);
            if (age < 2.5F) return idle.blend(turn, smooth(age/2.5F));
            if (age < PLACE_CONTACT) return turn.blend(setDown, smooth((age-2.5F)/(PLACE_CONTACT-2.5F)));
            if (age < 10) return setDown.blend(WITHDRAW, easeOut((age-PLACE_CONTACT)/4));
            return WITHDRAW.blend(idle, smooth((age-10)/4));
        }
        Grip hit = HAMMER.pose(x-.03,y-.15,-1.22,HAMMER.contact());
        Grip rebound = HAMMER.pose(x+.12,y-.05,-1.01,HAMMER.finish());
        if (age < 2) return idle.blend(DIP, smooth(age/2));
        if (age < 6.6F) return DIP.blend(RAISED, smooth((age-2)/4.6F));
        if (age < STRIKE_CONTACT) return HAMMER.swing(RAISED,hit,(age-6.6F)/(STRIKE_CONTACT-6.6F),false);
        if (age < 10.7F) return hit;
        if (age < 13) return HAMMER.swing(hit,rebound,(age-10.7F)/2.3F,true);
        if (age < 15) return rebound.blend(DIP, smooth((age-13)/2));
        return DIP.blend(idle, smooth((age-15)/5));
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static float easeOut(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return 1.0F - (1.0F - t) * (1.0F - t);
    }

    private static final class Preview {
        final BlockPos pos;
        final ItemStack stack;
        final Direction.Axis axis;
        boolean visible;
        long lastImpact = Long.MIN_VALUE / 2;

        Preview(BlockPos pos, ItemStack stack, Direction.Axis axis) {
            this.pos = pos;
            this.stack = stack;
            this.axis = axis;
        }

        boolean great() { return stack.is(FastItemRegistry.GREATSWORD.get()); }
        Vec3 top() { return new Vec3(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5); }
    }

    private static final class Action {
        final Preview preview;
        final long start;
        final boolean strike;
        boolean contact;

        Action(Preview preview, long start, boolean strike) {
            this.preview = preview;
            this.start = start;
            this.strike = strike;
        }

        float age(float partial) { return localLevel.getGameTime() - start + partial; }
        int duration() { return strike ? 20 : 14; }
    }

    /** Independent layer: never starts, replaces or cancels an Iron's Spells animation. */
    private static final class PlayerPose implements IAnimation {
        @Override public boolean isActive() { return action != null && localLevel != null && layerOwner != null; }
        @Override public void setupAnim(float partialTick) {}

        @Override
        public Vec3f get3DTransform(String part, TransformType type, float partial, Vec3f base) {
            if (type != TransformType.ROTATION || !isActive()) return base;
            Action current = action;
            float age = current.age(partial);
            boolean right = layerOwner.getMainArm() == HumanoidArm.RIGHT;
            float side = right ? 1.0F : -1.0F;
            if (part.equals("torso")) {
                if (!current.strike) return offset(base, 13.0F * gesture(age, 6, 14), 0, 0);
                float windup = age < 7 ? smooth(age / 7.0F) : 1.0F - smooth((age - 7) / 3.0F);
                float lean = age < 11 ? smooth((age - 7) / 3.0F) : 1.0F - smooth((age - 11) / 9.0F);
                return offset(base, -11 * windup + 25 * lean, side * (19 * windup - 14 * lean), side * (-8 * windup + 7 * lean));
            }
            boolean arm = part.equals(right ? "rightArm" : "leftArm");
            if (!arm && !part.equals(right ? "rightItem" : "leftItem")) return base;
            float blend = smooth(age/2) * smooth((current.duration()-age)/3);
            Grip pose = gesturePose(current, age, 0, -.18F);
            Vector3f reach = BladeMotion.reach(pose, side, new Vector3f(-5*side,0,0), 0);
            float down = current.strike ? smooth((age-7)/3) * smooth((19-age)/6) : gesture(age,6,14);
            Quaternionf shoulder = new Quaternionf().rotateX(.55F*down).mul(BladeMotion.arm(side,reach));
            Quaternionf target = shoulder;
            if (!arm) {
                target = new Quaternionf(shoulder).mul(BladeSkin.VANILLA_WRIST).invert()
                        .rotateX(.55F*down).rotateZ(Mth.PI).mul(pose.rotation(side));
                if (layerOwner.getMainHandItem().is(FastItemRegistry.GREATSWORD.get()))
                    target.mul(BladeSkin.thirdPersonRest(side).invert());
            }
            return BladeSkin.angles(new Quaternionf().rotateZYX(base.getZ(),base.getY(),base.getX())
                    .slerp(target,blend));
        }

        private static float gesture(float age, float peak, float end) {
            return age < peak ? smooth(age / peak) : 1.0F - smooth((age - peak) / (end - peak));
        }

        private static Vec3f offset(Vec3f base, float x, float y, float z) {
            return new Vec3f(base.getX() + x * Mth.DEG_TO_RAD,
                    base.getY() + y * Mth.DEG_TO_RAD, base.getZ() + z * Mth.DEG_TO_RAD);
        }

    }
}
