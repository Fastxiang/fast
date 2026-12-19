package com.main.fast.pawnshop;

import com.github.tartaricacid.touhoulittlemaid.item.ItemSmartSlab;
import com.main.fast.pawnshop.item.ShopContractItem;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 主世界与当铺维度之间切换的玩家物品状态。
 *
 * <p>隔离三样东西：<b>物品栏</b>、<b>末影箱</b>、<b>饰品栏（Curios）</b>。
 * 末影饰品（{@code ender_bonus.js}）是放在末影箱里、按箱内物品扫描生效的，
 * 所以换掉末影箱内容就等于隔离了饰品本身；经验、药水、生命都不动。</p>
 *
 * <p>快照存进 {@link PawnshopSavedData} 并立即落盘，
 * 中途崩服/掉线也不会把主世界的东西弄丢。</p>
 */
public final class PawnshopPlayerState {

    /**
     * Forge 只在死亡重生时复制 ForgeData 里的 {@code PlayerPersisted} 子树
     * （{@code ServerPlayer#restoreFrom}），一次性发放标记必须写在这里。
     * 直接写在根上死一次就没了，再进旧店会重复发接客铃 / 退筑魔镐 / 床。
     */
    private static final String PERSISTED = "PlayerPersisted";

    /** 读一次性标记；旧档的标记还留在根上时顺手迁进 PlayerPersisted。 */
    public static boolean flag(ServerPlayer player, String key) {
        CompoundTag root = player.getPersistentData();
        CompoundTag persisted = root.contains(PERSISTED, Tag.TAG_COMPOUND)
                ? root.getCompound(PERSISTED) : null;
        if (persisted != null && persisted.getBoolean(key)) {
            return true;
        }
        if (root.getBoolean(key)) {
            root.remove(key);
            persisted(player).putBoolean(key, true);
            return true;
        }
        return false;
    }

    public static void setFlag(ServerPlayer player, String key) {
        persisted(player).putBoolean(key, true);
    }

    /** 两处都清：根上的旧档标记和 PlayerPersisted 里迁移过的都要删掉。 */
    public static void clearFlag(ServerPlayer player, String key) {
        CompoundTag root = player.getPersistentData();
        root.remove(key);
        if (root.contains(PERSISTED, Tag.TAG_COMPOUND)) {
            root.getCompound(PERSISTED).remove(key);
        }
    }

    /** 读字符串标记（个人营生 / 上次结算的队伍），同样兼容旧档的根位置。 */
    public static String string(ServerPlayer player, String key) {
        CompoundTag root = player.getPersistentData();
        CompoundTag persisted = root.contains(PERSISTED, Tag.TAG_COMPOUND)
                ? root.getCompound(PERSISTED) : null;
        if (persisted != null && !persisted.getString(key).isEmpty()) {
            return persisted.getString(key);
        }
        String legacy = root.getString(key);
        if (!legacy.isEmpty()) {
            root.remove(key);
            persisted(player).putString(key, legacy);
        }
        return legacy;
    }

    public static void setString(ServerPlayer player, String key, String value) {
        persisted(player).putString(key, value);
    }

    /** 读整型标记（整维重置版本号），死亡重生后仍要保留，否则会误判成漏做重置。 */
    public static int number(ServerPlayer player, String key) {
        CompoundTag root = player.getPersistentData();
        CompoundTag persisted = root.contains(PERSISTED, Tag.TAG_COMPOUND)
                ? root.getCompound(PERSISTED) : null;
        if (persisted != null && persisted.contains(key, Tag.TAG_ANY_NUMERIC)) {
            return persisted.getInt(key);
        }
        if (root.contains(key, Tag.TAG_ANY_NUMERIC)) {
            int legacy = root.getInt(key);
            root.remove(key);
            persisted(player).putInt(key, legacy);
            return legacy;
        }
        return 0;
    }

    public static void setNumber(ServerPlayer player, String key, int value) {
        persisted(player).putInt(key, value);
    }

    private static CompoundTag persisted(ServerPlayer player) {
        CompoundTag root = player.getPersistentData();
        if (root.contains(PERSISTED, Tag.TAG_COMPOUND)) {
            return root.getCompound(PERSISTED);
        }
        CompoundTag tag = new CompoundTag();
        root.put(PERSISTED, tag);
        return tag;
    }

    public static CompoundTag capture(ServerPlayer player) {
        CompoundTag tag = new CompoundTag();
        tag.put("Inventory", player.getInventory().save(new ListTag()));
        tag.put("EnderChest", saveEnderChest(player));
        PawnshopCurios.capture(player, tag);
        return tag;
    }

    public static void restore(ServerPlayer player, CompoundTag tag) {
        player.getInventory().load(tag.getList("Inventory", Tag.TAG_COMPOUND));
        loadEnderChest(player, tag.getList("EnderChest", Tag.TAG_COMPOUND));
        PawnshopCurios.apply(player, tag);
        sync(player);
    }

