package com.main.fast.pawnshop.trade;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 当铺的基础价表。
 *
 * <p>唯一的默认价来源是 {@code data/fast/pawnshop/data.json#basePrices}；玩家想改某样东西的价，
 * 在 {@code config/fast/pawnshop_prices.json} 里加一条覆盖即可（见 {@link PawnshopPriceTable}）。</p>
 *
 * <p>2026-12-14 整体重定价（上一版是这一版的 ×2）。档位：基础材料 1~20、常见食材 3~24、
 * 加工材料 8~80、普通食品 12~100、工业组件 8~250、稀有收藏 200~3000。
 * 在基准价之上再叠一层推导：</p>
 * <ol>
 *   <li><b>正推食物</b>：表里没有的菜（森罗物语的锅、果园乐事的果酱…），
 *       用食材净价 ÷ 产量 × 1.25 算出来，多配方取最便宜的一条，普通食品封顶 100。</li>
 * </ol>
 */
public final class PawnshopPrices {

    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    /** 匠魂金属价格 = 材料头部攻击力 × 这个系数（粗矿和锭同价，免得「买粗矿熔成锭倒卖」）。 */
    private static final float tinkerMetalPricePerAttack = 1.2F;
    private static final int tinkerMetalMinPrice = 20;
    private static final int tinkerMetalMaxPrice = 80;
    /** 匠魂矿只做一、二阶段。 */
    private static final int tinkerMetalMinTier = 1;
    private static final int tinkerMetalMaxTier = 2;

    /** 精妙存储的堆叠升级 T1 / 磁铁升级固定价。 */
    private static final int storageUpgradePrice = 100;
    /** 精妙存储的铁 / 金 / 钻石箱子固定价。 */
    private static final int storageIronChestPrice = 100;
    private static final int storageGoldChestPrice = 300;
    private static final int storageDiamondChestPrice = 500;

    private static Map<Item, Integer> cache;
    private static List<ItemStack> pool;

    /**
     * 固定价：渔具商的鱼竿 / 浮标这类没有价表、也没有可推导配方的外来物品。
     *
     * <p>不依赖注册表初始化，只按 id 记；查价时命中就直接返回。</p>
     */
    private static final Map<ResourceLocation, Integer> fixedPrices = new HashMap<>();

    static {
        fixedPrices.put(new ResourceLocation("aquaculture", "iron_fishing_rod"), 100);
        fixedPrices.put(new ResourceLocation("aquaculture", "neptunium_fishing_rod"), 300);
        fixedPrices.put(new ResourceLocation("fast", "the_hero_fishing_rod"), 600);
        fixedPrices.put(new ResourceLocation("stardew_fishing", "cork_bobber"), 80);
        fixedPrices.put(new ResourceLocation("stardew_fishing", "trap_bobber"), 100);
        fixedPrices.put(new ResourceLocation("stardew_fishing", "sonar_bobber"), 150);
        fixedPrices.put(new ResourceLocation("stardew_fishing", "treasure_bobber"), 200);
        fixedPrices.put(new ResourceLocation("stardew_fishing", "quality_bobber"), 250);
    }

    private PawnshopPrices() {
    }

    /** 某件物品的基础价；不在表里返回 0（当铺不收）。 */
    public static int priceOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        Integer fixed = fixedPrices.get(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        if (fixed != null) {
            return fixed;
        }
        // 武器/工具：价格 = 攻击力 × 1，实时算（锻造等级、材料词条都会改攻击力，价格得跟着）
        int weapon = com.main.fast.combat.WeaponPricing.priceOf(stack);
        if (weapon >= 0) {
            return weapon;
        }
        return table().getOrDefault(stack.getItem(), 0);
    }

    /** 整张价表的快照，进当铺时同步给客户端（tooltip 要显示价格）。 */
    public static Map<Item, Integer> snapshot() {
        ensure();
        return new HashMap<>(cache);
    }

    /** 顾客可能带来的货（每件 count=1）。 */
    public static List<ItemStack> pool() {
        ensure();
        return pool;
    }

    /** 随机挑一件有价物品。 */
    public static ItemStack randomGoods(RandomSource random) {
        List<ItemStack> goods = pool();
        if (goods.isEmpty()) {
            return ItemStack.EMPTY;
        }
        return goods.get(random.nextInt(goods.size())).copy();
    }

    /** 丢掉缓存，下次访问重新读价表并重算派生价。 */
    public static void invalidate() {
        cache = null;
        pool = null;
        PawnshopGoods.invalidateTinkerMaterialPool();
        PawnshopPriceTable.invalidate();
    }

    private static Map<Item, Integer> table() {
        ensure();
        return cache;
    }

    private static void ensure() {
        if (cache != null) {
            return;
        }
        Map<Item, Integer> prices = new HashMap<>(PawnshopPriceTable.prices());

        // 1) 基础价锚点：只写「采集 / 掉落 / 种植」得到的物品（data.json 的 basePrices）
        loadAnchors(prices);

        // 1.5) 匠魂一、二阶段的材料：金属按「这块料做头能有多少攻击力」定价
        try {
            priceTinkerMetals(prices);
            priceTinkerMaterials(prices);
        } catch (RuntimeException exception) {
            // 材质数据还没加载完时（比如启动早期）算不出来，价格留着下次 invalidate 再补
            LOGGER.warn("[pawnshop/prices] 匠魂材料定价跳过：{}", exception.toString());
        }

        // 2) 锚点漏掉的食材给一个品类底价（森罗内脏之类），保证公式能算下去
        PawnshopCategories.applyIngredientBasePrices(prices);

        // 3) 统一标准：所有由配方做出来的食物 = 原料总价 × 1.5 ÷ 产量，递归收敛
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) {
            priceCraftedFood(prices, server);
            PawnshopCategories.applyIngredientBasePrices(prices);
        }

        // 4) 精妙存储：箱子按配方原料总价，堆叠升级 T1 / 磁铁升级固定价
        priceSophisticatedStorage(prices);

        cache = prices;
        pool = buildPool(prices);
    }

    /**
     * 匠魂收录的一、二阶段金属定价。
     *
     * <p>从物品反查材料：带 {@code forge:raw_materials/<金属>} 或 {@code forge:ingots/<金属>} 的，
     * 拿 {@code <金属>} 去匠魂的材料表查（{@code raw_iron} / {@code iron_ingot} → {@code tconstruct:iron}），
     * 只认 tier 1~2、且做头部有攻击力的。价格 = 头部攻击力 × {@value #tinkerMetalPricePerAttack}，
     * 夹在 {@value #tinkerMetalMinPrice} ~ {@value #tinkerMetalMaxPrice}。</p>
     *
     * <p>粗矿和锭都只在表里没价时才写 —— {@code data.json} 的锚点（粗铁 8、粗铜 4、铁锭 8）
     * 是 2026-12-14 重定价时人工定的，不能被这里的公式顶掉。</p>
     */
    private static void priceTinkerMetals(Map<Item, Integer> prices) {
        int priced = 0;
        for (Item item : BuiltInRegistries.ITEM) {
            ItemStack stack = new ItemStack(item);
            String metal = tinkerMetal(stack);
            if (metal == null) {
                continue;
            }
            int price = Math.max(tinkerMetalMinPrice, Math.min(tinkerMetalMaxPrice,
                    Math.round(headAttack(materialId(metal)) * tinkerMetalPricePerAttack)));
            prices.putIfAbsent(item, price);
            priced++;
        }
        if (priced == 0) {
            LOGGER.warn("[pawnshop/prices] 一件匠魂金属都没认出来（物品标签还没加载完？）");
        }
    }

    /**
     * 从 forge 标签拿金属名（{@code raw_iron} / {@code iron_ingot} → {@code iron}），不查匠魂。
     *
     * <p>粗矿优先：同一个物品既带 raw 又带 ingot 标签的，按粗矿算。</p>
     */
    public static String forgeMetal(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        String metal = null;
        for (net.minecraft.tags.TagKey<Item> tag : stack.getTags().toList()) {
            ResourceLocation id = tag.location();
            if (!"forge".equals(id.getNamespace())) {
                continue;
            }
            String path = id.getPath();
            if (path.startsWith("raw_materials/")) {
                metal = path.substring("raw_materials/".length());
                break;
            }
            if (metal == null && path.startsWith("ingots/")) {
                metal = path.substring("ingots/".length());
            }
        }
        return metal == null || metal.isEmpty() ? null : metal;
    }

    /** 材料 id 在锻造材料商人的一、二阶段范围内（货池用）。 */
    public static boolean inSmithStage(ResourceLocation materialId) {
        if (TinkerStages.size() > 0) {
            int stage = TinkerStages.stageOf(materialId);
            return stage >= 1 && stage <= 2;
        }
        // KubeJS 还没把阶段表推过来：先按匠魂自带的 tier 顶一下，别一件都不卖
        slimeknights.tconstruct.library.materials.definition.MaterialId id =
                materialId instanceof slimeknights.tconstruct.library.materials.definition.MaterialId known
                        ? known
                        : new slimeknights.tconstruct.library.materials.definition.MaterialId(materialId);
        slimeknights.tconstruct.library.materials.definition.IMaterial material =
                slimeknights.tconstruct.library.materials.MaterialRegistry.getInstance().getMaterial(id);
        if (material == slimeknights.tconstruct.library.materials.definition.IMaterial.UNKNOWN) {
            return false;
        }
        int tier = material.getTier();
        return tier >= tinkerMetalMinTier && tier <= tinkerMetalMaxTier;
    }

    /**
     * 匠魂一、二阶段材料的「锭」补价：价表里没价（生铁、钴锭、玫瑰金锭这些合金锭），
     * 按这条材料做头部的攻击力折算。有价的一律不动，非锭（燧石、黏土、火药）也不补 ——
     * 那些没有价就不上架，免得给刷沙砾开一条卖燧石的路子。
     */
    private static void priceTinkerMaterials(Map<Item, Integer> prices) {
        int priced = 0;
        for (Item item : BuiltInRegistries.ITEM) {
            if (prices.containsKey(item)) {
                continue;
            }
            ItemStack stack = new ItemStack(item);
            if (!isForgeIngot(stack)) {
                continue;
            }
            slimeknights.tconstruct.library.recipe.material.MaterialRecipe recipe =
                    slimeknights.tconstruct.library.recipe.material.MaterialRecipeCache.findRecipe(stack);
            if (recipe == null
                    || recipe == slimeknights.tconstruct.library.recipe.material.MaterialRecipe.EMPTY) {
                continue;
            }
            slimeknights.tconstruct.library.materials.definition.MaterialId material =
                    recipe.getMaterial().getId();
            slimeknights.tconstruct.library.materials.definition.IMaterial definition =
                    slimeknights.tconstruct.library.materials.MaterialRegistry.getInstance().getMaterial(material);
            if (definition == slimeknights.tconstruct.library.materials.definition.IMaterial.UNKNOWN
                    || !inSmithStage(material, definition)) {
                continue;
            }
            float attack = headAttack(material);
            if (attack <= 0.0F) {
                continue;
            }
            prices.put(item, Math.max(tinkerMetalMinPrice, Math.min(tinkerMetalMaxPrice,
                    Math.round(attack * tinkerMetalPricePerAttack))));
            priced++;
        }
        if (priced > 0) {
            LOGGER.info("[pawnshop/prices] 匠魂材料锭补价 {} 件", priced);
        }
    }

    private static boolean isForgeIngot(ItemStack stack) {
        return stack.getTags().anyMatch(tag -> {
            ResourceLocation id = tag.location();
            return "forge".equals(id.getNamespace()) && id.getPath().startsWith("ingots/");
        });
    }

    /**
     * 这件物品对应的匠魂金属名（{@code raw_iron} / {@code iron_ingot} → {@code iron}）。
     *
     * <p>只在「匠魂收录 && 一、二阶段 && 能当头部」时返回，其余一律 {@code null}。</p>
     */
    public static String tinkerMetal(ItemStack stack) {
        String metal = forgeMetal(stack);
        if (metal == null) {
            return null;
        }
        slimeknights.tconstruct.library.materials.definition.MaterialId id = materialId(metal);
        slimeknights.tconstruct.library.materials.definition.IMaterial material =
                slimeknights.tconstruct.library.materials.MaterialRegistry.getInstance().getMaterial(id);
        if (material == slimeknights.tconstruct.library.materials.definition.IMaterial.UNKNOWN) {
            return null;
        }
        // 匠魂会拿 redirect 兜底（platinum → seared_stone、tungsten → lead），
        // 那种不是真的收录了这条金属，别按别的材料算价
        if (!id.equals(material.getIdentifier())) {
            return null;
        }
        if (!inSmithStage(id, material)) {
            return null;
        }
        return headAttack(id) > 0.0F ? metal : null;
    }

    /**
     * 这条材料在锻造材料商人的一、二阶段范围内。
     *
     * <p>阶段表由 KubeJS 的 {@code forgeStageOf} 推过来（{@link TinkerStages}）；
     * 还没推过来时退回匠魂自带的 tier —— 至少不会一件都不卖。</p>
     */
    private static boolean inSmithStage(slimeknights.tconstruct.library.materials.definition.MaterialId id,
                                        slimeknights.tconstruct.library.materials.definition.IMaterial material) {
        if (TinkerStages.size() > 0) {
            int stage = TinkerStages.stageOf(id);
            return stage >= 1 && stage <= 2;
        }
        int tier = material.getTier();
        return tier >= tinkerMetalMinTier && tier <= tinkerMetalMaxTier;
    }

    private static slimeknights.tconstruct.library.materials.definition.MaterialId materialId(String metal) {
        return new slimeknights.tconstruct.library.materials.definition.MaterialId(
                new ResourceLocation("tconstruct", metal));
    }

    /** 这条材料做「头部」的攻击力；没有头部属性（不是金属）返回 0。 */
    private static float headAttack(slimeknights.tconstruct.library.materials.definition.MaterialId material) {
        slimeknights.tconstruct.library.materials.IMaterialRegistry registry =
                slimeknights.tconstruct.library.materials.MaterialRegistry.getInstance();
        java.util.Optional<slimeknights.tconstruct.library.materials.stats.IMaterialStats> stats =
                registry.getMaterialStats(material, slimeknights.tconstruct.tools.stats.HeadMaterialStats.ID);
        if (stats.isEmpty() || !(stats.get() instanceof slimeknights.tconstruct.tools.stats.HeadMaterialStats head)) {
            return 0.0F;
        }
        return head.attack();
    }

    /**
     * 读 {@code data/fast/pawnshop/data.json} 的 {@code basePrices}：采集物锚点 + 完整食物价。
     *
     * <p>2026-12-14 起成品价也全部写在这里（农夫乐事 / 果园乐事 / 水产乐事 / 森罗物语），
     * 都是按「原料净价 ÷ 产量 × 1.25」算好写死的；下面的 {@link #priceCraftedFood}
     * 只给表里漏掉的产物兜底。</p>
     *
     * <p>全部 {@code putIfAbsent}：{@code config/fast/pawnshop_prices.json} 里玩家改过的价优先。</p>
     */
    private static void loadAnchors(Map<Item, Integer> prices) {
        try (java.io.InputStream in = PawnshopPrices.class
                .getResourceAsStream("/data/fast/pawnshop/data.json")) {
            if (in == null) {
                return;
            }
            com.google.gson.JsonObject root = com.google.gson.JsonParser.parseReader(
                    new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8))
                    .getAsJsonObject();
            com.google.gson.JsonObject anchors = root.getAsJsonObject("basePrices");
            if (anchors == null) {
                return;
            }
            int applied = 0;
            for (Map.Entry<String, com.google.gson.JsonElement> entry : anchors.entrySet()) {
                if (entry.getKey().startsWith("_") || !entry.getValue().isJsonPrimitive()) {
                    continue;
                }
                ResourceLocation id = ResourceLocation.tryParse(entry.getKey());
                if (id == null) {
                    continue;
                }
                Item item = BuiltInRegistries.ITEM.get(id);
                if (item == null || item == net.minecraft.world.item.Items.AIR) {
                    continue;
                }
                int price = entry.getValue().getAsInt();
                if (price > 0 && prices.putIfAbsent(item, price) == null) {
                    applied++;
                }
            }
            com.mojang.logging.LogUtils.getLogger()
                    .info("[pawnshop/price] 基础价锚点生效 {} 条", applied);
        } catch (Exception exception) {
            com.mojang.logging.LogUtils.getLogger()
                    .warn("[pawnshop/price] 读 data.json 失败", exception);
        }
    }

    /** 有价、可堆叠的物品才有资格进当铺货池。 */
    private static List<ItemStack> buildPool(Map<Item, Integer> prices) {
        List<ItemStack> goods = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            Integer price = prices.get(item);
            if (price == null || price <= 0) {
                continue;
            }
            // 旧货不进随机货池：普通卖家不配货、普通买家不主动买，只由清仓客人整批卖
            if (item instanceof com.main.fast.pawnshop.junk.JunkItem) {
                continue;
            }
            // 收藏品同理：只能从旧货 / 清仓 / 夜钓里低概率拿到，不能被普通卖家随机带货
            if (item instanceof com.main.fast.pawnshop.collectible.CollectibleItem) {
                continue;
            }
            if (new ItemStack(item).getMaxStackSize() <= 1) {
                continue;
            }
            goods.add(new ItemStack(item));
        }
        return goods;
    }

    /**
     * 兜底定价：<b>成品单价 = round(原料净价 ÷ 产量 × 1.25)</b>，且不低于最贵单个原料。
     *
     * <p>2026-12-14 重定价后主线的食物价都已写在 {@code data.json#basePrices}，这里只处理
     * 表里没有的产物（新装模组、玩家自己加的配方），所以正常存档里它基本不会改写任何价。
     * {@code tools/pawnshop_pricechart.py} 是同一套规则的离线版，两边要一起改。</p>
     *
     * <p>12（食物原料 8）只是建议下限：原料太便宜时 12 会超过 2.5 倍成本，那种菜按 2.5 倍定价，
     * 由脚本标 LOW 等人工确认能不能被自动化套利 —— 不能为了凑 12 去抬猪排、鱼的锚点。</p>
     *
     * <p>每条配方各自算单位成本再取最小 —— 总成本最低的配方和产量最高的配方往往不是同一条，
     * 混着用会把「1 生五花肉 → 1 熟五花肉」和「1 熟猪排 → 3 熟五花肉」算成 6 块。</p>
     *
     * <p>只处理「产物是食物 / 食物原料」的配方，工具、方块、机器不参与。多轮迭代是为了让
     * 链条深的产物（小麦 → 面粉 → 面团 → 面包）先等上游算出价再算自己。</p>
     */
    private static void priceCraftedFood(Map<Item, Integer> prices, MinecraftServer server) {
        RecipeManager manager = server.getRecipeManager();
        RegistryAccess registries = server.registryAccess();

        Map<Item, List<Recipe<?>>> byOutput = new HashMap<>();
        for (Recipe<?> recipe : manager.getRecipes()) {
            ItemStack output = recipe.getResultItem(registries);
            if (output.isEmpty() || recipe.getIngredients().isEmpty()) {
                continue;
            }
            if (!isFoodItem(output.getItem())) {
                continue;
            }
            byOutput.computeIfAbsent(output.getItem(), key -> new ArrayList<>()).add(recipe);
        }

        int rounds = 0;
        for (; rounds < 12; rounds++) {
            boolean changed = false;
            for (Map.Entry<Item, List<Recipe<?>>> entry : byOutput.entrySet()) {
                if (prices.containsKey(entry.getKey())) {
                    continue;
                }
                float bestUnit = Float.MAX_VALUE;
                int worstIngredient = 0;
                for (Recipe<?> recipe : entry.getValue()) {
                    int cost = 0;
                    int worst = 0;
                    boolean complete = true;
                    for (Ingredient ingredient : recipe.getIngredients()) {
                        int cheapest = Integer.MAX_VALUE;
                        for (ItemStack option : ingredient.getItems()) {
                            Integer value = prices.get(option.getItem());
                            if (value != null && value > 0) {
                                cheapest = Math.min(cheapest, value);
                            }
                        }
                        if (cheapest == Integer.MAX_VALUE) {
                            complete = false;
                            break;
                        }
                        cost += cheapest;
                        worst = Math.max(worst, cheapest);
                    }
                    if (!complete || cost <= 0) {
                        continue;
                    }
                    // 单位成本必须和「这条配方自己的产量」绑定：
                    // 之前拿全部配方里最低的总成本，却套第一条配方的产量，熟五花肉才会算出 6。
                    int yield = Math.max(1, recipe.getResultItem(registries).getCount());
                    float unit = (float) cost / yield;
                    if (unit < bestUnit) {
                        bestUnit = unit;
                        worstIngredient = worst;
                    }
                }
                if (bestUnit != Float.MAX_VALUE) {
                    boolean ingredient = PawnshopCategories.isIngredient(null, new ItemStack(entry.getKey()));
                    prices.put(entry.getKey(), foodPrice(bestUnit, worstIngredient, ingredient));
                    changed = true;
                }
            }
            if (!changed) {
                break;
            }
        }
        com.mojang.logging.LogUtils.getLogger()
                .info("[pawnshop/price] 统一公式定价完成：{} 种食物产物，{} 轮收敛",
                        byOutput.size(), rounds + 1);
    }

    /**
     * 成品单价：原料净成本 × 1.25，不低于最贵单个原料。
     *
     * <p>12（食物原料 8）只是建议下限，原料太便宜时它可能超过 2.5 倍成本，那种情况按 2.5 倍定价
     * —— 宁可低，也不让「1 个土豆做成菜卖 12」变成刷钱路子。普通食品封顶 100，
     * 稀有菜必须在 {@code data.json} 里单独锚定。</p>
     */
    private static int foodPrice(float unitCost, int worstIngredient, boolean ingredient) {
        float base = Math.max(unitCost * 1.25F, worstIngredient);
        float cap = unitCost * 2.5F;
        float floor = Math.min(ingredient ? 8.0F : 12.0F, cap);
        float value = Math.min(Math.max(base, floor), 100.0F);
        return Math.max(1, Math.round(value));
    }

    /** 产物是不是食物或食物原料（工具、方块不参与定价）。 */
    private static boolean isFoodItem(Item item) {
        ItemStack stack = new ItemStack(item);
        if (stack.isEdible()) {
            return true;
        }
        return PawnshopCategories.isIngredient(null, stack)
                || PawnshopCategories.categoriesOf(null, stack).contains(PawnshopCategories.food);
    }

    /**
     * 精妙存储的箱子与升级定价。
     *
     * <p>普通箱子按配方原料总价：木板 ×8 + 拉杆（圆石 + 木棍）；铁 / 金 / 钻石箱子按
     * 玩家定价固定 {@value #storageIronChestPrice} / {@value #storageGoldChestPrice} /
     * {@value #storageDiamondChestPrice}。堆叠升级 T1 与磁铁升级固定 {@value #storageUpgradePrice}。</p>
     */
    private static void priceSophisticatedStorage(Map<Item, Integer> prices) {
        int plank = materialPrice(prices, "minecraft:oak_planks");
        if (plank <= 0) {
            plank = Math.max(1, materialPrice(prices, "minecraft:oak_log") / 4);
        }
        int lever = Math.max(1, materialPrice(prices, "minecraft:cobblestone"))
                + Math.max(1, materialPrice(prices, "minecraft:stick"));
        int chest = 8 * plank + lever;

        int priced = 0;
        priced += putStoragePrice(prices, "sophisticatedstorage:chest", chest);
        priced += putStoragePrice(prices, "sophisticatedstorage:iron_chest", storageIronChestPrice);
        priced += putStoragePrice(prices, "sophisticatedstorage:gold_chest", storageGoldChestPrice);
        priced += putStoragePrice(prices, "sophisticatedstorage:diamond_chest", storageDiamondChestPrice);
        priced += putStoragePrice(prices, "sophisticatedstorage:stack_upgrade_tier_1", storageUpgradePrice);
        priced += putStoragePrice(prices, "sophisticatedstorage:magnet_upgrade", storageUpgradePrice);
        if (priced > 0) {
            LOGGER.info("[pawnshop/price] 精妙存储定价 {} 件：箱子 {} / 铁 {} / 金 {} / 钻石 {}，升级 {}",
                    priced, chest, storageIronChestPrice, storageGoldChestPrice,
                    storageDiamondChestPrice, storageUpgradePrice);
        }
    }

    /** 价表里某样材料的单价，没有价就返回 0。 */
    private static int materialPrice(Map<Item, Integer> prices, String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        if (key == null) {
            return 0;
        }
        Item item = BuiltInRegistries.ITEM.get(key);
        Integer price = prices.get(item);
        return price == null ? 0 : price;
    }

    /** 写入价格（模组没装、物品不存在时跳过）；玩家在配置里写过的价优先。 */
    private static int putStoragePrice(Map<Item, Integer> prices, String id, int price) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        if (key == null) {
            return 0;
        }
        Item item = BuiltInRegistries.ITEM.get(key);
        if (item == null || item == net.minecraft.world.item.Items.AIR) {
            return 0;
        }
        prices.putIfAbsent(item, Math.max(1, price));
        return 1;
    }
}
