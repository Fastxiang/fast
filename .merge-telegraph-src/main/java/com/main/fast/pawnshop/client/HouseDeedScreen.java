package com.main.fast.pawnshop.client;

import com.main.fast.pawnshop.network.PacketConfirmHouseDeed;
import com.main.fast.pawnshop.network.PawnshopNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 房契结算页面。
 *
 * <p>把「交付房东的钱 ÷ 2 + 额外星银的 5%」算给玩家看，确认后交割并重置维度。</p>
 */
@OnlyIn(Dist.CLIENT)
public class HouseDeedScreen extends Screen {

    private static final int buttonWidth = 120;
    private static final int buttonHeight = 20;

    private final int paid;
    private final int extra;
    private final int extraCut;
    private final int total;

    public HouseDeedScreen(int paid, int extra, int extraCut, int total) {
        super(Component.translatable("gui.fast.house_deed.title"));
        this.paid = paid;
        this.extra = extra;
        this.extraCut = extraCut;
        this.total = total;
    }

    public static void open(int paid, int extra, int extraCut, int total) {
        Minecraft.getInstance().setScreen(new HouseDeedScreen(paid, extra, extraCut, total));
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int top = this.height / 2 + 40;
        addRenderableWidget(Button.builder(Component.translatable("gui.fast.house_deed.confirm"),
                        button -> confirm())
                .bounds(centerX - buttonWidth - 4, top, buttonWidth, buttonHeight)
                .build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(centerX + 4, top, buttonWidth, buttonHeight)
                .build());
    }

    private void confirm() {
        PawnshopNetwork.channel.sendToServer(new PacketConfirmHouseDeed());
        onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);

        int centerX = this.width / 2;
        int y = this.height / 2 - 96;
        graphics.drawCenteredString(this.font, this.title, centerX, y, 0xFFFFFFFF);

        y += 24;
        graphics.drawCenteredString(this.font,
                Component.translatable("gui.fast.house_deed.paid", paid), centerX, y, 0xFFB9B8C6);
        y += 14;
        graphics.drawCenteredString(this.font,
                Component.translatable("gui.fast.house_deed.half", paid / 2), centerX, y, 0xFFB9B8C6);
        y += 14;
        graphics.drawCenteredString(this.font,
                Component.translatable("gui.fast.house_deed.extra", extra), centerX, y, 0xFFB9B8C6);
        y += 14;
        graphics.drawCenteredString(this.font,
                Component.translatable("gui.fast.house_deed.extra5", extraCut), centerX, y, 0xFFB9B8C6);

        y += 20;
        graphics.drawCenteredString(this.font,
                Component.translatable("gui.fast.house_deed.total", total), centerX, y, 0xFFFFD37A);

        y += 24;
        graphics.drawCenteredString(this.font,
                Component.translatable("gui.fast.house_deed.warning"), centerX, y, 0xFFFF6B6B);
    }

    @Override
    public void renderBackground(GuiGraphics graphics) {
        graphics.fill(0, 0, this.width, this.height, 0xA0101018);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft != null && minecraft.options.keyInventory.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
