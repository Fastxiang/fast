package com.main.fast.pawnshop.collectible;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.main.fast.pawnshop.block.DisplayRackBlock;
import com.main.fast.pawnshop.block.DisplayRackBlockEntity;
import com.main.fast.pawnshop.trade.PawnshopTradeData;
import com.main.fast.pawnshop.trade.StarSilver;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 收藏品注册表与两套进度。
 *
 * <p><b>图鉴收集</b>：{@code 曾经获得过} 就永久记在队伍账本里，卖掉也不会失去；
 * <b>展示套装</b>：必须真的摆在同一座展示柜结构里，拿走一件就当场失效。</p>
 *
 * <p>「部分看起来像收藏品的末影饰品」不进三套系列，但在这个维度同样算收藏品：
 * 名单写在 {@code data/fast/pawnshop/collectibles.json} 的 {@code foreign} 里，
 * 由整合包按末影饰品 id 维护，Java 侧只做识别与图鉴记录。</p>
 */
public final class PawnshopCollectibles {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation configId = new ResourceLocation("fast", "pawnshop/collectibles.json");

    /** 外系统（末影饰品等）视作收藏品的物品；null = 还没读过配置。 */
    private static Set<Item> foreign;

    private PawnshopCollectibles() {
    }

    // ------------------------------------------------------------------
    // 判定
    // ------------------------------------------------------------------

    /** 这件物品算不算收藏品（本模组的 12 件 + 配置里的 foreign 名单）。 */
    public static boolean isCollectible(ItemStack stack) {
        return stack != null && !stack.isEmpty() && isCollectible(stack.getItem());
    }

    public static boolean isCollectible(Item item) {
        return item instanceof CollectibleItem || foreignItems().contains(item);
    }

    /** 本模组收藏品所属系列；外系统收藏品返回 null。 */
    public static CollectibleSeries seriesOf(Item item) {
        return item instanceof CollectibleItem collectible
                ? CollectibleSeries.byId(collectible.seriesId()) : null;
    }

    /** 物品 id（{@code fast:stopped_watch} 这种形式）；取不到时返回空串。 */
    public static String idOf(ItemStack stack) {
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return key == null ? "" : key.toString();
    }

    // ------------------------------------------------------------------
    // 图鉴收集（永久）
    // ------------------------------------------------------------------

    /** 扫一遍背包，把新拿到的收藏品记进图鉴。 */
    public static void scanInventory(ServerPlayer player) {
        for (ItemStack stack : player.getInventory().items) {
            record(player, stack);
        }
        for (ItemStack stack : player.getInventory().offhand) {
            record(player, stack);
        }
    }

    /** 记一件收藏品；第一次见到时提示一句。 */
    public static void record(ServerPlayer player, ItemStack stack) {
        if (!isCollectible(stack)) {
            return;
        }
        String id = idOf(stack);
        if (id.isEmpty()) {
            return;
        }
        PawnshopTradeData.Account account = StarSilver.account(player);
        if (!account.collected.add(id)) {
            return;
        }
        PawnshopTradeData.get(player.server).markDirty();
        player.displayClientMessage(Component.translatable("message.fast.collectible.new",
                stack.getHoverName()), false);
    }

    /** 图鉴里已经记下的收藏品数量。 */
    public static int collectedCount(ServerPlayer player) {
        return StarSilver.account(player).collected.size();
    }

    // ------------------------------------------------------------------
    // 展示套装（实时）
    // ------------------------------------------------------------------

    /**
     * 这座展示柜结构里现在集齐了哪些系列。
     *
     * <p>相邻同朝向的柜子会连成一个大柜子，套装可以分散摆放；拆掉任意一块或拿走任意一件，
     * 下一次结算就不再返回这个系列。</p>
     */
    public static Set<String> displayedSeries(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel) || pos == null) {
            return Set.of();
        }
        Set<Item> present = new HashSet<>();
        for (BlockPos cursor : DisplayRackBlock.structurePositions(level, pos)) {
            if (level.getBlockEntity(cursor) instanceof DisplayRackBlockEntity rack) {
                for (int slot = 0; slot < rack.slots(); slot++) {
                    ItemStack stack = rack.getStack(slot);
                    if (!stack.isEmpty()) {
                        present.add(stack.getItem());
                    }
                }
            }
        }
        Set<String> done = new LinkedHashSet<>();
        for (CollectibleSeries series : CollectibleSeries.ALL) {
            boolean complete = true;
            for (String path : series.itemIds()) {
                Item item = BuiltInRegistries.ITEM.get(new ResourceLocation("fast", path));
                if (item == null || item == Items.AIR || !present.contains(item)) {
                    complete = false;
                    break;
                }
            }
            if (complete) {
                done.add(series.id());
            }
        }
        return done;
    }

    /**
     * 展示柜内容变了：重算套装，给最近的那位玩家播「集齐 / 缺件」提示。
     *
     * <p>只认玩家本人所在队伍，柜台本身没有归属字段，取最近玩家是这里最省事也最贴近
     * 「玩家在摆柜子」这个动作的判定。</p>
     */
    public static void onRackChanged(DisplayRackBlockEntity rack) {
        if (!(rack.getLevel() instanceof ServerLevel level)) {
            return;
        }
        BlockPos pos = rack.getBlockPos();
        ServerPlayer player = level.getNearestPlayer(pos.getX() + 0.5, pos.getY() + 0.5,
                pos.getZ() + 0.5, 16.0D, false) instanceof ServerPlayer found ? found : null;
        if (player == null) {
            return;
        }
        Set<String> done = displayedSeries(level, pos);
        PawnshopTradeData.Account account = StarSilver.account(player);
        for (String seriesId : done) {
            if (account.displayedSeries.add(seriesId)) {
                PawnshopTradeData.get(player.server).markDirty();
                player.displayClientMessage(Component.translatable("message.fast.collectible.set_done",
                        Component.translatable(CollectibleSeries.byId(seriesId).nameKey())), false);
            }
        }
        Set<String> broken = new HashSet<>(account.displayedSeries);
        broken.removeAll(done);
        for (String seriesId : broken) {
            account.displayedSeries.remove(seriesId);
            PawnshopTradeData.get(player.server).markDirty();
            player.displayClientMessage(Component.translatable("message.fast.collectible.set_broken",
                    Component.translatable(CollectibleSeries.byId(seriesId).nameKey())), false);
        }
    }

    // ------------------------------------------------------------------
    // 外系统名单
    // ------------------------------------------------------------------

    private static Set<Item> foreignItems() {
        if (foreign != null) {
            return foreign;
        }
        Set<Item> loaded = new HashSet<>();
        try (InputStream in = PawnshopCollectibles.class.getResourceAsStream("/data/" + configId.getNamespace()
                + "/" + configId.getPath())) {
            if (in == null) {
                foreign = Set.of();
                return foreign;
            }
            JsonObject root = JsonParser.parseReader(
                    new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray ids = root.getAsJsonArray("foreign");
            if (ids != null) {
                for (JsonElement element : ids) {
                    ResourceLocation key = ResourceLocation.tryParse(element.getAsString());
                    Item item = key == null ? null : BuiltInRegistries.ITEM.get(key);
                    if (item == null || item == Items.AIR) {
                        // 整合包没装那个末影饰品时跳过，不报错
                        continue;
                    }
                    loaded.add(item);
                }
            }
            LOGGER.info("[pawnshop/collectible] 外系统收藏品 {} 件", loaded.size());
        } catch (Exception exception) {
            LOGGER.error("[pawnshop/collectible] 读 {} 失败", configId, exception);
        }
        foreign = loaded;
        return foreign;
    }
}
