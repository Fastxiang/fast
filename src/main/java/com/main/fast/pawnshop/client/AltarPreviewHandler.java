package com.main.fast.pawnshop.client;

import com.main.fast.Fast;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 祭坛放置器的客户端预览 —— 做法照帕秋莉手册的 {@code MultiblockVisualizationHandler}：
 *
 * <ul>
 *   <li><b>结构在第一次请求时一次发全</b>（四个朝向各一组，坐标相对锚点），客户端缓存；</li>
 *   <li><b>位置在渲染时算</b>：每帧直接读 {@code Minecraft.hitResult}（原版已经算好的准星命中），
 *       不挂客户端 tick、不做额外射线检测；</li>
 *   <li>渲染用 {@code BlockRenderDispatcher.renderSingleBlock} + 全亮光照，
 *       再把 RenderType 统一映射到 {@code translucent} 并用 {@link FadedConsumer} 压 alpha。</li>
 * </ul>
 *
 * <p>操作：右键开 / 关跟随预览；蹲下右键在预览位置直接放置。</p>
 */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = Fast.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AltarPreviewHandler {

    /** 结构中心在视线落点前方几格（和物品放置算法一致）。 */
    private static final int forwardOffset = 5;
    /** 幽灵方块的透明度。 */
    private static final float ghostAlpha = 0.5F;
    /** 锚点离玩家多远就不画了（64 格，照帕秋莉）。 */
    private static final double maxDistanceSqr = 64.0D * 64.0D;

    /** 相对锚点的偏移 + 方块状态。 */
    private record Ghost(BlockPos offset, int stateId) {
    }

    /** 四个朝向的结构，按朝向缓存；渲染时只换锚点。 */
    private static final Map<Direction, List<Ghost>> byDirection = new EnumMap<>(Direction.class);

    private static boolean active;
    /** true = 停在原地，false = 跟着准星。 */
    private static boolean pinned;
    private static BlockPos pinnedAnchor;
    private static Direction pinnedDirection = Direction.NORTH;
    private static net.minecraft.resources.ResourceKey<Level> dimension;

    private AltarPreviewHandler() {
    }

    /** 网络包入口：服务端回的全朝向结构 / 收起指令。 */
    public static void accept(boolean clear, List<com.main.fast.pawnshop.network.PacketAltarPreview.Group> groups,
                              String message) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!message.isEmpty() && minecraft.player != null) {
            minecraft.player.displayClientMessage(
                    net.minecraft.network.chat.Component.translatable(message), false);
        }
        if (clear) {
            clear();
            return;
        }
        if (minecraft.level == null || groups.isEmpty()) {
            return;
        }
        byDirection.clear();
        for (com.main.fast.pawnshop.network.PacketAltarPreview.Group group : groups) {
            Direction direction = Direction.from3DDataValue(group.direction());
            List<Ghost> list = new ArrayList<>(group.cells().size());
            for (int i = 0; i < group.cells().size(); i++) {
                list.add(new Ghost(group.cells().get(i),
                        i < group.states().size() ? group.states().get(i) : 0));
            }
            byDirection.put(direction, list);
        }
        active = true;
        dimension = minecraft.level.dimension();
    }

    /**
     * 右键：第一次开预览（跟随准星）；之后每次右键在「跟随」和「停在原地」之间切换。
     */
    public static InteractionResult toggle() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return InteractionResult.PASS;
        }
        if (!active) {
            active = true;
            pinned = false;
            dimension = minecraft.level.dimension();
            // 一次把四个朝向都要回来；之后只换锚点，不再请求
            com.main.fast.pawnshop.network.PawnshopNetwork.channel.sendToServer(
                    new com.main.fast.pawnshop.network.PacketAltarAction(false,
                            minecraft.player.blockPosition(), Direction.NORTH));
            return InteractionResult.SUCCESS;
        }
        // 已经开着：在跟随 / 停在原地之间切
        pinned = !pinned;
        if (pinned) {
            BlockPos anchor = currentAnchor();
            if (anchor == null) {
                pinned = false;
            } else {
                pinnedAnchor = anchor;
                pinnedDirection = Direction.fromYRot(minecraft.player.getYRot());
            }
        } else {
            pinnedAnchor = null;
        }
        minecraft.player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                pinned ? "message.fast.altar.preview_pinned" : "message.fast.altar.preview_follow"), true);
        return InteractionResult.SUCCESS;
    }

    /** 左键：取消预览。 */
    public static void cancel() {
        clear();
    }

    /** 当前准星指向的锚点；看向天空时返回 null。 */
    private static BlockPos currentAnchor() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return null;
        }
        if (!(minecraft.hitResult instanceof BlockHitResult hit)) {
            return null;
        }
        Direction facing = Direction.fromYRot(minecraft.player.getYRot());
        return hit.getBlockPos().relative(hit.getDirection()).relative(facing, forwardOffset);
    }

    /** 蹲下右键：在预览位置直接放置。 */
    public static InteractionResult place(BlockPos target, Direction facing) {
        BlockPos useAnchor = pinned && pinnedAnchor != null ? pinnedAnchor : target;
        Direction useDirection = pinned && pinnedAnchor != null ? pinnedDirection : facing;
        com.main.fast.pawnshop.network.PawnshopNetwork.channel.sendToServer(
                new com.main.fast.pawnshop.network.PacketAltarAction(true, useAnchor, useDirection));
        return InteractionResult.SUCCESS;
    }

    public static void clear() {
        byDirection.clear();
        dimension = null;
        active = false;
        pinned = false;
        pinnedAnchor = null;
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || !active) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null || !minecraft.player.isAlive()) {
            clear();
            return;
        }
        if (dimension == null || !dimension.equals(minecraft.level.dimension())) {
            clear();
            return;
        }
        BlockPos anchor;
        Direction facing;
        if (pinned && pinnedAnchor != null) {
            anchor = pinnedAnchor;
            facing = pinnedDirection;
        } else {
            // 原版每帧已经算好准星命中，直接用；不另做射线
            if (!(minecraft.hitResult instanceof BlockHitResult hit)) {
                return;
            }
            facing = Direction.fromYRot(minecraft.player.getYRot());
            anchor = hit.getBlockPos().relative(hit.getDirection())
                    .relative(facing, forwardOffset);
        }
        if (anchor.distSqr(minecraft.player.blockPosition()) > maxDistanceSqr) {
            return;
        }
        List<Ghost> ghosts = byDirection.get(facing);
        if (ghosts == null || ghosts.isEmpty()) {
            return;
        }

        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        // 所有 RenderType 统一走 translucent，再用 FadedConsumer 压 alpha
        VertexConsumer ghostConsumer = new FadedConsumer(
                buffers.getBuffer(RenderType.translucent()), ghostAlpha);
        MultiBufferSource ghostSource = type -> ghostConsumer;
        BlockRenderDispatcher dispatcher = minecraft.getBlockRenderer();

        for (Ghost ghost : ghosts) {
            BlockState state = Block.stateById(ghost.stateId());
            if (state.isAir()) {
                continue;
            }
            BlockPos pos = anchor.offset(ghost.offset());
            poseStack.pushPose();
            poseStack.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
            dispatcher.renderSingleBlock(state, poseStack, ghostSource,
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            poseStack.popPose();
        }
        buffers.endBatch(RenderType.translucent());

        // 锚点那一格画一圈淡黄线框
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        double x = anchor.getX() + 0.5 - camera.x;
        double y = anchor.getY() + 0.02 - camera.y;
        double z = anchor.getZ() + 0.5 - camera.z;
        LevelRenderer.renderLineBox(poseStack, lines,
                x - 0.5, y, z - 0.5, x + 0.5, y, z + 0.5, 1.0F, 0.86F, 0.35F, 0.9F);
        buffers.endBatch(RenderType.lines());
    }

    /** 左键（点方块 / 点空气）：取消预览，并且不要顺手把方块挖了。 */
    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (!active) {
            return;
        }
        if (!(event.getEntity().getItemInHand(event.getHand()).getItem()
                instanceof com.main.fast.pawnshop.item.AltarPlacerItem)) {
            return;
        }
        cancel();
        event.setCanceled(true);
        event.setUseBlock(Event.Result.DENY);
        event.setUseItem(Event.Result.DENY);
    }

    @SubscribeEvent
    public static void onLeftClickEmpty(PlayerInteractEvent.LeftClickEmpty event) {
        if (!active) {
            return;
        }
        if (!(event.getEntity().getItemInHand(event.getHand()).getItem()
                instanceof com.main.fast.pawnshop.item.AltarPlacerItem)) {
            return;
        }
        cancel();
    }

    /**
     * 把顶点 alpha 压低的包装器。
     *
     * <p>方块模型自己写的颜色 alpha 都是 255，只有在这里改才能半透明；
     * 其余核心方法原样转发，默认方法（putBulkData 等）会自动走这里。</p>
     */
    private record FadedConsumer(VertexConsumer delegate, float alpha) implements VertexConsumer {

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            delegate.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            delegate.color(red, green, blue, Math.round(alpha * this.alpha));
            return this;
        }

        @Override
        public void defaultColor(int red, int green, int blue, int alpha) {
            delegate.defaultColor(red, green, blue, Math.round(alpha * this.alpha));
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            delegate.uv(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            delegate.overlayCoords(u, v);
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            delegate.uv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            delegate.normal(x, y, z);
            return this;
        }

        @Override
        public void unsetDefaultColor() {
            delegate.unsetDefaultColor();
        }

        @Override
        public void endVertex() {
            delegate.endVertex();
        }
    }
}