    /** 进当铺：套上上一次离开时的当铺背包；第一次进来就是全空。 */
    public static void applyShopState(ServerPlayer player, CompoundTag shopState) {
        if (shopState != null) {
            restore(player, shopState);
            return;
        }
        player.getInventory().clearContent();
        clearEnderChest(player);
        PawnshopCurios.clear(player);
        sync(player);
    }

    /**
     * 从物品档里摘出跨维度物品，原档不再保留。
     *
     * <p>魂符（{@code touhou_little_maid:smart_slab}）和店铺契约都是跨维度共享的<b>同一份</b>：
     * 进当铺时从主世界档摘出来带走，离开时从当铺档摘出来带回主世界。
     * 在当铺里用掉，主世界就没有了，状态始终一致 —— 不像物品栏那样两边各存一套。</p>
     */
    public static List<ItemStack> extractCharms(CompoundTag origin) {
        List<ItemStack> charms = new ArrayList<>();
        if (origin == null || !origin.contains("Inventory", Tag.TAG_LIST)) {
            return charms;
        }
        ListTag inventory = origin.getList("Inventory", Tag.TAG_COMPOUND);
        for (int i = inventory.size() - 1; i >= 0; i--) {
            CompoundTag saved = inventory.getCompound(i);
            ItemStack stack = ItemStack.of(saved);
            if (stack.getItem() instanceof ItemSmartSlab || stack.getItem() instanceof ShopContractItem) {
                charms.add(stack);
                inventory.remove(i);
            }
        }
        return charms;
    }

    public static void addItems(ServerPlayer player, List<ItemStack> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        for (ItemStack stack : items) {
            if (stack.isEmpty()) {
                continue;
            }
            // 背包满时 add 会把没放进去的部分留在 stack 里；直接丢掉等于把跨维度物品弄丢，
            // 契约和魂符因此会在"两个世界都没了"，这里改成掉在脚下让玩家能捡回来
            if (!player.getInventory().add(stack)) {
                player.drop(stack, false);
            }
        }
        sync(player);
    }

    /**
     * 重置快照前抢救跨维度物品（魂符 / 店铺契约）。
     *
     * <p>这两件物品同一时刻只在玩家所在的那一边留一份，另一份在进店时就被摘走了。
     * 重置会把 {@code origins} / {@code shopStates} 整份清掉，如果某个快照恰好是
     * 唯一一份，清完就会「两个世界都没了」。这里在清档前把它们捞出来，
     * 玩家身上缺几份就补几份（按物品种类计数，已经有的不会重复发）。</p>
     */
    public static void rescueCharms(ServerPlayer player, CompoundTag... snapshots) {
        if (snapshots.length == 0) {
            return;
        }
        Map<Item, Integer> have = new HashMap<>();
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty()) {
                have.merge(stack.getItem(), 1, Integer::sum);
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (!stack.isEmpty()) {
                have.merge(stack.getItem(), 1, Integer::sum);
            }
        }

        List<ItemStack> rescued = new ArrayList<>();
        for (CompoundTag snapshot : snapshots) {
            if (snapshot == null) {
                continue;
            }
            for (ItemStack charm : extractCharms(snapshot)) {
                if (charm.isEmpty()) {
                    continue;
                }
                int owned = have.getOrDefault(charm.getItem(), 0);
                if (owned > 0) {
                    have.put(charm.getItem(), owned - 1);
                    continue;
                }
                rescued.add(charm);
            }
        }
        addItems(player, rescued);
    }

    /** 背包里的非空格数，诊断用。 */
    public static int countItems(ServerPlayer player) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty()) {
                count++;
            }
        }
        return count;
    }

    /** 背包里的魂符数（空壳也算），诊断用。 */
    public static int countCharms(ServerPlayer player) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty() && stack.getItem() instanceof ItemSmartSlab) {
                count++;
            }
        }
        return count;
    }

    private static ListTag saveEnderChest(ServerPlayer player) {
        ListTag list = new ListTag();
        Container chest = player.getEnderChestInventory();
        for (int i = 0; i < chest.getContainerSize(); i++) {
            ItemStack stack = chest.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            CompoundTag item = new CompoundTag();
            item.putByte("Slot", (byte) i);
            stack.save(item);
            list.add(item);
        }
        return list;
    }

    private static void loadEnderChest(ServerPlayer player, ListTag list) {
        Container chest = player.getEnderChestInventory();
        clearEnderChest(player);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag item = list.getCompound(i);
            int slot = item.getByte("Slot") & 255;
            if (slot < chest.getContainerSize()) {
                chest.setItem(slot, ItemStack.of(item));
            }
        }
    }

    private static void clearEnderChest(ServerPlayer player) {
        Container chest = player.getEnderChestInventory();
        for (int i = 0; i < chest.getContainerSize(); i++) {
            chest.setItem(i, ItemStack.EMPTY);
        }
    }

    private static void sync(ServerPlayer player) {
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        player.containerMenu.broadcastChanges();
    }

    private PawnshopPlayerState() {
    }
}
