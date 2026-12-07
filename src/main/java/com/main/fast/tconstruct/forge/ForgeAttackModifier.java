package com.main.fast.tconstruct.forge;

import slimeknights.tconstruct.library.modifiers.Modifier;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.build.ToolStatsModifierHook;
import slimeknights.tconstruct.library.module.ModuleHookMap;
import slimeknights.tconstruct.library.tools.nbt.IToolContext;
import slimeknights.tconstruct.library.tools.stat.ModifierStatsBuilder;
import slimeknights.tconstruct.library.tools.stat.ToolStats;

import java.util.Map;

/**
 * 「锻造淬炼」词条：把材料词条里的成型加成（{@code 成型后 +?近战} / {@code +?% 近战}）
 * 直接算进武器自己的 {@code attack_damage}。
 *
 * <p>和 {@link ForgeLevelModifier} 走同一条路 —— flat 加算，不进乘池、不经过伤害事件。
 * 加成来源不写在 NBT 上，而是每次重建 stats 时按材质表重算，这样改材料数值不用重做胚。</p>
 *
 * <p>数值全是负面（三阶段材料的代价），所以基本是负数：攻击力会真的掉下来。</p>
 */
public class ForgeAttackModifier extends Modifier implements ToolStatsModifierHook {

    public ForgeAttackModifier() {
        super();
    }

    @Override
    protected void registerHooks(ModuleHookMap.Builder hookBuilder) {
        super.registerHooks(hookBuilder);
        hookBuilder.addHook(this, ModifierHooks.TOOL_STATS);
    }

    @Override
    public void addToolStats(IToolContext context, ModifierEntry modifier, ModifierStatsBuilder builder) {
        Map<ForgePerk, Float> perks = Forge.marksOf(context.getMaterials());
        float flat = perks.getOrDefault(ForgePerk.formedAttackFlat, 0.0F);
        float percent = perks.getOrDefault(ForgePerk.formedAttackPercent, 0.0F) / 100.0F;
        if (flat == 0.0F && percent == 0.0F) {
            return;
        }
        // 两个都落匠魂官方的池：固定值进 add，百分比进 percent
        // 最终 (base + add) × (1 + Σpercent) × multiply，只影响工具这条 attack_damage
        if (flat != 0.0F) {
            ToolStats.ATTACK_DAMAGE.add(builder, flat);
        }
        if (percent != 0.0F) {
            ToolStats.ATTACK_DAMAGE.percent(builder, percent);
        }
    }
}
