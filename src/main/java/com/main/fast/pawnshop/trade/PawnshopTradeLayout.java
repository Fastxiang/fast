package com.main.fast.pawnshop.trade;

/**
 * 交易界面的统一布局常量。
 *
 * <p>槽位坐标以前在 Menu 和 Screen 里各写一份，改一处忘一处就会错位（上一版买家信息压货架
 * 就是这么来的）。现在两边都只读这里，改坐标只改这一份。</p>
 *
 * <p>排版按原版箱子界面的习惯从上往下排：<b>标题 → 名字 → 需求 → 槽位 → 价格等信息 → 按钮</b>，
 * 最后是玩家背包。行距沿用原版的 18 像素栅格。</p>
 *
 * <p><b>货架多于一页时整块往下让一行</b>：买家上架区有 5 页，货架下面多出一条 12 像素的翻页行，
 * 价格 / 提示 / 按钮 / 背包全部跟着下移 14 像素，面板从 198 长到 212；卖家只带几种货、
 * 只有一页，走的还是原来那套高度。所以「会跟着动」的行都写成 {@code xxx(pages)}，
 * Menu 和 Screen 两边都传 {@link PawnshopTradeMenu#pageCount()}。</p>
 */
public final class PawnshopTradeLayout {

    /** 原版箱子界面宽度。 */
    public static final int width = 176;

    /**
     * 名字行：MenuProvider 的显示名就是顾客名，所以这行同时充当原版的标题，
     * 位置也照原版 `titleLabelY = 6`。
     */
    public static final int lineName = 6;
    /** 需求行：买家收什么 / 卖家带了什么。 */
    public static final int lineDemand = 19;

    /** 货架行（一页 9 格，正好一行）。 */
    public static final int shelfY = 31;
    /** 每页 9 格：格子一行排满的宽度就是面板内宽。 */
    public static final int slotsPerPage = 9;

    /** 翻页行：只有货架格数大于 9 时才画（也只有那时候才占位）。 */
    public static final int pagerY = 51;
    /** 翻页键是原版按钮，高度照这个界面的按钮（18）来。 */
    public static final int pagerHeight = 18;
    /** 翻页键宽度。 */
    public static final int pagerButton = 20;

    /** 价格行：单价/合计，或买家的合规合计。 */
    public static int linePrice(int pages) {
        return paged(pages) ? 72 : 52;
    }

    /** 价格修正行：总共下面逐条列出加减，例如「-15% (收购价)」。 */
    public static int lineModifier(int pages) {
        return paged(pages) ? 84 : 64;
    }

    /** 其他内容行：批发折扣 / 不合规提示 / 操作提示。 */
    public static int lineInfo(int pages) {
        return paged(pages) ? 96 : 76;
    }

    /** 三个按钮（确认 / 批发 / 送客）。 */
    public static int buttonY(int pages) {
        return paged(pages) ? 108 : 88;
    }

    /** 三行玩家背包（原版间距：标签在 bagY - 11）。 */
    public static int bagY(int pages) {
        return paged(pages) ? 148 : 128;
    }

    /** 快捷栏（背包末行 + 4，和原版一致）。 */
    public static int hotbarY(int pages) {
        return bagY(pages) + 58;
    }

    /** 面板高度：快捷栏下面留 6 像素，和原版箱子一样。 */
    public static int height(int pages) {
        return hotbarY(pages) + 24;
    }

    public static final int slotSize = 18;
    public static final int slotStartX = 8;

    private PawnshopTradeLayout() {
    }

    /** 货架多于一页才需要翻页行，它下面那几行跟着让位。 */
    public static boolean paged(int pages) {
        return pages > 1;
    }
}
