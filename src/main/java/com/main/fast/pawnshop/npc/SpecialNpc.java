package com.main.fast.pawnshop.npc;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 特殊 NPC 的行为契约。
 *
 * <p>特殊 NPC 共用一具白板壳（{@link SpecialNpcHost}），区别只在壳里塞了哪个 {@link SpecialNpc}：
 * 壳负责站位、名牌、皮肤 / 模型、离场，行为负责<b>说什么话、给哪些选项、选完做什么</b>。
 * 加新 NPC 不用碰实体、渲染、网络 —— 写一个实现 + 在 {@link SpecialNpcRegistry} 里注册即可。</p>
 *
 * <p>壳有两种：</p>
 * <ul>
 *   <li>{@link com.main.fast.pawnshop.trade.PawnshopGuest} —— 原版 64×64 皮肤（房东）；</li>
 *   <li>{@link com.main.fast.pawnshop.trade.PawnshopCustomer} —— 女仆模型（魔理沙走这条）。</li>
 * </ul>
 *
 * <p>能力按需要覆盖：</p>
 * <ul>
 *   <li>{@link #lines} / {@link #options} / {@link #onChoose} —— 说话、额外选项；</li>
 *   <li>{@link #goods} + {@link #buyCategory} —— 卖自己的货 / 收不同的品类，
 *       实现里调 {@code self.openTrade(player)} 就能复用那套交易界面；</li>
 *   <li>{@link #title} —— 对话框标题，默认用实体名牌。</li>
 * </ul>
 */
public interface SpecialNpc {

    /** 注册 id（和实体上存的 {@code npcId} 对应）。 */
    String id();

    /** 对话框标题；默认用实体名字（名牌）。 */
    default Component title(ServerPlayer player, SpecialNpcHost self) {
        return self.getDisplayName();
    }

    /**
     * 玩家刚打开对话框时调一次（推送场景之前）。
     *
     * <p>用于「第一次见面」这类只发生一次的副作用，比如灵梦把御札塞给玩家。
     * 默认什么都不做。</p>
     */
    default void onOpen(ServerPlayer player, SpecialNpcHost self) {
    }

    /** 这位 NPC 要说的话，一行一条（客户端按宽度自动折行；用翻译键，客户端自行解析语言）。 */
    List<Component> lines(ServerPlayer player, SpecialNpcHost self);

    /**
     * 这次搭话是不是「已经见过」的再次对话。
     *
     * <p>在 {@link #onOpen} 之前判定，用来区分首次见面和之后的寒暄。默认永远算首次。</p>
     */
    default boolean repeatVisit(ServerPlayer player, SpecialNpcHost self) {
        return false;
    }

    /** 再次搭话时说的话；默认和 {@link #lines} 一样，可以覆盖成一句话的短问候。 */
    default List<Component> repeatLines(ServerPlayer player, SpecialNpcHost self) {
        return lines(player, self);
    }

    /** 可点的额外选项；空列表表示只有「离开」。 */
    List<SpecialNpcOption> options(ServerPlayer player, SpecialNpcHost self);

    /** 玩家点了某个选项。{@code optionId} 就是 {@link SpecialNpcOption#id()}。 */
    default void onChoose(ServerPlayer player, SpecialNpcHost self, String optionId) {
    }

    /**
     * 这个选项是不是会自己打开别的界面（赛钱箱这种）。
     *
     * <p>返回 {@code true} 时会话层只关掉对话框、不再回推场景 —— 否则对话包会把刚打开的
     * 赛钱箱界面顶掉，玩家看不到 UI。</p>
     */
    default boolean closesDialog(String optionId) {
        return false;
    }

    /**
     * 这位 NPC 拿来卖的独立商品（和普通卖家共用货架 / 批发那套逻辑）。
     *
     * <p>为空表示他只是来说话的。要给货就在选项里调 {@code self.openTrade(player)}。</p>
     */
    default List<ItemStack> goods(ServerPlayer player, SpecialNpcHost self) {
        return List.of();
    }

    /** 这位 NPC 收货的品类（{@code 食物} / {@code 材料}）；空串表示不收。 */
    default String buyCategory(ServerPlayer player, SpecialNpcHost self) {
        return "";
    }
}
