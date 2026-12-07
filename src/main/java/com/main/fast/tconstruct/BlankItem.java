package com.main.fast.tconstruct;

import com.main.fast.tconstruct.api.FastBlank;
import com.main.fast.tconstruct.forge.Forge;
import com.main.fast.tconstruct.forge.ForgePerk;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import slimeknights.tconstruct.library.materials.definition.MaterialId;
import slimeknights.tconstruct.library.materials.definition.MaterialVariant;
import slimeknights.tconstruct.library.tools.definition.module.material.ToolPartsHook;
import slimeknights.tconstruct.library.tools.nbt.MaterialNBT;
import slimeknights.tconstruct.library.tools.nbt.ToolStack;
import slimeknights.tconstruct.library.tools.part.IToolPart;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 胚：匠魂工匠台吐出来的、还没敲成型的工具。
 *
 * <p>tooltip 只写「怎么用」和「每块部件是哪条材料、这条材料会怎么影响锻造」；
 * 摆上铁砧之后的等级 / 入神 / 五档概率交给准星面板（{@code BlankForgeHud}）。</p>
 */
public class BlankItem extends Item {

    public BlankItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        ItemStack result = FastBlank.resultOf(stack);
        if (result.isEmpty()) {
            return Component.translatable("item.fast.blank");
        }
        MutableComponent name = Component.translatable("item.fast.blank.named", result.getHoverName());
        return withLevel(name, FastBlank.level(stack));
    }

    /** 名称后面挂「 +N」，和成品工具那边（mixin 到 Item#getName）保持同一写法。 */
    public static MutableComponent withLevel(MutableComponent name, int level) {
        if (level <= 0) {
            return name;
        }
        return name.append(Component.literal(" +" + level).withStyle(ChatFormatting.GOLD));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.fast.blank.how1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.fast.blank.how2").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.fast.blank.success").withStyle(ChatFormatting.GRAY));

        ItemStack result = FastBlank.resultOf(stack);
        ToolStack tool = result.isEmpty() ? null : ToolStack.from(result);
        if (tool == null) {
            tooltip.add(Component.translatable("tooltip.fast.blank.empty").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }

        tooltip.add(Component.translatable("tooltip.fast.blank.materials").withStyle(ChatFormatting.GOLD));

        List<IToolPart> parts = ToolPartsHook.parts(tool.getDefinition());
        MaterialNBT materials = tool.getMaterials();
        int count = Math.min(parts.size(), materials.size());
        for (int i = 0; i < count; i++) {
            Component partName = Component.translatable(parts.get(i).asItem().getDescriptionId())
                    .withStyle(ChatFormatting.WHITE);
            MaterialVariant material = materials.get(i);
            MutableComponent line = Component.empty()
                    .append(partName)
                    .append(Component.literal(" "))
                    .append(materialName(material));
            appendMarks(line, material.getId(), i == 0);
            tooltip.add(line);
        }
    }

    /** 把这条材料的锻造词条接在同一行后面。{@code primary} = 它是主部件（头/刃/甲片）。 */
    private static void appendMarks(MutableComponent line, MaterialId material, boolean primary) {
        Map<ForgePerk, Float> marks = Forge.marksOfMaterial(material, primary);
        if (marks.isEmpty()) {
            return;
        }
        for (Map.Entry<ForgePerk, Float> entry : marks.entrySet()) {
            line.append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY));
            line.append(describe(entry.getKey(), entry.getValue()));
        }
    }

    private static Component describe(ForgePerk perk, float value) {
        return switch (perk) {
            case strikeSpeed, breakRate, damageRate, holdRate, successRate, greatRate, formedAttackPercent ->
                    Component.translatable("tooltip.fast.perk." + perk.name(), signedPercent(value))
                            .withStyle(ChatFormatting.AQUA);
            case breakFlat, damageFlat, holdFlat, successFlat, greatFlat ->
                    Component.translatable("tooltip.fast.perk." + perk.name(), signed(Math.round(value)))
                            .withStyle(ChatFormatting.AQUA);
            case protect, insightPerStrike, insightRefund, formedAttackFlat ->
                    Component.translatable("tooltip.fast.perk." + perk.name(), signed(Math.round(value)))
                            .withStyle(ChatFormatting.AQUA);
            default -> Component.translatable("tooltip.fast.perk." + perk.name())
                    .withStyle(ChatFormatting.LIGHT_PURPLE);
        };
    }

    private static String signed(long value) {
        return (value >= 0 ? "+" : "") + value;
    }

    private static String signedPercent(float value) {
        return String.format(Locale.ROOT, "%s%.0f%%", value >= 0 ? "+" : "", value);
    }

    /** 材质名走匠魂自己的语言键（{@code material.tconstruct.iron} 之类），没有接口能直接取。 */
    private static Component materialName(MaterialVariant material) {
        MaterialId id = material.getId();
        return Component.translatable("material." + id.getNamespace() + "." + id.getPath())
                .withStyle(ChatFormatting.YELLOW);
    }
}
