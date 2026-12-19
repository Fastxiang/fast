package com.main.fast.pawnshop.npc;

import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 特殊 NPC 注册表：{@code npcId → 行为}。
 *
 * <p>实体上只存一个 id 字符串，行为在这一层查 —— 存档里不会带着 Java 对象，
 * 换行为实现只要 id 不变，已经站在门口的 NPC 立刻用上新逻辑。</p>
 */
public final class SpecialNpcRegistry {

    private static final Map<String, SpecialNpc> all = new LinkedHashMap<>();

    private SpecialNpcRegistry() {
    }

    /** 注册（同 id 覆盖，方便热调）。 */
    public static void register(SpecialNpc npc) {
        if (npc != null && npc.id() != null && !npc.id().isEmpty()) {
            all.put(npc.id(), npc);
        }
    }

    @Nullable
    public static SpecialNpc get(String npcId) {
        return npcId == null || npcId.isEmpty() ? null : all.get(npcId);
    }

    /** 已注册的 NPC 编号（调试命令补全用）。 */
    public static java.util.Set<String> ids() {
        return java.util.Set.copyOf(all.keySet());
    }

    /** 内置 NPC 全在这里登记（在 {@code Fast} 的初始化里调一次）。 */
    public static void bootstrap() {
        register(LandlordNpc.INSTANCE);
        register(MarisaNpc.INSTANCE);
        register(ShrineMaidenNpc.INSTANCE);
        register(ForemanNpc.INSTANCE);
        register(NitoriNpc.INSTANCE);
        register(FishingMerchantNpc.INSTANCE);
        register(AcquirerNpc.INSTANCE);
    }
}
