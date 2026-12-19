package com.main.fast.pawnshop.junk;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 旧货产物池：读 {@code data/fast/pawnshop/junk_pools.json}，校验后供服务端抽取。
 *
 * <p>一个旧货可以有多种处理路线（{@code manual} / {@code machine} / {@code repair} / {@code box}），
 * 每条路线独立配置件数、产物、权重。旧货本身只是普通物品，抽取结果、消耗与发放全部在服务端完成，
 * 客户端不参与任何决定。</p>
 *
 * <p>校验是硬性的：物品不存在、权重 ≤ 0、数量区间非法、产物池为空、产出旧货自身，
 * 都会在加载时抛错并把这个池标成不可用 —— 抽取时会直接失败，<b>不会先吞掉旧货</b>。</p>
 */
public final class JunkPools {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation configId = new ResourceLocation("fast", "pawnshop/junk_pools.json");

    /** 产物池配置的加载结果；null 表示还没加载过。 */
    private static Map<Item, Pool> pools;

    private JunkPools() {
    }

    // ------------------------------------------------------------------
    // 数据模型
    // ------------------------------------------------------------------

    /** 单个产物条目：抽中后给 {@code [min,max]} 个。 */
    public record Entry(Item item, int min, int max, double weight, int maxPerPack) {
        int rollCount(RandomSource random) {
            return max <= min ? min : min + random.nextInt(max - min + 1);
        }
    }

    /** 主题：每份旧货只抽一个主题，之后所有件都在该主题内抽。 */
    public record Theme(String id, double weight, List<Entry> entries) {
    }

    /** 一条处理路线。{@code themeDraw} 为真时用 {@code themes}，否则用 {@code entries}。 */
    public record Route(String id, int drawMin, int drawMax, boolean unique, boolean themeDraw,
                        List<Entry> entries, List<Theme> themes) {
        int rollDraws(RandomSource random) {
            return drawMax <= drawMin ? drawMin : drawMin + random.nextInt(drawMax - drawMin + 1);
        }
    }

    /** 一个旧货的完整配置。{@code useRoute} 非空才允许右键直接处理。 */
    public record Pool(Item item, int referencePrice, String useRoute, Map<String, Route> routes) {
        public Route route(String id) {
            return id == null ? null : routes.get(id);
        }
    }

    // ------------------------------------------------------------------
    // 查询
    // ------------------------------------------------------------------

    /** 某件物品对应的产物池；不是旧货或配置缺失时返回 null。 */
    public static Pool poolOf(Item item) {
        ensure();
        return pools.get(item);
    }

    /** 所有已加载的旧货物品。 */
    public static Set<Item> junkItems() {
        ensure();
        return pools.keySet();
    }

    /** 丢掉缓存，下次访问重新读配置。 */
    public static void invalidate() {
        pools = null;
    }

    /**
     * 服务端抽一次：返回这一份旧货应该掉出的全部物品。
     *
     * <p>返回空列表代表「抽不出来」（池缺失、路线不存在、产物全被限制）。调用方必须先判空
     * 再消耗旧货，否则就是吞物品。</p>
     */
    public static List<ItemStack> roll(Pool pool, String routeId, RandomSource random) {
        Route route = pool.route(routeId);
        if (route == null) {
            LOGGER.error("[pawnshop/junk] {} 没有路线 {}，本次不处理", idOf(pool.item()), routeId);
            return List.of();
        }

        List<Entry> source = route.themeDraw() ? pickTheme(route.themes(), random) : route.entries();
        if (source.isEmpty()) {
            return List.of();
        }

        int draws = route.rollDraws(random);
        Map<Item, Integer> totals = new LinkedHashMap<>();
        List<Entry> available = new ArrayList<>(source);

        for (int i = 0; i < draws; i++) {
            List<Entry> candidates = new ArrayList<>(available.size());
            for (Entry entry : available) {
                int got = totals.getOrDefault(entry.item(), 0);
                if (entry.maxPerPack() <= 0 || got < entry.maxPerPack()) {
                    candidates.add(entry);
                }
            }
            if (candidates.isEmpty()) {
                break;
            }
            Entry pick = pickWeighted(candidates, random);
            int count = pick.rollCount(random);
            if (pick.maxPerPack() > 0) {
                count = Math.min(count, pick.maxPerPack() - totals.getOrDefault(pick.item(), 0));
            }
            if (count <= 0) {
                continue;
            }
            totals.merge(pick.item(), count, Integer::sum);
            if (route.unique()) {
                available.remove(pick);
            }
        }

        List<ItemStack> drops = new ArrayList<>(totals.size());
        for (Map.Entry<Item, Integer> entry : totals.entrySet()) {
            drops.add(new ItemStack(entry.getKey(), entry.getValue()));
        }
        return drops;
    }

