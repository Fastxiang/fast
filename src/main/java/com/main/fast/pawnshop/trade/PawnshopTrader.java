package com.main.fast.pawnshop.trade;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 当铺客人共有的交易接口。
 *
 * <p>两种实体各写各的：{@link PawnshopCustomer} 继承女仆（TLM / YSM 模型），
 * {@link PawnshopGuest} 继承 {@code PathfinderMob}（原版皮肤）。交易菜单、客流统计、
 * 按铃 / 打烊的「店里还有没有客人」都只认这套方法，不关心底层是谁。</p>
 */
public interface PawnshopTrader {

    /** 卖家：带一批货上门，玩家出星银买。 */
    int SELLER = 1;
    /** 买家：想收某件货，玩家把背包里的卖给他。 */
    int BUYER = 2;
    /**
     * 清仓客人：带一整批混合货（普通货 + 旧货）上门，<b>只能整批买、不能挑</b>。
     *
     * <p>和卖家共用货架，但不逐格计价 —— 报价在生成时按基础价定死，走
     * {@link LiquidationState}。</p>
     */
    int LIQUIDATION = 3;

    /** 实体本身（菜单要拿 id、距离、名字）。
     *
     * <p>不能叫 {@code self()} —— Forge 的 {@code IForgeLivingEntity} 已经占用了这个名字，
     * 返回类型是 {@code LivingEntity}，接口里再声明会冲突。</p>
     */
    Entity entity();

    void setKind(int kind);

    /** 交易界面上的中文名。 */
    Component getDisplayName();

    String tradeName();

    void setTradeName(String tradeName);

    /** {@link PawnshopCustomer#SELLER} / {@link PawnshopCustomer#BUYER}。 */
    int kind();

    int budget();

    void setBudget(int budget);

    /** 批发折扣百分比（5~35）。 */
    int discount();

    void setDiscount(int discount);

    /** 买家收的品类（{@code 食物} / {@code 材料}）；卖家为空串。 */
    String category();

    void setCategory(String category);

    String teamId();

    void setTeamId(String teamId);

    List<ItemStack> shelf();

    void setStock(List<ItemStack> items);

    int bundlePrice();

    int wholesalePrice();

    /**
     * 清仓客人的一次性状态（报价 / 是否已成交）。
     *
     * <p>报价和领取都只在这里的路上走，{@link #bundlePrice()} / {@link #wholesalePrice()}
     * 对清仓客人没有意义 —— 玩家不能看到整批市场价值。</p>
     */
    LiquidationState liquidation();

    /** 整批报价（星银）；不是清仓客人返回 0。 */
    default int liquidationQuote() {
        return liquidation().quote();
    }

    /** 离场动画 + 移除。 */
    void leave();
}
