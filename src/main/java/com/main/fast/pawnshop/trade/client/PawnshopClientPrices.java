package com.main.fast.pawnshop.trade.client;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Map;

/**
 * 客户端价表缓存。
 *
 * <p>价格是 KubeJS 在服务端注册进 {@code ShopManager} 的，客户端本来没有这份数据，
 * 所以进当铺时服务端把整张表同步下来，物品 tooltip 才能在客户端算出价格。</p>
 */
public final class PawnshopClientPrices {

    private static Map<Item, Integer> prices = Map.of();

    private PawnshopClientPrices() {
    }

    public static void set(Map<Item, Integer> map) {
        prices = map == null ? Map.of() : map;
    }

    public static int priceOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        // 和服务端同一个口径：武器按攻击力算，不能只查同步下来的那张 Item 表
        int weapon = com.main.fast.combat.WeaponPricing.priceOf(stack);
        if (weapon >= 0) {
            return weapon;
        }
        return prices.getOrDefault(stack.getItem(), 0);
    }
}
