package com.main.fast.pawnshop.client;

import com.main.fast.pawnshop.PawnshopLayout;
import com.main.fast.pawnshop.network.PacketChooseShopStyle;
import com.main.fast.pawnshop.network.PawnshopNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * 店铺契约的选店界面。
 *
 * <p>左边是这栋楼<b>长什么样</b>（{@link PawnshopShopPreview} 画的等距图，不带名字），
 * 右边只有一组左右切换和一个「选择」。面板沿用营生界面那套：深色底 + 薄荷色标题条 +
 * 右下斜切角，纯 {@link GuiGraphics} 自绘。</p>
 */
@OnlyIn(Dist.CLIENT)
public class PawnshopShopPickerScreen extends Screen {

    private static final int panelMaxWidth = 468;
    private static final int panelMaxHeight = 248;

    private static final int cornerCut = 18;
    private static final int headerHeight = 26;
    private static final int columnWidth = 150;
    private static final int arrowWidth = 40;
    private static final int arrowHeight = 22;
    private static final int arrowGap = 8;
    private static final int chooseWidth = 100;
    private static final int chooseHeight = 20;

    private static final int panelFill = 0xF0161722;
    private static final int panelBorder = 0xFFC9DFD8;
    private static final int panelInnerLine = 0xFF5C6B70;
    private static final int headerFill = 0xFFA8D2CC;
    private static final int headerText = 0xFF1D2A2C;
    private static final int closeFill = 0xFF1B2A2E;
    private static final int closeGlyph = 0xFFA8D2CC;
    private static final int viewFill = 0xFF12131B;
    private static final int mutedColor = 0xFF8A899B;

    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private int previewX;
    private int previewY;
    private int previewWidth;
    private int previewHeight;
    private int columnX;
    private int prevX;
    private int nextX;
    private int arrowY;
    private int chooseX;
    private int chooseY;

    private int index;

    /** 玩家拖动 / 滚轮改出来的视角：叠加在每种店自己的基准朝向上。 */
    private float orbitYaw;
    private float orbitPitch;
    private float zoom = 1.0F;
    private boolean dragging;

    public PawnshopShopPickerScreen() {
        super(Component.translatable("gui.fast.shop_contract.title"));
    }

    public static void open() {
        Minecraft.getInstance().setScreen(new PawnshopShopPickerScreen());
    }

    private static List<PawnshopLayout.ShopStyle> styles() {
        return PawnshopLayout.styles;
    }

    @Override
    protected void init() {
        panelWidth = Math.min(panelMaxWidth, width - 24);
        panelHeight = Math.min(panelMaxHeight, height - 24);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;

        previewX = left + 14;
        previewY = top + headerHeight + 12;
        previewWidth = Math.max(40, panelWidth - 14 - 14 - columnWidth - 14);
        previewHeight = Math.max(40, panelHeight - headerHeight - 12 - 14);

        columnX = left + panelWidth - 14 - columnWidth;
        prevX = columnX + (columnWidth - (arrowWidth * 2 + arrowGap)) / 2;
        nextX = prevX + arrowWidth + arrowGap;
        arrowY = previewY + previewHeight / 2 - 41;

        chooseX = columnX + (columnWidth - chooseWidth) / 2;
        chooseY = arrowY + arrowHeight + 30;
    }

    /** 客户端自绘文本：按客户端语言解析翻译键。 */
    private static String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    private String styleId() {
        List<PawnshopLayout.ShopStyle> styles = styles();
        if (styles.isEmpty()) {
            return "";
        }
        return styles.get(Math.floorMod(index, styles.size())).id();
    }

    private void turn(int delta) {
        int count = styles().size();
        if (count > 0) {
            index = Math.floorMod(index + delta, count);
        }
    }

