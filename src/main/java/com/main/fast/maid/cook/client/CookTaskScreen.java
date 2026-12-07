package com.main.fast.maid.cook.client;

import com.github.tartaricacid.touhoulittlemaid.client.gui.entity.maid.task.MaidTaskConfigGui;
import com.main.fast.maid.cook.CookRecipe;
import com.main.fast.maid.cook.CookTaskMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 厨师的工作页面。
 *
 * <p>沿用女仆原版的「任务配置页」骨架（左边女仆本体、右上角任务列表、底部背包都不动），
 * 只在右侧那块画布上盖一张面板：一格菜谱 + 两句说明，配色沿用当铺那套 ldlib 边框/槽位贴图。</p>
 */
@OnlyIn(Dist.CLIENT)
public class CookTaskScreen extends MaidTaskConfigGui<CookTaskMenu> {

    private static final ResourceLocation slotTexture = new ResourceLocation("ldlib", "textures/gui/slot.png");
    private static final ResourceLocation panelTexture = new ResourceLocation("ldlib", "textures/gui/bordered_background.png");

    /** 面板位置（相对界面左上角），和女仆原版任务页的可画区对齐。 */
    private static final int panelX = 80;
    private static final int panelY = 28;
    private static final int panelWidth = 168;
    private static final int panelHeight = 137;

    private static final int colorTitle = 0xFF333333;
    private static final int colorText = 0xFF555555;
    private static final int colorWarn = 0xFF9A5B13;

    public CookTaskScreen(CookTaskMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        super.renderBg(graphics, partialTick, mouseX, mouseY);
        int x = this.leftPos + panelX;
        int y = this.topPos + panelY;
        graphics.blitNineSliced(panelTexture, x, y, panelWidth, panelHeight, 4, 195, 136, 0, 0);
        int slotX = this.leftPos + CookTaskMenu.SLOT_X;
        int slotY = this.topPos + CookTaskMenu.SLOT_Y;
        graphics.blit(slotTexture, slotX - 1, slotY - 1, 18, 18, 0, 0, 18, 18, 18, 18);
    }

    @Override
    protected void renderAddition(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int x = this.leftPos + panelX + 8;
        int y = this.topPos + panelY + 8;
        graphics.drawString(this.font, Component.translatable("gui.fast.cook.title"), x, y, colorTitle, false);
        graphics.drawString(this.font, Component.translatable("gui.fast.cook.slot"), x, y + 14, colorText, false);

        int textX = this.leftPos + CookTaskMenu.SLOT_X + 22;
        int textY = this.topPos + CookTaskMenu.SLOT_Y + 5;
        graphics.drawString(this.font, Component.translatable("gui.fast.cook.hint"), textX, textY, colorText, false);
        graphics.drawString(this.font, Component.translatable("gui.fast.cook.tip1"), x, textY + 20, colorText, false);
        graphics.drawString(this.font, Component.translatable("gui.fast.cook.tip2"), x, textY + 32, colorText, false);

        ItemStack book = this.menu.recipeBook();
        ItemStack dish = CookRecipe.outputOf(book);
        if (dish.isEmpty()) {
            graphics.drawString(this.font, Component.translatable("gui.fast.cook.empty"), x, textY + 50, colorWarn, false);
            return;
        }
        graphics.drawString(this.font, Component.translatable("gui.fast.cook.dish", dish.getHoverName()),
                x, textY + 50, colorTitle, false);
    }
}
