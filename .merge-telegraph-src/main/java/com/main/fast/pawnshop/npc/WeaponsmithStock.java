package com.main.fast.pawnshop.npc;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.library.materials.RandomMaterial;
import slimeknights.tconstruct.library.materials.stats.MaterialStatsId;
import slimeknights.tconstruct.library.tools.definition.ToolDefinition;
import slimeknights.tconstruct.library.tools.definition.module.material.ToolPartsHook;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.item.ModifiableItem;
import slimeknights.tconstruct.library.tools.nbt.MaterialNBT;
import slimeknights.tconstruct.library.tools.nbt.ToolStack;
import slimeknights.tconstruct.library.tools.part.IToolPart;

import java.util.ArrayList;
import java.util.List;

/**
 * 武器匠的货：随机「工具类型 × 每件部件的材质」的匠魂成品。
 *
 * <p>生成走匠魂自己的 {@link ToolStack#createTool(Item, ToolDefinition, MaterialNBT)} ——
 * 和工匠台组装出来的是同一条路（材质决定属性、词条、外观），不是手搓 NBT。
 * 件数取 {@link ToolPartsHook#parts}，所以剑是两个部件、镐是三个，各自随机取材质。</p>
 */
public final class WeaponsmithStock {

    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    /** 一次摆几件。 */
    private static final int shelfCount = 3;

    private WeaponsmithStock() {
    }

    public static List<ItemStack> roll(RandomSource random) {
        List<Item> tools = toolPool();
        if (tools.isEmpty()) {
            return List.of();
        }
        List<ItemStack> out = new ArrayList<>(shelfCount);
        for (int i = 0; i < shelfCount; i++) {
            ItemStack stack = buildOne(tools, random);
            if (!stack.isEmpty()) {
                out.add(stack);
            }
        }
        return out;
    }

    private static ItemStack buildOne(List<Item> tools, RandomSource random) {
        // 极少数定义没有部件（或数据没加载），换一个再试
        for (int attempt = 0; attempt < 8; attempt++) {
            Item tool = tools.get(random.nextInt(tools.size()));
            ToolDefinition definition = ((IModifiable) tool).getToolDefinition();
            if (definition == null || !definition.hasMaterials()) {
                continue;
            }
            List<IToolPart> parts = ToolPartsHook.parts(definition);
            if (parts.isEmpty()) {
                continue;
            }

            // 官方给随机材料工具用的就是这一条：每个部件按自己的 stat 类型各摇一次，
            // 摇出来的材质一定支持那个部件（手摇「随便挑一个 IMaterial」会挑到不支持的）。
            List<MaterialStatsId> required = new ArrayList<>(parts.size());
            List<RandomMaterial> picks = new ArrayList<>(parts.size());
            for (IToolPart part : parts) {
                required.add(part.getStatType());
                picks.add(RandomMaterial.random().build());
            }
            try {
                MaterialNBT materials = RandomMaterial.build(required, picks, random);
                ToolStack toolStack = ToolStack.createTool(tool, definition, materials);
                if (toolStack != null) {
                    ItemStack result = toolStack.createStack();
                    // 盾牌这类没有攻击力的（价格算不出来）不摆上货架
                    if (com.main.fast.combat.WeaponPricing.priceOf(result) > 0) {
                        return result;
                    }
                }
            } catch (RuntimeException exception) {
                // 某条工具定义和摇出来的材质组合不上；换一个再试，别让右键直接报错
                LOGGER.debug("[pawnshop/weaponsmith] 生成失败，换一件重试", exception);
            }
        }
        return ItemStack.EMPTY;
    }

    /** 全部匠魂工具（盔甲不是 ModifiableItem，天然不在内）。 */
    private static List<Item> toolPool() {
        List<Item> out = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item instanceof ModifiableItem) {
                out.add(item);
            }
        }
        return out;
    }
}