    private static List<Entry> pickTheme(List<Theme> themes, RandomSource random) {
        double total = 0.0D;
        for (Theme theme : themes) {
            total += theme.weight();
        }
        if (total <= 0.0D) {
            return List.of();
        }
        double roll = random.nextDouble() * total;
        for (Theme theme : themes) {
            roll -= theme.weight();
            if (roll <= 0.0D) {
                return theme.entries();
            }
        }
        return themes.get(themes.size() - 1).entries();
    }

    private static Entry pickWeighted(List<Entry> entries, RandomSource random) {
        double total = 0.0D;
        for (Entry entry : entries) {
            total += entry.weight();
        }
        double roll = random.nextDouble() * total;
        for (Entry entry : entries) {
            roll -= entry.weight();
            if (roll <= 0.0D) {
                return entry;
            }
        }
        return entries.get(entries.size() - 1);
    }

    // ------------------------------------------------------------------
    // 加载与校验
    // ------------------------------------------------------------------

    private static void ensure() {
        if (pools != null) {
            return;
        }
        Map<Item, Pool> loaded = new HashMap<>();
        try (InputStream in = JunkPools.class.getResourceAsStream("/data/" + configId.getNamespace()
                + "/" + configId.getPath())) {
            if (in == null) {
                LOGGER.error("[pawnshop/junk] 找不到 {}，旧货全部不可用", configId);
                pools = Map.of();
                return;
            }
            JsonObject root = JsonParser.parseReader(
                    new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject poolObjects = root.getAsJsonObject("pools");
            if (poolObjects == null) {
                LOGGER.error("[pawnshop/junk] {} 缺 pools 字段", configId);
                pools = Map.of();
                return;
            }
            int ok = 0;
            for (Map.Entry<String, JsonElement> element : poolObjects.entrySet()) {
                String id = element.getKey();
                Item item = BuiltInRegistries.ITEM.get(ResourceLocation.tryParse(id));
                if (item == null || item == Items.AIR) {
                    LOGGER.error("[pawnshop/junk] 池 {} 的物品不存在，跳过", id);
                    continue;
                }
                try {
                    Pool pool = parsePool(id, item, element.getValue().getAsJsonObject());
                    loaded.put(item, pool);
                    ok++;
                } catch (RuntimeException exception) {
                    LOGGER.error("[pawnshop/junk] 池 {} 配置有误，本次不可用：{}", id, exception.getMessage());
                }
            }
            LOGGER.info("[pawnshop/junk] 旧货产物池加载 {} / {} 个", ok, poolObjects.size());
        } catch (Exception exception) {
            LOGGER.error("[pawnshop/junk] 读 {} 失败", configId, exception);
            pools = Map.of();
            return;
        }
        pools = loaded;
    }

    private static Pool parsePool(String id, Item item, JsonObject body) {
        int reference = requireInt(body, "referencePrice", id + ".referencePrice");
        if (reference <= 0) {
            throw new IllegalArgumentException("referencePrice 必须 > 0");
        }
        String useRoute = body.has("useRoute") ? body.get("useRoute").getAsString() : null;

        JsonObject routeObjects = body.getAsJsonObject("routes");
        if (routeObjects == null || routeObjects.size() == 0) {
            throw new IllegalArgumentException("routes 不能为空");
        }

        Map<String, Route> routes = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> element : routeObjects.entrySet()) {
            String key = element.getKey();
            routes.put(key, parseRoute(id + ".routes." + key, key, element.getValue().getAsJsonObject()));
        }
        if (useRoute != null && !routes.containsKey(useRoute)) {
            throw new IllegalArgumentException("useRoute=" + useRoute + " 在 routes 里不存在");
        }
        return new Pool(item, reference, useRoute, Map.copyOf(routes));
    }

