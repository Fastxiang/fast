package com.main.fast.compat.jei.junk;

import com.main.fast.compat.jei.FastJeiCardBackground;
import com.main.fast.registry.FastItems;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * JEI 分类「旧货处理台」：展示手动处理（手持旧货右键处理台）的可能产物。
 *
 * <p>产物、概率、数量范围全部来自 {@code junk_pools.json} 的 {@code manual} 路线；
 * 每个产物格悬浮时会提示「约 xx% 概率出现 / 数量范围」，底部再明确标注随机产出。</p>
 */
public class JunkJeiCategory implements IRecipeCategory<JunkJeiRecipe> {

    public static final RecipeType<JunkJeiRecipe> TYPE =
            RecipeType.create("fast", "junk_station", JunkJeiRecipe.class);

    private static final Component TITLE =
            Component.translatableWithFallback("jei.fast.junk.title", "旧货处理台");

    private static final int WIDTH = 176;
    private static final int HEIGHT = 146;
    private static final int SLOT = 18;

    private static final int INPUT_X = 5;
    private static final int INPUT_Y = 16;
    private static final int ARROW_X = 28;
    private static final int ARROW_Y = 17;

    private static final int OUTPUT_X = 54;
    private static final int OUTPUT_Y = 16;
    private static final int COLUMNS = 4;
    private static final int ROWS = 4;

    private static final int FOOTER_ONE_Y = 98;
    private static final int FOOTER_DRAWS_Y = 110;
    private static final int FOOTER_COND_Y = 122;
    private static final int FOOTER_RANDOM_Y = 134;

    private static final int COLOR_TEXT = 0xFF333333;
    private static final int COLOR_WATER = 0xFF2E5FA3;
    private static final int COLOR_DRY = 0xFF3A6B3A;
    private static final int COLOR_RANDOM = 0xFFB03A2E;

    private final IDrawable background;
    private final IDrawable icon;
    private final IDrawable arrow;

    public JunkJeiCategory(IGuiHelper helper) {
        this.background = new FastJeiCardBackground(WIDTH, HEIGHT, 92);
        this.icon = helper.createDrawableItemLike(FastItems.JUNK_STATION.get());
        this.arrow = helper.getRecipeArrow();
    }

    @Override
    public @NotNull RecipeType<JunkJeiRecipe> getRecipeType() {
        return TYPE;
    }

    @Override
    public @NotNull Component getTitle() {
        return TITLE;
    }

    @Override
    public @NotNull IDrawable getBackground() {
        return background;
    }

    @Override
    public @NotNull IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(@NotNull IRecipeLayoutBuilder builder, @NotNull JunkJeiRecipe recipe,
                          @NotNull IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, INPUT_X, INPUT_Y)
                .addItemStack(recipe.input());

        List<JunkJeiOutput> outputs = recipe.outputs();
        int col = 0;
        int row = 0;
        for (JunkJeiOutput output : outputs) {
            if (row >= ROWS) {
                break;
            }
            int percent = Math.round(output.chance() * 100.0F);
            ItemStack stack = output.stack();
            builder.addSlot(RecipeIngredientRole.OUTPUT,
                            OUTPUT_X + col * SLOT, OUTPUT_Y + row * SLOT)
                    .addItemStack(stack)
                    .addRichTooltipCallback((slotView, tooltip) -> {
                        tooltip.add(Component.translatableWithFallback(
                                        "jei.fast.junk.chance", "约 %s%% 概率出现", percent)
                                .withStyle(ChatFormatting.GOLD));
                        tooltip.add(Component.translatableWithFallback(
                                        "jei.fast.junk.count", "每次命中数量 %s~%s",
                                        output.countMin(), output.countMax())
                                .withStyle(ChatFormatting.GRAY));
                    });
            if (++col == COLUMNS) {
                col = 0;
                row++;
            }
        }
    }

    @Override
    public void draw(@NotNull JunkJeiRecipe recipe, @NotNull IRecipeSlotsView recipeSlotsView,
                     @NotNull GuiGraphics graphics, double mouseX, double mouseY) {
        Font font = Minecraft.getInstance().font;
        arrow.draw(graphics, ARROW_X, ARROW_Y);

        graphics.drawString(font,
                Component.translatableWithFallback("jei.fast.junk.one",
                        "每次处理 1 份旧货").getString(),
                INPUT_X, FOOTER_ONE_Y, COLOR_TEXT, false);

        graphics.drawString(font,
                Component.translatableWithFallback("jei.fast.junk.draws",
                        "随机抽取 %s~%s 次", recipe.drawMin(), recipe.drawMax()).getString(),
                INPUT_X, FOOTER_DRAWS_Y, COLOR_TEXT, false);

        Component condition = recipe.needsWater()
                ? Component.translatableWithFallback("jei.fast.junk.water", "清洗类：处理台 4 格内需要有水")
                : Component.translatableWithFallback("jei.fast.junk.dry", "拆解类：不需要水");
        graphics.drawString(font, condition.getString(), INPUT_X, FOOTER_COND_Y,
                recipe.needsWater() ? COLOR_WATER : COLOR_DRY, false);

        graphics.drawString(font,
                Component.translatableWithFallback("jei.fast.junk.random_line",
                        "产物为概率产出，悬浮查看概率").getString(),
                INPUT_X, FOOTER_RANDOM_Y, COLOR_RANDOM, false);
    }
}
