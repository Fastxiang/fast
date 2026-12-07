package com.main.fast.compat.jei;

import mezz.jei.api.gui.drawable.IDrawable;
import net.minecraft.client.gui.GuiGraphics;
import org.jetbrains.annotations.NotNull;

/**
 * JEI 信息卡片的通用底图：浅灰底 + 上白下灰的立体边 + 标题下的一道凹槽。
 *
 * <p>交给 {@code IRecipeCategory#getBackground()} 画，JEI 保证它在所有物品槽之下，
 * 所以永远不会压住槽位。</p>
 */
public final class FastJeiCardBackground implements IDrawable {

    private static final int PAD = 5;

    private final int width;
    private final int height;
    private final int dividerY;

    public FastJeiCardBackground(int width, int height, int dividerY) {
        this.width = width;
        this.height = height;
        this.dividerY = dividerY;
    }

    @Override
    public int getWidth() {
        return width;
    }

    @Override
    public int getHeight() {
        return height;
    }

    @Override
    public void draw(@NotNull GuiGraphics graphics, int x, int y) {
        graphics.fill(x, y, x + width, y + height, 0xFFC6C6C6);

        graphics.fill(x, y, x + width, y + 1, 0xFFFFFFFF);
        graphics.fill(x, y, x + 1, y + height, 0xFFFFFFFF);
        graphics.fill(x, y + height - 1, x + width, y + height, 0xFF555555);
        graphics.fill(x + width - 1, y, x + width, y + height, 0xFF555555);

        graphics.fill(x + PAD, y + dividerY, x + width - PAD, y + dividerY + 1, 0xFF8B8B8B);
        graphics.fill(x + PAD, y + dividerY + 1, x + width - PAD, y + dividerY + 2, 0xFFFFFFFF);
    }
}
