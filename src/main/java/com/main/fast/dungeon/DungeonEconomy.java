package com.main.fast.dungeon;

import com.main.fast.arena.ArenaProgress;
import com.main.fast.arena.ArenaRegistry;
import com.main.fast.registry.FastAttributes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * 副本钱币产出 + 副本掉落加成。
 *
 * <p>钱币不再写死在 {@code 1_50.js} 的 reward 里，而是拆成两笔按「章节 + 是否 BOSS」算：</p>
 *
 * <pre>
 * 章节            首通额外（固定）   基础钱币（吃加成）
 *  一 BOSS            200               40
 *  一 普通             50                2
 *  二 BOSS           1000              200
 *  二 普通            150                8
 *  三 BOSS           3000              600
 * </pre>
 *
 * <p>两张表互相独立、都能单独调：基础钱币每次通关都给、吃掉落加成；
 * 首通额外只有首次通关那一次给，<b>固定数额不吃加成</b>。首通按<b>开启者</b>判定，
 * 用 {@link ArenaProgress} 里同一份记录（普通副本通关后也会写进去）。</p>
 *
 * <p>掉落加成（属性 {@code fast:dungeon_loot_bonus}，默认 1.0 = 100%）取<b>开启者</b>的数值：
 * 只作用在基础钱币与奖励条目上；奖励按「期望份数 = 原概率 × 倍率」结算 —— 整数部分必掉，
 * 小数部分就是「再掉 1 份」的概率（201% 的必掉物 = 必掉 2 份 + 1% 再掉 1 份）。</p>
 */
final class DungeonEconomy {

    /** 各章节 BOSS 首通额外钱币（固定，不吃加成），下标 = 章节 */
    private static final int[] bossFirstCoins = {0, 200, 1000, 3000};

    /** 各章节 BOSS 基础钱币（每次通关都给，吃加成） */
    private static final int[] bossBaseCoins = {0, 40, 200, 600};

    /** 各章节普通副本首通额外钱币，下标 = 章节；第三章暂时没有普通副本 */
    private static final int[] normalFirstCoins = {0, 50, 150, 0};

    /** 各章节普通副本基础钱币（每次通关都给，吃加成） */
    private static final int[] normalBaseCoins = {0, 2, 8, 0};

    /** 金币面额（从大到小），金额按这个顺序找零成物品 */
    private static final String[][] coinDenominations = {
            {"fast:coin_netherite", "100000"},
            {"fast:coin_emerald", "10000"},
            {"fast:coin_diamond", "1000"},
            {"fast:coin_gold", "100"},
            {"fast:coin_iron", "10"},
            {"fast:coin_copper", "1"},
    };

    private DungeonEconomy() {
    }

    // ------------------------------------------------------------------
    // 章节 / BOSS
    // ------------------------------------------------------------------

    /**
     * 副本属于第几章：fast1~19 一章、fast21~42 二章、fast43~47 三章。
     *
     * @return 0 表示不是内置章节的副本（动态注册的副本不发金币）
     */
    static int chapterOf(String dungeonId) {
        if (dungeonId == null || !dungeonId.startsWith("fast")) return 0;
        int number;
        try {
            number = Integer.parseInt(dungeonId.substring("fast".length()));
        } catch (NumberFormatException e) {
            return 0;
        }
        if (number >= 1 && number <= 19) return 1;
        if (number >= 21 && number <= 42) return 2;
        if (number >= 43 && number <= 47) return 3;
        return 0;
    }

    /** 是不是 BOSS 副本（以竞技场注册表为准） */
    static boolean isBoss(String dungeonId) {
        return ArenaRegistry.isBossDungeon(dungeonId);
    }

    /** 首通额外钱币（只有首通才给，固定数额，不吃掉落加成） */
    static int firstClearBonus(String dungeonId) {
        return firstClearBonus(dungeonId, DungeonDifficulty.NORMAL);
    }

