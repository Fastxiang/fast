package com.main.fast.pawnshop.trade;

import net.minecraft.nbt.CompoundTag;

/**
 * 清仓客人的一次性交易状态：报价倍率、整批报价、有没有成交。
 *
 * <p>挂在客人实体上（{@link PawnshopGuest} / {@link PawnshopCustomer} 各存一份），
 * 随实体一起进存档 —— 关掉界面、退出重进、服务器重启之后：
 * <b>报价不会刷新，货也不会二次发放</b>。{@code claimed} 就是「这单已经结过」的锁。</p>
 */
public final class LiquidationState {

    /** 报价倍率，百分数（55 = 0.55 倍）；0 表示这位不是清仓客人。 */
    private int ratePercent;
    /** 生成时定死的整批报价（星银）。 */
    private int quote;
    /** 身份下标（对应 {@code PawnshopLiquidation.identities()}）。 */
    private int identityIndex;
    /** 报价倾向下标（对应 {@code PawnshopLiquidation.moods()}），决定对话。 */
    private int moodIndex;
    /** 已经成交过：整批货只能领一次。 */
    private boolean claimed;

    public int ratePercent() {
        return ratePercent;
    }

    public int quote() {
        return quote;
    }

    public int identityIndex() {
        return identityIndex;
    }

    public int moodIndex() {
        return moodIndex;
    }

    public boolean claimed() {
        return claimed;
    }

    public void setRatePercent(int ratePercent) {
        this.ratePercent = Math.max(0, ratePercent);
    }

    public void setQuote(int quote) {
        this.quote = Math.max(0, quote);
    }

    public void setIdentityIndex(int identityIndex) {
        this.identityIndex = Math.max(0, identityIndex);
    }

    public void setMoodIndex(int moodIndex) {
        this.moodIndex = Math.max(0, moodIndex);
    }

    public void setClaimed(boolean claimed) {
        this.claimed = claimed;
    }

    /** 这位客人是不是清仓客人（有报价就算）。 */
    public boolean active() {
        return ratePercent > 0 || quote > 0;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Rate", ratePercent);
        tag.putInt("Quote", quote);
        tag.putInt("Identity", identityIndex);
        tag.putInt("Mood", moodIndex);
        tag.putBoolean("Claimed", claimed);
        return tag;
    }

    public void load(CompoundTag tag) {
        ratePercent = tag.getInt("Rate");
        quote = tag.getInt("Quote");
        identityIndex = tag.getInt("Identity");
        moodIndex = tag.getInt("Mood");
        claimed = tag.getBoolean("Claimed");
    }
}
