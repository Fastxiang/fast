package com.main.fast.pawnshop.trade.client;

import net.minecraft.world.item.Item;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 客户端缓存：服务端算好的「物品 → 品类」整表。
 *
 * <p>为什么要有这张表：客户端的 {@code ShopManager} 是空的（商店由 KubeJS 在服务端注入），
 * 分类映射算不出来，只能靠兜底，于是同一条鱼在服务端是「水产」、在 tooltip 上却是「食物」。
 * 进当铺时把服务端算好的整表发下来，两边就完全一致了。</p>
 */
public final class PawnshopClientCategories {

    private static Map<Item, List<String>> categories = new HashMap<>();

    private PawnshopClientCategories() {
    }

    public static void set(Map<Item, List<String>> map) {
        categories = map == null ? new HashMap<>() : map;
    }

    /** 同步表里的品类；没有则返回空列表。 */
    public static List<String> categoriesOf(Item item) {
        return categories.getOrDefault(item, List.of());
    }
}
