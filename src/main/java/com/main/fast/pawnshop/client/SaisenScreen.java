package com.main.fast.pawnshop.client;

import com.main.fast.pawnshop.network.PacketBuySaisen;
import com.main.fast.pawnshop.network.PawnshopNetwork;
import com.main.fast.pawnshop.saisen.SaisenProjects;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 灵梦的赛钱箱界面：版式照《深空当铺》王尔德人脉网的原版列表 ——
 * 一行一个项目，<b>图标 + 标题 + 价格</b>，详细效果悬停时像 tooltip 一样弹出来；
 * 已拥有的项目描一圈绿框、可买的标白价、钱不够的标红价。
 *
 * <p>配色和元件沿用当铺自己的营生界面（深蓝紫面板 + 薄荷标题条 + 1px 描边），
 * 不另搞一套。数据仍由服务端算好随包下发。</p>
 */
@OnlyIn(Dist.CLIENT)
public class SaisenScreen extends Screen {

    private static final int panelWidth = 380;
    private static final int panelHeight = 264;
    private static final int panelMaxWidth = 480;
    private static final int panelMaxHeight = 250;

    private static final int cornerCut = 18;
    private static final int headerHeight = 26;
    private static final int tabHeight = 18;
    private static final int rowHeight = 30;
    private static final int rowGap = 4;

    // 和营生 / 对话界面同一套配色
    private static final int panelFill = 0xF0161722;
    private static final int panelBorder = 0xFFC9DFD8;
    private static final int panelInnerLine = 0xFF5C6B70;
    private static final int headerFill = 0xFFA8D2CC;
    private static final int headerText = 0xFF1D2A2C;
    private static final int closeFill = 0xFF1B2A2E;
    private static final int closeGlyph = 0xFFA8D2CC;

    private static final int textColor = 0xFFE6E5EE;
    private static final int mutedColor = 0xFF8A899B;
    private static final int priceColor = 0xFFFFFFFF;
    private static final int priceBadColor = 0xFFD98A8A;
    private static final int ownedColor = 0xFF7FD0A8;
    private static final int rowFill = 0xFF1E1F2C;
    private static final int rowHoverFill = 0xFF2A2C3C;
    private static final int rowBorder = 0xFF3E4657;
    private static final int rowHoverBorder = 0xFF6A7488;
    private static final int tabFill = 0xFF1B1C28;
    private static final int tabActive = 0xFFF1E1A4;
    private static final int tabText = 0xFF9C9BAB;
    private static final int tabTextActive = 0xFF26241A;

    private final Map<String, SaisenProjects.Entry> entries = new LinkedHashMap<>();
    private final int wallet;
    private final List<String> categories = new ArrayList<>();

    private String category;

    private int left;
    private int top;
    private int listX;
    private int listY;
    private int listWidth;

    public SaisenScreen(List<SaisenProjects.Entry> entries, int wallet) {
        super(Component.translatable("gui.fast.saisen.title"));
        this.wallet = wallet;
        if (entries != null) {
            for (SaisenProjects.Entry entry : entries) {
                this.entries.put(entry.id(), entry);
            }
        }
        for (SaisenProjects.Project project : SaisenProjects.all) {
            if (!categories.contains(project.categoryKey())) {
                categories.add(project.categoryKey());
            }
        }
        category = categories.isEmpty() ? "" : categories.get(0);
    }

    public static void accept(List<SaisenProjects.Entry> entries, int wallet, String message) {
        Minecraft minecraft = Minecraft.getInstance();
        if (message != null && !message.isEmpty() && minecraft.player != null) {
            minecraft.player.displayClientMessage(Component.literal(message), false);
        }
        minecraft.setScreen(new SaisenScreen(entries, wallet));
    }

    @Override
    protected void init() {
        int w = Math.min(panelWidth, width - 24);
        int h = Math.min(panelHeight, height - 24);
        left = (width - w) / 2;
        top = (height - h) / 2;
        listX = left + 12;
        listWidth = w - 24;
        listY = top + headerHeight + tabHeight + 8;
        this.panelWidthActual = w;
        this.panelHeightActual = h;
    }

    private int panelWidthActual = panelWidth;
    private int panelHeightActual = panelHeight;

    private int closeX() {
        return left + panelWidthActual - 24;
    }

    private int closeY() {
        return top + 6;
    }

