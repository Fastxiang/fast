package com.main.fast.pawnshop.trade.client;

import com.main.fast.pawnshop.trade.PawnshopCategories;
import com.main.fast.pawnshop.trade.PawnshopLiquidation;
import com.main.fast.pawnshop.trade.PawnshopTrader;
import com.main.fast.pawnshop.trade.PawnshopTradeLayout;
import com.main.fast.pawnshop.trade.PawnshopTradeMenu;
import com.main.fast.pawnshop.trade.StarSilver;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 当铺顾客交易屏：原版自绘。
 *
 * <p>排版照原版箱子界面从上往下：<b>标题 → 名字（右侧钱包）→ 需求 → 货架 → 价格等信息 → 按钮</b>，
 * 下面是玩家背包。坐标全部来自 {@link PawnshopTradeLayout}，和 Menu 里的槽位共用一份。</p>
 *
 * <p><b>货架翻页</b>：一页 9 格，买家上架区有 5 页，货架下面多出一条翻页行（卖家只带几种货，
 * 只有一页就没有这条）。点 {@code <} {@code >} 或在货架行上滚轮换页 —— 换页只重建本地槽位，
 * 服务端只认槽位下标，不用发包。</p>
 *
 * <p>卖家：点货架只选中一件，价格行同步单价；「确认」买这一叠，「批发」按批发价全收。
 * 买家：货架不摆具体货（只收某一类），玩家把货拖到上面的格子里，价格行实时算合计；
 * 「确认」把这些整叠卖给客人。两种模式都靠「送客」结束这场交易 —— 客人不会自己走，
 * 预算花光或货被买光也一样。</p>
 */
@OnlyIn(Dist.CLIENT)
public class PawnshopTradeScreen extends AbstractContainerScreen<PawnshopTradeMenu> {

    private static final net.minecraft.resources.ResourceLocation SLOT =
            new net.minecraft.resources.ResourceLocation("ldlib", "textures/gui/slot.png");
    private static final net.minecraft.resources.ResourceLocation PANEL =
            new net.minecraft.resources.ResourceLocation("ldlib", "textures/gui/bordered_background.png");

    /** 面板贴图的实际尺寸（195×136）：九宫格的 UV 必须按它算，不能按 256×256。 */
    private static final int panelTextureWidth = 195;
    private static final int panelTextureHeight = 136;
    /** 九宫格边框：贴图边上是「1 像素黑线 + 2 像素高光/阴影」，4 像素正好连圆角一起包住。 */
    private static final int panelBorder = 4;

    // 面板是浅灰（ldlib bordered_background 平均 191），文字一律用深色
    private static final int titleColor = 0x404040;
    private static final int nameColor = 0x202020;
    private static final int textColor = 0x303030;
    private static final int goldColor = 0x8B6914;
    private static final int hintColor = 0x4A6FA5;
    private static final int selectColor = 0xFFFFAA00;

    /** 卖家模式只放一个货架下标；买家模式可以放多个背包槽。 */
    private final Set<Integer> selected = new LinkedHashSet<>();

    /** 当前货架页（0 起）。只有客户端自己用，服务端不关心。 */
    private int page;

    private Button confirmButton;
    private Button wholesaleButton;
    private Button skipButton;
    /** 翻页键：原版按钮，只有货架格数大于 9（也就是有第二页）时才创建。 */
    private Button pagerPrev;
    private Button pagerNext;

    public PawnshopTradeScreen(PawnshopTradeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = PawnshopTradeLayout.width;
        this.imageHeight = PawnshopTradeLayout.height(menu.pageCount());
        this.inventoryLabelY = PawnshopTradeLayout.bagY(menu.pageCount()) - 11;
    }

    /** 货架预留的页数（买家固定 5 页，卖家按带货量）。 */
    private int pages() {
        return menu.pageCount();
    }