    private void choose() {
        String id = styleId();
        if (id.isEmpty()) {
            return;
        }
        PawnshopNetwork.channel.sendToServer(new PacketChooseShopStyle(id));
        onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        drawPanel(graphics);
        drawHeader(graphics, mouseX, mouseY);
        drawPreview(graphics, mouseX, mouseY);
        drawControls(graphics, mouseX, mouseY);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    /** 面板本体：深色底 + 一圈薄荷色描边 + 右下角斜切（切角内还有一条平行细线）。 */
    private void drawPanel(GuiGraphics graphics) {
        int x = left;
        int y = top;
        int w = panelWidth;
        int h = panelHeight;

        graphics.fill(x, y, x + w, y + h - cornerCut, panelFill);
        for (int i = 0; i < cornerCut; i++) {
            graphics.fill(x, y + h - cornerCut + i, x + w - i, y + h - cornerCut + i + 1, panelFill);
        }

        graphics.fill(x, y, x + w, y + 1, panelBorder);
        graphics.fill(x, y, x + 1, y + h - cornerCut, panelBorder);
        graphics.fill(x + w - 1, y, x + w, y + h - cornerCut, panelBorder);
        graphics.fill(x, y + h - 1, x + w - cornerCut, y + h, panelBorder);
        drawDiagonal(graphics, x + w - cornerCut, y + h - cornerCut, cornerCut, panelBorder);
        drawDiagonal(graphics, x + w - cornerCut - 5, y + h - cornerCut - 5, cornerCut - 8, panelInnerLine);
    }

    private void drawDiagonal(GuiGraphics graphics, int x, int y, int length, int color) {
        for (int i = 0; i < length; i++) {
            graphics.fill(x + i, y + i, x + i + 1, y + i + 1, color);
        }
    }

    private void drawHeader(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = left;
        int y = top;
        int notch = 10;
        for (int row = 0; row < headerHeight; row++) {
            int right = x + panelWidth - 1;
            if (row >= headerHeight - notch) {
                right -= row - (headerHeight - notch);
            }
            graphics.fill(x + 1, y + 1 + row, right, y + 2 + row, headerFill);
        }
        graphics.drawString(font, title, x + 14, y + 9, headerText, false);

        boolean hovered = inside(mouseX, mouseY, closeX(), closeY(), 14, 14);
        graphics.fill(closeX(), closeY(), closeX() + 14, closeY() + 14,
                hovered ? 0xFF2B4348 : closeFill);
        for (int i = 0; i < 5; i++) {
            graphics.fill(closeX() + 4 + i, closeY() + 4 + i, closeX() + 5 + i, closeY() + 5 + i, closeGlyph);
            graphics.fill(closeX() + 9 - i, closeY() + 4 + i, closeX() + 10 - i, closeY() + 5 + i, closeGlyph);
        }
    }

    private void drawPreview(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.fill(previewX, previewY, previewX + previewWidth, previewY + previewHeight, viewFill);
        graphics.fill(previewX, previewY, previewX + previewWidth, previewY + 1, 0xFF3A3B4C);
        graphics.fill(previewX, previewY + previewHeight - 1, previewX + previewWidth, previewY + previewHeight, 0xFF3A3B4C);
        graphics.fill(previewX, previewY, previewX + 1, previewY + previewHeight, 0xFF3A3B4C);
        graphics.fill(previewX + previewWidth - 1, previewY, previewX + previewWidth, previewY + previewHeight, 0xFF3A3B4C);

        // 先把 GUI 这一批顶点刷出去，再让 LDLib 把结构渲进离屏贴图贴上来
        graphics.flush();
        PawnshopShopPreview.render(graphics, styleId(),
                previewX + 1, previewY + 1, previewWidth - 2, previewHeight - 2, mouseX, mouseY,
                orbitYaw, orbitPitch, zoom);
        graphics.flush();

        // 提示：能拖着转、能滚轮放大
        graphics.drawString(font, tr("gui.fast.pawnshop.picker.hint"),
                previewX + 6, previewY + previewHeight - 12, 0xFF6A6A7C, false);
    }

    private void drawControls(GuiGraphics graphics, int mouseX, int mouseY) {
        drawButton(graphics, prevX, arrowY, arrowWidth, arrowHeight, "<", false,
                inside(mouseX, mouseY, prevX, arrowY, arrowWidth, arrowHeight));
        drawButton(graphics, nextX, arrowY, arrowWidth, arrowHeight, ">", false,
                inside(mouseX, mouseY, nextX, arrowY, arrowWidth, arrowHeight));

        String pager = (Math.floorMod(index, Math.max(1, styles().size())) + 1) + " / " + styles().size();
        graphics.drawString(font, pager,
                columnX + (columnWidth - font.width(pager)) / 2, arrowY + arrowHeight + 10, mutedColor, false);

        drawButton(graphics, chooseX, chooseY, chooseWidth, chooseHeight,
                tr("gui.fast.pawnshop.picker.choose"), true,
                inside(mouseX, mouseY, chooseX, chooseY, chooseWidth, chooseHeight));
    }

    private void drawButton(GuiGraphics graphics, int x, int y, int w, int h, String label,
                            boolean primary, boolean hovered) {
        int fill = hovered ? 0xFF26313A : 0xFF1A1B26;
        int border = hovered ? 0xFFFFFFFF : (primary ? panelBorder : 0xFF6A7488);
        graphics.fill(x, y, x + w, y + h, fill);
        graphics.fill(x, y, x + w, y + 1, border);
        graphics.fill(x, y + h - 1, x + w, y + h, border);
        graphics.fill(x, y, x + 1, y + h, border);
        graphics.fill(x + w - 1, y, x + w, y + h, border);
        graphics.drawString(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2,
                primary ? 0xFFEFF3EE : 0xFFB9B8C6, false);
    }

    private int closeX() {
        return left + panelWidth - 24;
    }

    private int closeY() {
        return top + 6;
    }

    private boolean inside(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private boolean overPreview(double mouseX, double mouseY) {
        return mouseX >= previewX && mouseX < previewX + previewWidth
                && mouseY >= previewY && mouseY < previewY + previewHeight;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && overPreview(mouseX, mouseY)) {
            dragging = true;
            return true;
        }
        if (button == 0) {
            if (inside(mouseX, mouseY, closeX(), closeY(), 14, 14)) {
                onClose();
                return true;
            }
            if (inside(mouseX, mouseY, prevX, arrowY, arrowWidth, arrowHeight)) {
                turn(-1);
                return true;
            }
            if (inside(mouseX, mouseY, nextX, arrowY, arrowWidth, arrowHeight)) {
                turn(1);
                return true;
            }
            if (inside(mouseX, mouseY, chooseX, chooseY, chooseWidth, chooseHeight)) {
                choose();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) {
            dragging = false;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dragging && button == 0) {
            orbitYaw -= (float) dragX * 0.8F;
            orbitPitch = Math.max(-24.0F, Math.min(58.0F, orbitPitch + (float) dragY * 0.5F));
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (overPreview(mouseX, mouseY) && delta != 0.0D) {
            zoom = Math.max(0.6F, Math.min(3.0F, zoom * (float) Math.exp(delta * 0.18D)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_LEFT) {
            turn(-1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_RIGHT) {
            turn(1);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
