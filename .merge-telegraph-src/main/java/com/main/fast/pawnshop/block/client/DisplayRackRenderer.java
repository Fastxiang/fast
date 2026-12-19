package com.main.fast.pawnshop.block.client;

import com.main.fast.pawnshop.block.DisplayRackBlock;
import com.main.fast.pawnshop.block.DisplayRackBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;

/**
 * 展示柜的物品渲染。四个展示位的位置和朝向**直接取自 bbmodel 里作者摆的示意样品**
 * （钻石/绿宝石/苹果/经验瓶那四组像素块），换算成方块内坐标就是：
 *
 * <pre>
 *   左上 x=0.2856 y=0.7281   右上 x=0.7144 y=0.7281
 *   左下 x=0.2856 y=0.2719   右下 x=0.7144 y=0.2719
 *   平面深度 z=0.1625（从柜子开口那一侧往里量）
 * </pre>
 *
 * <p>示意样品是 4~5 个模型单位见方的平面图块，所以渲染时统一缩到 5/16 格、平面朝外，
 * 这样摆上去的大小和位置跟作者画的示意完全重合。</p>
 */
public class DisplayRackRenderer implements BlockEntityRenderer<DisplayRackBlockEntity> {

    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    /** 每个方块上次打印过的亮度，变了才打日志。 */
    private static final java.util.Map<net.minecraft.core.BlockPos, Integer> loggedLight = new java.util.HashMap<>();

    /**
     * 四个展示位的坐标（相对方块中心），数值取自 bbmodel 里作者摆的四组示意样品
     * （diamond / emerald / apple / experience_bottle）包围盒的中心：
     * <pre>
     *   x: (-5.93+-0.93)/2 + 8 = 4.57 → 0.2856 → 相对中心 -0.2144
     *       (1.43+5.43)/2 + 8  = 11.43 → 0.7144 → 相对中心 +0.2144
     *   y: 上层 (9.65+13.65)/2 / 16 = 0.7281；下层 (1.85+6.85)/2 / 16 = 0.2719
     *   z: -5.4 + 8 = 2.6 → 0.1625 → 相对中心 -0.3375
     * </pre>
     */
    /**
     * 四个展示位（相对方块中心），数值取自 bbmodel 里四组示意样品的包围盒中心。
     *
     * <p>x 用**模型 +X 当左边**：玩家站在柜子开口那一侧看进来时，玩家右手 =
     * 前 × 上 = {@code facing.getCounterClockWise()}，模型 -X 正好落在这一侧，
     * 而界面 slot 0 是玩家视角的左上，所以这里要把 x 反过来才对得上。</p>
     */
    private static final float[][] cells = {
            {0.2144F, 0.7281F, -0.4125F},    // 0 左上
            {-0.2144F, 0.7281F, -0.4125F},   // 1 右上
            {0.2144F, 0.2719F, -0.4125F},    // 2 左下
            {-0.2144F, 0.2719F, -0.4125F},   // 3 右下
    };

    /** 样品是 5 个模型单位见方 = 5/16 格。 */
    private static final float cellScale = 5.0F / 16.0F;

    private final BlockEntityRendererProvider.Context context;

    public DisplayRackRenderer(BlockEntityRendererProvider.Context context) {
        this.context = context;
    }

    @Override
    public void render(DisplayRackBlockEntity be, float partialTick, PoseStack pose,
                       MultiBufferSource buffer, int light, int overlay) {
        Direction facing = be.getBlockState().getValue(DisplayRackBlock.FACING);
        // 原版展示框 ItemFrameRenderer 用的就是 Axis.YP.rotationDegrees(180 - direction.toYRot())
        //（反编译 ItemFrameRenderer 第 59 行），柜子开口也朝模型的 -Z，直接套同一个公式：
        //   north 0 / south 180 / east 270 / west 90
        float yaw = 180.0F - facing.toYRot();

        pose.pushPose();
        pose.translate(0.5, 0.0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));

        // 光照：照 Functional Storage 的抽屉 BaseDrawerRenderer 写法 ——
        // 方块自身位置是实心的，那里几乎取不到光照（原版 BER 的 light 参数就是
        // LevelRenderer.getLightColor(level, 方块自身坐标)），所以改成取「开口正前方那一格」
        // 的亮度，也就是柜子外面房间里真实的亮度。
        //   combinedLightIn = LevelRenderer.getLightColor(tile.getLevel(), tile.getBlockPos().relative(subfacing));
        // 日志实测（2026-11-28 17:38）：开口前那格 block=12 / sky=6。原版 lightmap 的亮度曲线是
        // f/(4-3f)（f = 等级/15），等级 12 只有 0.500，等级 15 才是 1.0 —— 所以"取开口前的光"
        // 拿到的就是这个房间的真实亮度，物品看着只有五成亮，跟厨架在明亮处（sky 15）不一样。
        // 展示柜属于陈列打光，直接给满亮度。
        // 想回到"跟随房间亮度"就把下面这行换成：
        //   LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().relative(facing))
        int itemLight = LightTexture.FULL_BRIGHT;