    /** 实际可翻的页数：只有货架第 10 格之后有东西，才算存在第二页。 */
    private int navigablePages() {
        return Math.max(1, Math.min(menu.pageCount(), menu.usedPages()));
    }

    /** 是否存在翻页（预留给控件创建用；控件本身按实际内容显示/隐藏）。 */
    private boolean paged() {
        return menu.pageCount() > 1;
    }

    /** 客户端自绘文本：按客户端语言解析翻译键。 */
    private static String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    @Override
    protected void init() {
        super.init();
        // 精妙整理会把排序按钮加进所有容器屏；卖家货架是客人的货，不该让玩家整理
        if (menu.kind() != PawnshopTrader.BUYER) {
            removeSorterWidgets();
        }
        // 界面重建（改窗口大小）时按当前页重新摆格子和按钮；页数变少时退回最后一页
        page = Math.max(0, Math.min(page, navigablePages() - 1));
        menu.showShelfPage(page);
        int buttonY = topPos + PawnshopTradeLayout.buttonY(pages());
        confirmButton = addRenderableWidget(Button.builder(Component.translatable("gui.fast.pawnshop.trade.confirm"), button -> confirm())
                .bounds(leftPos + 8, buttonY, 48, 18)
                .build());
        wholesaleButton = addRenderableWidget(Button.builder(Component.translatable("gui.fast.pawnshop.trade.wholesale"), button -> wholesale())
                .bounds(leftPos + 60, buttonY, 52, 18)
                .build());
        skipButton = addRenderableWidget(Button.builder(Component.translatable("gui.fast.pawnshop.trade.next"), button -> skip())
                .bounds(leftPos + 116, buttonY, 48, 18)
                .build());
        // 清仓客人没有批发这一说：创建时就藏掉，免得第一帧闪一下
        if (menu.kind() == PawnshopTrader.LIQUIDATION) {
            wholesaleButton.visible = false;
        }

        if (paged()) {
            int pagerY = topPos + PawnshopTradeLayout.pagerY;
            pagerPrev = addRenderableWidget(Button.builder(Component.literal("<"), button -> turnPage(-1))
                    .bounds(leftPos + 8, pagerY,
                            PawnshopTradeLayout.pagerButton, PawnshopTradeLayout.pagerHeight)
                    .build());
            pagerNext = addRenderableWidget(Button.builder(Component.literal(">"), button -> turnPage(1))
                    .bounds(leftPos + imageWidth - 8 - PawnshopTradeLayout.pagerButton, pagerY,
                            PawnshopTradeLayout.pagerButton, PawnshopTradeLayout.pagerHeight)
                    .build());
            syncPagerButtons();
        } else {
            pagerPrev = null;
            pagerNext = null;
        }
    }

    /** 摘掉「精妙整理」加进来的排序/转移按钮（按类名识别，不硬依赖那个模组）。 */
    private void removeSorterWidgets() {
        java.util.List<net.minecraft.client.gui.components.events.GuiEventListener> sorter =
                new java.util.ArrayList<>();
        for (net.minecraft.client.gui.components.events.GuiEventListener listener : children()) {
            String name = listener.getClass().getName();
            if (name.startsWith("com.sighs.sophisticatedsorter.")
                    || name.startsWith("net.p3pp3rf1y.sophisticatedcore.client.gui")) {
                sorter.add(listener);
            }
        }
        for (net.minecraft.client.gui.components.events.GuiEventListener listener : sorter) {
            removeWidget(listener);
        }
    }

