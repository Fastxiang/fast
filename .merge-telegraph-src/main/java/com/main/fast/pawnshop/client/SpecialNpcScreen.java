package com.main.fast.pawnshop.client;

import com.main.fast.pawnshop.network.PacketSpecialNpcChoice;
import com.main.fast.pawnshop.network.PawnshopNetwork;
import com.main.fast.pawnshop.npc.SpecialNpcOption;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.List;

/**
 * 特殊 NPC 的对话界面（房东收租这类）。
 *
 * <p>版式和营生界面同一套：深色面板 + 薄荷标题条 + 右下斜切角，全部 {@link GuiGraphics} 自绘。
 * 内容是「台词区 + 选项竖排」：台词按面板宽度自动折行，选项一行一个，悬停变亮，
 * 不可点的选项置灰并显示原因（{@code hint}）。</p>
 *
 * <p>点选项只发 {@link PacketSpecialNpcChoice} 然后关界面 —— 服务端执行完后如果 NPC 还在，
 * 会重新推一份场景过来，界面自然重开；NPC 走了就不会再有包，界面就保持关闭。</p>
 */
@OnlyIn(Dist.CLIENT)
public class SpecialNpcScreen extends Screen {

    private static final int panelMaxWidth = 340;
    private static final int panelMinWidth = 240;
    private static final int headerHeight = 26;
    private static final int cornerCut = 18;
    private static final int lineHeight = 10;
    private static final int optionHeight = 26;
    private static final int optionGap = 4;

    private static final int panelFill = 0xF0161722;
    private static final int panelBorder = 0xFFC9DFD8;
    private static final int headerFill = 0xFFA8D2CC;
    private static final int headerText = 0xFF1D2A2C;
    private static final int closeFill = 0xFF1B2A2E;
    private static final int closeGlyph = 0xFFA8D2CC;
    private static final int bodyColor = 0xFFD9D8E4;
    private static final int mutedColor = 0xFF8A899B;

    private static final int optionFill = 0xFF1E1F2C;
    private static final int optionHoverFill = 0xFF2A2C3C;
    private static final int optionDisabledFill = 0xFF171821;
    private static final int optionBorder = 0xFF3E4657;
    private static final int optionHoverBorder = 0xFF6A7488;
    private static final int optionText = 0xFFE6E5EE;
    private static final int optionTextDisabled = 0xFF6D6C7C;

    /** 当前对话的实体 id（点选项时带回去）。 */
    private int entityId;
    private Component title = Component.empty();
    private List<Component> lines = List.of();
    private List<SpecialNpcOption> options = List.of();

    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private int bodyY;
    private int optionY;

    public SpecialNpcScreen(int entityId, Component title, List<Component> lines, List<SpecialNpcOption> options) {
        super(title == null ? Component.empty() : title);
        this.entityId = entityId;
        this.title = title == null ? Component.empty() : title;
        this.lines = lines == null ? List.of() : lines;
        this.options = options == null ? List.of() : options;
    }

    /**
     * 网络包入口：{@code close} 就关界面，否则按新场景重开一个。
     *
     * <p>不判断「当前界面是不是自己」—— 服务端每次都是完整场景，整体替换最省事，
     * 也不会出现两个对话界面叠着。</p>
     */
    public static void accept(int entityId, Component title, List<Component> lines,
                              List<SpecialNpcOption> options, boolean close) {
        Minecraft minecraft = Minecraft.getInstance();
        if (close) {
            if (minecraft.screen instanceof SpecialNpcScreen) {
                minecraft.setScreen(null);
            }
            return;
        }
        minecraft.setScreen(new SpecialNpcScreen(entityId, title, lines, options));
    }