    private static Route parseRoute(String path, String routeId, JsonObject body) {
        int[] draws = requireRange(body, "draws", path + ".draws");
        boolean unique = body.has("unique") && body.get("unique").getAsBoolean();
        boolean themeDraw = body.has("themeDraw") && body.get("themeDraw").getAsBoolean();

        List<Entry> entries = List.of();
        List<Theme> themes = List.of();

        if (themeDraw) {
            JsonArray themeArray = body.getAsJsonArray("themes");
            if (themeArray == null || themeArray.size() == 0) {
                throw new IllegalArgumentException(path + " 开了 themeDraw 但 themes 为空");
            }
            List<Theme> parsed = new ArrayList<>(themeArray.size());
            double total = 0.0D;
            for (int i = 0; i < themeArray.size(); i++) {
                JsonObject one = themeArray.get(i).getAsJsonObject();
                String themeId = one.has("id") ? one.get("id").getAsString() : "theme#" + i;
                double weight = requireWeight(one, path + ".themes[" + i + "]");
                List<Entry> themeEntries = parseEntries(one.getAsJsonArray("entries"), path + ".themes[" + i + "]");
                parsed.add(new Theme(themeId, weight, themeEntries));
                total += weight;
            }
            if (total <= 0.0D) {
                throw new IllegalArgumentException(path + " 主题权重总和必须 > 0");
            }
            themes = List.copyOf(parsed);
        } else {
            entries = parseEntries(body.getAsJsonArray("entries"), path);
        }

        return new Route(routeId, draws[0], draws[1], unique, themeDraw, entries, themes);
    }

    private static List<Entry> parseEntries(JsonArray array, String path) {
        if (array == null || array.size() == 0) {
            throw new IllegalArgumentException(path + " 的产物池为空");
        }
        Set<Item> seen = new LinkedHashSet<>();
        List<Entry> parsed = new ArrayList<>(array.size());
        for (int i = 0; i < array.size(); i++) {
            JsonObject one = array.get(i).getAsJsonObject();
            String where = path + ".entries[" + i + "]";
            if (!one.has("item")) {
                throw new IllegalArgumentException(where + " 缺 item");
            }
            ResourceLocation key = ResourceLocation.tryParse(one.get("item").getAsString());
            Item item = key == null ? null : BuiltInRegistries.ITEM.get(key);
            if (item == null || item == Items.AIR) {
                throw new IllegalArgumentException(where + " 物品不存在：" + one.get("item").getAsString());
            }
            if (item instanceof JunkItem) {
                throw new IllegalArgumentException(where + " 不允许产出旧货自身：" + key);
            }
            int[] count = requireRange(one, "count", where + ".count");
            double weight = requireWeight(one, where);
            int maxPerPack = one.has("maxPerPack") ? one.get("maxPerPack").getAsInt() : 0;
            if (maxPerPack < 0) {
                throw new IllegalArgumentException(where + " maxPerPack 不能为负");
            }
            if (!seen.add(item)) {
                LOGGER.warn("[pawnshop/junk] {} 重复出现同一个物品 {}，权重会叠加", where, key);
            }
            parsed.add(new Entry(item, count[0], count[1], weight, maxPerPack));
        }
        return List.copyOf(parsed);
    }

    private static int[] requireRange(JsonObject body, String field, String path) {
        JsonArray array = body.getAsJsonArray(field);
        if (array == null || array.size() != 2) {
            throw new IllegalArgumentException(path + " 必须是 [最小, 最大] 两个整数");
        }
        int min = array.get(0).getAsInt();
        int max = array.get(1).getAsInt();
        if (min < 1 || max < min) {
            throw new IllegalArgumentException(path + " 区间非法：[" + min + ", " + max + "]");
        }
        return new int[]{min, max};
    }

    private static int requireInt(JsonObject body, String field, String path) {
        if (!body.has(field)) {
            throw new IllegalArgumentException(path + " 缺失");
        }
        return body.get(field).getAsInt();
    }

    private static double requireWeight(JsonObject body, String path) {
        if (!body.has("weight")) {
            throw new IllegalArgumentException(path + " 缺 weight");
        }
        double weight = body.get("weight").getAsDouble();
        if (!(weight > 0.0D)) {
            throw new IllegalArgumentException(path + " weight 必须 > 0，当前 " + weight);
        }
        return weight;
    }

    private static String idOf(Item item) {
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(item);
        return key == null ? "unknown" : key.toString();
    }
}
