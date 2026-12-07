package com.main.fast.pawnshop.pricing;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 算价时能看到的东西：谁在买/卖、对面是哪个 NPC、哪个品类、什么方向。
 *
 * <p>价格修正（{@link PriceRule}）只拿得到这个上下文 + 物品本身，不直接碰业务状态 ——
 * 这样「周末市集全场 +20%」「收购商压价 15%」「某个职业的买家多给 10%」都能写成同一种规则，
 * 不用在交易结算里到处插 if。</p>
 *
 * @param player   发起交易的人（实体自己的货架估价时可能是 null）
 * @param npc      对面的 NPC 实体（没有就 null）
 * @param npcId    特殊 NPC 的注册 id（普通客人为空串）
 * @param category 这位 NPC 的收货/售货品类（{@code 食物} / {@code 材料} / {@code 任意}…）
 * @param side     谁掏钱，见 {@link PriceSide}
 */
public record PriceContext(@Nullable Player player, @Nullable Entity npc, String npcId,
                           String category, PriceSide side) {

    public PriceContext {
        npcId = npcId == null ? "" : npcId;
        category = category == null ? "" : category;
        side = side == null ? PriceSide.BUY : side;
    }

    /** 是不是「玩家卖给 NPC」。 */
    public boolean selling() {
        return side == PriceSide.SELL;
    }

    /** 是不是「玩家向 NPC 买」。 */
    public boolean buying() {
        return side == PriceSide.BUY;
    }

    /** 这位 NPC 是不是某个特殊 NPC。 */
    public boolean isNpc(String id) {
        return id != null && !id.isEmpty() && id.equals(npcId);
    }

    /** 物品本身（规则里按 stack 做特例时用）。 */
    public ItemStack of(ItemStack stack) {
        return stack;
    }
}
