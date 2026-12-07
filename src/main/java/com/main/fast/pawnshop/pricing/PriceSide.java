package com.main.fast.pawnshop.pricing;

/**
 * 价格的「方向」：谁掏钱。
 *
 * <p>同一个物品两种价 —— 玩家从 NPC 手上买（{@link #BUY}），和玩家卖给 NPC（{@link #SELL}）。
 * 收购商那种「只肯给市场价 85%」的规则只该落在 {@link #SELL} 上，别把卖家也一起打折。</p>
 */
public enum PriceSide {
    /** 玩家向 NPC 买。 */
    BUY,
    /** 玩家卖给 NPC。 */
    SELL
}
