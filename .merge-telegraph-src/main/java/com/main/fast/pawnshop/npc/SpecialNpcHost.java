package com.main.fast.pawnshop.npc;

import net.minecraft.network.chat.Component;

/**
 * 「能挂特殊 NPC 行为」的实体最小接口。
 *
 * <p>特殊 NPC 有两种壳：房东走 {@link com.main.fast.pawnshop.trade.PawnshopGuest}（原版 64×64 皮肤），
 * 魔理沙走 {@link com.main.fast.pawnshop.trade.PawnshopCustomer}（女仆模型）。
 * 对话 / 选项 / 离开这套逻辑不该关心壳是哪一种，所以把要用的几样抽出来：
 * 注册 id、是不是特殊 NPC、走人、实体 id、名牌。</p>
 */
public interface SpecialNpcHost {

    /** 特殊 NPC 的注册 id，空串表示普通客人。 */
    String specialId();

    /** 是不是特殊 NPC（房东 / 魔理沙这种），不算进「店里还有客人」的判定。 */
    boolean isSpecialNpc();

    /** 让这位 NPC 离场（烟雾 + 关门声）。 */
    void leave();

    /** 实体 id，网络包里用。 */
    int getId();

    /** 实体是否已经被移除（离开后用于判定「这次接待结束了」）。 */
    boolean isRemoved();

    /** 名牌 / 对话框标题。 */
    Component getDisplayName();
}
