package com.main.fast.skill.client;

import com.main.fast.skill.client.telegraph.TelegraphRenderer;
import net.minecraft.world.phys.Vec3;

/** 旧扇形、直线和撤销包的兼容入口。 */
public class PhantomTelegraphRenderer {
    public static void addTelegraph(int shape, int ownerId, Vec3 origin, float yaw, float radius,
                                    float halfAngle, float halfWidth, int duration, int fade, int color) {
        TelegraphRenderer.phantom(shape, ownerId, origin, yaw, radius, halfAngle, halfWidth, duration, fade, color);
    }

    public static void clearFor(int ownerId) {
        TelegraphRenderer.clearFor(ownerId);
    }
}
