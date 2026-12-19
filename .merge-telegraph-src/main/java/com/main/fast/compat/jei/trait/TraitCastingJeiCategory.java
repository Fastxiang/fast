package com.main.fast.compat.jei.trait;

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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * JEI 分类「匠魂浇筑 · 特性刻印」。
 *
 * <p>按装备部位分 5 条，讲清楚浇筑台把装备转成特性刻印这件事：
 * 装备当铸模（会被消耗）→ 浇 360mb 溶解奥术 → 产出该部位的刻印，刻印随机带 1 个原装备的特性。</p>
 */
public class TraitCastingJeiCategory implements IRecipeCategory<TraitCastingJeiRecipe> {

    public static final RecipeType<TraitCastingJeiRecipe> TYPE =
            RecipeType.create("fast", "trait_casting", TraitCastingJeiRecipe.class);

    private static final Component TITLE =
            Component.translatableWithFallback("jei.fast.trait.title", "匠魂浇筑 · 特性刻印");

    private static final Component LABEL =
            Component.translatableWithFallback("jei.fast.trait.label", "浇筑转化");

    private static final Component HINT =
            Component.translatableWithFallback("jei.fast.trait.hint", "随机继承 1 个特性");

    private static final Component FLUID_NAME =
            Component.translatableWithFallback("fluid.fast.molten_arcane", "溶解奥术");

    private static final int WIDTH = 184;
    private static final int HEIGHT = 132;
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

    private static final int FLUID_Y = 42;
    private static final int FLUID_TEXT_X = PAD + SLOT + 4;
    private static final int FLUID_TEXT_Y = 46;

    private static final int DESC_TOP = 64;
    private static final int DESC_X = 6;
    private static final int DESC_WIDTH = WIDTH - DESC_X * 2;
    private static final int LINE_HEIGHT = 10;
    private static final int MAX_LINES = (HEIGHT - DESC_TOP - PAD) / LINE_HEIGHT;

    private static final int COLOR_LABEL = 0xFF707070;
    private static final int COLOR_NAME = 0xFF202020;
    private static final int COLOR_HINT = 0xFF2E5FA3;
    private static final int COLOR_FLUID = 0xFF555555;
    private static final int COLOR_DESC = 0xFF333333;

    private final IDrawable background;
    private final IDrawable icon;
    private final IDrawable arrow;

    public TraitCastingJeiCategory(IGuiHelper helper) {
        this.background = new FastJeiCardBackground(WIDTH, HEIGHT, DIVIDER_Y);
        this.icon = helper.createDrawableItemLike(castingTableIcon());
        this.arrow = helper.getRecipeArrow();
    }

    /** 浇筑台作为分类图标；物品被删了也不至于让 JEI 崩 */
    private static Item castingTableIcon() {
        Item item = BuiltInRegistries.ITEM.get(new ResourceLocation("tconstruct", "casting_table"));
        return item == Items.AIR ? Items.IRON_INGOT : item;
    }

    @Override
    public @NotNull RecipeType<TraitCastingJeiRecipe> getRecipeType() {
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
    public void setRecipe(@NotNull IRecipeLayoutBuilder builder, @NotNull TraitCastingJeiRecipe recipe,
                          @NotNull IFocusGroup focuses) {

        builder.addSlot(RecipeIngredientRole.INPUT, INPUT_X, SLOT_Y).addIngredients(recipe.getCast());
        builder.addSlot(RecipeIngredientRole.OUTPUT, OUTPUT_X, SLOT_Y).addItemStack(recipe.getResult());

        Fluid fluid = TraitCastingJeiRecipe.castingFluid();
        if (fluid != null) {
            int amount = TraitCastingJeiRecipe.fluidAmount();
            builder.addSlot(RecipeIngredientRole.INPUT, PAD, FLUID_Y)
                    .setFluidRenderer(amount, true, 16, 16)
                    .addFluidStack(fluid, amount);
        }
    }

    @Override
    public void draw(@NotNull TraitCastingJeiRecipe recipe, @NotNull IRecipeSlotsView recipeSlotsView,
                     @NotNull GuiGraphics graphics, double mouseX, double mouseY) {

        Font font = Minecraft.getInstance().font;

        arrow.draw(graphics, ARROW_X, SLOT_Y + (SLOT - arrow.getHeight()) / 2);

        graphics.drawString(font, LABEL.getString(), PAD, LABEL_Y, COLOR_LABEL, false);

        graphics.drawString(font,
                FastJeiText.ellipsize(font, recipe.getResult().getHoverName().getString(), TEXT_WIDTH),
                TEXT_X, NAME_Y, COLOR_NAME, false);

        graphics.drawString(font,
                FastJeiText.ellipsize(font, HINT.getString(), TEXT_WIDTH),
                TEXT_X, HINT_Y, COLOR_HINT, false);

        if (TraitCastingJeiRecipe.castingFluid() != null) {
            String fluidLine = FLUID_NAME.getString() + " ×" + TraitCastingJeiRecipe.fluidAmount() + "mb";
            graphics.drawString(font,
                    FastJeiText.ellipsize(font, fluidLine, WIDTH - FLUID_TEXT_X - PAD),
                    FLUID_TEXT_X, FLUID_TEXT_Y, COLOR_FLUID, false);
        }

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
    public void getTooltip(@NotNull ITooltipBuilder tooltip, @NotNull TraitCastingJeiRecipe recipe,
                           @NotNull IRecipeSlotsView recipeSlotsView, double mouseX, double mouseY) {

        IRecipeCategory.super.getTooltip(tooltip, recipe, recipeSlotsView, mouseX, mouseY);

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

    private static List<String> wrap(TraitCastingJeiRecipe recipe) {
        return FastJeiText.wrap(Minecraft.getInstance().font, join(recipe), DESC_WIDTH);
    }

    private static String join(TraitCastingJeiRecipe recipe) {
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
