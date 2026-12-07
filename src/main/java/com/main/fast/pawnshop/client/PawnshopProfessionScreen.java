package com.main.fast.pawnshop.client;

import com.main.fast.pawnshop.network.PacketChooseProfession;
import com.main.fast.pawnshop.network.PawnshopNetwork;
import com.main.fast.pawnshop.trade.PawnshopProfessions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.List;

/**
 * 营生牌的选择界面。
 *
 * <p>版式照《深空当铺》的专精页：整块深色面板 + 薄荷色标题条 + 右下 45° 斜切角（切角里再补一条平行细线），
 * 顶部标题条右端斜切、右上角一个小方块退出键。面板里左边一列营生（物品图标 + 名字），
 * 右边一大块介绍：<b>名字（2 倍字号）→ 右上角标签 → 宣传语 → 分隔线 → 居中的「开局携带」→ 逐条礼包清单</b>，
 * 底部一对描边按钮。</p>
 *
 * <p>全部用 {@link GuiGraphics} 自绘，不引新贴图；点亮/悬停只换填充色，和当铺另外两块界面（交易屏、
 * 炒锅食谱）走同一套原版自绘路子。</p>
 */
@OnlyIn(Dist.CLIENT)
public class PawnshopProfessionScreen extends Screen {

    /** 面板上限尺寸；屏幕更小时按屏幕留 12 像素边距收缩。 */
    private static final int panelMaxWidth = 480;
    private static final int panelMaxHeight = 250;

    private static final int cornerCut = 18;
    private static final int headerHeight = 26;
    private static final int listWidthMax = 150;
    private static final int rowHeight = 26;
    private static final int rowGap = 4;
    private static final int buttonWidth = 92;
    private static final int buttonHeight = 18;

    // 深空当铺那套配色：近黑的蓝面板 + 薄荷色描边/标题条 + 淡黄选中块
    private static final int panelFill = 0xF0161722;
    private static final int panelBorder = 0xFFC9DFD8;
    private static final int panelInnerLine = 0xFF5C6B70;
    private static final int headerFill = 0xFFA8D2CC;
    private static final int headerText = 0xFF1D2A2C;
    private static final int closeFill = 0xFF1B2A2E;
    private static final int closeGlyph = 0xFFA8D2CC;

    private static final int nameColor = 0xFFFFFFFF;
    private static final int storyColor = 0xFFBEBDCC;
    private static final int labelColor = 0xFFD9D8E4;
    private static final int perkColor = 0xFFC3C2D2;
    private static final int mutedColor = 0xFF8A899B;
    private static final int dividerColor = 0xFF3A3B4C;

    private static final int rowFill = 0xFF1E1F2C;
    private static final int rowHoverFill = 0xFF2A2C3C;
    private static final int rowSelectedFill = 0xFFF1E1A4;
    private static final int rowBorder = 0xFF3E4657;
    private static final int rowHoverBorder = 0xFF6A7488;
    private static final int rowSelectedBorder = 0xFFFFF3C4;
    private static final int rowText = 0xFFE6E5EE;
    private static final int rowTextSelected = 0xFF26241A;

    /** 面板与两栏的坐标，init 里按屏幕尺寸算一次。 */
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private int listX;
    private int listY;
    private int listWidth;
    private int descX;
    private int descRight;
    private int descWidth;
    private int buttonY;
    private int cancelX;
    private int confirmX;

    private int selected;

    public PawnshopProfessionScreen() {
        super(Component.translatable("gui.fast.profession.title"));
    }

    public static void open() {
        Minecraft.getInstance().setScreen(new PawnshopProfessionScreen());
    }

    @Override
    protected void init() {
        panelWidth = Math.min(panelMaxWidth, width - 24);
        panelHeight = Math.min(panelMaxHeight, height - 24);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;

        listX = left + 12;
        // 屏幕窄时左栏跟着收，别把右边的介绍框挤成一条
        listWidth = Math.min(listWidthMax, panelWidth * 32 / 100);
        listY = top + headerHeight + 14;
        descX = listX + listWidth + 16;
        descRight = left + panelWidth - 16;
        descWidth = descRight - descX;

        buttonY = top + panelHeight - 30;
        int pair = buttonWidth * 2 + 8;
        cancelX = descX + (descWidth - pair) / 2;
        confirmX = cancelX + buttonWidth + 8;
    }

