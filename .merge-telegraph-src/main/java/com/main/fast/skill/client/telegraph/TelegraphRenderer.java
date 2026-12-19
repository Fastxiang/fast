package com.main.fast.skill.client.telegraph;

import com.main.fast.skill.api.Area;
import com.main.fast.skill.api.BossTelegraph.Cast;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

import java.util.ArrayList;
import java.util.List;

/** 所有范围共用一条时间轴和一次批量提交。客户端入口只在主线程调用。 */
public final class TelegraphRenderer {
    private static final List<Active> ACTIVE = new ArrayList<>();
    private static Level current;
    private static final int PHANTOM = -2, BLADE = -3;
    private static final int LIMIT = 192;
    private record Active(Cast cast, long start, Ground ground) {}

    private TelegraphRenderer() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.addListener(TelegraphRenderer::tick);
        MinecraftForge.EVENT_BUS.addListener(TelegraphRenderer::render);
    }

    private static Level world() {
        Level level = Minecraft.getInstance().level;
        if (level != current) {
            ACTIVE.clear();
            current = level;
        }
        return level;
    }

    public static void accept(Cast cast) {
        Level level = world();
        if (level == null) return;
        if (cast.ownerId() >= 0) {
            ACTIVE.removeIf(t -> t.cast.ownerId() == cast.ownerId() &&
                    (cast.slot() == -1 || t.cast.slot() == cast.slot()));
        }
        if (cast.area() == null || cast.lifetime() <= 0 || cast.color() >>> 24 == 0) return;
        if (ACTIVE.size() >= LIMIT) ACTIVE.remove(0);
        ACTIVE.add(new Active(cast, level.getGameTime(), new Ground()));
    }

    // 原版 Fast 的三个入口。负槽位保留给旧接口，避免把新技能的并发预警顶掉。
    public static void circle(Vec3 center, int id, float radius, int ticks, int color) {
        if (radius > 256) return;
        accept(new Cast(radius > 0 ? Area.circle(radius) : null, id, BLADE, id >= 0, center, 0, ticks, ticks, color));
    }

    public static void square(Vec3 center, int size, int inner, int ticks, int color) {
        if (size <= 0 || size > 512 || inner >= size) return;
        Area area = inner > 0 ? Area.squareRing(inner * .5f, size * .5f) : Area.square(size * .5f);
        Cast cast = new Cast(area, -1, 0, false, center, 0, ticks, ticks, color);
        ACTIVE.removeIf(t -> t.cast.equals(cast));
        accept(cast);
    }

    public static void phantom(int shape, int id, Vec3 center, float yaw, float reach, float angle,
                               float width, int ticks, int total, int color) {
        if (shape == -1) {
            clearFor(id);
            return;
        }
        if (!(reach > 0 && reach <= 256)) return;
        Area area;
        if (shape == 0 && angle > 0 && angle <= 180) area = Area.sector(reach, angle);
        else if (shape == 1 && width > 0 && width <= 256) area = Area.beam(reach, width);
        else return;
        accept(new Cast(area, id, PHANTOM, id >= 0, center, id >= 0 ? 0 : yaw, ticks, total, color));
    }

    public static void clearFor(int id) {
        if (id >= 0) ACTIVE.removeIf(t -> t.cast.ownerId() == id && t.cast.slot() == PHANTOM);
    }

    private static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Level level = world();
        if (level == null) return;
        ACTIVE.removeIf(t -> {
            long age = level.getGameTime() - t.start;
            if (age >= t.cast.lifetime() || age < 0) return true;
            if (!t.cast.follow()) return false;
            Entity owner = level.getEntity(t.cast.ownerId());
            return owner == null ? age > 4 : !owner.isAlive();
        });
    }

    private static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Level level = world();
        if (level == null || ACTIVE.isEmpty()) return;
        Vec3 camera = e.getCamera().getPosition();
        float partial = e.getPartialTick();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        RenderType type = RenderType.debugQuads();
        VertexConsumer vertices = buffers.getBuffer(type);
        for (Active entry : ACTIVE) {
            Cast c = entry.cast;
            float age = level.getGameTime() - entry.start + partial;
            if (age >= c.lifetime() || age < 0) continue;
            Vec3 origin = c.origin();
            float yaw = c.yaw();
            if (c.follow()) {
                Entity owner = level.getEntity(c.ownerId());
                if (owner == null || !owner.isAlive()) continue;
                origin = owner.getPosition(partial);
                yaw += owner.getViewYRot(partial);
            }
            double range = 96 + Math.hypot(c.area().reach(), c.area().halfWidth());
            if (origin.distanceToSqr(camera) > range * range) continue;
            float fade = age <= c.windup() ? 1 : (c.lifetime() - age) / (c.lifetime() - c.windup());
            boolean flash = (c.color() >>> 24) == 255 && c.windup() <= 6;
            float progress = flash || c.windup() == 0 ? 1 : Mth.clamp(age / c.windup(), 0, 1);
            if (c.area().kind() == Area.Kind.SALTIRE) yaw += 45;
            entry.ground.begin(level, origin.y);
            GroundMesh mesh = new GroundMesh(entry.ground, vertices, e.getPoseStack().last().pose(), camera, origin, yaw);
            new Glyphs(mesh, c.color(), fade, progress, age, flash).draw(c.area());
        }
        buffers.endBatch(type);
    }
}
