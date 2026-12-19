package com.main.fast.pawnshop.client;

import com.main.fast.pawnshop.network.PacketGoOutChoice;
import com.main.fast.pawnshop.network.PawnshopNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * 「出门」选项界面。
 *
 * <p>只显示已经解锁的活动；池塘钓鱼要在赛钱箱买过「夜钓水塘」才会出现。</p>
 */
public class PawnshopGoOutScreen extends Screen {

    private static final int buttonWidth = 200;
    private static final int buttonHeight = 20;

    /** 是否已解锁池塘钓鱼。 */
    private final boolean pondUnlocked;

    public PawnshopGoOutScreen(boolean pondUnlocked) {
        super(Component.translatable("gui.fast.pawnshop.go_out.title"));
        this.pondUnlocked = pondUnlocked;
    }

    public static void open(boolean pondUnlocked) {
        Minecraft.getInstance().setScreen(new PawnshopGoOutScreen(pondUnlocked));
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int top = this.height / 2 - 10;
        if (pondUnlocked) {
            addRenderableWidget(Button.builder(Component.translatable("gui.fast.pawnshop.go_out.pond"),
                            button -> choosePond())
                    .bounds(centerX - buttonWidth / 2, top, buttonWidth, buttonHeight)
                    .build());
        }
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(centerX - buttonWidth / 2, top + buttonHeight + 8, buttonWidth, buttonHeight)
                .build());
    }

    private void choosePond() {
        PawnshopNetwork.channel.sendToServer(new PacketGoOutChoice(PacketGoOutChoice.pond));
        onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, this.height / 2 - 58, 0xFFFFFF);
        if (pondUnlocked) {
            graphics.drawCenteredString(this.font,
                    Component.translatable("gui.fast.pawnshop.go_out.hint"),
                    this.width / 2, this.height / 2 - 42, 0xFFB9B8C6);
        } else {
            graphics.drawCenteredString(this.font,
                    Component.translatable("gui.fast.pawnshop.go_out.pond_locked_hint"),
                    this.width / 2, this.height / 2 - 42, 0xFF8A8A96);
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics) {
        graphics.fill(0, 0, this.width, this.height, 0xA0101018);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // 默认背包键（E）关闭，和项目里其它自定义界面保持一致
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
