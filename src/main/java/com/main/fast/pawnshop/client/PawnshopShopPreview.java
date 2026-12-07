package com.main.fast.pawnshop.client;

import com.lowdragmc.lowdraglib.client.scene.FBOWorldSceneRenderer;
import com.lowdragmc.lowdraglib.client.scene.ISceneBlockRenderHook;
import com.lowdragmc.lowdraglib.client.scene.ParticleManager;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.main.fast.pawnshop.PawnshopLayout;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.slf4j.Logger;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.InputStream;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 选店界面左边那张「这栋楼长什么样」。
 *
 * <p>不是画色块，是<b>真的把结构渲染出来</b>：结构 nbt 里的方块按 Name + Properties 还原成
 * {@link BlockState}，塞进 LDLib 的 {@link TrackedDummyWorld}，再交给 {@link FBOWorldSceneRenderer}
 * 渲进一张离屏贴图贴到界面上 —— 方块模型、贴图、RenderType 全是原版那套，和 GT 的多方块预览同一条路。</p>
 *
 * <p>相机按样式定：每种店的门口朝向是固定的（{@code highSide=false} 朝 +z，{@code true} 朝 -z），
 * 相机就绕到门那一侧的斜上方，保证看到的是<b>临街的正面</b>而不是后墙。</p>
 */
@OnlyIn(Dist.CLIENT)
public final class PawnshopShopPreview {

    private static final Logger logger = LogUtils.getLogger();

    /** 相机俯角（度）。 */
    private static final float cameraPitch = 26.0F;
    /** 相机在门脸斜前方的偏移角（度），用来出 3/4 视角。 */
    private static final float cameraYaw = 42.0F;
    /** 视野角（度）：小一点透视变形轻，像张立体图。 */
    private static final float cameraFov = 32.0F;

    /** 预览框底色，和界面上那圈框一致。 */
    private static final int clearColor = 0xFF12131B;

    private static final Map<String, Entry> cache = new HashMap<>();

    /** 一种店只建一次：假世界 + 离屏渲染器 + 相机参数。 */
    private static final class Entry {
        final FBOWorldSceneRenderer renderer;
        final Vector3f center;
        final float distance;
        final boolean highSide;
        int width;
        int height;
        /** 渲染出过一次异常就别再试了，免得每帧都崩。 */
        boolean broken;

        Entry(FBOWorldSceneRenderer renderer, Vector3f center, float distance, boolean highSide) {
            this.renderer = renderer;
            this.center = center;
            this.distance = distance;
            this.highSide = highSide;
        }
    }

    /**
     * 把某种店画进 {@code x, y, width, height} 这块 GUI 矩形里。
     *
     * @param yawOffset   玩家拖动出来的水平旋转（度），叠加在基准朝向上
     * @param pitchOffset 玩家拖动出来的俯仰偏移（度）
     * @param zoom        滚轮缩放，1 = 默认距离
     */
    public static void render(GuiGraphics graphics, String styleId, int x, int y, int width, int height,
                              int mouseX, int mouseY, float yawOffset, float pitchOffset, float zoom) {
        if (width < 24 || height < 24) {
            return;
        }
        Entry entry = cache.computeIfAbsent(styleId, PawnshopShopPreview::build);
        if (entry == null || entry.broken) {
            return;
        }

        // 离屏贴图按 GUI 缩放倍数出图，贴到界面上就是一比一像素，不糊
        int scale = Math.max(1, Math.min(3, (int) Math.ceil(Minecraft.getInstance().getWindow().getGuiScale())));
        int pixelWidth = width * scale;
        int pixelHeight = height * scale;
        if (entry.width != pixelWidth || entry.height != pixelHeight) {
            entry.renderer.setFBOSize(pixelWidth, pixelHeight);
            entry.width = pixelWidth;
            entry.height = pixelHeight;
        }

        // 门口朝 -z 的样式要绕到「另一侧」斜前方（-138° 而不是 -42°），这样正脸同样朝屏幕左边
        float baseYaw = entry.highSide ? -(180.0F - cameraYaw) : cameraYaw;
        float yaw = (float) Math.toRadians(baseYaw + yawOffset);
        float pitch = (float) Math.toRadians(Math.max(2.0F, Math.min(85.0F, cameraPitch + pitchOffset)));
        float distance = entry.distance / Math.max(0.25F, Math.min(4.0F, zoom));
        try {
            entry.renderer.setClearColor(clearColor);
            entry.renderer.setFov(cameraFov);
            entry.renderer.setCameraLookAt(entry.center, distance, yaw, pitch);
            entry.renderer.render(graphics.pose(), x, y, width, height, mouseX, mouseY);
        } catch (Throwable e) {
            entry.broken = true;
            logger.error("[fast] 店铺预览渲染失败，{} 改为不显示预览", styleId, e);
        }
    }

