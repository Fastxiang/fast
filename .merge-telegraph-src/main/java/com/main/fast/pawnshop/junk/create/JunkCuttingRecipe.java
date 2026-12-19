package com.main.fast.pawnshop.junk.create;

import com.simibubi.create.content.kinetics.saw.CuttingRecipe;
import com.simibubi.create.content.processing.recipe.ProcessingOutput;
import com.simibubi.create.content.processing.recipe.ProcessingRecipeBuilder.ProcessingRecipeParams;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.items.wrapper.RecipeWrapper;

import java.util.List;

/**
 * 旧货动力锯原型配方：类型挂在 Create 的 {@code CuttingRecipe} 家族上，
 * 每次切割时调 {@link JunkMechanicalRoll} 走 machine 池。
 */
public class JunkCuttingRecipe extends CuttingRecipe {

    public JunkCuttingRecipe(ProcessingRecipeParams params) {
        super(params);
    }

    @Override
    public boolean matches(RecipeWrapper wrapper, Level level) {
        boolean matched = super.matches(wrapper, level);
        if (matched) {
            JunkCreateBridge.accept(level, wrapper.getItem(0));
        }
        return matched;
    }

    @Override
    public List<ProcessingOutput> getRollableResults() {
        // JEI 里显示 machine 池的真实可能产物（估算概率），实际抽取仍走 rollResults
        List<ProcessingOutput> display = JunkMechanicalRoll.displayResults(this, "cutting");
        return display.isEmpty() ? super.getRollableResults() : display;
    }

    @Override
    public List<ItemStack> rollResults(List<ProcessingOutput> outputs) {
        List<ItemStack> rolled = JunkMechanicalRoll.roll(this, "cutting");
        return rolled != null ? rolled : JunkMechanicalRoll.stripDisplay(super.rollResults(outputs));
    }
}