    private boolean inside(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private static ItemStack iconOf(SaisenProjects.Project project) {
        Item item = BuiltInRegistries.ITEM.get(new ResourceLocation(project.icon()));
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    private List<SaisenProjects.Project> visible() {
        List<SaisenProjects.Project> list = new ArrayList<>();
        for (SaisenProjects.Project project : SaisenProjects.all) {
            if (project.categoryKey().equals(category)) {
                list.add(project);
            }
        }
        return list;
    }

    private int tabX(int index) {
        int x = listX;
        for (int i = 0; i < index; i++) {
            x += font.width(Component.translatable(categories.get(i))) + 18;
        }
        return x;
    }

    private int tabAt(double mouseX, double mouseY) {
        int y = top + headerHeight + 2;
        if (mouseY < y || mouseY >= y + tabHeight) {
            return -1;
        }
        for (int i = 0; i < categories.size(); i++) {
            int x = tabX(i);
            int w = font.width(Component.translatable(categories.get(i))) + 12;
            if (mouseX >= x && mouseX < x + w) {
                return i;
            }
        }
        return -1;
    }

    private int rowTop(int index) {
        return listY + index * (rowHeight + rowGap);
    }

    private int rowAt(double mouseX, double mouseY) {
        if (mouseX < listX || mouseX >= listX + listWidth) {
            return -1;
        }
        List<SaisenProjects.Project> list = visible();
        for (int i = 0; i < list.size(); i++) {
            int y = rowTop(i);
            if (mouseY >= y && mouseY < y + rowHeight) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        drawPanel(graphics);
        drawHeader(graphics, mouseX, mouseY);
        drawTabs(graphics, mouseX, mouseY);
        drawList(graphics, mouseX, mouseY);
        drawFooter(graphics);

        // 悬停：像 tooltip 一样弹详细效果
        int hovered = rowAt(mouseX, mouseY);
        if (hovered >= 0) {
            SaisenProjects.Project project = visible().get(hovered);
            graphics.renderComponentTooltip(font, tooltipOf(project), mouseX, mouseY);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void drawPanel(GuiGraphics graphics) {
        int x = left;
        int y = top;
        int w = panelWidthActual;
        int h = panelHeightActual;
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
            int right = x + panelWidthActual - 1;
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

    private void drawTabs(GuiGraphics graphics, int mouseX, int mouseY) {
        int y = top + headerHeight + 2;
        int hovered = tabAt(mouseX, mouseY);
        for (int i = 0; i < categories.size(); i++) {
            int x = tabX(i);
            Component label = Component.translatable(categories.get(i));
            int w = font.width(label) + 12;
            boolean active = categories.get(i).equals(category);
            graphics.fill(x, y, x + w, y + tabHeight,
                    active ? tabActive : (i == hovered ? rowHoverFill : tabFill));
            graphics.drawString(font, label, x + 6, y + 5,
                    active ? tabTextActive : tabText, false);
        }
    }

    private void drawList(GuiGraphics graphics, int mouseX, int mouseY) {
        List<SaisenProjects.Project> list = visible();
        int hovered = rowAt(mouseX, mouseY);
        for (int i = 0; i < list.size(); i++) {
            SaisenProjects.Project project = list.get(i);
            int y = rowTop(i);
            SaisenProjects.Entry entry = entries.get(project.id());
            SaisenProjects.State state = entry == null ? SaisenProjects.State.NO_MONEY : entry.state();
            int price = entry == null ? project.price() : entry.price();

            graphics.fill(listX, y, listX + listWidth, y + rowHeight, i == hovered ? rowHoverFill : rowFill);
            // 已拥有：绿色边框（原版就是这个标记）
            int border = state == SaisenProjects.State.OWNED ? ownedColor
                    : (i == hovered ? rowHoverBorder : rowBorder);
            graphics.fill(listX, y, listX + listWidth, y + 1, border);
            graphics.fill(listX, y + rowHeight - 1, listX + listWidth, y + rowHeight, border);
            graphics.fill(listX, y, listX + 1, y + rowHeight, border);
            graphics.fill(listX + listWidth - 1, y, listX + listWidth, y + rowHeight, border);

            ItemStack icon = iconOf(project);
            if (!icon.isEmpty()) {
                graphics.renderItem(icon, listX + 7, y + (rowHeight - 16) / 2);
            }
            graphics.drawString(font, Component.translatable(project.nameKey()), listX + 30, y + 7, textColor, false);
            graphics.drawString(font, Component.translatable(project.categoryKey()), listX + 30, y + 17, mutedColor, false);

            Component priceText;
            int priceColorUse;
            switch (state) {
                case OWNED -> {
                    priceText = Component.translatable("gui.fast.saisen.status.owned");
                    priceColorUse = ownedColor;
                }
                case BUYABLE -> {
                    priceText = Component.literal(String.valueOf(price));
                    priceColorUse = priceColor;
                }
                case COOLDOWN -> {
                    priceText = Component.translatable("gui.fast.saisen.status.cooldown");
                    priceColorUse = mutedColor;
                }
                case LOCKED -> {
                    priceText = Component.translatable("gui.fast.saisen.status.locked");
                    priceColorUse = mutedColor;
                }
                default -> {
                    priceText = Component.literal(String.valueOf(price));
                    priceColorUse = priceBadColor;
                }
            }
            graphics.drawString(font, priceText, listX + listWidth - 10 - font.width(priceText),
                    y + rowHeight / 2 - 4, priceColorUse, false);
        }
    }

    private void drawFooter(GuiGraphics graphics) {
        Component walletText = Component.translatable("gui.fast.saisen.footer.wallet", wallet);
        graphics.drawString(font, walletText, listX, top + panelHeightActual - 18, priceColor, false);
        Component hint = Component.translatable("gui.fast.saisen.footer.hint");
        graphics.drawString(font, hint, listX + listWidth - font.width(hint),
                top + panelHeightActual - 18, mutedColor, false);
    }

    /** 悬停 tooltip：名字、分类、效果、前置、费用、状态。 */
    private List<Component> tooltipOf(SaisenProjects.Project project) {
        SaisenProjects.Entry entry = entries.get(project.id());
        SaisenProjects.State state = entry == null ? SaisenProjects.State.NO_MONEY : entry.state();
        int price = entry == null ? project.price() : entry.price();
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(project.nameKey()));
        lines.add(Component.translatable(project.categoryKey()).withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal(""));
        for (String line : Component.translatable(project.descKey()).getString().split("\\n", -1)) {
            if (!line.isEmpty()) {
                lines.add(Component.literal(line).withStyle(ChatFormatting.WHITE));
            }
        }
        lines.add(Component.literal(""));
        Component required = project.requires().isEmpty()
                ? Component.translatable("gui.fast.saisen.tooltip.prerequisite_none").withStyle(ChatFormatting.WHITE)
                : Component.translatable(SaisenProjects.of(project.requires()).nameKey())
                        .withStyle(ChatFormatting.WHITE);
        lines.add(Component.translatable("gui.fast.saisen.tooltip.prerequisite", required)
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("gui.fast.saisen.tooltip.cost",
                        Component.literal(String.valueOf(price)).withStyle(ChatFormatting.YELLOW))
                .withStyle(ChatFormatting.GRAY));
        Component stateText = switch (state) {
            case OWNED -> Component.translatable("gui.fast.saisen.status.owned").withStyle(ChatFormatting.GREEN);
            case BUYABLE -> Component.translatable("gui.fast.saisen.status.buyable").withStyle(ChatFormatting.WHITE);
            case COOLDOWN -> Component.translatable("gui.fast.saisen.status.cooldown").withStyle(ChatFormatting.GRAY);
            case LOCKED -> Component.translatable("gui.fast.saisen.status.locked").withStyle(ChatFormatting.DARK_GRAY);
            default -> Component.translatable("gui.fast.saisen.status.no_money").withStyle(ChatFormatting.RED);
        };
        lines.add(Component.translatable("gui.fast.saisen.tooltip.status", stateText)
                .withStyle(ChatFormatting.GRAY));
        if (state == SaisenProjects.State.OWNED) {
            lines.add(Component.translatable("gui.fast.saisen.tooltip.owned_note")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        return lines;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (inside(mouseX, mouseY, closeX(), closeY(), 14, 14)) {
                onClose();
                return true;
            }
            int tab = tabAt(mouseX, mouseY);
            if (tab >= 0) {
                category = categories.get(tab);
                return true;
            }
            int row = rowAt(mouseX, mouseY);
            if (row >= 0) {
                SaisenProjects.Project project = visible().get(row);
                SaisenProjects.Entry entry = entries.get(project.id());
                if (entry != null && entry.state() == SaisenProjects.State.BUYABLE) {
                    PawnshopNetwork.channel.sendToServer(new PacketBuySaisen(project.id()));
                }
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
