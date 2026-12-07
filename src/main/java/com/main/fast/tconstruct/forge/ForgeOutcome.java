package com.main.fast.tconstruct.forge;

/**
 * 一锤的五种结果，照《铸剑纳贡》(ForgeTax) 那套：破碎 / 损伤 / 不变 / 成功 / 大成功。
 */
public enum ForgeOutcome {

    /** 碎裂：这块胚没了。 */
    broken,

    /** 损伤：锻造等级 -1（不低于 +0），并且下一次更容易碎。 */
    damage,

    /** 不变：什么都不发生。 */
    hold,

    /** 成功：锻造等级 +1。 */
    success,

    /** 大成功：锻造等级 +2。 */
    great;

    public String langKey() {
        return "forge.fast.outcome." + name();
    }
}
