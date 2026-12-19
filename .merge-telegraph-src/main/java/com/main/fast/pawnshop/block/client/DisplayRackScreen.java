package com.main.fast.pawnshop.block.client;

import com.main.fast.pawnshop.block.DisplayRackMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 展示柜界面：面板用 ldlib 的 {@code bordered_background}，格子用 ldlib 的独立槽位贴图
 * {@code slot.png}（18×18）逐格画 —— 槽位位置完全由 {@link DisplayRackMenu} 决定，
 * 结构多大都不会和背景错位。
 */
@OnlyIn(Dist.CLIENT)
public class DisplayRackScreen extends AbstractContainerScreen<DisplayRackMenu> {

    private static final ResourceLocation SLOT = new ResourceLocation("ldlib", "textures/gui/slot.png");
    private static final ResourceLocation PANEL = new ResourceLocation("ldlib", "textures/gui/bordered_background.png");

    public DisplayRackScreen(DisplayRackMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = DisplayRackMenu.imageWidth;
        this.imageHeight = menu.bagTop() + 3 * DisplayRackMenu.cell + 4 + DisplayRackMenu.cell + 6;
        this.inventoryLabelY = menu.bagTop() - 12;
        this.titleLabelX = 8;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        // 九宫格拉伸，四边 4 像素边框不会被拉变形
        graphics.blitNineSliced(PANEL, leftPos, topPos, imageWidth, imageHeight, 4, 195, 136, 0, 0);
        for (Slot slot : menu.slots) {
            graphics.blit(SLOT, leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18, 0, 0, 18, 18, 18, 18);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }
}
