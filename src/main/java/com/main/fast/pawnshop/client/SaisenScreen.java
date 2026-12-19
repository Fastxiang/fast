package com.main.fast.pawnshop.client;

import com.main.fast.pawnshop.network.PacketBuySaisen;
import com.main.fast.pawnshop.network.PawnshopNetwork;
import com.main.fast.pawnshop.saisen.SaisenProjects;
import com.mojang.blaze3d.systems.RenderSystem;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 灵梦的赛钱箱界面：项目按前置关系排成一条条线路 ——
 * <b>节点只有图标 + 价格</b>（标题、分类、说明全在 tooltip 里，不在格子上重复），
 * 有前置的项目摆在前置右边、中间画一条线连起来；
 * 前置没解锁的节点整体灰掉，但鼠标悬停照样弹 tooltip。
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

    /** 节点：图标在左、价格在右，一格只放这两样。 */
    private static final int nodeWidth = 76;
    private static final int nodeHeight = 24;
    private static final int columnGap = 26;
    private static final int rowGap = 6;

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
    private static final int lockedTextColor = 0xFF6B6B78;
    private static final int priceColor = 0xFFFFFFFF;
    private static final int priceBadColor = 0xFFD98A8A;
    private static final int ownedColor = 0xFF7FD0A8;
    private static final int nodeFill = 0xFF1E1F2C;
    private static final int nodeHoverFill = 0xFF2A2C3C;
    private static final int nodeBorder = 0xFF3E4657;
    private static final int nodeHoverBorder = 0xFF6A7488;
    private static final int nodeLockedBorder = 0xFF34363F;
    private static final int linkIdle = 0xFF3E4350;
    private static final int tabFill = 0xFF1B1C28;
    private static final int tabActive = 0xFFF1E1A4;
    private static final int tabText = 0xFF9C9BAB;
    private static final int tabTextActive = 0xFF26241A;

    /** 一个节点在网格里的位置（列 = 前置深度，行 = 同列序号）。 */
    private record Node(SaisenProjects.Project project, int depth, int row) {
    }

    private final Map<String, SaisenProjects.Entry> entries = new LinkedHashMap<>();
    private final int wallet;
    private final List<String> categories = new ArrayList<>();
    private final List<Node> nodes = new ArrayList<>();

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
        listY = top + headerHeight + tabHeight + 10;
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

    private int priceOf(SaisenProjects.Project project) {
        SaisenProjects.Entry entry = entries.get(project.id());
        return entry == null ? project.price() : entry.price();
    }

    private SaisenProjects.State stateOf(SaisenProjects.Project project) {
        SaisenProjects.Entry entry = entries.get(project.id());
        return entry == null ? SaisenProjects.State.NO_MONEY : entry.state();
    }

    /** 前置链长度；前置在别的分栏就当作没有前置。 */
    private int depthOf(SaisenProjects.Project project, int guard) {
        if (project.requires().isEmpty() || guard > 8) {
            return 0;
        }
        SaisenProjects.Project parent = SaisenProjects.of(project.requires());
        if (parent == null || !parent.categoryKey().equals(project.categoryKey())) {
            return 0;
        }
        return depthOf(parent, guard + 1) + 1;
    }

    /** 按前置关系排格子：子节点尽量和前置同一行。 */
    private void layout() {
        nodes.clear();
        Map<String, Node> byId = new HashMap<>();
        Map<Integer, Set<Integer>> occupied = new HashMap<>();
        Map<Integer, Integer> nextRow = new HashMap<>();

        for (SaisenProjects.Project project : visible()) {
            int depth = depthOf(project, 0);
            Set<Integer> taken = occupied.computeIfAbsent(depth, key -> new HashSet<>());
            Node parent = project.requires().isEmpty() ? null : byId.get(project.requires());

            int row;
            if (parent != null && !taken.contains(parent.row())) {
                row = parent.row();
            } else {
                row = nextRow.getOrDefault(depth, 0);
                while (taken.contains(row)) {
                    row++;
                }
                nextRow.put(depth, row + 1);
            }
            taken.add(row);

            Node node = new Node(project, depth, row);
            nodes.add(node);
            byId.put(project.id(), node);
        }
    }

    private int nodeX(Node node) {
        return listX + node.depth() * (nodeWidth + columnGap);
    }

    private int nodeY(Node node) {
        return listY + node.row() * (nodeHeight + rowGap);
    }

    private Node nodeAt(double mouseX, double mouseY) {
        for (Node node : nodes) {
            if (inside(mouseX, mouseY, nodeX(node), nodeY(node), nodeWidth, nodeHeight)) {
                return node;
            }
        }
        return null;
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

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        layout();
        drawPanel(graphics);
        drawHeader(graphics, mouseX, mouseY);
        drawTabs(graphics, mouseX, mouseY);
        drawRoutes(graphics, mouseX, mouseY);
        drawFooter(graphics);

        // 悬停：灰掉的节点也能看详细效果
        Node hovered = nodeAt(mouseX, mouseY);
        if (hovered != null) {
            graphics.renderComponentTooltip(font, tooltipOf(hovered.project()), mouseX, mouseY);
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
                    active ? tabActive : (i == hovered ? nodeHoverFill : tabFill));
            graphics.drawString(font, label, x + 6, y + 5,
                    active ? tabTextActive : tabText, false);
        }
    }

    /** 画节点与线路：先连线（在节点下面），再画节点。 */
    private void drawRoutes(GuiGraphics graphics, int mouseX, int mouseY) {
        Node hovered = nodeAt(mouseX, mouseY);

        graphics.enableScissor(listX, listY - 2, listX + listWidth, top + panelHeightActual - 22);

        // 1) 线路：前置右边 -> 后置左边
        Map<String, Node> byId = new HashMap<>();
        for (Node node : nodes) {
            byId.put(node.project().id(), node);
        }
        for (Node node : nodes) {
            if (node.project().requires().isEmpty()) {
                continue;
            }
            Node parent = byId.get(node.project().requires());
            if (parent == null) {
                continue;
            }
            boolean unlocked = stateOf(parent.project()) == SaisenProjects.State.OWNED;
            drawLink(graphics, parent, node,
                    unlocked ? ownedColor : linkIdle);
        }

        // 2) 节点
        for (Node node : nodes) {
            drawNode(graphics, node, node == hovered);
        }

        graphics.disableScissor();
    }

    private void drawLink(GuiGraphics graphics, Node parent, Node child, int color) {
        int fromX = nodeX(parent) + nodeWidth;
        int fromY = nodeY(parent) + nodeHeight / 2;
        int toX = nodeX(child);
        int toY = nodeY(child) + nodeHeight / 2;
        int midX = (fromX + toX) / 2;

        if (fromY == toY) {
            graphics.fill(fromX, fromY, toX, fromY + 1, color);
            return;
        }
        graphics.fill(fromX, fromY, midX + 1, fromY + 1, color);
        graphics.fill(midX, Math.min(fromY, toY), midX + 1, Math.max(fromY, toY) + 1, color);
        graphics.fill(midX, toY, toX, toY + 1, color);
    }

    private void drawNode(GuiGraphics graphics, Node node, boolean hovered) {
        SaisenProjects.Project project = node.project();
        SaisenProjects.State state = stateOf(project);
        boolean locked = state == SaisenProjects.State.LOCKED;
        boolean owned = state == SaisenProjects.State.OWNED;

        int x = nodeX(node);
        int y = nodeY(node);

        graphics.fill(x, y, x + nodeWidth, y + nodeHeight, hovered ? nodeHoverFill : nodeFill);
        int border = owned ? ownedColor
                : locked ? nodeLockedBorder
                : (hovered ? nodeHoverBorder : nodeBorder);
        graphics.fill(x, y, x + nodeWidth, y + 1, border);
        graphics.fill(x, y + nodeHeight - 1, x + nodeWidth, y + nodeHeight, border);
        graphics.fill(x, y, x + 1, y + nodeHeight, border);
        graphics.fill(x + nodeWidth - 1, y, x + nodeWidth, y + nodeHeight, border);

        ItemStack icon = iconOf(project);
        if (!icon.isEmpty()) {
            if (locked) {
                RenderSystem.setShaderColor(0.35F, 0.35F, 0.4F, 1.0F);
            }
            graphics.renderItem(icon, x + 5, y + (nodeHeight - 16) / 2);
            if (locked) {
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            }
        }

        // 格子上只放价格 / 状态，标题与说明都在 tooltip 里
        Component label;
        int color;
        switch (state) {
            case OWNED -> {
                label = Component.translatable("gui.fast.saisen.status.owned");
                color = ownedColor;
            }
            case COOLDOWN -> {
                label = Component.translatable("gui.fast.saisen.status.cooldown");
                color = mutedColor;
            }
            case LOCKED -> {
                label = Component.translatable("gui.fast.saisen.status.locked");
                color = lockedTextColor;
            }
            case BUYABLE -> {
                label = Component.literal(String.valueOf(priceOf(project)));
                color = priceColor;
            }
            default -> {
                label = Component.literal(String.valueOf(priceOf(project)));
                color = priceBadColor;
            }
        }
        graphics.drawString(font, label, x + 25, y + (nodeHeight - 8) / 2, color, false);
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
            Node node = nodeAt(mouseX, mouseY);
            if (node != null) {
                SaisenProjects.Entry entry = entries.get(node.project().id());
                if (entry != null && entry.state() == SaisenProjects.State.BUYABLE) {
                    PawnshopNetwork.channel.sendToServer(new PacketBuySaisen(node.project().id()));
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
