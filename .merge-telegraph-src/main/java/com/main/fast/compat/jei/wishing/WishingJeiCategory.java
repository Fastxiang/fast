package com.main.fast.compat.jei.wishing;

import com.main.fast.compat.jei.FastJeiCardBackground;
import com.main.fast.compat.jei.FastJeiText;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * JEI 分类「许愿池 · 副本钥匙」。
 *
 * <p>只讲清楚许愿池真正在做的事：投通关凭证进去 → 第 1 次解锁购买权限、第 100 次给无限钥匙。
 * 原来许愿泉自带的分类里，这些键的配方原料和产物都是同一个通关凭证（纯钩子配方），
 * 看着就是「自己换自己」，说明不了任何机制。</p>
 */
public class WishingJeiCategory implements IRecipeCategory<WishingJeiRecipe> {

    public static final RecipeType<WishingJeiRecipe> TYPE =
            RecipeType.create("fast", "wishing_fountain", WishingJeiRecipe.class);

    private static final Component TITLE =
            Component.translatableWithFallback("jei.fast.wishing.title", "许愿池 · 副本钥匙");

    private static final Component LABEL =
            Component.translatableWithFallback("jei.fast.wishing.label", "许愿");

    private static final int WIDTH = 184;
    private static final int HEIGHT = 126;
    private static final int PAD = 5;
    private static final int SLOT = 18;
    private static final int ARROW_WIDTH = 22;

    private static final int INPUT_X = PAD;
    private static final int ARROW_X = INPUT_X + SLOT + 3;
    private static final int OUTPUT_X = ARROW_X + ARROW_WIDTH + 3;
    private static final int SLOT_Y = 16;

    private static final int TEXT_X = OUTPUT_X + SLOT + 5;
    private static final int TEXT_WIDTH = WIDTH - TEXT_X - PAD;

    private static final int LABEL_Y = 4;
    private static final int NAME_Y = 16;
    private static final int HINT_Y = 26;
    private static final int DIVIDER_Y = 37;

    private static final int DESC_TOP = 43;
    private static final int DESC_X = 6;
    private static final int DESC_WIDTH = WIDTH - DESC_X * 2;
    private static final int LINE_HEIGHT = 10;
    private static final int MAX_LINES = (HEIGHT - DESC_TOP - PAD) / LINE_HEIGHT;

    private static final int COLOR_LABEL = 0xFF707070;
    private static final int COLOR_NAME = 0xFF202020;
    private static final int COLOR_HINT = 0xFF2E5FA3;
    private static final int COLOR_DESC = 0xFF333333;

    private final IDrawable background;
    private final IDrawable icon;
    private final IDrawable arrow;

    public WishingJeiCategory(IGuiHelper helper) {
        this.background = new FastJeiCardBackground(WIDTH, HEIGHT, DIVIDER_Y);
        this.icon = helper.createDrawableItemLike(Items.HEART_OF_THE_SEA);
        this.arrow = helper.getRecipeArrow();
    }

    @Override
    public @NotNull RecipeType<WishingJeiRecipe> getRecipeType() {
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
    public void setRecipe(@NotNull IRecipeLayoutBuilder builder, @NotNull WishingJeiRecipe recipe,
                          @NotNull IFocusGroup focuses) {

        ItemStack pass = recipe.getPass();
        ItemStack result = recipe.getResult();

        builder.addSlot(RecipeIngredientRole.INPUT, INPUT_X, SLOT_Y).addItemStack(pass);
        builder.addSlot(RecipeIngredientRole.OUTPUT, OUTPUT_X, SLOT_Y).addItemStack(result);

        // 通关凭证：右键(用途)看可见输入槽，左键(来源)靠这份隐藏产出
        builder.addInvisibleIngredients(RecipeIngredientRole.OUTPUT).addItemStack(pass);

        // 无限钥匙：可见产出已经能被左键查到，右键要它当原料才翻得到
        builder.addInvisibleIngredients(RecipeIngredientRole.INPUT).addItemStack(result);

        // 普通钥匙不参与实际配方，但左右键都要能找到这一条
        ItemStack key = recipe.getKey();
        if (!ItemStack.isSameItemSameTags(key, result)) {
            builder.addInvisibleIngredients(RecipeIngredientRole.INPUT).addItemStack(key);
            builder.addInvisibleIngredients(RecipeIngredientRole.OUTPUT).addItemStack(key);
        }
    }

    @Override
    public void draw(@NotNull WishingJeiRecipe recipe, @NotNull IRecipeSlotsView recipeSlotsView,
                     @NotNull GuiGraphics graphics, double mouseX, double mouseY) {

        Font font = Minecraft.getInstance().font;

        arrow.draw(graphics, ARROW_X, SLOT_Y + (SLOT - arrow.getHeight()) / 2);

        graphics.drawString(font, LABEL.getString(), PAD, LABEL_Y, COLOR_LABEL, false);

        graphics.drawString(font,
                FastJeiText.ellipsize(font, recipe.getResult().getHoverName().getString(), TEXT_WIDTH),
                TEXT_X, NAME_Y, COLOR_NAME, false);

        graphics.drawString(font,
                FastJeiText.ellipsize(font, recipe.getHint().getString(), TEXT_WIDTH),
                TEXT_X, HINT_Y, COLOR_HINT, false);

        List<String> lines = wrap(recipe);
        int count = Math.min(lines.size(), MAX_LINES);
        for (int i = 0; i < count; i++) {
            String line = lines.get(i);
            if (i == count - 1 && lines.size() > MAX_LINES) {
                line = FastJeiText.ellipsize(font, line + "…", DESC_WIDTH);
            }
            graphics.drawString(font, line, DESC_X, DESC_TOP + i * LINE_HEIGHT, COLOR_DESC, false);
        }
    }

    @Override
    public void getTooltip(@NotNull ITooltipBuilder tooltip, @NotNull WishingJeiRecipe recipe,
                           @NotNull IRecipeSlotsView recipeSlotsView, double mouseX, double mouseY) {

        IRecipeCategory.super.getTooltip(tooltip, recipe, recipeSlotsView, mouseX, mouseY);

        // 描述被截断时，鼠标停在描述区给完整内容
        if (mouseY < DESC_TOP - 2) {
            return;
        }

        List<String> lines = wrap(recipe);
        if (lines.size() > MAX_LINES) {
            for (String line : lines) {
                tooltip.add(Component.literal(line));
            }
        }
    }

    private static List<String> wrap(WishingJeiRecipe recipe) {
        return FastJeiText.wrap(Minecraft.getInstance().font, join(recipe), DESC_WIDTH);
    }

    private static String join(WishingJeiRecipe recipe) {
        StringBuilder sb = new StringBuilder();
        for (Component line : recipe.getDescription()) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(line.getString());
        }
        return sb.toString();
    }
}
