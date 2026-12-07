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

    /** 离场动画 + 移除。 */
    void leave();
}