    /** 首通额外钱币（按难度倍率缩放：困难 ×1.25、地狱 ×1.5625，向下取整） */
    static int firstClearBonus(String dungeonId, DungeonDifficulty difficulty) {
        int chapter = chapterOf(dungeonId);
        if (chapter <= 0) return 0;
        int base = isBoss(dungeonId) ? bossFirstCoins[chapter] : normalFirstCoins[chapter];
        double multiplier = (difficulty == null ? DungeonDifficulty.NORMAL : difficulty)
                .getFirstClearMultiplier();
        return (int) Math.floor(base * multiplier);
    }

    /** 基础钱币（每次通关都给，吃掉落加成） */
    static int baseCoins(String dungeonId) {
        int chapter = chapterOf(dungeonId);
        if (chapter <= 0) return 0;
        return isBoss(dungeonId) ? bossBaseCoins[chapter] : normalBaseCoins[chapter];
    }

    // ------------------------------------------------------------------
    // 运行期
    // ------------------------------------------------------------------

    /** 这次通关算不算开启者的首通 */
    static boolean isFirstClear(DungeonInstance instance) {
        ServerPlayer owner = ownerOf(instance);
        if (owner == null) return false;
        MinecraftServer server = owner.getServer();
        if (server == null) return false;
        return !ArenaProgress.get(server).isCleared(owner.getUUID(),
                instance.getDifficulty().storageId(instance.getType()));
    }

    /** 开启者的副本掉落加成（100% = 1.0；拿不到人时按 1.0） */
    static double lootBonus(DungeonInstance instance) {
        ServerPlayer owner = ownerOf(instance);
        if (owner == null) return 1.0D;
        AttributeInstance attribute = owner.getAttribute(FastAttributes.DUNGEON_LOOT_BONUS.get());
        if (attribute == null) return 1.0D;
        return Math.max(0.0D, attribute.getValue());
    }

    /**
     * 这次副本的总奖励倍率 = 开启者的掉落加成属性 × 难度奖励基础乘区。
     *
     * <p>难度奖励百分比是基础乘区：普通 1.0、困难 1.5、地狱 2.25。</p>
     */
    static double rewardBonus(DungeonInstance instance) {
        return lootBonus(instance) * instance.getDifficulty().getRewardMultiplier();
    }

    /**
     * 这次通关实际给多少钱币：基础钱币吃加成，首通时再额外加一笔固定的首通奖励。
     *
     * <pre>
     * 一章普通   2 ×加成 + 50（首通）
     * 一章 BOSS 40 ×加成 + 200（首通）
     * </pre>
     */
    static int coinReward(DungeonInstance instance) {
        int coins = (int) Math.floor(baseCoins(instance.getType()) * rewardBonus(instance));
        if (isFirstClear(instance)) {
            coins += firstClearBonus(instance.getType(), instance.getDifficulty());
        }
        return coins;
    }

    private static ServerPlayer ownerOf(DungeonInstance instance) {
        MinecraftServer server = instance.getLevel().getServer();
        if (server == null) return null;
        return server.getPlayerList().getPlayer(instance.getOwnerUuid());
    }

    // ------------------------------------------------------------------
    // 金币找零
    // ------------------------------------------------------------------

    /** 把金币总额拆成各面额物品（单组不超过 64） */
    static List<ItemStack> coinStacks(int amount) {
        List<ItemStack> stacks = new ArrayList<>();
        int left = amount;
        for (String[] denomination : coinDenominations) {
            if (left <= 0) break;
            int value = Integer.parseInt(denomination[1]);
            int count = left / value;
            if (count <= 0) continue;
            left -= count * value;

            var item = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(denomination[0]));
            if (item == null) continue;
            while (count > 0) {
                int one = Math.min(64, count);
                stacks.add(new ItemStack(item, one));
                count -= one;
            }
        }
        return stacks;
    }
}
