package com.main.fast.pawnshop;

import com.github.tartaricacid.touhoulittlemaid.item.ItemSmartSlab;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 主世界与当铺维度之间切换的玩家物品状态。
 *
 * <p>只隔离两样东西：<b>物品栏</b>和<b>末影箱</b>。
 * 末影饰品（{@code ender_bonus.js}）是放在末影箱里、按箱内物品扫描生效的，
 * 所以换掉末影箱内容就等于隔离了饰品本身；属性修饰符、经验、药水、生命都不动。</p>
 *
 * <p>快照存进 {@link PawnshopSavedData} 并立即落盘，
 * 中途崩服/掉线也不会把主世界的东西弄丢。</p>
 */
public final class PawnshopPlayerState {

    public static CompoundTag capture(ServerPlayer player) {
        CompoundTag tag = new CompoundTag();
        tag.put("Inventory", player.getInventory().save(new ListTag()));
        tag.put("EnderChest", saveEnderChest(player));
        return tag;
    }

    public static void restore(ServerPlayer player, CompoundTag tag) {
        player.getInventory().load(tag.getList("Inventory", Tag.TAG_COMPOUND));
        loadEnderChest(player, tag.getList("EnderChest", Tag.TAG_COMPOUND));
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
        sync(player);
    }

    /**
     * 从物品档里摘出魂符，原档不再保留。
     *
     * <p>魂符（{@code touhou_little_maid:smart_slab}）是跨维度共享的<b>同一份</b>：
     * 进当铺时从主世界档摘出来带走，离开时从当铺档摘出来带回主世界。
     * 在当铺用掉，主世界就没有了，状态始终一致 —— 不像物品栏那样两边各存一套。</p>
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
            if (stack.getItem() instanceof ItemSmartSlab) {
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
            if (!stack.isEmpty()) {
                player.getInventory().add(stack);
            }
        }
        sync(player);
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
