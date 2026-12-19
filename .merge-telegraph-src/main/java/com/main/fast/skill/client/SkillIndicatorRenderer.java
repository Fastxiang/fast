package com.main.fast.skill.client;

import com.main.fast.skill.client.telegraph.TelegraphRenderer;
import net.minecraft.world.phys.Vec3;

/** 旧方形预警入口，保留世界坐标中心和完整边长语义。 */
public class SkillIndicatorRenderer {
    public static void addIndicator(Vec3 center, int size, int innerSize, int duration, int color) {
        TelegraphRenderer.square(center, size, innerSize, duration, color);
    }
}
