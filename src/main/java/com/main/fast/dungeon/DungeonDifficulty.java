package com.main.fast.dungeon;

import net.minecraft.network.chat.Component;

/**
 * 副本难度。
 *
 * <p>难度存在钥匙物品的 NBT 里（{@link DungeonKeys#DIFFICULTY_KEY}），
 * 左键钥匙循环切换；开启副本时以这把钥匙上的难度为准。</p>
 *
 * <ul>
 *   <li>属性倍率：困难 2 倍、地狱 4 倍（生命 / 防御 / 攻击力 / 魔法攻击）。</li>
 *   <li>奖励倍率（基础乘区）：普通 100%、困难 +50%、地狱再 +75%（1.0 / 1.5 / 2.25），
 *       与玩家属性 {@code fast:dungeon_loot_bonus} 相乘。</li>
 *   <li>首通金币倍率：困难 = 普通 × 1.25，地狱 = 困难 × 1.25。</li>
 * </ul>
 *
 * <p>首通记录按难度分开存：普通沿用原来的副本 id，困难/地狱存 {@code id#hard} / {@code id#hell}，
 * 老存档的普通首通记录不需要迁移。</p>
 */
public enum DungeonDifficulty {

    NORMAL(0, "normal", 1.0D, 1.0D, 1.0D),
    HARD(1, "hard", 2.0D, 1.5D, 1.25D),
    HELL(2, "hell", 4.0D, 2.25D, 1.5625D);

    private final int id;
    private final String key;
    private final double statMultiplier;
    private final double rewardMultiplier;
    private final double firstClearMultiplier;

    DungeonDifficulty(int id, String key, double statMultiplier,
                      double rewardMultiplier, double firstClearMultiplier) {
        this.id = id;
        this.key = key;
        this.statMultiplier = statMultiplier;
        this.rewardMultiplier = rewardMultiplier;
        this.firstClearMultiplier = firstClearMultiplier;
    }

    /** 存 NBT / 给脚本用的数字编号（0 普通、1 困难、2 地狱） */
    public int getId() {
        return id;
    }

    public String getKey() {
        return key;
    }

    public String getTranslationKey() {
        return "difficulty.fast." + key;
    }

    public Component getDisplayName() {
        return Component.translatable(getTranslationKey());
    }

    /** 怪物生命 / 防御 / 攻击力 / 魔法攻击的倍率 */
    public double getStatMultiplier() {
        return statMultiplier;
    }

    /** 奖励百分比的基础乘区（与掉落加成属性相乘） */
    public double getRewardMultiplier() {
        return rewardMultiplier;
    }

    /** 首通额外金币的倍率（只乘首通那笔，不参与掉落加成） */
    public double getFirstClearMultiplier() {
        return firstClearMultiplier;
    }

    public DungeonDifficulty next() {
        DungeonDifficulty[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    /** 编号越界 / 负数按普通处理 */
    public static DungeonDifficulty byId(int id) {
        DungeonDifficulty[] values = values();
        return id >= 0 && id < values.length ? values[id] : NORMAL;
    }

    /** 首通记录里存的那个 key：普通保持原 id，困难 / 地狱加后缀 */
    public String storageId(String dungeonId) {
        if (this == NORMAL || dungeonId == null) return dungeonId;
        return dungeonId + "#" + key;
    }

    public static String storageId(String dungeonId, DungeonDifficulty difficulty) {
        if (difficulty == null) difficulty = NORMAL;
        return difficulty.storageId(dungeonId);
    }
}
