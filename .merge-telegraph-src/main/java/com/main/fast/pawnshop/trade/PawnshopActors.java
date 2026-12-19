package com.main.fast.pawnshop.trade;

import com.main.fast.registry.FastEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;

/**
 * 客人工厂：<b>唯一</b>决定「这位客人用哪种实体」的地方。
 *
 * <p>两种实体完全分开写：</p>
 * <ul>
 *   <li>{@link Look#VANILLA} → {@link PawnshopGuest}，继承 {@code PathfinderMob}，
 *       渲染走原版 {@code PlayerModel} + 64×64 皮肤（<b>现在所有上门客人都走这条</b>）；</li>
 *   <li>{@link Look#MAID} → {@link PawnshopCustomer}，继承女仆，渲染走 TLM / YSM 模型；
 *       只保留给显式指定的特殊客人，不再随机出现。</li>
 * </ul>
 *
 * <p>调用方（按铃、下一位、调试命令）只跟 {@link PawnshopTrader} 打交道，
 * 不自己 {@code new} 实体，也不判断类型。</p>
 */
public final class PawnshopActors {

    /** 外观类型。 */
    public enum Look {
        /** 女仆 / YSM 模型。 */
        MAID,
        /** 原版 64×64 皮肤。 */
        VANILLA
    }

    private PawnshopActors() {
    }

    /**
     * 客人默认外观：<b>一律原版 64×64 皮肤</b>。
     *
     * <p>女仆 / YSM 模型那条路留着给将来的特殊客人用（显式传 {@link Look#MAID} 才会走），
     * 上门客不再随机成女仆。</p>
     */
    public static Look randomLook(RandomSource random) {
        return Look.VANILLA;
    }

    /**
     * 造一位客人 —— 只负责实例化 + 套外观素材，不进世界。
     *
     * <p>位置、队伍、货、预算、职业后缀由调用方设置；不传外观时用默认（原版皮肤）。</p>
     */
    public static PawnshopTrader create(ServerLevel level, RandomSource random, Look look) {
        Look actual = look == null ? randomLook(random) : look;

        if (actual == Look.VANILLA) {
            PawnshopGuest guest = new PawnshopGuest(FastEntities.PAWNSHOP_GUEST.get(), level);
            int skin = random.nextInt(PawnshopCustomerSkins.vanillaCount());
            guest.setSkin(skin);
            guest.setTradeName(PawnshopCustomerSkins.nameOf(skin));
            return guest;
        }

        PawnshopCustomer customer = new PawnshopCustomer(FastEntities.PAWNSHOP_CUSTOMER.get(), level);
        PawnshopCustomerSkins.applyMaid(customer, random);
        return customer;
    }
}