    @Override
    protected void init() {
        int widthGuess = Math.min(panelMaxWidth, Math.max(panelMinWidth, width - 40));
        this.panelWidth = widthGuess;

        // 先把台词按宽度折行，行数决定面板高度
        int bodyLines = 0;
        for (Component line : lines) {
            bodyLines += Math.max(1, font.split(line, panelWidth - 28).size());
        }
        int optionsHeight = options.isEmpty() ? 0 : options.size() * (optionHeight + optionGap) + 6;
        this.panelHeight = headerHeight + 12 + bodyLines * lineHeight + 10 + optionsHeight + 12;

        this.left = (width - panelWidth) / 2;
        this.top = (height - panelHeight) / 2;
        this.bodyY = top + headerHeight + 14;
        this.optionY = bodyY + bodyLines * lineHeight + 10;
    }

    private int closeX() {
        return left + panelWidth - 24;
    }

    private int closeY() {
        return top + 6;
    }

    private int optionTop(int index) {
        return optionY + index * (optionHeight + optionGap);
    }

    private static boolean inside(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        drawPanel(graphics);
        drawHeader(graphics, mouseX, mouseY);
        drawLines(graphics);
        drawOptions(graphics, mouseX, mouseY);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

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
        for (int i = 0; i < cornerCut; i++) {
            graphics.fill(x + w - cornerCut + i, y + h - cornerCut + i,
                    x + w - cornerCut + i + 1, y + h - cornerCut + i + 1, panelBorder);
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
        graphics.fill(closeX(), closeY(), closeX() + 14, closeY() + 14, hovered ? 0xFF2B4348 : closeFill);
        for (int i = 0; i < 5; i++) {
            graphics.fill(closeX() + 4 + i, closeY() + 4 + i, closeX() + 5 + i, closeY() + 5 + i, closeGlyph);
            graphics.fill(closeX() + 9 - i, closeY() + 4 + i, closeX() + 10 - i, closeY() + 5 + i, closeGlyph);
        }
    }

    private void drawLines(GuiGraphics graphics) {
        int y = bodyY;
        for (Component line : lines) {
            for (FormattedCharSequence wrapped : font.split(line, panelWidth - 28)) {
                graphics.drawString(font, wrapped, left + 14, y, bodyColor, false);
                y += lineHeight;
            }
        }
    }

    private void drawOptions(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = left + 14;
        int w = panelWidth - 28;
        for (int index = 0; index < options.size(); index++) {
            SpecialNpcOption option = options.get(index);
            int y = optionTop(index);
            boolean hovered = option.enabled() && inside(mouseX, mouseY, x, y, w, optionHeight);
            int fill = !option.enabled() ? optionDisabledFill : (hovered ? optionHoverFill : optionFill);
            int border = !option.enabled() ? optionBorder : (hovered ? optionHoverBorder : optionBorder);

            graphics.fill(x, y, x + w, y + optionHeight, fill);
            graphics.fill(x, y, x + w, y + 1, border);
            graphics.fill(x, y + optionHeight - 1, x + w, y + optionHeight, border);
            graphics.fill(x, y, x + 1, y + optionHeight, border);
            graphics.fill(x + w - 1, y, x + w, y + optionHeight, border);

            int textColor = option.enabled() ? optionText : optionTextDisabled;
            graphics.drawString(font, option.label(), x + 8, y + 4, textColor, false);
            if (!option.hint().getString().isEmpty()) {
                graphics.drawString(font, option.hint(), x + 8, y + 14, mutedColor, false);
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (inside(mouseX, mouseY, closeX(), closeY(), 14, 14)) {
                onClose();
                return true;
            }
            int x = left + 14;
            int w = panelWidth - 28;
            for (int index = 0; index < options.size(); index++) {
                SpecialNpcOption option = options.get(index);
                if (!option.enabled()) {
                    continue;
                }
                if (inside(mouseX, mouseY, x, optionTop(index), w, optionHeight)) {
                    PawnshopNetwork.channel.sendToServer(new PacketSpecialNpcChoice(entityId, option.id()));
                    onClose();
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
