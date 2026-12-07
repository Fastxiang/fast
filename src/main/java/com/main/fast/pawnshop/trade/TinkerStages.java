package com.main.fast.pawnshop.trade;

import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/**
 * 匠魂材料的「阶段」表，由 KubeJS 的 {@code forgeStageOf} 单向推过来。
 *
 * <p>Java 读不到 KubeJS 的 global，所以阶段只能由脚本调
 * {@code FastPawnshop.registerTinkerStage(id, stage)} 注册。
 * 锻造材料商人只卖 1~2 阶段的材料，没登记的材料不卖。</p>
 */
public final class TinkerStages {

    private static final Map<ResourceLocation, Integer> stages = new HashMap<>();

    private TinkerStages() {
    }

    /** 登记一条材料的阶段；stage &lt;= 0 视为不卖。 */
    public static void register(String materialId, int stage) {
        ResourceLocation id = ResourceLocation.tryParse(materialId);
        if (id == null || stage <= 0) {
            return;
        }
        stages.put(id, stage);
    }

    /** 材料阶段；没登记返回 0。 */
    public static int stageOf(ResourceLocation materialId) {
        Integer stage = stages.get(materialId);
        return stage == null ? 0 : stage;
    }

    /** 已登记的材料数；0 表示 KubeJS 还没推过来。 */
    public static int size() {
        return stages.size();
    }
}
