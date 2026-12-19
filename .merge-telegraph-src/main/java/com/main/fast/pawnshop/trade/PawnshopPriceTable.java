package com.main.fast.pawnshop.trade;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * 玩家覆盖价表，放在 {@code config/fast/pawnshop_prices.json}。
 *
 * <p>默认是<b>空表</b>：所有价都来自 mod 自带的
 * {@code data/fast/pawnshop/data.json#basePrices}（唯一数据源）。想改某样东西的价，
 * 在这里加一条即可，覆盖同名的默认价；改完执行 {@code /pawnshop reloadprices} 或重启生效。</p>
 *
 * <pre>
 * {
 *   "schemaVersion": 4,
 *   "items": {
 *     "minecraft:wheat": { "price": 10 },
 *     "minecraft:cod": { "price": 20 }
 *   }
 * }
 * </pre>
 *
 * <p>品类不在这里配 —— 全部走 {@code data.json#categories}，见 {@link PawnshopCategories}。</p>
 */
public final class PawnshopPriceTable {

    private static final Logger logger = LogUtils.getLogger();
    /** 当前价表结构版本：4 = 只留玩家覆盖，默认价全部并入 data.json。 */
    private static final int currentSchema = 4;

    private static Map<Item, Integer> prices;

    private PawnshopPriceTable() {
    }

    public static Map<Item, Integer> prices() {
        ensure();
        return prices;
    }

    /** 丢掉缓存，下次访问重新读配置文件。 */
    public static void invalidate() {
        prices = null;
    }

    private static void ensure() {
        if (prices != null) {
            return;
        }
        load();
    }

    private static void load() {
        Map<Item, Integer> priceMap = new HashMap<>();
        Path file = FMLPaths.CONFIGDIR.get().resolve("fast").resolve("pawnshop_prices.json");

        try {
            if (!Files.exists(file)) {
                writeEmpty(file);
            }

            JsonObject config = JsonParser.parseString(
                    Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            config = migrate(file, config);
            JsonObject items = config.getAsJsonObject("items");
            if (items == null) {
                items = new JsonObject();
                config.add("items", items);
            }

            for (Map.Entry<String, JsonElement> entry : items.entrySet()) {
                ResourceLocation id = ResourceLocation.tryParse(entry.getKey());
                if (id == null || !entry.getValue().isJsonObject()) {
                    continue;
                }
                Item item = BuiltInRegistries.ITEM.get(id);
                if (item == Items.AIR && !"minecraft:air".equals(id.toString())) {
                    continue; // 表里有、但这个整合包没装那个模组
                }
                JsonObject obj = entry.getValue().getAsJsonObject();
                int price = obj.has("price") ? obj.get("price").getAsInt() : 0;
                if (price > 0) {
                    priceMap.put(item, price);
                }
            }
            logger.info("[fast] 当铺覆盖价表载入 {} 条：{}", priceMap.size(), file);
        } catch (Throwable e) {
            logger.warn("[fast] 当铺价表读取失败，本次只用默认价", e);
        }

        prices = priceMap;
    }

    /** 首次运行（或迁移后）写一份空覆盖表，只留注释当模板。 */
    private static void writeEmpty(Path file) {
        try {
            Files.createDirectories(file.getParent());
            JsonObject root = new JsonObject();
            root.addProperty("schemaVersion", currentSchema);
            com.google.gson.JsonArray comment = new com.google.gson.JsonArray();
            comment.add("玩家覆盖价表（2026-11-29 起默认空）。");
            comment.add("默认价全部来自 jar 内 data/fast/pawnshop/data.json#basePrices，这里只写要改的。");
            comment.add("格式：\"minecraft:wheat\": { \"price\": 10 }，价必须是正整数。");
            comment.add("改完 /pawnshop reloadprices 或重启生效。");
            root.add("_comment", comment);
            root.add("items", new JsonObject());
            String text = new GsonBuilder().setPrettyPrinting().create().toJson(root);
            Files.writeString(file, text + System.lineSeparator(), StandardCharsets.UTF_8);
        } catch (Throwable e) {
            logger.warn("[fast] 当铺覆盖价表创建失败", e);
        }
    }

    /**
     * 版本迁移：schemaVersion 落后的旧表自动备份并重建为空表。
     *
     * <p>v1 的 60 道成品菜各自写死了价，与统一公式冲突；v2 起成品不写价；
     * v3 把基础价整体 ×2；v4 起默认价全部并入 {@code data.json}，本文件只存玩家覆盖。
     * 旧表按原版本号备份成 {@code pawnshop_prices.json.v&lt;旧版本&gt;.bak}，
     * 玩家想找回手改过的价可以从备份里抄。</p>
     */
    private static JsonObject migrate(Path file, JsonObject config) {
        int version = config.has("schemaVersion") ? config.get("schemaVersion").getAsInt() : 1;
        if (version >= currentSchema) {
            return config;
        }
        try {
            Path backup = file.resolveSibling("pawnshop_prices.json.v" + version + ".bak");
            Files.copy(file, backup, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            writeEmpty(file);
            logger.info("[fast] 当铺覆盖价表升级到 v{}，旧表已备份到 {}", currentSchema, backup);
            return JsonParser.parseString(
                    Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Throwable e) {
            logger.warn("[fast] 当铺价表升级失败，继续用旧表", e);
            return config;
        }
    }
}
