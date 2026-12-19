package com.main.fast.tconstruct.forge;

/**
 * 给材料挂的锻造词条。数值全部是"每条材料一份"，同一件工具上的所有材料会叠加。
 *
 * <p>带 {@code rate} 的是相对百分比（在基准权重上乘算），带 {@code flat} 的是绝对百分点；
 * 两者都作用在「非破碎的那部分」上，最后归一化，所以永远凑得出一个合法概率表。</p>
 */
public enum ForgePerk {

    /** +?% 敲击速度（缩短两锤之间的间隔）。 */
    strikeSpeed,

    /** 相对调整某个结果的权重，正数会挤压其它结果。 */
    breakRate,
    damageRate,
    holdRate,
    successRate,
    greatRate,

    /** 绝对百分点（负数是降低），直接加减在该结果上。 */
    breakFlat,
    damageFlat,
    holdFlat,
    successFlat,
    greatFlat,

    /** +? 次被损坏的保护：破碎时消耗一次，改判成「损伤」。 */
    protect,

    /** 负面：成型后额外 +? 近战伤害。 */
    formedAttackFlat,

    /** 负面：成型后 +?% 近战伤害。 */
    formedAttackPercent,

    /** 每锤额外 +? 入神充能。 */
    insightPerStrike,

    /** 入神结束后返还 ? 点充能（可以很快再进一次）。 */
    insightRefund,

    /**
     * 无法进入入神（唯一词条）。作为补偿，材料方自己再挂两条强力正面
     * （推荐 {@link #formedAttackPercent} 与 {@link #protect}），本枚举不替它决定。
     */
    noInsight,

    /** 第一次损坏会被替换成大成功（唯一）。 */
    firstDamageGreat,

    /** 不会损坏（唯一）：破碎改判成不变。 */
    neverBreak,

    /** 损坏会返还全部材料（唯一）：破碎时胚不毁，原样退回。 */
    breakRefund
}
