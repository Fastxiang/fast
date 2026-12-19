package com.main.fast.pawnshop.event.client;

import com.main.fast.pawnshop.event.PawnshopEvents;

import java.util.List;

/**
 * 客户端缓存当前队伍进行中的随机事件。
 *
 * <p>服务端在进当铺 / 过天时把事件列表推下来，物品 tooltip 用它在客户端直接算事件价。</p>
 */
public final class PawnshopClientEvents {

    private static List<PawnshopEvents.Active> active = List.of();

    private PawnshopClientEvents() {
    }

    public static void set(List<PawnshopEvents.Active> events) {
        active = events == null ? List.of() : List.copyOf(events);
    }

    public static List<PawnshopEvents.Active> active() {
        return active;
    }
}
