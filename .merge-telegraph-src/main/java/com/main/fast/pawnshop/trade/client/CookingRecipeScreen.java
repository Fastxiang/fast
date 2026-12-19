package com.main.fast.pawnshop.trade.client;

import com.main.fast.pawnshop.trade.CookingRecipeMenu;
import com.main.fast.pawnshop.trade.RecipeBooks;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.ArrayList;
import java.util.List;

/**
 * 炒锅食谱界面：左边整张炒锅配方目录，右边空白菜谱槽 + 写入按钮。
 *
 * <p>背景沿用当铺展示柜那套原版 UI 方案：ldlib 的 {@code bordered_background} 九宫格 +
 * {@code slot.png} 逐格画；列表面板照原版槽位的灰底 + 亮/暗两道边框手画，和旁边的槽位同一套配色。</p>
 */
@OnlyIn(Dist.CLIENT)
public class CookingRecipeScreen extends AbstractContainerScreen<CookingRecipeMenu> {

    private static final ResourceLocation slotTexture = new ResourceLocation("ldlib", "textures/gui/slot.png");
    private static final ResourceLocation panelTexture = new ResourceLocation("ldlib", "textures/gui/bordered_background.png");

    /** 原版槽位的三档颜色。 */
    private static final int slotFill = 0xFF373737;
    private static final int slotFillHover = 0xFF4A4A4A;
    private static final int slotFillSelected = 0xFF3A6EA5;
    private static final int slotEdgeLight = 0xFF8B8B8B;
    private static final int slotEdgeDark = 0xFF555555;

    private static final int colorOwned = 0xFFFFD24A;
    private static final int colorReady = 0xFFFFFFFF;
    private static final int colorPartial = 0xFFB0B0B0;
    private static final int colorUntouched = 0xFF6A6A6A;
    private static final int colorHint = 0xFF8A8A8A;

    private static final int pagerY = 108;
    private static final int pagerHeight = 20;

    private int page;
    private int selected = -1;
    /** 选中的是哪道菜（不是下标）：目录重扫后整张表会重排，靠它把选中项认回来。 */
    private net.minecraft.world.item.Item selectedDish;
    private Button writeButton;
    private Button prevButton;
    private Button nextButton;