    /** 首页的 `<`、末页的 `>` 置灰（原版按钮自己会画禁用贴图）；没有第二页时整排隐藏。 */
    private void syncPagerButtons() {
        boolean show = navigablePages() > 1;
        if (pagerPrev != null) {
            pagerPrev.visible = show;
            pagerPrev.active = page > 0;
        }
        if (pagerNext != null) {
            pagerNext.visible = show;
            pagerNext.active = page < navigablePages() - 1;
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        // 面板九宫格拉伸 + 逐格槽位，格子位置永远和 Menu 对齐
        drawPanel(graphics);
        for (Slot slot : menu.slots) {
            if (slot.y < 0) {
                // 不在当前页的货架格被挪到屏幕外，别画
                continue;
            }
            graphics.blit(SLOT, leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18, 0, 0, 18, 18, 18, 18);
        }
    }

    /**
     * 画面板背景。
     *
     * <p>贴图只有 195×136（圆角 + 1 像素黑边 + 2 像素高光/阴影），界面却是 176×210~230，
     * 只能走九宫格。这里没用 {@code blitNineSliced}：它中间那几块走的 {@code blitRepeating}
     * 把贴图当成 256×256 算 UV，右边和下边的边框会采到中间的填充色 —— 画出来就是「背景被截断」
     * （边框只剩左边和上边）。所以按贴图真实尺寸自己切：四角原尺寸、四边只沿长边拉伸、中间整块拉伸。</p>
     */
    private void drawPanel(GuiGraphics graphics) {
        int tw = panelTextureWidth;
        int th = panelTextureHeight;
        int b = panelBorder;
        int innerWidth = imageWidth - b * 2;
        int innerHeight = imageHeight - b * 2;
        int x = leftPos;
        int y = topPos;

        // 四角：原尺寸贴，圆角不变形
        graphics.blit(PANEL, x, y, b, b, 0, 0, b, b, tw, th);
        graphics.blit(PANEL, x + imageWidth - b, y, b, b, tw - b, 0, b, b, tw, th);
        graphics.blit(PANEL, x, y + imageHeight - b, b, b, 0, th - b, b, b, tw, th);
        graphics.blit(PANEL, x + imageWidth - b, y + imageHeight - b, b, b, tw - b, th - b, b, b, tw, th);
        // 四条边：只沿长边拉伸，短边保持原厚度
        graphics.blit(PANEL, x + b, y, innerWidth, b, b, 0, tw - b * 2, b, tw, th);
        graphics.blit(PANEL, x + b, y + imageHeight - b, innerWidth, b, b, th - b, tw - b * 2, b, tw, th);
        graphics.blit(PANEL, x, y + b, b, innerHeight, 0, b, b, th - b * 2, tw, th);
        graphics.blit(PANEL, x + imageWidth - b, y + b, b, innerHeight, tw - b, b, b, th - b * 2, tw, th);
        // 中间：贴图正中是纯填充色，直接拉伸
        graphics.blit(PANEL, x + b, y + b, innerWidth, innerHeight, b, b, tw - b * 2, th - b * 2, tw, th);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        // 文字统一在 render 里画（要压在物品上面）
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        int x = leftPos + 8;
        int right = leftPos + imageWidth - 8;

        // 1) 名字（左侧，就是原版标题的位置；MenuProvider 的显示名本身就是顾客名，不能再画一遍 title）
        String wallet = tr("gui.fast.pawnshop.trade.wallet", StarSilver.format(menu.wallet()));
        int walletX = right - font.width(wallet);
        String name = menu.trader() == null
                ? tr("gui.fast.pawnshop.visitor")
                : menu.trader().getDisplayName().getString();
        String role = tr(menu.kind() == PawnshopTrader.SELLER
                ? "gui.fast.pawnshop.trade.role.seller"
                : menu.kind() == PawnshopTrader.LIQUIDATION
                ? "gui.fast.pawnshop.trade.role.liquidation"
                : "gui.fast.pawnshop.trade.role.buyer");
        String roleText = tr("gui.fast.pawnshop.trade.role_format", role);
        // 名字过长（例：清仓客人「客人·倒闭餐厅老板（清仓）」）时截断加省略号，别压到右边的钱包
        int nameMax = walletX - 4 - x - font.width(roleText);
        if (font.width(name) > nameMax) {
            String dots = "…";
            int room = Math.max(0, nameMax - font.width(dots));
            name = font.plainSubstrByWidth(name, room) + dots;
        }
        graphics.drawString(font, name, x, topPos + PawnshopTradeLayout.lineName, nameColor, false);
        graphics.drawString(font, roleText, x + font.width(name) + 2,
                topPos + PawnshopTradeLayout.lineName, hintColor, false);
        graphics.drawString(font, wallet, walletX, topPos + PawnshopTradeLayout.lineName, goldColor, false);

        // 2) 需求 / 3) 槽位（renderBg 已画）/ 4) 价格等信息
        if (menu.kind() == PawnshopTrader.SELLER) {
            drawSellerInfo(graphics, x);
        } else if (menu.kind() == PawnshopTrader.LIQUIDATION) {
            drawLiquidationInfo(graphics, x);
        } else {
            drawBuyerInfo(graphics, x);
        }

        drawPagerLabel(graphics);

        // 背包区标题（原版是「物品栏」）
        graphics.drawString(font, playerInventoryTitle, x,
                topPos + PawnshopTradeLayout.bagY(pages()) - 11, titleColor, false);

        drawSelection(graphics);

        // 自绘内容画完再补一次 tooltip，确保它压在最上层
        if (hoveredSlot != null && hoveredSlot.hasItem()) {
            ItemStack stack = hoveredSlot.getItem();
            graphics.renderTooltip(font, getTooltipFromItem(this.minecraft, stack), stack.getTooltipImage(), stack, mouseX, mouseY);
        }
    }

    private void drawSellerInfo(GuiGraphics graphics, int x) {
        // 需求行：卖家带了几种货
        int kinds = 0;
        for (int i = 0; i < menu.shelfSlots() && i < menu.slots.size(); i++) {
            if (!menu.slots.get(i).getItem().isEmpty()) {
                kinds++;
            }
        }
        graphics.drawString(font, tr("gui.fast.pawnshop.trade.seller_hint", kinds),
                x, topPos + PawnshopTradeLayout.lineDemand, textColor, false);

        // 价格行
        int bundle = menu.bundlePrice();
        int wholesale = menu.wholesalePrice();
        int off = bundle > 0 ? Math.round((bundle - wholesale) * 100.0F / bundle) : 0;

        int index = firstSelected();
        boolean picked = false;
        if (index >= 0 && index < menu.shelfSlots()) {
            ItemStack stack = menu.slots.get(index).getItem();
            int unit = menu.unitPrice(index);
            if (!stack.isEmpty() && unit > 0) {
                picked = true;
                graphics.drawString(font,
                        tr("gui.fast.pawnshop.trade.unit_line",
                                StarSilver.format(unit), stack.getCount(),
                                StarSilver.format(unit * stack.getCount())),
                        x, topPos + PawnshopTradeLayout.linePrice(pages()), textColor, false);
            }
        }
        if (!picked) {
            graphics.drawString(font, tr("gui.fast.pawnshop.trade.bundle", StarSilver.format(bundle)),
                    x, topPos + PawnshopTradeLayout.linePrice(pages()), textColor, false);
        }
        drawAdjustments(graphics, x, topPos + PawnshopTradeLayout.lineModifier(pages()));

        // 其他内容行：批发折扣
        graphics.drawString(font, tr("gui.fast.pawnshop.trade.wholesale_price",
                        StarSilver.format(wholesale), off),
                x, topPos + PawnshopTradeLayout.lineInfo(pages()), hintColor, false);
    }

    /**
     * 清仓客人：整批概况 + 台词（自动换行）+ 整批报价。
     *
     * <p>刻意不画原价合计、批发价、逐格单价，也不画价格修正行 ——
     * 玩家能看到的只有这一个报价，看不到这批货的市场总值。</p>
     *
     * <p><b>台词自动换行</b>：按面板内宽（176 - 16 = 160 像素）用
     * {@link net.minecraft.client.gui.Font#split} 折行，从价格行开始往下排，
     * 最多占两行（价格行 + 修正行，行距 12）；有报价时整批报价顺延到下一行
     * （货架多页时整组跟着 {@link PawnshopTradeLayout} 下移），按钮不会压到字。</p>
     */
    private void drawLiquidationInfo(GuiGraphics graphics, int x) {
        int stacks = 0;
        int items = 0;
        for (int i = 0; i < menu.shelfSlots() && i < menu.slots.size(); i++) {
            ItemStack stack = menu.slots.get(i).getItem();
            if (!stack.isEmpty()) {
                stacks++;
                items += stack.getCount();
            }
        }
        // 顶部概况行（原需求行的位置）：字数短，单行不会超宽
        if (stacks > 0) {
            graphics.drawString(font, tr("gui.fast.pawnshop.trade.liquidation_hint", stacks, items),
                    x, topPos + PawnshopTradeLayout.lineDemand, hintColor, false);
        } else {
            // 已经整批卖掉：不再显示报价，避免让人以为还能再买一次
            graphics.drawString(font, tr("gui.fast.pawnshop.trade.liquidation_sold"),
                    x, topPos + PawnshopTradeLayout.lineDemand, textColor, false);
        }

        int pages = pages();
        int lineWidth = PawnshopTradeLayout.width - 16;
        int y = topPos + PawnshopTradeLayout.linePrice(pages);
        // 客人自己的说法（身份 × 报价倾向）：按面板内宽自动折行，给玩家判断「这人好不好砍价」
        List<FormattedCharSequence> talk = font.split(
                Component.translatable(PawnshopLiquidation.talkKey(
                        menu.liquidationIdentity(), menu.liquidationMood())),
                lineWidth);
        int maxTalkLines = 2;
        int talkLines = Math.min(talk.size(), maxTalkLines);
        for (int i = 0; i < talkLines; i++) {
            graphics.drawString(font, talk.get(i), x, y + i * 12, textColor, false);
        }
        // 超长台词（当前文案不会超过两行）：截断时最后一行末尾补省略号
        if (talk.size() > maxTalkLines && talkLines > 0) {
            graphics.drawString(font, "…", x + lineWidth - font.width("…"),
                    y + (talkLines - 1) * 12, textColor, false);
        }
        if (stacks > 0 && menu.liquidationQuote() > 0) {
            graphics.drawString(font,
                    tr("gui.fast.pawnshop.trade.liquidation_quote",
                            StarSilver.format(menu.liquidationQuote())),
                    x, y + talkLines * 12, goldColor, false);
        }
    }

    private void drawBuyerInfo(GuiGraphics graphics, int x) {
        // 需求行：收什么 + 预算（收购商无限收）
        String budgetText = menu.budget() < 0
                ? tr("gui.fast.pawnshop.trade.unlimited")
                : StarSilver.format(menu.budget());
        graphics.drawString(font, tr("gui.fast.pawnshop.trade.demand",
                        categoryText(), budgetText),
                x, topPos + PawnshopTradeLayout.lineDemand, textColor, false);

        PawnshopShelfSummary summary = PawnshopShelfSummary.of(
                menu.slots, menu.shelfSlots(), menu.category(), menu::unitPrice);

        // 价格行：合规合计
        if (summary.count > 0) {
            graphics.drawString(font,
                    tr("gui.fast.pawnshop.trade.valid", summary.count, StarSilver.format(summary.total)),
                    x, topPos + PawnshopTradeLayout.linePrice(pages()), textColor, false);
        } else {
            graphics.drawString(font, tr("gui.fast.pawnshop.trade.drop_hint"),
                    x, topPos + PawnshopTradeLayout.linePrice(pages()), hintColor, false);
        }
        drawAdjustments(graphics, x, topPos + PawnshopTradeLayout.lineModifier(pages()));

        // 其他内容行：不合规清单（红色），没有就留空
        if (!summary.invalid.isEmpty()) {
            String line = tr("gui.fast.pawnshop.trade.invalid", summary.invalidNames());
            int max = PawnshopTradeLayout.width - 16;
            if (font.width(line) > max) {
                line = font.plainSubstrByWidth(line, max - 6) + "…";
            }
            graphics.drawString(font, line, x, topPos + PawnshopTradeLayout.lineInfo(pages()), 0xC03030, false);
        }
    }

    /**
     * 价格修正行：总共下面逐条列出加减，例如「-15% (收购价)」。
     *
     * <p>按 {@code PriceRule} 一条条画，放不下就用省略号收尾，保证不越出面板。</p>
     */
    private void drawAdjustments(GuiGraphics graphics, int x, int y) {
        ItemStack sample = modifierSample();
        if (sample.isEmpty()) {
            return;
        }
        com.main.fast.pawnshop.pricing.PriceSide side =
                menu.kind() == PawnshopTrader.BUYER
                        ? com.main.fast.pawnshop.pricing.PriceSide.SELL
                        : com.main.fast.pawnshop.pricing.PriceSide.BUY;
        java.util.List<com.main.fast.pawnshop.pricing.PawnshopPricing.PriceAdjustment> list =
                com.main.fast.pawnshop.pricing.PawnshopPricing.adjustments(
                        // 品类必须用菜单同步过来的值：客户端实体上的 category 字段没同步，永远是空串
                        com.main.fast.pawnshop.pricing.PawnshopPricing.contextOf(
                                minecraft == null ? null : minecraft.player, menu.trader(),
                                menu.category(), side),
                        sample);
        if (list.isEmpty()) {
            return;
        }
        int limit = leftPos + PawnshopTradeLayout.width - 8;
        int cursor = x;
        boolean first = true;
        for (com.main.fast.pawnshop.pricing.PawnshopPricing.PriceAdjustment entry : list) {
            float percent = Math.abs(entry.permille()) / 10.0F;
            String amount = percent == Math.round(percent)
                    ? String.valueOf(Math.round(percent))
                    : String.format(java.util.Locale.ROOT, "%.1f", percent);
            String value = (entry.permille() < 0 ? "-" : "+") + amount + "%";
            String label = " (" + entry.label() + ")";
            int gap = first ? 0 : 8;
            if (cursor + gap + font.width(value) + font.width(label) > limit) {
                graphics.drawString(font, "…", cursor, y, 0x606060, false);
                return;
            }
            cursor += gap;
            graphics.drawString(font, value, cursor, y,
                    entry.permille() < 0 ? 0xC03030 : 0x2E7D32, false);
            cursor += font.width(value);
            graphics.drawString(font, label, cursor, y, 0x606060, false);
            cursor += font.width(label);
            first = false;
        }
    }

    /** 修正行拿哪件货来算：卖家优先选中的，其次第一件；买家取第一件合规货。 */
    private ItemStack modifierSample() {
        if (menu.trader() == null) {
            return ItemStack.EMPTY;
        }
        if (menu.kind() == PawnshopTrader.SELLER) {
            int index = firstSelected();
            if (index >= 0 && index < menu.shelfSlots() && index < menu.slots.size()) {
                ItemStack stack = menu.slots.get(index).getItem();
                if (!stack.isEmpty()) {
                    return stack;
                }
            }
            for (int i = 0; i < menu.shelfSlots() && i < menu.slots.size(); i++) {
                ItemStack stack = menu.slots.get(i).getItem();
                if (!stack.isEmpty()) {
                    return stack;
                }
            }
            return ItemStack.EMPTY;
        }
        for (int i = 0; i < menu.shelfSlots() && i < menu.slots.size(); i++) {
            ItemStack stack = menu.slots.get(i).getItem();
            if (!stack.isEmpty()
                    && PawnshopCategories.inGroup(minecraft == null ? null : minecraft.level,
                            menu.category(), stack)) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    /**
     * 翻页行中间的页码：左右两端是原版按钮（`init` 里建的 `<` `>`），只有文字自己画。
     *
     * <p>货架格数没超过 9 格（卖家）就整行不画 —— 那一行本来也没占位，面板高度由
     * {@link PawnshopTradeLayout#height(int)} 按页数决定。</p>
     */
    private void drawPagerLabel(GuiGraphics graphics) {
        int pages = navigablePages();
        if (pages <= 1) {
            return;
        }
        String label = (page + 1) + " / " + pages;
        graphics.drawString(font, label,
                leftPos + (imageWidth - font.width(label)) / 2,
                topPos + PawnshopTradeLayout.pagerY + (PawnshopTradeLayout.pagerHeight - 8) / 2,
                textColor, false);
    }

    /** 换页：重建本地槽位，同时清掉选中（旧下标翻页后指向别的格子了）。 */
    private void turnPage(int delta) {
        int target = page + delta;
        if (target < 0 || target >= navigablePages()) {
            return;
        }
        page = target;
        menu.showShelfPage(page);
        selected.clear();
        syncPagerButtons();
    }

    private boolean overShelf(double mouseX, double mouseY) {
        int rowWidth = PawnshopTradeLayout.slotsPerPage * PawnshopTradeLayout.slotSize;
        return mouseX >= leftPos + PawnshopTradeLayout.slotStartX
                && mouseX < leftPos + PawnshopTradeLayout.slotStartX + rowWidth
                && mouseY >= topPos + PawnshopTradeLayout.shelfY
                && mouseY < topPos + PawnshopTradeLayout.shelfY + PawnshopTradeLayout.slotSize;
    }

    /** 在货架行上滚轮也能翻页，省得每次去点小箭头。 */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (navigablePages() > 1 && delta != 0.0D && overShelf(mouseX, mouseY)) {
            turnPage(delta > 0.0D ? 1 : -1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    /** 买家货架上有没有东西。 */
    private boolean shelfHasItems() {
        for (int i = 0; i < menu.shelfSlots() && i < menu.slots.size(); i++) {
            if (!menu.slots.get(i).getItem().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private String categoryText() {
        String category = menu.category();
        return category.isEmpty()
                ? tr("gui.fast.pawnshop.trade.category_any")
                : PawnshopCategories.display(category).getString();
    }

    private int firstSelected() {
        for (int index : selected) {
            return index;
        }
        return -1;
    }

    private void drawSelection(GuiGraphics graphics) {
        for (int index : selected) {
            if (index < 0 || index >= menu.slots.size()) {
                continue;
            }
            Slot slot = menu.slots.get(index);
            if (slot.getItem().isEmpty() || slot.y < 0) {
                // 不在当前页的格子被挪到屏幕外了，不用画选中框
                continue;
            }
            int x = leftPos + slot.x;
            int y = topPos + slot.y;
            graphics.fill(x - 1, y - 1, x + 17, y, selectColor);
            graphics.fill(x - 1, y + 16, x + 17, y + 17, selectColor);
            graphics.fill(x - 1, y, x, y + 16, selectColor);
            graphics.fill(x + 16, y, x + 17, y + 16, selectColor);
        }
    }

    @Override
    protected void slotClicked(Slot slot, int slotId, int mouseButton, ClickType type) {
        if (slot == null) {
            super.slotClicked(null, slotId, mouseButton, type);
            return;
        }
        // 批发/整叠卖：由独立按钮或 Shift 触发，直接交给服务端
        if (type == ClickType.QUICK_MOVE) {
            super.slotClicked(slot, slotId, mouseButton, type);
            return;
        }

        if (menu.kind() == PawnshopTrader.SELLER && slot.index < menu.shelfSlots()) {
            selected.clear();
            selected.add(slot.index);
            return;
        }
        // 清仓客人：整批货不能挑，点格子不发任何成交请求
        if (menu.kind() == PawnshopTrader.LIQUIDATION && slot.index < menu.shelfSlots()) {
            return;
        }
        // 买家：货架可放可拿，拖拽交给原版
        super.slotClicked(slot, slotId, mouseButton, type);
    }

    private void confirm() {
        // 买家是「货架上架」模式，不靠 selected；selected 只用于卖家单选
        if (menu.kind() == PawnshopTrader.BUYER) {
            super.slotClicked(null, PawnshopTradeMenu.sellSlot, 0, ClickType.THROW);
            return;
        }
        // 清仓客人：整批一次结清，没有单件路径
        if (menu.kind() == PawnshopTrader.LIQUIDATION) {
            super.slotClicked(null, PawnshopTradeMenu.liquidationSlot, 0, ClickType.THROW);
            return;
        }
        if (selected.isEmpty()) {
            return;
        }
        if (menu.kind() == PawnshopTrader.SELLER) {
            int index = firstSelected();
            if (index < 0 || index >= menu.slots.size()) {
                return;
            }
            Slot slot = menu.slots.get(index);
            if (slot.getItem().isEmpty()) {
                return;
            }
            super.slotClicked(slot, index, 0, ClickType.PICKUP);
            selected.clear();
        }
    }

    private void wholesale() {
        if (menu.kind() != PawnshopTrader.SELLER) {
            return;
        }
        super.slotClicked(null, PawnshopTradeMenu.wholesaleSlot, 0, ClickType.THROW);
    }

    /** 送客：结束这场交易，服务端送走客人；下一位要玩家自己按铃才会来。 */
    private void skip() {
        super.slotClicked(null, PawnshopTradeMenu.skipSlot, 0, ClickType.THROW);
    }

    @Override
    public void containerTick() {
        super.containerTick();

        if (menu.kind() == PawnshopTrader.SELLER) {
            selected.removeIf(index -> index < 0 || index >= menu.slots.size()
                    || menu.slots.get(index).getItem().isEmpty());
        } else {
            selected.clear();
        }

        if (confirmButton != null) {
            boolean liquidation = menu.kind() == PawnshopTrader.LIQUIDATION;
            if (liquidation) {
                confirmButton.active = menu.liquidationQuote() > 0 && shelfHasItems();
            } else if (menu.kind() == PawnshopTrader.SELLER) {
                confirmButton.active = !selected.isEmpty();
            } else {
                confirmButton.active = true;
            }
            confirmButton.setMessage(Component.translatable(liquidation
                    ? "gui.fast.pawnshop.trade.liquidation_btn"
                    : menu.kind() == PawnshopTrader.SELLER
                    ? "gui.fast.pawnshop.trade.confirm_buy"
                    : "gui.fast.pawnshop.trade.confirm_sell"));
        }
        if (wholesaleButton != null) {
            // 清仓客人没有批发折扣这一说，整排按钮里只留「整批买下」和「送客」
            boolean liquidation = menu.kind() == PawnshopTrader.LIQUIDATION;
            wholesaleButton.visible = !liquidation;
            wholesaleButton.active = !liquidation
                    && menu.kind() == PawnshopTrader.SELLER && menu.bundlePrice() > 0;
            int bundle = menu.bundlePrice();
            int wholesale = menu.wholesalePrice();
            int off = bundle > 0 ? Math.round((bundle - wholesale) * 100.0F / bundle) : 0;
            wholesaleButton.setMessage(Component.translatable("gui.fast.pawnshop.trade.wholesale_btn", off));
        }
        if (skipButton != null) {
            skipButton.active = true;
        }

        // 货架内容每 tick 同步一次：页数变少时自动退回，翻页键跟着显示/隐藏
        int pages = navigablePages();
        if (page >= pages) {
            page = pages - 1;
            menu.showShelfPage(page);
            selected.clear();
        }
        syncPagerButtons();
    }
}
