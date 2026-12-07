package com.main.fast.pawnshop.trade;

import com.main.fast.pawnshop.block.DisplayRackBlockEntity;
import com.main.fast.registry.FastItems;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * 当铺的货品分类。
 *
 * <p>照深空当铺的招牌分组：食品招牌卖食品、材料招牌卖材料；厨师牌再细分
 * <b>畜牧业老板</b>（肉类原料）与<b>农夫</b>（植物类原料）。</p>
 *
 * <p>食材的判定不能只看「能不能吃」—— 小麦、面粉本身不能吃，生肉又能吃，所以一律按
 * 「在烹饪配方原料里、且不是做好的菜」算食材（{@link PawnshopCategories#isIngredient}），
 * 再按物品 id 里的词根分肉/植物。</p>
 */
public final class PawnshopGoods {

    /** 锻造材料商人的货池快照；价表或阶段表变了要清。 */
    private static List<ItemStack> tinkerMaterialPool;

    /**
     * 是不是做菜用的原料（生肉、蔬菜、面粉…，不含做好的菜）。
     *
     * <p>只认品类系统：明写「材料 / 成品」的一律排除，没写的才按烹饪配方兜底。</p>
     */
    public static boolean isIngredient(Level level, ItemStack stack) {
        return PawnshopCategories.isIngredient(level, stack);
    }

    /**
     * 这件食材是不是动物性的（肉类原料）。
     *
     * <p>判定走 {@link PawnshopCategories#isMeat}（品类表里的「肉 / 水产 / 蛋奶 / 昆虫」），
     * 不再按物品 id 猜词根 —— 模组加的新肉只要在品类表里写一条就能被畜牧业老板卖。</p>
     */
    public static boolean isMeat(Level level, ItemStack stack) {
        return PawnshopCategories.isMeat(level, stack);
    }

    /** 植物类原料（食材且不是肉）—— 农夫的货。 */
    public static boolean isPlantIngredient(Level level, ItemStack stack) {
        return PawnshopCategories.isPlantIngredient(level, stack);
    }

    /**
     * 厨师卖家的货池。
     *
     * @param meat true = 肉类原料（畜牧业老板），false = 植物类原料（农夫）
     */
    public static List<ItemStack> chefPool(Level level, boolean meat) {
        List<ItemStack> pool = new ArrayList<>();
        for (ItemStack candidate : PawnshopPrices.pool()) {
            if (PawnshopPrices.priceOf(candidate) <= 0 || !isIngredient(level, candidate)) {
                continue;
            }
            if (isMeat(level, candidate) == meat) {
                pool.add(candidate);
            }
        }
        return pool;
    }

    /** 普通卖家的货池：某个品类（{@code 食物} / {@code 材料}）在价表里的全部货。 */
    public static List<ItemStack> poolOfGroup(Level level, String group) {
        List<ItemStack> pool = new ArrayList<>();
        for (ItemStack candidate : PawnshopPrices.pool()) {
            if (PawnshopPrices.priceOf(candidate) <= 0) {
                continue;
            }
            if (PawnshopCategories.inGroup(level, group, candidate)) {
                pool.add(candidate);
            }
        }
        return pool;
    }

    /**
     * 材料商人的货池：{@code 材料} 里<b>去掉矿物、原木、安山岩</b>的那部分（骨头、皮革、线、羊毛…）。
     *
     * <p>矿物归矿物商人；原木归伐木工人；安山岩归机械商 —— 各卖各的，不重货。</p>
     */
    public static List<ItemStack> materialPool(Level level) {
        List<ItemStack> pool = new ArrayList<>();
        for (ItemStack candidate : poolOfGroup(level, PawnshopCategories.material)) {
            if (PawnshopCategories.isMineral(level, candidate)) {
                continue;
            }
            if (candidate.is(net.minecraft.tags.ItemTags.LOGS)) {
                continue;
            }
            if (candidate.is(net.minecraft.world.item.Items.ANDESITE)) {
                continue;
            }
            pool.add(candidate);
        }
        return pool;
    }

    /** 矿物商人的货池：{@code 矿物} 品类的全部货（煤炭、粗铁等原矿、宝石、矿物块、金属锭）。 */
    /**
     * 锻造材料商人的货：一、二阶段的匠魂材料，<b>每种材料一件</b>。
     *
     * <p>「能不能当匠魂材料」不问匠魂的材料属性表，而是问匠魂自己的<b>材料配方表</b>
     * （{@link slimeknights.tconstruct.library.recipe.material.MaterialRecipeCache}）——
     * 骨头、生铁、木头、皮革、粗矿、锭全都算，模组新加的材料也自动跟上，不用手写清单。</p>
     *
     * <p>阶段来自 KubeJS 的 {@code forgeStageOf}（{@link TinkerStages}），只摆 1~2 阶段。
     * 同一种材料优先挑粗矿，其次锭，再其次随便一件有价的。</p>
     */
    public static List<ItemStack> tinkerMaterialPool(Level level) {
        if (tinkerMaterialPool != null) {
            return tinkerMaterialPool;
        }
        java.util.Map<String, ItemStack> byKey = new java.util.LinkedHashMap<>();

        for (Item item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
            ItemStack candidate = new ItemStack(item);
            if (PawnshopPrices.priceOf(candidate) <= 0) {
                continue;
            }
            boolean raw = PawnshopCategories.isRawOre(candidate);
            slimeknights.tconstruct.library.recipe.material.MaterialRecipe recipe =
                    slimeknights.tconstruct.library.recipe.material.MaterialRecipeCache.findRecipe(candidate);
            boolean material = recipe != null
                    && recipe != slimeknights.tconstruct.library.recipe.material.MaterialRecipe.EMPTY
                    && PawnshopPrices.inSmithStage(recipe.getMaterial().getId());

            // 矿物不看匠魂材料（锌这种匠魂做不了工具的矿也卖）；非矿物的材料物品才要求是匠魂材料
            String key;
            if (material) {
                key = "material:" + recipe.getMaterial().getId();
            } else if (raw) {
                String metal = PawnshopPrices.forgeMetal(candidate);
                key = "metal:" + (metal == null
                        ? net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString()
                        : metal);
            } else {
                continue;
            }

            ItemStack existing = byKey.get(key);
            if (existing == null || materialItemRank(candidate) > materialItemRank(existing)) {
                byKey.put(key, candidate);
            }
        }
        tinkerMaterialPool = List.copyOf(byKey.values());
        return tinkerMaterialPool;
    }

    /** 价表重算 / 阶段表更新后清掉，下次重新扫。 */
    public static void invalidateTinkerMaterialPool() {
        tinkerMaterialPool = null;
    }

    /** 同一材料的候选物品谁更适合摆货架：粗矿 2 &gt; 锭 1 &gt; 其他 0。 */
    private static int materialItemRank(ItemStack stack) {
        if (PawnshopCategories.isRawOre(stack)) {
            return 2;
        }
        return stack.getTags().anyMatch(tag -> {
            net.minecraft.resources.ResourceLocation id = tag.location();
            return "forge".equals(id.getNamespace()) && id.getPath().startsWith("ingots/");
        }) ? 1 : 0;
    }

    public static List<ItemStack> mineralPool(Level level) {
        List<ItemStack> pool = new ArrayList<>();
        for (ItemStack candidate : PawnshopPrices.pool()) {
            if (PawnshopPrices.priceOf(candidate) <= 0) {
                continue;
            }
            if (PawnshopCategories.isMineral(level, candidate)) {
                pool.add(candidate);
            }
        }
        return pool;
    }

    /**
     * 机械商的货池：安山岩、三种原矿（粗铁 / 粗锌 / 粗铜）加机械动力的基础材料。
     *
     * <p>只认这几样，不从材料池里乱抽 —— 他是「材料商人的分支」，卖的就该是机械那套。</p>
     */
    public static List<ItemStack> createPool(Level level) {
        java.util.Set<String> ids = java.util.Set.of(
                "minecraft:andesite",
                "minecraft:raw_iron",
                "create:raw_zinc",
                "minecraft:raw_copper",
                "create:shaft",
                "create:cogwheel",
                "create:large_cogwheel",
                "create:andesite_alloy"
        );
        List<ItemStack> pool = new ArrayList<>();
        for (ItemStack candidate : PawnshopPrices.pool()) {
            if (PawnshopPrices.priceOf(candidate) <= 0) {
                continue;
            }
            net.minecraft.resources.ResourceLocation id =
                    net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(candidate.getItem());
            if (ids.contains(id.toString())) {
                pool.add(candidate);
            }
        }
        return pool;
    }

    /** 伐木工人的货池：价表里所有带 {@code #minecraft:logs} 标签的原木。 */
    public static List<ItemStack> lumberPool(Level level) {
        List<ItemStack> pool = new ArrayList<>();
        for (ItemStack candidate : PawnshopPrices.pool()) {
            if (PawnshopPrices.priceOf(candidate) <= 0) {
                continue;
            }
            if (candidate.is(net.minecraft.tags.ItemTags.LOGS)) {
                pool.add(candidate);
            }
        }
        return pool;
    }

    /**
     * 展示柜里某个品类的累计价值 —— 照深空当铺，买家档次看的是<b>陈列商品的总值</b>。
     *
     * <p>牌子本身不算钱（原版也是「灯牌本身不算」）。没有店时返回 0（只有 T1 买家）。</p>
     */
    public static int displayValue(Level level, int globalSlot, String group) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel) || globalSlot < 0) {
            return 0;
        }
        int value = 0;
        for (DisplayRackBlockEntity rack : PawnshopSigns.racks(serverLevel, globalSlot)) {
            for (int slot = 0; slot < DisplayRackBlockEntity.SLOTS; slot++) {
                ItemStack stack = rack.getStack(slot);
                if (stack.isEmpty() || stack.is(FastItems.CHEF_SIGN.get())) {
                    continue;
                }
                if (PawnshopCategories.inGroup(level, group, stack)) {
                    value += PawnshopPrices.priceOf(stack) * stack.getCount();
                }
            }
        }
        return value;
    }

    /**
     * 买家档次（照深空当铺的三档阈值）。
     *
     * <table>
     *   <tr><th>陈列价值</th><th>档次</th><th>预算 / 带货额度</th></tr>
     *   <tr><td>1 ~ 144</td><td>T1</td><td>150 ~ 225</td></tr>
     *   <tr><td>145 ~ 349</td><td>T2</td><td>300 ~ 375</td></tr>
     *   <tr><td>350 以上</td><td>T3</td><td>525 ~ 675</td></tr>
     * </table>
     *
     * <p>买家预算和卖家带货总额共用这一套 —— 店里陈列得越值钱，来的客人生意做得越大。
     * <b>不乘队伍倍率</b>：队伍变大带来的是每天更多客人，不是单个客人预算暴涨。</p>
     */
    public static int buyerTier(int displayValue) {
        if (displayValue >= 350) {
            return 3;
        }
        return displayValue >= 145 ? 2 : 1;
    }

    /**
     * 按档次摇额度（买家预算 / 卖家带货总额共用）。
     *
     * <p>2026-12-01 起三档整体 ×1.5（150~225 / 300~375 / 525~675）—— 好处是便宜的品类
     * （材料那种 4~24 的货）也能凑出像样的批发价，不会出现「T3 客人只带 80 块的货」。</p>
     */
    public static int tierBudget(RandomSource random, int tier) {
        return switch (tier) {
            case 3 -> 525 + random.nextInt(151);
            case 2 -> 300 + random.nextInt(76);
            default -> 150 + random.nextInt(76);
        };
    }

    // ------------------------------------------------------------------
    // 菜谱索引：给厨师配货用
    // ------------------------------------------------------------------

    /** 每个配方表算一次的「菜谱 → 原料」索引；datapack 重载换了 RecipeManager 会自动失效。 */
    private static final java.util.Map<net.minecraft.world.item.crafting.RecipeManager, List<List<ItemStack>>> recipeCache =
            new java.util.WeakHashMap<>();

    /**
     * 全部「至少两种原料」的菜谱，每种原料挑一个<b>有价</b>的代表物品。
     *
     * <p>数量按配方里同一个 Ingredient 出现的次数算（小麦×3 就是 3 个 Ingredient 条目），
     * 也就是「做一份要多少」。卖家配货时只拿它当<b>种类</b>参考，件数自己随机。</p>
     *
     * <p>只要有一条原料在价表里找不到价，整道菜跳过 —— 半套原料的「菜谱」配出来还是缺东西。</p>
     */
    public static List<List<ItemStack>> recipes(Level level) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) {
            return List.of();
        }
        net.minecraft.world.item.crafting.RecipeManager manager = serverLevel.getRecipeManager();
        return recipeCache.computeIfAbsent(manager, key -> buildRecipes(serverLevel, key));
    }

    private static List<List<ItemStack>> buildRecipes(net.minecraft.server.level.ServerLevel level,
                                                     net.minecraft.world.item.crafting.RecipeManager manager) {
        List<List<ItemStack>> out = new ArrayList<>();
        for (net.minecraft.world.item.crafting.Recipe<?> recipe : manager.getRecipes()) {
            ItemStack output = recipe.getResultItem(level.registryAccess());
            if (output.isEmpty() || recipe.getIngredients().size() < 2) {
                continue;
            }
            if (!output.isEdible() && !PawnshopCategories.isIngredient(level, output)) {
                continue;
            }

            // 同一原料出现多次 = 配方要多个；用 LinkedHashMap 保住出现顺序
            java.util.Map<Item, Integer> counts = new java.util.LinkedHashMap<>();
            boolean complete = true;
            for (net.minecraft.world.item.crafting.Ingredient ingredient : recipe.getIngredients()) {
                ItemStack pick = ItemStack.EMPTY;
                for (ItemStack option : ingredient.getItems()) {
                    if (!option.isEmpty() && PawnshopPrices.priceOf(option) > 0) {
                        pick = option;
                        break;
                    }
                }
                if (pick.isEmpty()) {
                    complete = false;
                    break;
                }
                counts.merge(pick.getItem(), 1, Integer::sum);
            }
            if (!complete || counts.size() < 2) {
                continue;
            }

            List<ItemStack> materials = new ArrayList<>(counts.size());
            for (java.util.Map.Entry<Item, Integer> entry : counts.entrySet()) {
                materials.add(new ItemStack(entry.getKey(), entry.getValue()));
            }
            out.add(materials);
        }
        return out;
    }
}
