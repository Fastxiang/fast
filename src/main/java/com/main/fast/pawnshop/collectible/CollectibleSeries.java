package com.main.fast.pawnshop.collectible;

import java.util.List;

/**
 * 收藏系列：三套、每套 4 件，共 12 件第一批收藏品。
 *
 * <p>系列只存物品的注册路径（不带命名空间），运行时再从注册表解析 ——
 * 这样物品注册和系列表谁先初始化都不会互相卡住。</p>
 */
public record CollectibleSeries(String id, String nameKey, List<String> itemIds) {

    /** 系列一：旧日生活。 */
    public static final CollectibleSeries YESTERDAY = new CollectibleSeries("yesterday",
            "collectible.fast.series.yesterday",
            List.of("stopped_watch", "old_radio", "chipped_teacup", "faded_family_album"));

    /** 系列二：工业时代。 */
    public static final CollectibleSeries STEAM = new CollectibleSeries("steam",
            "collectible.fast.series.steam",
            List.of("brass_gear_mk1", "factory_nameplate", "steam_pressure_gauge",
                    "retired_worker_medal"));

    /** 系列三：远方来信。 */
    public static final CollectibleSeries FARAWAY = new CollectibleSeries("faraway",
            "collectible.fast.series.faraway",
            List.of("drift_bottle", "foreign_coin", "unsent_postcard", "faded_travel_map"));

    public static final List<CollectibleSeries> ALL = List.of(YESTERDAY, STEAM, FARAWAY);

    public static CollectibleSeries byId(String id) {
        for (CollectibleSeries series : ALL) {
            if (series.id().equals(id)) {
                return series;
            }
        }
        return null;
    }
}
