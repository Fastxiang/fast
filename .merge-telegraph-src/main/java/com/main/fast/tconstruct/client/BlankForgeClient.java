package com.main.fast.tconstruct.client;

import com.main.fast.Fast;
import com.main.fast.registry.FastItems;
import com.main.fast.tconstruct.BlankForge;
import com.main.fast.tconstruct.anvil.ForgeAnvilBlockEntity;
import com.main.fast.tconstruct.api.FastBlank;
import com.main.fast.tconstruct.forge.ForgeOutcome;
import com.main.fast.tconstruct.network.BlankActionPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.kosmx.playerAnim.api.TransformType;
import dev.kosmx.playerAnim.api.layered.IAnimation;
import dev.kosmx.playerAnim.core.util.Vec3f;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.List;
import java.util.Map;

/**
 * 胚在铁砧上的客户端：图标、渲染、手部动画。
 *
 * <p>砧面上的东西不归这里管 —— 它存在铁砧自己的方块实体里（{@link ForgeAnvilBlockEntity}），
 * 由 BE 的原版同步机制推给所有看得见的人，渲染交给 {@code ForgeAnvilRenderer}。
 * 这个类只剩两件事：把输入翻成「摆/敲/收」三个动作发给服务端，以及第一人称手部动画。</p>
 *
 * <p>手上的动画照搬参考模组那个铁砧动画：放置 6 tick 接触、敲击 10 tick 接触、20 tick 收势，
 * 三段手部姿势插值 + playerAnimator 第 60 层拧躯干和主手。</p>
 *
 * <p>图标：胚自己的模型在烘焙时被换成「胚里那件工具的模型」（{@link BlankModel}），
 * 颜色由 {@code fast:blank} 注册的 {@code ItemColor} 统一压成黏土色 ——
 * 匠魂工具外观本来就走在 tintindex / ItemColors 上，所以这一手是干净的。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID, value = Dist.CLIENT)
public final class BlankForgeClient {

    private static final int placeContact = 6;
    private static final int strikeContact = 10;

    /** 未烧的黏土色，胚上所有 tintindex 都压成它。 */
    private static final int clayColor = 0xFFA9744E;

    private static Action action;
    /** 自己刚敲的那个位置 —— 等 BE 同步回结果后弹飘字。 */
    private static BlockPos pendingStrike;
    /** 起锤那一刻 BE 上的 strikeTime；它一变就说明这一锤结算完了。 */
    private static long pendingBaseStrike;
    private static long pendingAt;
    private static ClientLevel localLevel;
    private static LocalPlayer layerOwner;
    private static final PlayerPose playerPose = new PlayerPose();

    private static boolean attackHeld;
    private static boolean forgeUseHeld;

    private BlankForgeClient() {
    }

    // ------------------------------------------------------------------ 砧面上的东西

    /** 某张砧面上现在摆着什么（没有 / 不是铁砧都返回空）。 */
    public static ItemStack stackAt(ClientLevel level, BlockPos pos) {
        ForgeAnvilBlockEntity anvil = BlankForge.anvilAt(level, pos);
        return anvil == null ? ItemStack.EMPTY : anvil.stack();
    }

    /** 结果序号（1..5，对应 ForgeOutcome 的 ordinal+1）换成飘字。 */
    private static void popOutcome(BlockPos pos, byte outcome) {
        ForgeOutcome[] values = ForgeOutcome.values();
        if (outcome <= 0 || outcome > values.length) {
            return;
        }
        BlankFloatingText.accept(pos, values[outcome - 1]);
    }

    /**
     * 自己敲的那一锤，结果写在 BE 里同步回来（strikeTime 变了）。比对一下就知道该弹什么字。
     *
     * <p>只认自己起的锤：别人敲的由服务端 playSound 给音效、BE 的 strikeTime 驱动弹跳，
     * 不需要每人再弹一遍字。</p>
     */
    private static void resolvePendingStrike(ClientLevel level) {
        if (pendingStrike == null) {
            return;
        }
        ForgeAnvilBlockEntity anvil = BlankForge.anvilAt(level, pendingStrike);
        // 不比时间戳（多人服两端 gameTime 不同），只看 BE 上的 strikeTime 有没有变
        if (anvil != null && anvil.strikeTime() != pendingBaseStrike) {
            popOutcome(pendingStrike, anvil.outcome());
            pendingStrike = null;
            return;
        }
        // 等不到就放弃（手滑点到空气、服务端因冷却拒绝等）
        if (level.getGameTime() - pendingAt > 40) {
            pendingStrike = null;
        }
    }

    private static void spark(ClientLevel level, BlockPos pos, boolean big) {
        var random = level.random;
        int count = big ? 24 : 12;
        for (int i = 0; i < count; i++) {
            double angle = random.nextDouble() * Mth.TWO_PI;
            double speed = 0.08 + random.nextDouble() * 0.12;
            level.addParticle(i % 4 == 0 ? ParticleTypes.SMALL_FLAME : ParticleTypes.ELECTRIC_SPARK,
                    pos.getX() + 0.5, pos.getY() + 1.046, pos.getZ() + 0.5,
                    Math.cos(angle) * speed, 0.035 + random.nextDouble() * 0.09, Math.sin(angle) * speed);
        }
    }

    // ------------------------------------------------------------------ 输入

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void handleInput(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (player == null || level == null || player.isSpectator() || minecraft.screen != null) {
            return;
        }
        syncContext(level, player);

        // 这个事件按下和按住挖掘循环各来一次，只在真正的「新一下」上起手
        boolean newPress = event.isAttack() && !attackHeld;
        if (event.isAttack()) {
            attackHeld = true;
        }

        if (!(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }
        BlockPos pos = hit.getBlockPos();
        if (!(level.getBlockState(pos).getBlock() instanceof AnvilBlock)) {
            return;
        }

        boolean here = !stackAt(level, pos).isEmpty();

        if (event.isUseItem() && event.getHand() == InteractionHand.MAIN_HAND) {
            if (forgeUseHeld) {
                consume(event);
                return;
            }
            ItemStack held = player.getMainHandItem();
            if (here && held.isEmpty()) {
                // 空手右键：把砧面上那颗收走
                consume(event);
                forgeUseHeld = true;
                BlankActionPacket.send(BlankActionPacket.take, pos, (byte) 0);
            } else if (!here && FastBlank.isBlank(held)) {
                consume(event);
                forgeUseHeld = true;
                if (action != null) {
                    return;
                }
                ItemStack snapshot = held.copy();
                snapshot.setCount(1);
                action = new Action(pos.immutable(), level.getGameTime(), false, snapshot, 14);
                attachLayer(player);
                BlankActionPacket.send(BlankActionPacket.place, pos, (byte) 0);
            }
        } else if (event.isAttack() && here) {
            consume(event);
            if (newPress && action == null) {
                strikeAt(pos, level, player);
            }
        }
    }

    /** 起一锤：只起动画。入神期间动作时长砍半，姿势时间轴跟着压缩（服务端冷却同步砍半）。 */
    private static void strikeAt(BlockPos pos, ClientLevel level, LocalPlayer player) {
        if (action != null) {
            return;
        }
        ItemStack onAnvil = stackAt(level, pos);
        boolean insight = !onAnvil.isEmpty() && FastBlank.inInsight(onAnvil, level.getGameTime());
        action = new Action(pos.immutable(), level.getGameTime(), true, ItemStack.EMPTY, insight ? 10 : 20);
        attachLayer(player);
    }

    /**
     * 锤子落到胚上的那一帧才发包结算。
     *
     * <p>服务端收到后才摇结果、改 BE，并播放落锤音效/粒子 —— 所以声音和效果都卡在「砸中」这一刻，
     * 而不是起手的瞬间。客户端只负责在 tick 里看 {@code strikeTime} 有没有变。</p>
     */
    private static void strikeImpact(Action current, ClientLevel level) {
        if (current.sent) {
            return;
        }
        current.sent = true;
        ForgeAnvilBlockEntity anvil = BlankForge.anvilAt(level, current.pos);
        pendingStrike = current.pos;
        pendingBaseStrike = anvil == null ? -1L : anvil.strikeTime();
        pendingAt = level.getGameTime();
        BlankActionPacket.send(BlankActionPacket.strike, current.pos, (byte) 0);
    }

    /** 摆/敲的那一瞬间就把动画层挂上，别等下一个 tick，否则第一帧手会闪一下。 */
    private static void attachLayer(LocalPlayer player) {
        if (layerOwner == player) {
            return;
        }
        if (layerOwner != null) {
            PlayerAnimationAccess.getPlayerAnimLayer(layerOwner).removeLayer(playerPose);
        }
        PlayerAnimationAccess.getPlayerAnimLayer(player).addAnimLayer(60, playerPose);
        layerOwner = player;
    }

    private static void consume(InputEvent.InteractionKeyMappingTriggered event) {
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    private static void syncContext(ClientLevel level, LocalPlayer player) {
        if (localLevel != level || (layerOwner != null && layerOwner != player)) {
            clear();
            localLevel = level;
        }
    }

    private static void clear() {
        if (layerOwner != null) {
            PlayerAnimationAccess.getPlayerAnimLayer(layerOwner).removeLayer(playerPose);
        }
        layerOwner = null;
        localLevel = null;
        action = null;
        pendingStrike = null;
        attackHeld = false;
        forgeUseHeld = false;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    // ------------------------------------------------------------------ 每 tick 推进

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (level == null || player == null) {
            return;
        }
        syncContext(level, player);

        if (event.phase == TickEvent.Phase.START) {
            if (!minecraft.options.keyAttack.isDown()) {
                attackHeld = false;
            }
            if (!minecraft.options.keyUse.isDown()) {
                forgeUseHeld = false;
            }
            return;
        }

        resolvePendingStrike(level);

        // 长按左键：按住就一直锤（上一锤的动作放完才起下一锤）
        if (minecraft.options.keyAttack.isDown()
                && minecraft.hitResult instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos aim = hit.getBlockPos();
            boolean onBlank = !stackAt(level, aim).isEmpty()
                    && level.getBlockState(aim).getBlock() instanceof AnvilBlock;
            if (onBlank) {
                // 按住时原版会一直挖，这里把它掐掉（空铁砧不拦，正常挖）
                if (minecraft.gameMode != null && minecraft.gameMode.isDestroying()) {
                    minecraft.gameMode.stopDestroyBlock();
                }
                if (action == null) {
                    strikeAt(aim, level, player);
                }
            }
        }

        Action current = action;
        if (current == null) {
            return;
        }

        attachLayer(player);

        float age = current.age(level, 0.0F);
        if (!current.contact && age >= (current.strike ? strikeContact : placeContact)) {
            current.contact = true;
            if (current.strike) {
                // 砸中的这一拍：补火星 + 发包。音效、粒子、结果结算都由服务端在这一刻执行，
                // 本地再播一次会双响，而且服务端那份的时机和状态变更是一致的。
                spark(level, current.pos, false);
                strikeImpact(current, level);
            }
        }
        if (age >= current.duration()) {
            action = null;
        }
    }

    // ------------------------------------------------------------------ 第一人称手

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void renderHand(RenderHandEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        Action current = action;
        LocalPlayer player = minecraft.player;
        if (current == null || player == null || player != layerOwner || minecraft.level != localLevel
                || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }

        float age = current.age(minecraft.level, event.getPartialTick());
        if (age < 0 || age >= current.duration()) {
            return;
        }

        event.setCanceled(true);
        HumanoidArm arm = player.getMainArm();
        boolean left = arm == HumanoidArm.LEFT;
        float side = left ? -1.0F : 1.0F;

        Vec3 target = new Vec3(current.pos.getX() + 0.5, current.pos.getY() + 1.0, current.pos.getZ() + 0.5);
        var camera = minecraft.gameRenderer.getMainCamera();
        Vec3 delta = target.subtract(camera.getPosition());
        var cameraLeft = camera.getLeftVector();
        var cameraUp = camera.getUpVector();
        var cameraForward = camera.getLookVector();
        float depth = cameraForward.dot((float) delta.x, (float) delta.y, (float) delta.z);
        float lateral = -cameraLeft.dot((float) delta.x, (float) delta.y, (float) delta.z);
        float height = cameraUp.dot((float) delta.x, (float) delta.y, (float) delta.z);

        // 瞄向铁砧，但不把手臂拉到一整格交互距离那么长
        float aimX = depth > 0.25F ? Mth.clamp(lateral / depth * 0.98F, -0.40F, 0.40F) : 0.0F;
        float aimY = depth > 0.25F ? Mth.clamp(height / depth, -0.62F, 0.27F) : -0.28F;

        HandPose idle = new HandPose(0.55F, -0.58F, -0.83F, -18, -12, -12);
        HandPose pose = current.strike ? strikePose(age, idle, aimX * side, aimY)
                : placePose(age, idle, aimX * side, aimY);

        Vector3f palm = new Vector3f(side * pose.x, pose.y, pose.z);
        PoseStack matrices = event.getPoseStack();
        matrices.pushPose();
        try {
            if (!player.isInvisible()) {
                renderArm(matrices, event, player, arm, palm);
            }
            // 放置那一下手掌会空一小会儿，让「物品交到砧上」看得见；敲的时候手里是空的
            if (current.strike || age >= placeContact) {
                return;
            }
            ItemStack stack = current.snapshot;
            if (stack.isEmpty()) {
                return;
            }
            matrices.translate(palm.x(), palm.y(), palm.z());
            matrices.mulPose(Axis.ZP.rotationDegrees(side * pose.roll));
            matrices.mulPose(Axis.YP.rotationDegrees(side * pose.yaw));
            matrices.mulPose(Axis.XP.rotationDegrees(pose.pitch));
            ItemDisplayContext display = left ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND
                    : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
            minecraft.getEntityRenderDispatcher().getItemInHandRenderer().renderItem(player, stack, display, left, matrices,
                    event.getMultiBufferSource(), event.getPackedLight());
        } finally {
            matrices.popPose();
        }
    }

    private static HandPose strikePose(float age, HandPose idle, float x, float y) {
        HandPose lift = new HandPose(0.48F, 0.37F, -0.65F, 63, -24, -28);
        HandPose hit = new HandPose(x + 0.06F, y - 0.25F, -1.19F, -107, 6, 13);
        HandPose rebound = new HandPose(x + 0.17F, y - 0.02F, -1.00F, -62, -4, 3);
        if (age < 7.0F) {
            return idle.blend(lift, smooth(age / 7.0F));
        }
        if (age < strikeContact) {
            float t = (age - 7.0F) / (strikeContact - 7.0F);
            return lift.blend(hit, t * t);
        }
        if (age < 11.0F) {
            return hit;
        }
        if (age < 14.0F) {
            return hit.blend(rebound, easeOut((age - 11.0F) / 3.0F));
        }
        return rebound.blend(idle, smooth((age - 14.0F) / 6.0F));
    }

    private static HandPose placePose(float age, HandPose idle, float x, float y) {
        HandPose setDown = new HandPose(x + 0.12F, y - 0.25F, -1.08F, 61, 6, 20);
        HandPose withdraw = new HandPose(0.57F, -0.84F, -0.86F, -25, -10, -14);
        if (age < placeContact) {
            return idle.blend(setDown, smooth(age / placeContact));
        }
        if (age < 10.0F) {
            return setDown.blend(withdraw, easeOut((age - placeContact) / 4.0F));
        }
        return withdraw.blend(idle, smooth((age - 10.0F) / 4.0F));
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static float easeOut(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return 1.0F - (1.0F - t) * (1.0F - t);
    }

    // ------------------------------------------------------------------ 手臂网格

    private static void renderArm(PoseStack matrices, RenderHandEvent event, LocalPlayer player,
                                  HumanoidArm arm, Vector3f palm) {
        PlayerModel<LocalPlayer> model = "slim".equals(player.getModelName()) ? Models.slim : Models.wide;
        if (model == null) {
            return;
        }
        boolean right = arm == HumanoidArm.RIGHT;
        ModelPart skin = right ? model.rightArm : model.leftArm;
        ModelPart sleeve = right ? model.rightSleeve : model.leftSleeve;
        float side = right ? 1.0F : -1.0F;

        Vector3f towardsPalm = new Vector3f(palm).sub(side * 0.94F, -0.96F, -0.34F).normalize();
        var reach = new org.joml.Quaternionf().rotationTo(0.0F, 1.0F, 0.0F,
                towardsPalm.x(), towardsPalm.y(), towardsPalm.z());

        MultiBufferSource buffers = event.getMultiBufferSource();
        var texture = player.getSkinTextureLocation();
        matrices.pushPose();
        try {
            matrices.translate(palm.x(), palm.y(), palm.z());
            matrices.mulPose(reach);
            // 手臂模型的掌心在末端，比肩枢轴低 8 像素
            matrices.translate(-skin.x / 16.0F, -(skin.y + 8.0F) / 16.0F, -skin.z / 16.0F);
            skin.render(matrices, buffers.getBuffer(RenderType.entitySolid(texture)),
                    event.getPackedLight(), OverlayTexture.NO_OVERLAY);
            if (player.isModelPartShown(right ? PlayerModelPart.RIGHT_SLEEVE : PlayerModelPart.LEFT_SLEEVE)) {
                sleeve.render(matrices, buffers.getBuffer(RenderType.entityTranslucent(texture)),
                        event.getPackedLight(), OverlayTexture.NO_OVERLAY);
            }
        } finally {
            matrices.popPose();
        }
    }

    // ------------------------------------------------------------------ 模型 / 颜色

    /**
     * 胚的图标：模型换成胚里那件工具的模型，颜色压成黏土色。
     *
     * <p>匠魂的工具外观本来就是「灰度贴图 + tintindex，材质色落在 {@code ItemColors} 上」，
     * 所以只要让 {@code fast:blank} 的 tint 返回黏土色，再把模型解析成工具自己那份
     * （{@code ItemRenderer#getModel}，材质/改装配件都已解析好），
     * 出来的就是「原工具图标、黏土色」。</p>
     */
    @Mod.EventBusSubscriber(modid = Fast.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Models {
        private static PlayerModel<LocalPlayer> wide;
        private static PlayerModel<LocalPlayer> slim;

        @SubscribeEvent
        public static void bakeLayers(EntityRenderersEvent.AddLayers event) {
            wide = new PlayerModel<>(event.getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
            slim = new PlayerModel<>(event.getEntityModels().bakeLayer(ModelLayers.PLAYER_SLIM), true);
        }

        @SubscribeEvent
        public static void colors(RegisterColorHandlersEvent.Item event) {
            event.register((stack, tintIndex) -> clayColor, FastItems.BLANK.get());
        }

        @SubscribeEvent
        public static void models(ModelEvent.ModifyBakingResult event) {
            ModelResourceLocation key = new ModelResourceLocation("fast", "blank", "inventory");
            BakedModel model = event.getModels().get(key);
            if (model != null) {
                event.getModels().put(key, new BlankModel(model));
            }
        }
    }

    /** 胚的烘焙模型：坏胚照原样显示那块黏土坯，正常胚解析成工具图标。 */
    private static final class BlankModel extends BakedModelWrapper<BakedModel> {
        private static final ItemOverrides overrides = new ItemOverrides() {
            @Override
            public BakedModel resolve(BakedModel original, ItemStack stack, ClientLevel level,
                                      LivingEntity entity, int seed) {
                ItemStack tool = FastBlank.resultOf(stack);
                if (tool.isEmpty()) {
                    return original;
                }
                BakedModel toolModel = Minecraft.getInstance().getItemRenderer().getModel(tool, level, entity, seed);
                return new ClayIconModel(toolModel, tool);
            }
        };

        private BlankModel(BakedModel model) {
            super(model);
        }

        @Override
        public ItemOverrides getOverrides() {
            return overrides;
        }
    }

    /** 工具图标 + 黏土色。 */
    private static final class ClayIconModel extends BakedModelWrapper<BakedModel> {
        private final ItemStack tool;
        private final Map<Direction, List<BakedQuad>> recolored = new java.util.EnumMap<>(Direction.class);
        private List<BakedQuad> recoloredNullSide;

        private ClayIconModel(BakedModel model, ItemStack tool) {
            super(model);
            this.tool = tool;
        }

        @Override
        public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random) {
            if (side == null) {
                if (recoloredNullSide == null) {
                    recoloredNullSide = clay(originalModel.getQuads(state, null, random));
                }
                return recoloredNullSide;
            }
            return recolored.computeIfAbsent(side, key -> clay(originalModel.getQuads(state, key, random)));
        }

        /**
         * 匠魂把材质色烘在顶点里了，靠 tintindex 拦不住，所以这里直接改写顶点色：
         * 颜色字全部刷成白色，tintindex 归 0 —— 白色 × {@code fast:blank} 注册的黏土色 = 黏土色。
         */
        private static List<BakedQuad> clay(List<BakedQuad> source) {
            if (source.isEmpty()) {
                return source;
            }
            List<BakedQuad> out = new java.util.ArrayList<>(source.size());
            for (BakedQuad quad : source) {
                int[] vertices = quad.getVertices().clone();
                for (int i = 0; i + 7 < vertices.length; i += 8) {
                    vertices[i + 3] = 0xFFFFFFFF;
                }
                out.add(new BakedQuad(vertices, 0, quad.getDirection(), quad.getSprite(), quad.isShade()));
            }
            return out;
        }

        @Override
        public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
            return List.of(this);
        }

        @Override
        public List<RenderType> getRenderTypes(ItemStack stack, boolean fabulous) {
            return originalModel.getRenderTypes(tool, fabulous);
        }

        @Override
        public BakedModel applyTransform(ItemDisplayContext context, PoseStack pose, boolean leftHand) {
            BakedModel moved = originalModel.applyTransform(context, pose, leftHand);
            return moved == originalModel ? this : new ClayIconModel(moved, tool);
        }

        @Override
        public ItemOverrides getOverrides() {
            return ItemOverrides.EMPTY;
        }
    }

    // ------------------------------------------------------------------ 数据

    /** 本地的动作（只有动手的那个人自己在放动画）。 */
    private static final class Action {
        final BlockPos pos;
        final long start;
        final boolean strike;
        final ItemStack snapshot;
        /** 这一次动作实际占多少 tick（入神时敲击只占 10，姿势时间轴整体加速一倍）。 */
        final int length;
        boolean contact;
        /** 敲击是否已经砸中并发包（只在 contact 那一拍发一次）。 */
        boolean sent;

        Action(BlockPos pos, long start, boolean strike, ItemStack snapshot, int length) {
            this.pos = pos;
            this.start = start;
            this.strike = strike;
            this.snapshot = snapshot;
            this.length = Math.max(1, length);
        }

        /**
         * 必须带 partialTick，否则姿势只能按 tick 跳，镜头插值后会看成卡顿。
         *
         * <p>返回值已经换算到「原始时间轴」（敲击 20 tick / 放置 14 tick），
         * 所以下面所有关键帧（7 / 10 / 11 / 14…）都不必跟着改 ——
         * 缩短实际时长就是在压缩这条时间轴。</p>
         */
        float age(ClientLevel level, float partial) {
            float real = level.getGameTime() - start + partial;
            float base = baseTicks();
            return length == base ? real : real * (base / length);
        }

        private float baseTicks() {
            return strike ? 20.0F : 14.0F;
        }

        int duration() {
            return (int) baseTicks();
        }
    }

    private record HandPose(float x, float y, float z, float pitch, float yaw, float roll) {
        HandPose blend(HandPose to, float t) {
            return new HandPose(Mth.lerp(t, x, to.x), Mth.lerp(t, y, to.y), Mth.lerp(t, z, to.z),
                    Mth.lerp(t, pitch, to.pitch), Mth.lerp(t, yaw, to.yaw), Mth.lerp(t, roll, to.roll));
        }
    }

    /** 独立的一层：不启动、不顶替、不取消铁魔法那些施法动画。 */
    private static final class PlayerPose implements IAnimation {
        @Override
        public boolean isActive() {
            return action != null && localLevel != null && layerOwner != null;
        }

        @Override
        public void setupAnim(float partialTick) {
        }

        @Override
        public Vec3f get3DTransform(String part, TransformType type, float partial, Vec3f base) {
            if (type != TransformType.ROTATION || !isActive()) {
                return base;
            }
            Action current = action;
            float age = current.age(localLevel, partial);
            boolean right = layerOwner.getMainArm() == HumanoidArm.RIGHT;
            float side = right ? 1.0F : -1.0F;

            if (part.equals("torso")) {
                if (!current.strike) {
                    return offset(base, 13.0F * gesture(age, 6, 14), 0, 0);
                }
                float windup = age < 7 ? smooth(age / 7.0F) : 1.0F - smooth((age - 7) / 3.0F);
                float lean = age < 11 ? smooth((age - 7) / 3.0F) : 1.0F - smooth((age - 11) / 9.0F);
                return offset(base, -11 * windup + 25 * lean,
                        side * (19 * windup - 14 * lean), side * (-8 * windup + 7 * lean));
            }

            if (!part.equals(right ? "rightArm" : "leftArm")) {
                return base;
            }

            if (!current.strike) {
                return aim(base, -84, -side * 16, side * 10, gesture(age, 6, 14));
            }
            float blend = smooth(age / 4.0F) * (1.0F - smooth((age - 15.0F) / 5.0F));
            if (age < 7) {
                return aim(base, -163, -side * 18, side * 22, blend);
            }
            if (age < strikeContact) {
                float fall = (age - 7.0F) / (strikeContact - 7.0F);
                return aim(base, Mth.lerp(fall * fall, -163, -32),
                        -side * (18 - 9 * fall), side * (22 - 12 * fall), blend);
            }
            float rebound = easeOut((age - 11.0F) / 3.0F);
            return aim(base, -32 - rebound * 27, -side * 9, side * 10, blend);
        }

        private static float gesture(float age, float peak, float end) {
            return age < peak ? smooth(age / peak) : 1.0F - smooth((age - peak) / (end - peak));
        }

        private static Vec3f offset(Vec3f base, float x, float y, float z) {
            return new Vec3f(base.getX() + x * Mth.DEG_TO_RAD,
                    base.getY() + y * Mth.DEG_TO_RAD, base.getZ() + z * Mth.DEG_TO_RAD);
        }

        private static Vec3f aim(Vec3f base, float x, float y, float z, float t) {
            return new Vec3f(Mth.lerp(t, base.getX(), x * Mth.DEG_TO_RAD),
                    Mth.lerp(t, base.getY(), y * Mth.DEG_TO_RAD), Mth.lerp(t, base.getZ(), z * Mth.DEG_TO_RAD));
        }
    }
}
