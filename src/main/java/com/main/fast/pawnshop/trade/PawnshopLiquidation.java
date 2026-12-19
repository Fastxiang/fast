package com.main.fast.pawnshop.trade;

import com.main.fast.pawnshop.collectible.CollectibleItem;
import com.main.fast.pawnshop.junk.JunkItem;
import com.main.fast.pawnshop.pricing.PawnshopPricing;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 清仓客人的身份表、整批配货与对话。
 *
 * <p>清仓客人和普通卖家最大的区别：<b>他卖的是一整批混合货，不能挑</b>，玩家也看不到这批货的
 * 市场总值 —— 只能看到一个整批报价。所以这里只做三件事：</p>
 * <ol>
 *   <li>按身份挑品类（6 种身份，每种肯带哪些旧货、哪些普通货）；</li>
 *   <li>按展示柜档次定规模（T1 5~9 种 / T2 8~15 种 / T3 12~24 种）；</li>
 *   <li>按权重摇报价倾向，并给出对应的一句台词。</li>
 * </ol>
 *
 * <p><b>报价只读基础价</b>：整批报价由 {@code PawnshopPricing#liquidationQuote} 按
 * {@code PawnshopPrices#priceOf}（旧货用的是它自己的基础参考价）合计后再乘倍率，
 * 不调用 {@code JunkPools#roll} —— 旧货能开出什么、值多少，成箱之前谁都不知道，
 * 客人也不可能提前知道快递里一定开出钻石。</p>
 */
public final class PawnshopLiquidation {

    /** 每个营业日最多来几位清仓客人（占用普通客流名额）。 */
    public static final int capPerDay = 2;

    /** 连续这么多营业日没来过，下一位符合条件的普通卖家保底换成清仓客人。 */
    public static final int absentDaysForGuarantee = 3;

    /** 货架最多摆三页（{@link PawnshopGuest} 的容量），T3 的 24 种正好放得下。 */
    public static final int maxStacks = 27;

    /** 身份专属稀有物品（收藏品 / 稀有食材）出现的概率（每批一次判定）。 */
    private static final float rareChance = 0.2F;

    /** 全部 12 件收藏品：收藏家后代的「收藏品」特殊商品从这里面随机顶一格。 */
    private static final List<String> collectibleIds = List.of(
            "fast:stopped_watch", "fast:old_radio", "fast:chipped_teacup", "fast:faded_family_album",
            "fast:brass_gear_mk1", "fast:factory_nameplate", "fast:steam_pressure_gauge",
            "fast:retired_worker_medal", "fast:drift_bottle", "fast:foreign_coin",
            "fast:unsent_postcard", "fast:faded_travel_map");

    /** 稀有食材：熔岩钓 / 星露谷钓的鱼（价表里都带「食物原料」，普通卖家不带）。 */
    private static final List<String> rareIngredientIds = List.of(
            "lavafishing:agni_fish", "lavafishing:yeti_crab", "lavafishing:steam_flying_fish",
            "lavafishing:scaly_foot_snail", "lavafishing:quartz_fish", "lavafishing:lava_lamprey",
            "lavafishing:obsidian_sword_fish", "lavafishing:flame_squat_lobster", "lavafishing:arowana_fish",
            "stardew_fishing:blazing_oarfish", "stardew_fishing:chromatic_arapaima",
            "stardew_fishing:crystalline_snakehead", "stardew_fishing:cyclops_mahimahi",
            "stardew_fishing:demon_gar", "stardew_fishing:golden_snook", "stardew_fishing:goliath_grouper",
            "stardew_fishing:sabretoothed_tigerfish", "stardew_fishing:storm_tarpon",
            "stardew_fishing:vampire_payara");

    /**
     * 一种身份。
     *
     * @param id           内部 id（日志 / 对话键用）
     * @param nameKey      显示名翻译键（作为交易名字的后半段）
     * @param categories   肯带的普通货品类
     * @param junkIds      肯带的旧货物品 id
     * @param rareIds      身份专属的稀有物品（收藏品 / 稀有食材，低概率顶掉一格）
     * @param extra        额外的单件判定（书、唱片、石材这类只能按 id 认的）
     * @param weight       身份基础权重
     * @param displayGroup 展示柜里哪个品类会抬高这位客人的出现概率
     */
    public record Identity(String id, String nameKey, List<String> categories, Set<String> junkIds,
                           List<String> rareIds, Predicate<ItemStack> extra, double weight,
                           String displayGroup) {
    }

    /**
     * 报价倾向。
     *
     * <p>倍率是<b>百分数</b>（55 = 0.55 倍），四档权重照需求表：15 / 55 / 20 / 10。</p>
     */
    public record Mood(String id, int minPercent, int maxPercent, double weight) {
    }

    private static final List<Mood> moods = List.of(
            new Mood("hurried", 55, 75, 15.0D),
            new Mood("normal", 80, 100, 55.0D),
            new Mood("clueless", 70, 135, 20.0D),
            new Mood("reluctant", 115, 150, 10.0D));

    private static final List<Identity> identities = List.of(
            // 搬家居民：家具、生活用品、建筑材料、古物、快递
            new Identity("moving", "pawnshop.liquidation.identity.moving",
                    List.of(PawnshopCategories.material, PawnshopCategories.storage),
                    Set.of("fast:old_furniture", "fast:muddy_antique", "fast:unclaimed_parcel"),
                    List.of("fast:chipped_teacup"),
                    stack -> hasIdWord(stack, "furniture", "cabinet", "chair", "table", "sofa", "bed",
                            "lantern", "candle", "flower_pot", "carpet", "painting", "item_frame",
                            "banner", "shelf", "clock"),
                    20.0D, PawnshopCategories.storage),
            // 退休矿工：矿物、煤炭、石材、蒙尘矿石
            new Identity("miner", "pawnshop.liquidation.identity.miner",
                    List.of(PawnshopCategories.mineral),
                    Set.of("fast:dusty_ore"),
                    List.of(),
                    stack -> hasIdWord(stack, "stone", "cobblestone", "deepslate", "granite", "diorite",
                            "andesite", "tuff", "basalt", "calcite", "gravel"),
                    18.0D, PawnshopCategories.mineral),
            // 倒闭餐厅老板：食材、厨具、家具
            new Identity("restaurant", "pawnshop.liquidation.identity.restaurant",
                    List.of(PawnshopCategories.food, PawnshopCategories.foodMaterial,
                            PawnshopCategories.tool),
                    Set.of("fast:old_furniture"),
                    rareIngredientIds,
                    stack -> hasIdWord(stack, "pot", "pan", "skillet", "knife", "cooking", "cutting_board",
                            "furniture", "cabinet", "chair", "sofa", "stool", "counter", "bed", "shelf"),
                    15.0D, PawnshopCategories.food),
            // 工厂清算人：工业材料、损坏设备、工业箱
            new Identity("factory", "pawnshop.liquidation.identity.factory",
                    List.of(PawnshopCategories.mechanical, PawnshopCategories.storage,
                            PawnshopCategories.material),
                    Set.of("fast:broken_machine", "fast:industrial_crate"),
                    List.of("fast:retired_worker_medal"),
                    null,
                    15.0D, PawnshopCategories.mechanical),
            // 收藏家后代：装饰品、书、唱片、古物、收藏品
            new Identity("collector", "pawnshop.liquidation.identity.collector",
                    List.of(PawnshopCategories.armor, PawnshopCategories.storage),
                    Set.of("fast:muddy_antique"),
                    collectibleIds,
                    stack -> hasIdWord(stack, "painting", "item_frame", "flower_pot", "candle", "lantern",
                            "book", "music_disc", "banner", "armor_stand", "decorative",
                            "clock", "vase", "statue"),
                    14.0D, PawnshopCategories.armor),
            // 旧货商：混合商品和各种旧货
            new Identity("junk_dealer", "pawnshop.liquidation.identity.junk_dealer",
                    List.of(),
                    Set.of("fast:dusty_ore", "fast:muddy_antique", "fast:rusty_parts",
                            "fast:old_furniture", "fast:broken_machine", "fast:unclaimed_parcel",
                            "fast:junk_sack", "fast:industrial_crate"),
                    List.of(),
                    stack -> true,
                    18.0D, PawnshopCategories.junk));

    private PawnshopLiquidation() {
    }

    // ------------------------------------------------------------------
    // 查询 / 对话
    // ------------------------------------------------------------------

    /** 全部身份（下标即 {@link LiquidationState#identityIndex()}）。 */
    public static List<Identity> identities() {
        return identities;
    }

    /** 全部报价倾向（下标即 {@link LiquidationState#moodIndex()}）。 */
    public static List<Mood> moods() {
        return moods;
    }

    /** 身份在表里的下标；未知返回 0。 */
    public static int identityIndex(Identity identity) {
        int index = identities.indexOf(identity);
        return index < 0 ? 0 : index;
    }

    /** 报价倾向在表里的下标；未知返回 0。 */
    public static int moodIndex(Mood mood) {
        int index = moods.indexOf(mood);
        return index < 0 ? 0 : index;
    }

    /** 身份 × 报价倾向的台词翻译键。 */
    public static String talkKey(int identityIndex, int moodIndex) {
        Identity identity = identities.get(Math.floorMod(identityIndex, identities.size()));
        Mood mood = moods.get(Math.floorMod(moodIndex, moods.size()));
        return "pawnshop.liquidation.talk." + identity.id() + "." + mood.id();
    }

    // ------------------------------------------------------------------
    // 抽取
    // ------------------------------------------------------------------

    /** 摇一位清仓客人的身份。 */
    public static Identity rollIdentity(RandomSource random) {
        return rollIdentity(random, null, -1);
    }

    /**
     * 摇一位清仓客人的身份，<b>展示柜会影响概率</b>。
     *
     * <p>店里摆着某类货，对应的清仓客人更容易上门：权重按该品类的陈列价值抬高
     * （{@code 1 + 价值/200}，最多 4 倍）。没开店 / 客户端传 null 时退回基础权重。</p>
     */
    public static Identity rollIdentity(RandomSource random, @Nullable Level level, int globalSlot) {
        double total = 0.0D;
        double[] weights = new double[identities.size()];
        for (int i = 0; i < identities.size(); i++) {
            Identity identity = identities.get(i);
            double weight = identity.weight();
            if (level != null && globalSlot >= 0) {
                int display = PawnshopGoods.displayValue(level, globalSlot, identity.displayGroup());
                weight *= 1.0D + Math.min(3.0D, display / 200.0D);
            }
            weights[i] = weight;
            total += weight;
        }
        double roll = random.nextDouble() * total;
        for (int i = 0; i < identities.size(); i++) {
            roll -= weights[i];
            if (roll <= 0.0D) {
                return identities.get(i);
            }
        }
        return identities.get(identities.size() - 1);
    }

    /** 摇一档报价倾向。 */
    public static Mood rollMood(RandomSource random) {
        double total = 0.0D;
        for (Mood mood : moods) {
            total += mood.weight();
        }
        double roll = random.nextDouble() * total;
        for (Mood mood : moods) {
            roll -= mood.weight();
            if (roll <= 0.0D) {
                return mood;
            }
        }
        return moods.get(moods.size() - 1);
    }

    /** 档位对应的报价倍率（百分数）。 */
    public static int rateOf(Mood mood, RandomSource random) {
        int span = mood.maxPercent() - mood.minPercent();
        return mood.minPercent() + (span <= 0 ? 0 : random.nextInt(span + 1));
    }

    // ------------------------------------------------------------------
    // 配货
    // ------------------------------------------------------------------

    /**
     * 按身份和档位配一整批货。
     *
     * <table>
     *   <tr><th>档次</th><th>商品种类</th><th>旧货叠数</th></tr>
     *   <tr><td>T1</td><td>5 ~ 9</td><td>1 ~ 4</td></tr>
     *   <tr><td>T2</td><td>8 ~ 15</td><td>3 ~ 8</td></tr>
     *   <tr><td>T3</td><td>12 ~ 24</td><td>6 ~ 16</td></tr>
     * </table>
     *
     * <p>不是每一批都装满货架：种类数本身随机，普通货不够时宁可少摆也不硬凑。
     * 旧货叠数超过旧货种类时允许重复（三叠蒙尘矿石是合理的），普通货不重复。</p>
     *
     * <p>配完再按额度收口：报价压到 {@code targetValue} 附近，超了就从最贵的一叠开始丢，
     * 丢到只剩一格还超就退成这一批身份里最便宜的一件。<b>额度只决定「带多少货」，
     * 不决定「来不来」</b> —— 清仓客人是普通卖家的变种，钱不够也照样上门。</p>
     */
    public static List<ItemStack> rollBatch(Level level, Identity identity, RandomSource random,
                                            int tier, int ratePercent, int targetValue) {
        return rollBatch(level, identity, random, tier, ratePercent, targetValue, true);
    }

    /**
     * 同上，{@code allowRare=false} 时不掷稀有物品（开局第一单用：那是「低价基础货」的入门交易，
     * 不该一上来就塞一件几百星银的收藏品）。
     */
    public static List<ItemStack> rollBatch(Level level, Identity identity, RandomSource random,
                                            int tier, int ratePercent, int targetValue, boolean allowRare) {
        List<Item> junk = new ArrayList<>();
        for (String id : identity.junkIds()) {
            Item item = itemOf(id);
            if (item != null) {
                junk.add(item);
            }
        }
        List<ItemStack> normal = normalPool(level, identity);
        shuffle(junk, random);
        shuffle(normal, random);

        int kindsMin;
        int kindsMax;
        int junkMin;
        int junkMax;
        switch (tier) {
            case 3 -> {
                kindsMin = 12;
                kindsMax = 24;
                junkMin = 6;
                junkMax = 16;
            }
            case 2 -> {
                kindsMin = 8;
                kindsMax = 15;
                junkMin = 3;
                junkMax = 8;
            }
            default -> {
                kindsMin = 5;
                kindsMax = 9;
                junkMin = 1;
                junkMax = 4;
            }
        }

        int kinds = Math.min(maxStacks, kindsMin + random.nextInt(kindsMax - kindsMin + 1));
        int junkStacks = junk.isEmpty() ? 0
                : Math.min(kinds, junkMin + random.nextInt(junkMax - junkMin + 1));
        // 普通货池空了（价表缺这类货）就整批都是旧货，总比空手强
        if (normal.isEmpty()) {
            junkStacks = junk.isEmpty() ? 0 : kinds;
        } else if (junkStacks >= kinds) {
            // 普通货池有货就至少留一格给它 ——「混合商品」不能变成纯旧货
            junkStacks = kinds - 1;
        }

        List<ItemStack> batch = new ArrayList<>(kinds);
        // 旧货叠数可能超过旧货种类：按整轮洗牌的方式铺，保证各种旧货都匀得上
        List<Item> junkBag = new ArrayList<>();
        while (junkBag.size() < junkStacks && !junk.isEmpty()) {
            List<Item> cycle = new ArrayList<>(junk);
            shuffle(cycle, random);
            junkBag.addAll(cycle);
        }
        for (int i = 0; i < junkStacks; i++) {
            batch.add(stackOf(junkBag.get(i), random));
        }
        for (int i = 0; i < normal.size() && batch.size() < kinds; i++) {
            batch.add(stackOf(normal.get(i).getItem(), random));
        }
        // 稀有收藏品：身份专属，低概率顶掉一格，给清仓客人留一点「翻到宝」的用处
        if (allowRare && !identity.rareIds().isEmpty() && !batch.isEmpty()
                && random.nextFloat() < rareChance) {
            Item rare = itemOf(identity.rareIds().get(random.nextInt(identity.rareIds().size())));
            if (rare != null) {
                batch.set(random.nextInt(batch.size()), new ItemStack(rare));
            }
        }
        shuffle(batch, random);
        return trimToTarget(batch, junk, normal, ratePercent, targetValue, identity.rareIds());
    }

    /**
     * 把整批报价压到额度附近：先丢最贵的整叠，再退到最便宜的一件。
     *
     * <p>只动「带几件货」，不动报价倍率 —— 倍率是这位客人的语气，不能因为买家没钱就改口。
     * 压不到额度也不会空手回去：最便宜的一件照样摆上货架。</p>
     */
    private static List<ItemStack> trimToTarget(List<ItemStack> batch, List<Item> junk,
                                               List<ItemStack> normal, int ratePercent, int targetValue,
                                               List<String> rareIds) {
        if (batch.isEmpty()) {
            return List.of();
        }
        while (batch.size() > 1 && PawnshopPricing.liquidationQuote(batch, ratePercent) > targetValue) {
            int worst = -1;
            int worstValue = -1;
            for (int i = 0; i < batch.size(); i++) {
                // 收藏品 / 稀有食材不参与压价：翻到的宝贝不能被「预算不够」吃掉
                if (isProtected(batch.get(i), rareIds)) {
                    continue;
                }
                int value = PawnshopPrices.priceOf(batch.get(i)) * batch.get(i).getCount();
                if (value > worstValue) {
                    worstValue = value;
                    worst = i;
                }
            }
            if (worst < 0) {
                break;
            }
            batch.remove(worst);
        }
        if (PawnshopPricing.liquidationQuote(batch, ratePercent) <= targetValue
                || batch.stream().anyMatch(stack -> isProtected(stack, rareIds))) {
            return batch;
        }
        // 剩的这一叠也超额度：换成这一批身份里最便宜的一件，人还是得来
        ItemStack cheapest = cheapestOf(junk, normal);
        return List.of(cheapest.isEmpty() ? batch.get(0) : cheapest);
    }

    /** 这一批候选里最便宜的一件（1 个）。 */
    private static ItemStack cheapestOf(List<Item> junk, List<ItemStack> normal) {
        ItemStack best = ItemStack.EMPTY;
        int bestPrice = Integer.MAX_VALUE;
        for (Item item : junk) {
            ItemStack stack = new ItemStack(item);
            int price = PawnshopPrices.priceOf(stack);
            if (price > 0 && price < bestPrice) {
                bestPrice = price;
                best = stack;
            }
        }
        for (ItemStack stack : normal) {
            int price = PawnshopPrices.priceOf(stack);
            if (price > 0 && price < bestPrice) {
                bestPrice = price;
                best = stack.copyWithCount(1);
            }
        }
        return best;
    }

    /** 稀有物品（收藏品 / 身份专属稀有食材）不参与压价，也不能被预算挤掉。 */
    private static boolean isProtected(ItemStack stack, List<String> rareIds) {
        if (stack.getItem() instanceof CollectibleItem) {
            return true;
        }
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return key != null && rareIds.contains(key.toString());
    }

    /** 身份肯带的普通货（一件一份，去重后交给上层抽取）。 */
    private static List<ItemStack> normalPool(Level level, Identity identity) {
        List<ItemStack> pool = new ArrayList<>();
        for (ItemStack candidate : PawnshopPrices.pool()) {
            if (candidate.isEmpty() || PawnshopPrices.priceOf(candidate) <= 0) {
                continue;
            }
            if (candidate.getItem() instanceof JunkItem) {
                continue;
            }
            if (matches(level, identity, candidate)) {
                pool.add(candidate.copyWithCount(1));
            }
        }
        return pool;
    }

    private static boolean matches(Level level, Identity identity, ItemStack stack) {
        if (identity.extra() != null && identity.extra().test(stack)) {
            return true;
        }
        for (String category : identity.categories()) {
            if (PawnshopCategories.inGroup(level, category, stack)) {
                return true;
            }
        }
        return false;
    }

    /** 一格的件数：旧货 1~3；普通货按价格贵少便宜多。 */
    private static ItemStack stackOf(Item item, RandomSource random) {
        ItemStack stack = new ItemStack(item);
        int count;
        if (item instanceof JunkItem) {
            count = 1 + random.nextInt(3);
        } else {
            int price = PawnshopPrices.priceOf(stack);
            count = 1 + random.nextInt(price >= 100 ? 2 : 6);
        }
        stack.setCount(Math.max(1, Math.min(count, stack.getMaxStackSize())));
        return stack;
    }

    private static <T> void shuffle(List<T> list, RandomSource random) {
        for (int i = list.size() - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            Collections.swap(list, i, j);
        }
    }

    @Nullable
    private static Item itemOf(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        if (key == null) {
            return null;
        }
        Item item = BuiltInRegistries.ITEM.get(key);
        return item == null || item == net.minecraft.world.item.Items.AIR ? null : item;
    }

    /** 物品 id 的词根里有没有这些词（书、唱片、石器这类没有品类的货只能这么认）。 */
    private static boolean hasIdWord(ItemStack stack, String... words) {
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (key == null) {
            return false;
        }
        String path = key.getPath();
        for (String word : words) {
            if (path.contains(word)) {
                return true;
            }
        }
        return false;
    }
}