    private static ItemStack iconOf(PawnshopProfessions.Profession profession) {
        Item item = BuiltInRegistries.ITEM.get(new ResourceLocation(profession.icon()));
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    private int rowTop(int index) {
        return listY + index * (rowHeight + rowGap);
    }

    /** 鼠标落在第几行营生上，不在列表里返回 -1。 */
    private int rowAt(double mouseX, double mouseY) {
        if (mouseX < listX || mouseX >= listX + listWidth) {
            return -1;
        }
        int index = (int) Math.floor((mouseY - listY) / (double) (rowHeight + rowGap));
        if (index < 0 || index >= PawnshopProfessions.all.size()) {
            return -1;
        }
        int y = rowTop(index);
        return mouseY >= y && mouseY < y + rowHeight ? index : -1;
    }

    private boolean inside(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private int closeX() {
        return left + panelWidth - 24;
    }

    private int closeY() {
        return top + 6;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        drawPanel(graphics);
        drawHeader(graphics, mouseX, mouseY);
        drawList(graphics, mouseX, mouseY);
        drawDescription(graphics);
        drawButtons(graphics, mouseX, mouseY);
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

        // 左右两栏之间的竖分隔线
        int splitX = listX + listWidth + 8;
        graphics.fill(splitX, y + headerHeight + 8, splitX + 1, buttonY - 14, dividerColor);
    }

    private void drawDiagonal(GuiGraphics graphics, int x, int y, int length, int color) {
        for (int i = 0; i < length; i++) {
            graphics.fill(x + i, y + i, x + i + 1, y + i + 1, color);
        }
    }

    /** 薄荷色标题条：右端向下斜切一刀，右上角再放个小方块退出键。 */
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

    /** 客户端自绘文本：按客户端语言解析翻译键。 */
    private static String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    private void drawList(GuiGraphics graphics, int mouseX, int mouseY) {
        List<PawnshopProfessions.Profession> professions = PawnshopProfessions.all;
        graphics.drawString(font, tr("gui.fast.profession.list_title"), listX, top + headerHeight + 4, mutedColor, false);

        int hovered = rowAt(mouseX, mouseY);
        for (int index = 0; index < professions.size(); index++) {
            PawnshopProfessions.Profession profession = professions.get(index);
            int y = rowTop(index);
            boolean active = index == selected;
            int fill = active ? rowSelectedFill : (index == hovered ? rowHoverFill : rowFill);
            int border = active ? rowSelectedBorder : (index == hovered ? rowHoverBorder : rowBorder);

            graphics.fill(listX, y, listX + listWidth, y + rowHeight, fill);
            graphics.fill(listX, y, listX + listWidth, y + 1, border);
            graphics.fill(listX, y + rowHeight - 1, listX + listWidth, y + rowHeight, border);
            graphics.fill(listX, y, listX + 1, y + rowHeight, border);
            graphics.fill(listX + listWidth - 1, y, listX + listWidth, y + rowHeight, border);

            ItemStack icon = iconOf(profession);
            int textX = listX + 10;
            if (!icon.isEmpty()) {
                graphics.renderItem(icon, listX + 6, y + (rowHeight - 16) / 2);
                textX = listX + 28;
            }
            graphics.drawString(font, tr(profession.nameKey()), textX, y + 9,
                    active ? rowTextSelected : rowText, false);
        }

        // 左栏底部：营生是一次性的，先说清楚
        int noteY = listY + professions.size() * (rowHeight + rowGap) + 8;
        for (FormattedCharSequence line : font.split(Component.translatable("gui.fast.profession.note"), listWidth)) {
            graphics.drawString(font, line, listX, noteY, mutedColor, false);
            noteY += 10;
        }
    }

    /** 右侧介绍：名字、标签、宣传语、分隔线、「开局携带」、礼包清单。 */
    private void drawDescription(GuiGraphics graphics) {
        List<PawnshopProfessions.Profession> professions = PawnshopProfessions.all;
        if (selected < 0 || selected >= professions.size()) {
            return;
        }
        PawnshopProfessions.Profession profession = professions.get(selected);

        // 名字放大两倍（整数倍，字不糊）
        int nameY = top + 40;
        float scale = 2.0F;
        graphics.pose().pushPose();
        graphics.pose().scale(scale, scale, 1.0F);
        graphics.drawString(font, Component.translatable(profession.nameKey()),
                Math.round(descX / scale), Math.round(nameY / scale), nameColor, false);
        graphics.pose().popPose();

        String tag = tr(profession.tagKey());
        if (!tag.isEmpty()) {
            graphics.drawString(font, tag, descRight - font.width(tag), nameY + 2,
                    profession.tagColor(), false);
        }

        int storyY = nameY + 20;
        for (FormattedCharSequence line : font.split(Component.translatable(profession.storyKey()), descWidth)) {
            graphics.drawString(font, line, descX, storyY, storyColor, false);
            storyY += 10;
        }

        int dividerY = storyY + 6;
        graphics.fill(descX, dividerY, descRight, dividerY + 1, dividerColor);

        int labelY = dividerY + 9;
        drawSpaced(graphics, tr("gui.fast.profession.carried"), descX + descWidth / 2, labelY, labelColor, 2);

        int perkY = labelY + 14;
        int perkLimit = buttonY - 16;
        for (String perk : profession.perkKeys()) {
            graphics.drawString(font, "·", descX + 1, perkY, mutedColor, false);
            for (FormattedCharSequence line : font.split(Component.translatable(perk), descWidth - 12)) {
                if (perkY > perkLimit) {
                    return;
                }
                graphics.drawString(font, line, descX + 10, perkY, perkColor, false);
                perkY += 10;
            }
            perkY += 2;
        }

        String hint = Component.translatable("gui.fast.profession.hint").getString();
        graphics.drawString(font, hint,
                descX + (descWidth - font.width(hint)) / 2, buttonY - 12, mutedColor, false);
    }

    /** 居中画一行带字距的文字（「开局携带」那行照参考页的字距感）。 */
    private void drawSpaced(GuiGraphics graphics, String text, int centerX, int y, int color, int spacing) {
        int width = font.width(text) + spacing * Math.max(0, text.length() - 1);
        int x = centerX - width / 2;
        for (int i = 0; i < text.length(); i++) {
            String glyph = String.valueOf(text.charAt(i));
            graphics.drawString(font, glyph, x, y, color, false);
            x += font.width(glyph) + spacing;
        }
    }

    private void drawButtons(GuiGraphics graphics, int mouseX, int mouseY) {
        boolean confirmHovered = inside(mouseX, mouseY, confirmX, buttonY, buttonWidth, buttonHeight);
        boolean cancelHovered = inside(mouseX, mouseY, cancelX, buttonY, buttonWidth, buttonHeight);
        drawButton(graphics, cancelX, buttonY, Component.translatable("gui.fast.profession.cancel").getString(),
                false, cancelHovered);
        drawButton(graphics, confirmX, buttonY, tr("gui.fast.profession.confirm"), true, confirmHovered);
    }

    private void drawButton(GuiGraphics graphics, int x, int y, String label, boolean primary, boolean hovered) {
        int fill = hovered ? 0xFF26313A : 0xFF1A1B26;
        int border = hovered ? 0xFFFFFFFF : (primary ? panelBorder : rowHoverBorder);
        graphics.fill(x, y, x + buttonWidth, y + buttonHeight, fill);
        graphics.fill(x, y, x + buttonWidth, y + 1, border);
        graphics.fill(x, y + buttonHeight - 1, x + buttonWidth, y + buttonHeight, border);
        graphics.fill(x, y, x + 1, y + buttonHeight, border);
        graphics.fill(x + buttonWidth - 1, y, x + buttonWidth, y + buttonHeight, border);
        graphics.drawString(font, label, x + (buttonWidth - font.width(label)) / 2, y + 5,
                primary ? 0xFFEFF3EE : 0xFFB9B8C6, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (inside(mouseX, mouseY, closeX(), closeY(), 14, 14)) {
                onClose();
                return true;
            }
            int row = rowAt(mouseX, mouseY);
            if (row >= 0) {
                selected = row;
                return true;
            }
            if (inside(mouseX, mouseY, confirmX, buttonY, buttonWidth, buttonHeight)) {
                choose();
                return true;
            }
            if (inside(mouseX, mouseY, cancelX, buttonY, buttonWidth, buttonHeight)) {
                onClose();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void choose() {
        if (selected < 0 || selected >= PawnshopProfessions.all.size()) {
            return;
        }
        PawnshopNetwork.channel.sendToServer(
                new PacketChooseProfession(PawnshopProfessions.all.get(selected).id()));
        onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
