package com.main.fast.pawnshop.junk.create;

import com.simibubi.create.content.kinetics.fan.processing.SplashingRecipe;
import com.simibubi.create.content.processing.recipe.ProcessingOutput;
import com.simibubi.create.content.processing.recipe.ProcessingRecipeBuilder.ProcessingRecipeParams;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * 旧货水洗原型配方：类型挂在 Create 的 {@code SplashingRecipe} 家族上，
 * 产物不取 JSON 里的静态列表，而是在每次加工时调 {@link JunkMechanicalRoll} 走 machine 池。
 */
public class JunkSplashingRecipe extends SplashingRecipe {

    public JunkSplashingRecipe(ProcessingRecipeParams params) {
        super(params);
    }

    @Override
    public boolean matches(SplashingWrapper wrapper, Level level) {
        boolean matched = super.matches(wrapper, level);
        if (matched) {
            JunkCreateBridge.accept(level, wrapper.getItem(0));
        }
        return matched;
    }

    @Override
    public List<ProcessingOutput> getRollableResults() {
        // JEI 里显示 machine 池的真实可能产物（估算概率），实际抽取仍走 rollResults
        List<ProcessingOutput> display = JunkMechanicalRoll.displayResults(this, "splashing");
        return display.isEmpty() ? super.getRollableResults() : display;
    }

    @Override
    public List<ItemStack> rollResults(List<ProcessingOutput> outputs) {
        List<ItemStack> rolled = JunkMechanicalRoll.roll(this, "splashing");
        return rolled != null ? rolled : JunkMechanicalRoll.stripDisplay(super.rollResults(outputs));
    }
}
