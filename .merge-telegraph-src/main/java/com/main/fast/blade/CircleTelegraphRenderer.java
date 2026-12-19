package com.main.fast.blade;

import com.main.fast.skill.client.telegraph.TelegraphRenderer;

/** 保留原双剑网络包入口，绘制与生命周期统一由技能预警管理。 */
public final class CircleTelegraphRenderer {
    private CircleTelegraphRenderer() {}

    static void add(CircleTelegraph.Packet packet) {
        TelegraphRenderer.circle(packet.center(), packet.ownerId(), packet.radius(), packet.duration(), packet.color());
    }
}