    private static Entry build(String styleId) {
        PawnshopLayout.ShopStyle style = PawnshopLayout.style(styleId);
        if (style == null) {
            return null;
        }
        CompoundTag tag = loadTag(style.structure());
        if (tag == null) {
            return null;
        }

        ListTag palette = tag.getList("palette", Tag.TAG_COMPOUND);
        ListTag blocks = tag.getList("blocks", Tag.TAG_COMPOUND);

        TrackedDummyWorld world = new TrackedDummyWorld();
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        int placed = 0;

        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag one = blocks.getCompound(i);
            int state = one.getInt("state");
            if (state < 0 || state >= palette.size()) {
                continue;
            }
            BlockState blockState = stateOf(palette.getCompound(state));
            if (blockState.isAir()) {
                continue;
            }
            ListTag pos = one.getList("pos", Tag.TAG_INT);
            if (pos.size() < 3) {
                continue;
            }
            BlockPos blockPos = new BlockPos(pos.getInt(0), pos.getInt(1), pos.getInt(2));
            world.addBlock(blockPos, BlockInfo.fromBlockState(blockState));
            minX = Math.min(minX, blockPos.getX());
            minY = Math.min(minY, blockPos.getY());
            minZ = Math.min(minZ, blockPos.getZ());
            maxX = Math.max(maxX, blockPos.getX());
            maxY = Math.max(maxY, blockPos.getY());
            maxZ = Math.max(maxZ, blockPos.getZ());
            placed++;
        }
        if (placed == 0) {
            return null;
        }

        Vector3f center = new Vector3f(
                (minX + maxX) / 2.0F + 0.5F,
                (minY + maxY) / 2.0F + 0.5F,
                (minZ + maxZ) / 2.0F + 0.5F);
        // 按包围球算相机距离，再留 15% 余量，整栋楼都能进画面
        float dx = maxX - minX + 1;
        float dy = maxY - minY + 1;
        float dz = maxZ - minZ + 1;
        float radius = 0.5F * (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float distance = radius / (float) Math.tan(Math.toRadians(cameraFov) / 2.0F) * 1.15F;

        FBOWorldSceneRenderer renderer = new FBOWorldSceneRenderer(world, 256, 256);
        // 相机会在 setParticleManager 里建出来；不调这一下 setupCamera 会 NPE（1.0.50 的实现）
        renderer.setParticleManager(new ParticleManager());
        // 渲染器只画登记过的方块，不登记就是一片空白
        renderer.addRenderedBlocks(new java.util.HashSet<>(world.renderedBlocks.keySet()),
                new ISceneBlockRenderHook() {
                });
        logger.info("[fast] 店铺预览就绪 {}：{} 个方块，相机距离 {}", styleId, placed, String.format("%.1f", distance));
        return new Entry(renderer, center, distance, style.highSide());
    }

    /** palette 里的 Name + Properties 还原成完整的 BlockState。 */
    private static BlockState stateOf(CompoundTag entry) {
        Block block = blockOf(entry.getString("Name"));
        BlockState state = block.defaultBlockState();
        if (!entry.contains("Properties", Tag.TAG_COMPOUND)) {
            return state;
        }
        CompoundTag properties = entry.getCompound("Properties");
        for (String key : properties.getAllKeys()) {
            Property<?> property = block.getStateDefinition().getProperty(key);
            if (property != null) {
                state = apply(state, property, properties.getString(key));
            }
        }
        return state;
    }

    private static <T extends Comparable<T>> BlockState apply(BlockState state, Property<T> property, String value) {
        return property.getValue(value).map(v -> state.setValue(property, v)).orElse(state);
    }

    private static Block blockOf(String name) {
        try {
            return BuiltInRegistries.BLOCK.get(new ResourceLocation(name));
        } catch (Exception ignored) {
            return Blocks.AIR;
        }
    }

    /** 结构 nbt 从 mod 自己身上取：客户端的 ResourceManager 只挂 assets，读不到 data。 */
    private static CompoundTag loadTag(String structure) {
        String path = "/data/fast/structures/" + structure + ".nbt";
        byte[] bytes = readResource(path);
        if (bytes == null) {
            logger.warn("[fast] 找不到店铺结构的预览数据 {}", path);
            return null;
        }
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(bytes)))) {
            return NbtIo.read(in);
        } catch (Exception e) {
            logger.warn("[fast] 解析店铺结构预览失败 {}", path, e);
            return null;
        }
    }

    /** 先走 classloader；取不到再从 mod 自己的 jar 里掏一份（有的加载器不把 data/ 暴露给 classloader）。 */
    private static byte[] readResource(String path) {
        try (InputStream in = PawnshopShopPreview.class.getResourceAsStream(path)) {
            if (in != null) {
                return in.readAllBytes();
            }
        } catch (Exception ignored) {
            // 落到 jar 那条路
        }
        try {
            URL location = PawnshopShopPreview.class.getProtectionDomain().getCodeSource().getLocation();
            if (location == null) {
                return null;
            }
            File file = new File(location.toURI());
            if (!file.isFile()) {
                return null;
            }
            String entryName = path.startsWith("/") ? path.substring(1) : path;
            try (ZipFile zip = new ZipFile(file)) {
                ZipEntry entry = zip.getEntry(entryName);
                if (entry == null) {
                    return null;
                }
                try (InputStream in = zip.getInputStream(entry)) {
                    return in.readAllBytes();
                }
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    private PawnshopShopPreview() {
    }
}
