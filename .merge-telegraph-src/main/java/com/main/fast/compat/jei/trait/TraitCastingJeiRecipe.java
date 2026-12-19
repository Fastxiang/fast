package com.main.fast.compat.jei.trait;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * 一条「匠魂浇筑 · 特性刻印」JEI 条目。
 *
 * <p>每一条对应一个装备部位：把该部位的装备当铸模丢进浇筑台、浇 360mb 熔融奥术，
 * 铸模被消耗，产出一个该部位的 {@code fast:special_property_*} 刻印，刻印上带着
 * 原装备随机一个特性。</p>
 *
 * <p>配方本身仍由 KubeJS 注册（{@code tconstruct:casting_table}）；这里只按部位
 * 给出展示用的原料与产物，原料优先用真实的 tag，tag 解析不出来时退回代表物品。</p>
 */
public final class TraitCastingJeiRecipe {

    /** 熔融奥术：脚本里浇筑刻印用的流体与用量 */
    private static final String FLUID_ID = "fast:molten_arcane";
    private static final int FLUID_AMOUNT = 360;

    private final Ingredient cast;
    private final ItemStack result;
    private final List<Component> description;

    private TraitCastingJeiRecipe(Ingredient cast, ItemStack result, List<Component> description) {
        this.cast = cast;
        this.result = result;
        this.description = description;
    }

    public static List<TraitCastingJeiRecipe> buildAll() {
        List<TraitCastingJeiRecipe> recipes = new ArrayList<>();

        // tag 清单要和 KJS 里那 11 条浇筑配方对齐：同一部位既有 forge:armor/* 也有 forge:armors/*，
        // 工具还分 forge:tools / tools/swords / tools/axe。少写一个，挂在那个 tag 上的装备就点不进本条。
        add(recipes, new String[]{"forge:armor/helmets", "forge:armors/helmets"},
                Items.IRON_HELMET, "fast:special_property_helmet", "jei.fast.trait.part.helmet");
        add(recipes, new String[]{"forge:armor/chestplates", "forge:armors/chestplates"},
                Items.IRON_CHESTPLATE, "fast:special_property_chestplate", "jei.fast.trait.part.chestplate");
        add(recipes, new String[]{"forge:armor/leggings", "forge:armors/leggings"},
                Items.IRON_LEGGINGS, "fast:special_property_leggings", "jei.fast.trait.part.leggings");
        add(recipes, new String[]{"forge:armor/boots", "forge:armors/boots"},
                Items.IRON_BOOTS, "fast:special_property_boots", "jei.fast.trait.part.boots");
        add(recipes, new String[]{"forge:tools", "forge:tools/swords", "forge:tools/axe"},
                Items.IRON_SWORD, "fast:special_property_tool", "jei.fast.trait.part.tool");

        return recipes;
    }

    private static void add(List<TraitCastingJeiRecipe> recipes, String[] tagIds, Item fallback,
                            String resultId, String partKey) {

        ItemStack result = stack(resultId);
        if (result == null) {
            return;
        }

        recipes.add(new TraitCastingJeiRecipe(
                castIngredient(tagIds, fallback),
                result,
                List.of(
                        Component.translatable("jei.fast.trait.desc.part", Component.translatable(partKey)),
                        Component.translatable("jei.fast.trait.desc.pick"),
                        Component.translatable("jei.fast.trait.desc.use"))));
    }

    /**
     * 把这个部位用到的 tag 全部并进同一个原料。
     *
     * <p>合并后 JEI 的原料槽会把所有 tag 里的物品一起列出来，点其中任意一件都能翻到本条；
     * 只取第一个非空 tag 的话，另一套 tag（forge:armor/* 与 forge:armors/* 这种同义写法）
     * 里的装备就查不到这里。物品按 Item 去重，避免同一个头盔在轮播里出现两次。</p>
     */
    private static Ingredient castIngredient(String[] tagIds, Item fallback) {
        LinkedHashMap<Item, ItemStack> unique = new LinkedHashMap<>();

        for (String tagId : tagIds) {
            try {
                Ingredient ingredient = Ingredient.of(TagKey.create(Registries.ITEM, new ResourceLocation(tagId)));
                for (ItemStack stack : ingredient.getItems()) {
                    if (!stack.isEmpty()) {
                        unique.putIfAbsent(stack.getItem(), stack);
                    }
                }
            } catch (RuntimeException ignored) {
                // tag 还没绑定，接着试下一个
            }
        }

        if (unique.isEmpty()) {
            return Ingredient.of(fallback);
        }

        return Ingredient.of(unique.values().toArray(new ItemStack[0]));
    }

    private static ItemStack stack(String itemId) {
        ResourceLocation id = ResourceLocation.tryParse(itemId);
        if (id == null) {
            return null;
        }

        Item item = BuiltInRegistries.ITEM.get(id);
        if (item == Items.AIR) {
            return null;
        }

        return new ItemStack(item);
    }

    /** 浇筑用的流体，注册表里没有就是 null（JEI 那边跳过流体槽） */
    public static Fluid castingFluid() {
        return ForgeRegistries.FLUIDS.getValue(new ResourceLocation(FLUID_ID));
    }

    public static int fluidAmount() {
        return FLUID_AMOUNT;
    }

    public Ingredient getCast() {
        return cast;
    }

    public ItemStack getResult() {
        return result;
    }

    public List<Component> getDescription() {
        return description;
    }
}
