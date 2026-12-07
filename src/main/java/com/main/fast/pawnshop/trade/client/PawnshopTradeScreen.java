package com.main.fast.pawnshop.trade.client;

import com.main.fast.pawnshop.trade.PawnshopCategories;
import com.main.fast.pawnshop.trade.PawnshopTrader;
import com.main.fast.pawnshop.trade.PawnshopTradeLayout;
import com.main.fast.pawnshop.trade.PawnshopTradeMenu;
import com.main.fast.pawnshop.trade.StarSilver;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.LinkedHashSet;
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
 * 「确认」把这些整叠卖给客人。两种模式都靠「下一位」结束这场交易 —— 客人不会自己走，
 * 预算花光或货被买光也一样。</p>
 */
@OnlyIn(Dist.CLIENT)
public class PawnshopTradeScreen extends AbstractContainerScreen<PawnshopTradeMenu> {

    private static final net.minecraft.resources.ResourceLocation SLOT =
            new net.minecraft.resources.ResourceLocation("ldlib", "textures/gui/slot.png");
    private static final net.minecraft.resources.ResourceLocation PANEL =
            new net.minecraft.resources.ResourceLocation("ldlib", "textures/gui/bordered_background.png");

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

    /** 货架页数（1 页就不画翻页行）。 */
    private int pages() {
        return menu.pageCount();
    }

    /** 只有货架格数大于 9 才有翻页行和翻页键；卖家 9 格，正常不显示。 */
    private boolean paged() {
        return menu.shelfSlots() > PawnshopTradeLayout.slotsPerPage;
    }

    /** 客户端自绘文本：按客户端语言解析翻译键。 */
    private static String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    @Override
    protected void init() {
        super.init();
        // 界面重建（改窗口大小）时按当前页重新摆格子和按钮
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

    /** 首页的 `<`、末页的 `>` 置灰（原版按钮自己会画禁用贴图）。 */
    private void syncPagerButtons() {
        if (pagerPrev != null) {
            pagerPrev.active = page > 0;
        }
        if (pagerNext != null) {
            pagerNext.active = page < pages() - 1;
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        // 面板九宫格拉伸（四边 4 像素边框不变形）+ 逐格槽位，格子位置永远和 Menu 对齐
        graphics.blitNineSliced(PANEL, leftPos, topPos, imageWidth, imageHeight, 4, 195, 136, 0, 0);
        for (Slot slot : menu.slots) {
            if (slot.y < 0) {
                // 不在当前页的货架格被挪到屏幕外，别画
                continue;
            }
            graphics.blit(SLOT, leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18, 0, 0, 18, 18, 18, 18);
        }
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
        String name = menu.trader() == null
                ? tr("gui.fast.pawnshop.visitor")
                : menu.trader().getDisplayName().getString();
        graphics.drawString(font, name, x, topPos + PawnshopTradeLayout.lineName, nameColor, false);
        String role = tr(menu.kind() == PawnshopTrader.SELLER
                ? "gui.fast.pawnshop.trade.role.seller"
                : "gui.fast.pawnshop.trade.role.buyer");
        graphics.drawString(font, tr("gui.fast.pawnshop.trade.role_format", role), x + font.width(name) + 2,
                topPos + PawnshopTradeLayout.lineName, hintColor, false);
        String wallet = tr("gui.fast.pawnshop.trade.wallet", StarSilver.format(menu.wallet()));
        graphics.drawString(font, wallet, right - font.width(wallet),
                topPos + PawnshopTradeLayout.lineName, goldColor, false);

        // 2) 需求 / 3) 槽位（renderBg 已画）/ 4) 价格等信息
        if (menu.kind() == PawnshopTrader.SELLER) {
            drawSellerInfo(graphics, x);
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

        // 其他内容行：批发折扣
        graphics.drawString(font, tr("gui.fast.pawnshop.trade.wholesale_price",
                        StarSilver.format(wholesale), off),
                x, topPos + PawnshopTradeLayout.lineInfo(pages()), hintColor, false);
    }

    private void drawBuyerInfo(GuiGraphics graphics, int x) {
        // 需求行：收什么 + 预算
        graphics.drawString(font, tr("gui.fast.pawnshop.trade.demand",
                        categoryText(), StarSilver.format(menu.budget())),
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
     * 翻页行中间的页码：左右两端是原版按钮（`init` 里建的 `<` `>`），只有文字自己画。
     *
     * <p>货架格数没超过 9 格（卖家）就整行不画 —— 那一行本来也没占位，面板高度由
     * {@link PawnshopTradeLayout#height(int)} 按页数决定。</p>
     */
    private void drawPagerLabel(GuiGraphics graphics) {
        if (!paged()) {
            return;
        }
        String label = (page + 1) + " / " + pages();
        graphics.drawString(font, label,
                leftPos + (imageWidth - font.width(label)) / 2,
                topPos + PawnshopTradeLayout.pagerY + (PawnshopTradeLayout.pagerHeight - 8) / 2,
                textColor, false);
    }

    /** 换页：重建本地槽位，同时清掉选中（旧下标翻页后指向别的格子了）。 */
    private void turnPage(int delta) {
        int target = page + delta;
        if (target < 0 || target >= pages()) {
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
        if (paged() && delta != 0.0D && overShelf(mouseX, mouseY)) {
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
        // 买家：货架可放可拿，拖拽交给原版
        super.slotClicked(slot, slotId, mouseButton, type);
    }

    private void confirm() {
        // 买家是「货架上架」模式，不靠 selected；selected 只用于卖家单选
        if (menu.kind() == PawnshopTrader.BUYER) {
            super.slotClicked(null, PawnshopTradeMenu.sellSlot, 0, ClickType.THROW);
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

    /** 下一位：结束这场交易，服务端送走客人；下一位要玩家自己按铃才会来。 */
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
            confirmButton.active = menu.kind() == PawnshopTrader.SELLER
                    ? !selected.isEmpty()
                    : true;
            confirmButton.setMessage(Component.translatable(
                    menu.kind() == PawnshopTrader.SELLER
                            ? "gui.fast.pawnshop.trade.confirm_buy"
                            : "gui.fast.pawnshop.trade.confirm_sell"));
        }
        if (wholesaleButton != null) {
            wholesaleButton.active = menu.kind() == PawnshopTrader.SELLER && menu.bundlePrice() > 0;
            int bundle = menu.bundlePrice();
            int wholesale = menu.wholesalePrice();
            int off = bundle > 0 ? Math.round((bundle - wholesale) * 100.0F / bundle) : 0;
            wholesaleButton.setMessage(Component.translatable("gui.fast.pawnshop.trade.wholesale_btn", off));
        }
        if (skipButton != null) {
            skipButton.active = true;
        }
    }
}