        // 光照一变就打印一次（不刷屏）：能直接看到客户端渲染时真正用的亮度和框架给的原始亮度。
        Integer previous = loggedLight.put(be.getBlockPos(), itemLight);
        if (previous == null || previous != itemLight) {
            if (loggedLight.size() > 256) {
                loggedLight.clear();
            }
            LOGGER.info("[display_rack/render] pos={} facing={} packedIn={} itemLight={} block={} sky={}",
                    be.getBlockPos(), facing, light, itemLight,
                    LightTexture.block(itemLight), LightTexture.sky(itemLight));
        }

        // 渲染调用照抄森罗 KitchenShelfBlockEntityRender：只用 FIXED + light/overlay，
        // 不换 RenderType。曾经把这里换成 entityTranslucentEmissive 想绕开 lightmap，
        // 结果那个类型不做背面剔除，扁平物品的正/反两片共面 → z-fighting，
        // 表现就是贴图错位、顶部被压成一条横带。别再用。
        //
        // 但实测 light 参数在这台客户端上没生效（日志 15/15，画面仍是房间的 0.5），
        // 所以这里直接改顶点：用 FullBright 包一层 VertexConsumer，把 uv2（光照贴图坐标）
        // 强制写成 (240, 240) = block 15 / sky 15。这样无论谁传什么 light，顶点里都是满亮。
        MultiBufferSource fullBright = type -> new FullBright(buffer.getBuffer(type));

        for (int i = 0; i < DisplayRackBlockEntity.SLOTS; i++) {
            ItemStack stack = be.getStack(i);
            if (stack.isEmpty()) {
                continue;
            }
            pose.pushPose();
            pose.translate(cells[i][0], cells[i][1], cells[i][2]);
            pose.scale(cellScale, cellScale, cellScale);
            context.getItemRenderer().renderStatic(stack.copyWithCount(1),
                    ItemDisplayContext.FIXED, itemLight, overlay, pose, fullBright, be.getLevel(), 0);
            pose.popPose();
        }

        pose.popPose();
    }

    /**
     * 把顶点里的光照贴图坐标（uv2）强制成满亮。
     *
     * <p>原版 {@code VertexConsumer#putBulkData} 会写 {@code uv2(light & 0xFFFF, light >> 16)}，
     * 对应 lightmap 坐标 {@code (block * 16 + 8) / 256} 与 {@code (sky * 16 + 8) / 256}；
     * 满亮就是 {@code 240 / 256}。这里拦掉 uv2，让最终顶点永远是满亮，
     * 不依赖上游传进来的 light 参数。</p>
     */
    private static final class FullBright implements VertexConsumer {

        private final VertexConsumer delegate;

        FullBright(VertexConsumer delegate) {
            this.delegate = delegate;
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            delegate.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            delegate.color(red, green, blue, alpha);
            return this;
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

        /** 光照贴图坐标：240 / 256 = 等级 15。 */
        @Override
        public VertexConsumer uv2(int u, int v) {
            delegate.uv2(240, 240);
            return this;
        }

        /**
         * 法线强制朝上。
         *
         * <p>原版 {@code light.glsl}：
         * {@code lightAccum = min(1, (dot(L0, n) + dot(L1, n)) * 0.6 + 0.4)}。
         * 竖直平贴的物品法线是 (0,0,±1)，算出来只有 0.74；厨架把物品绕 X 倾斜 45°，
         * 法线变成 (0, 0.71, ±0.71)，lightAccum 才到 1.0 —— 这就是它亮我们不亮的原因。
         * 这里直接把法线写成 (0,1,0)，不倾斜也能拿满 1.0。</p>
         */
        @Override
        public VertexConsumer normal(float x, float y, float z) {
            delegate.normal(0.0F, 1.0F, 0.0F);
            return this;
        }

        @Override
        public void endVertex() {
            delegate.endVertex();
        }

        @Override
        public void unsetDefaultColor() {
            delegate.unsetDefaultColor();
        }

        @Override
        public void defaultColor(int red, int green, int blue, int alpha) {
            delegate.defaultColor(red, green, blue, alpha);
        }

        @Override
        public void putBulkData(PoseStack.Pose pose, BakedQuad quad,
                                float red, float green, float blue, int light, int overlay) {
            delegate.putBulkData(pose, quad, red, green, blue, LightTexture.FULL_BRIGHT, overlay);
        }

        @Override
        public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float[] brightness,
                                float red, float green, float blue,
                                int[] lights, int overlay, boolean readAlpha) {
            delegate.putBulkData(pose, quad, brightness, red, green, blue,
                    new int[]{LightTexture.FULL_BRIGHT, LightTexture.FULL_BRIGHT,
                              LightTexture.FULL_BRIGHT, LightTexture.FULL_BRIGHT},
                    overlay, readAlpha);
        }
    }
}
