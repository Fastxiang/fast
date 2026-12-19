package com.main.fast.pawnshop.client;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 客户端缓存的当铺槽位号。
 *
 * <p>只用来做一件事：{@code PlayerEvent.BreakSpeed} 在客户端也要归零，
 * 否则挖别人的店会先出一段裂纹/方块消失动画再被服务端回滚。
 * 槽位由 {@code PacketPawnshopSlot} 在进入/选店/登录时下发。</p>
 */
@OnlyIn(Dist.CLIENT)
public final class PawnshopClientState {

    private static int slot = -1;

    public static int slot() {
        return slot;
    }

    public static void setSlot(int value) {
        slot = value;
    }

    private PawnshopClientState() {
    }
}