    public CookingRecipeScreen(CookingRecipeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = CookingRecipeMenu.imageWidth;
        this.imageHeight = CookingRecipeMenu.imageHeight;
        this.inventoryLabelY = CookingRecipeMenu.bagTop - 12;
        this.titleLabelX = 8;
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos;
        int y = topPos;
        writeButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.fast.cooking_recipe.write"), button -> write())
                .bounds(x + CookingRecipeMenu.buttonX, y + CookingRecipeMenu.buttonY,
                        CookingRecipeMenu.buttonWidth, 20)
                .build());
        prevButton = addRenderableWidget(Button.builder(Component.literal("<"), button -> turn(-1))
                .bounds(x + CookingRecipeMenu.listX, y + pagerY, 20, pagerHeight)
                .build());
        nextButton = addRenderableWidget(Button.builder(Component.literal(">"), button -> turn(1))
                .bounds(x + CookingRecipeMenu.listX + CookingRecipeMenu.listWidth - 20, y + pagerY,
                        20, pagerHeight)
                .build());
        updateButtons();
    }

    private int pageCount() {
        int size = menu.candidates().size();
        return Math.max(1, (size + CookingRecipeMenu.rowsPerPage - 1) / CookingRecipeMenu.rowsPerPage);
    }

    private void turn(int delta) {
        page = Mth.clamp(page + delta, 0, pageCount() - 1);
        // 翻页后旧下标指向别的菜了，清掉选中
        selected = -1;
        updateButtons();
    }

    private void write() {
        if (selected < 0 || minecraft == null || minecraft.gameMode == null) {
            return;
        }
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, selected);
    }

    private void updateButtons() {
        if (writeButton == null) {
            return;
        }
        writeButton.active = selected >= 0 && RecipeBooks.isRecipeItem(menu.getSlot(0).getItem());
        prevButton.active = page > 0;
        nextButton.active = page < pageCount() - 1;
    }

    /** 鼠标在列表区时返回全局下标，否则 -1。 */
    private int indexAt(double mouseX, double mouseY) {
        int x = (int) mouseX - (leftPos + CookingRecipeMenu.listX);
        int y = (int) mouseY - (topPos + CookingRecipeMenu.listY);
        if (x < 0 || x >= CookingRecipeMenu.listWidth || y < 0) {
            return -1;
        }
        int row = y / CookingRecipeMenu.rowHeight;
        if (row >= CookingRecipeMenu.rowsPerPage) {
            return -1;
        }
        int index = page * CookingRecipeMenu.rowsPerPage + row;
        return index < menu.candidates().size() ? index : -1;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.blitNineSliced(panelTexture, leftPos, topPos, imageWidth, imageHeight, 4, 195, 136, 0, 0);
        for (Slot slot : menu.slots) {
            graphics.blit(slotTexture, leftPos + slot.x - 1, topPos + slot.y - 1,
                    18, 18, 0, 0, 18, 18, 18, 18);
        }
    }

    /**
     * 服务端重扫完目录后换掉界面里的表（换菜谱时刷新）。
     *
     * <p>由 {@code PacketCookingRefresh} 调过来，只在客户端跑。</p>
     */
    public static void onCandidatesUpdated(java.util.List<CookingRecipeMenu.Candidate> candidates) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        if (minecraft.player == null || !(minecraft.player.containerMenu instanceof CookingRecipeMenu menu)) {
            return;
        }
        menu.updateCandidates(candidates);
    }

    /**
     * 目录换过之后：页号钳回来，选中项按「哪道菜」重新认。
     *
     * <p>换菜谱会让「已有菜谱」的星标和缺料数变化、整张表重新排序，原来的下标就指向别的菜了，
     * 这里按产物把选中行找回来，实在没有了才清掉。</p>
     */
    private void reconcile() {
        List<CookingRecipeMenu.Candidate> candidates = menu.candidates();
        int maxPage = Math.max(0, (candidates.size() - 1) / CookingRecipeMenu.rowsPerPage);
        if (page > maxPage) {
            page = maxPage;
        }
        if (selectedDish == null) {
            if (selected >= candidates.size()) {
                selected = -1;
            }
            return;
        }
        selected = -1;
        for (int i = 0; i < candidates.size(); i++) {
            ItemStack output = candidates.get(i).output();
            if (!output.isEmpty() && output.is(selectedDish)) {
                selected = i;
                return;
            }
        }
        selectedDish = null;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        reconcile();
        updateButtons();
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        drawList(graphics, mouseX, mouseY);
        renderTooltip(graphics, mouseX, mouseY);
    }

    /** 一行列表 = 一个横向拉长的原版槽位。 */
    private void drawSlotRow(GuiGraphics graphics, int x, int y, int width, int fill) {
        graphics.fill(x, y, x + width, y + height() - 1, fill);
        graphics.fill(x, y, x + width, y + 1, slotEdgeLight);
        graphics.fill(x, y, x + 1, y + height() - 1, slotEdgeLight);
        graphics.fill(x, y + height() - 2, x + width, y + height() - 1, slotEdgeDark);
        graphics.fill(x + width - 1, y, x + width, y + height() - 1, slotEdgeDark);
    }

    private int height() {
        return CookingRecipeMenu.rowHeight;
    }

    private void drawList(GuiGraphics graphics, int mouseX, int mouseY) {
        List<CookingRecipeMenu.Candidate> candidates = menu.candidates();
        if (candidates.isEmpty()) {
            graphics.drawString(font, Component.translatable("gui.fast.cook.recipe.empty"),
                    leftPos + CookingRecipeMenu.listX + 2, topPos + CookingRecipeMenu.listY + 30,
                    colorHint, false);
            drawPager(graphics);
            return;
        }

        int start = page * CookingRecipeMenu.rowsPerPage;
        for (int row = 0; row < CookingRecipeMenu.rowsPerPage; row++) {
            int index = start + row;
            if (index >= candidates.size()) {
                break;
            }
            CookingRecipeMenu.Candidate candidate = candidates.get(index);
            int x = leftPos + CookingRecipeMenu.listX;
            int y = topPos + CookingRecipeMenu.listY + row * CookingRecipeMenu.rowHeight;

            boolean hovered = mouseX >= x && mouseX < x + CookingRecipeMenu.listWidth
                    && mouseY >= y && mouseY < y + height() - 1;
            int fill = index == selected ? slotFillSelected : (hovered ? slotFillHover : slotFill);
            drawSlotRow(graphics, x, y, CookingRecipeMenu.listWidth, fill);

            graphics.renderItem(candidate.output(), x + 1, y + 1);
            String name = candidate.output().getHoverName().getString();
            name = font.plainSubstrByWidth(name, CookingRecipeMenu.listWidth - 24);
            int color;
            if (candidate.owned()) {
                color = colorOwned;
            } else if (candidate.missing() == 0) {
                color = colorReady;
            } else if (candidate.untouched()) {
                color = colorUntouched;
            } else {
                color = colorPartial;
            }
            graphics.drawString(font, name, x + 20, y + 5, color, false);
        }

        drawPager(graphics);
    }

    private void drawPager(GuiGraphics graphics) {
        String pager = (page + 1) + " / " + pageCount();
        int x = leftPos + CookingRecipeMenu.listX
                + (CookingRecipeMenu.listWidth - font.width(pager)) / 2;
        graphics.drawString(font, pager, x, topPos + pagerY + 6, colorHint, false);
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        int index = indexAt(mouseX, mouseY);
        if (index >= 0) {
            CookingRecipeMenu.Candidate candidate = menu.candidates().get(index);
            List<Component> lines = new ArrayList<>();
            lines.add(candidate.output().getHoverName());

            List<String> names = new ArrayList<>();
            for (ItemStack need : candidate.needs()) {
                String name = need.getHoverName().getString();
                if (!names.contains(name)) {
                    names.add(name);
                }
            }
            if (!names.isEmpty()) {
                lines.add(Component.translatable("gui.fast.cook.recipe.needs", String.join("、", names)));
            }
            if (candidate.missing() <= 0) {
                lines.add(Component.translatable("gui.fast.cook.recipe.ready"));
            } else if (candidate.untouched()) {
                lines.add(Component.translatable("gui.fast.cook.recipe.untouched"));
            } else {
                lines.add(Component.translatable("gui.fast.cook.recipe.missing", candidate.missing()));
            }
            if (candidate.owned()) {
                lines.add(Component.translatable("gui.fast.cook.recipe.owned"));
            }
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
            return;
        }
        super.renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // 列表优先：先把点击吃下来，避免被 AbstractContainerScreen 的槽位/控件判定吞掉
        if (button == 0) {
            int index = indexAt(mouseX, mouseY);
            if (index >= 0) {
                selected = index;
                selectedDish = menu.candidates().get(index).output().getItem();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (super.mouseScrolled(mouseX, mouseY, delta)) {
            return true;
        }
        if (indexAt(mouseX, mouseY) >= 0 && delta != 0) {
            turn(delta > 0 ? -1 : 1);
            return true;
        }
        return false;
    }
}
