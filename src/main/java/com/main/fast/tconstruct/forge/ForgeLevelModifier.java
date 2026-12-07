package com.main.fast.tconstruct.forge;

import com.main.fast.Fast;
import net.minecraft.resources.ResourceLocation;
import slimeknights.tconstruct.library.modifiers.Modifier;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.modifiers.ModifierManager;
import slimeknights.tconstruct.library.modifiers.hook.build.ToolStatsModifierHook;
import slimeknights.tconstruct.library.module.ModuleHookMap;
import slimeknights.tconstruct.library.tools.nbt.IToolContext;
import slimeknights.tconstruct.library.tools.stat.ModifierStatsBuilder;
import slimeknights.tconstruct.library.tools.stat.ToolStats;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 「锻造等级」词条：把等级换成武器自身的攻击力，加算。
 *
 * <p>每级给 {@code tconstruct:attack_damage} 加上 <b>武器当前攻击力的 5%</b>，
 * 用 {@code ToolStats.add}（等价于属性面板上的 flat 加值），
 * 既不进 {@code multiply} 乘池，也不经过伤害事件 —— 所以面板会真的变高，
 * 但不会像「增伤 5%」那样把暴击、附魔、抗性这些一起乘进去。</p>
 *
 * <p>基数取 {@code builder.getStat(ATTACK_DAMAGE)}，也就是材料本身贡献的那份攻击力；
 * 取不到（护甲这类没有攻击 stat 的工具）就什么都不做。</p>
 *
 * <p>显示（{@code 锻造等级 +N}）由数据侧的 {@code fast:forge_level} 提供，
 * 这里只管数值。</p>
 */
public class ForgeLevelModifier extends Modifier implements ToolStatsModifierHook {

    public ForgeLevelModifier() {
        super();
    }

    @Override
    protected void registerHooks(ModuleHookMap.Builder hookBuilder) {
        super.registerHooks(hookBuilder);
        hookBuilder.addHook(this, ModifierHooks.TOOL_STATS);
    }

    @Override
    public void addToolStats(IToolContext context, ModifierEntry modifier, ModifierStatsBuilder builder) {
        int level = modifier.getLevel();
        if (level <= 0) {
            return;
        }
        Float base = builder.getStat(ToolStats.ATTACK_DAMAGE);
        if (base == null || base <= 0.0F) {
            return;
        }
        // 走匠魂自己的 percent 池：最终 (base + add) × (1 + Σpercent) × multiply，
        // 只作用在工具这条 attack_damage 上，不进伤害事件。
        // 50 攻 13 级 → 50 × (1 + 0.65) = 82.5
        ToolStats.ATTACK_DAMAGE.percent(builder, 0.05D * level);
    }

    /** 注册到匠魂的 modifier 表里；数据侧的同名 json 继续负责显示。 */
    @Mod.EventBusSubscriber(modid = Fast.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {

        private static final ModifierId forgeLevelId = new ModifierId(new ResourceLocation("fast", "forge_level"));
        private static final ModifierId forgeAttackId = new ModifierId(new ResourceLocation("fast", "forge_attack"));

        @SubscribeEvent
        public static void register(ModifierManager.ModifierRegistrationEvent event) {
            event.registerStatic(forgeLevelId, new ForgeLevelModifier());
            event.registerStatic(forgeAttackId, new ForgeAttackModifier());
        }

        private Registration() {
        }
    }
}
