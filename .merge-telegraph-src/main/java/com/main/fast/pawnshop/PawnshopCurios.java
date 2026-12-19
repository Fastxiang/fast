package com.main.fast.pawnshop;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

/**
 * 当铺维度独立的饰品栏（Curios）。
 *
 * <p>和物品栏一样分「主世界档」「当铺档」两套：进店前把身上这套存进当前维度的档，
 * 再套上另一个维度的档（第一次进店为空），出店反过来。这样饰品带来的属性、
 * 饰品栏内容都不会跨维度共用。</p>
 *
 * <p>存档直接用 Curios 自己的 {@code saveInventory/loadInventory} 格式；换上之后
 * Curios 每 tick 会对比槽位变化，自己补属性修饰和客户端同步，不用这里手动算。</p>
 */
public final class PawnshopCurios {

    private static final String NBT_KEY = "Curios";
    private static final boolean PRESENT = ModList.get().isLoaded("curios");

    /** 把当前饰品栏写进快照（不动身上）。 */
    public static void capture(ServerPlayer player, CompoundTag tag) {
        if (!PRESENT) {
            return;
        }
        CuriosApi.getCuriosInventory(player).ifPresent(handler ->
                tag.put(NBT_KEY, handler.saveInventory(false)));
    }

    /**
     * 套上快照里的那套饰品（先清空再读入）。
     *
     * <p>快照里没有饰品档（升级前存下的旧档）时原样不动，
     * 避免旧存档第一次切换就被清空饰品；第一次进店的全空状态走 {@link #clear}。</p>
     */
    public static void apply(ServerPlayer player, CompoundTag tag) {
        if (!PRESENT || tag == null || !tag.contains(NBT_KEY, Tag.TAG_LIST)) {
            return;
        }
        CuriosApi.getCuriosInventory(player).ifPresent(handler -> {
            clear(handler);
            handler.loadInventory(tag.getList(NBT_KEY, Tag.TAG_COMPOUND));
        });
    }

    /** 清空身上饰品（第一次进当铺时用）。 */
    public static void clear(ServerPlayer player) {
        if (!PRESENT) {
            return;
        }
        CuriosApi.getCuriosInventory(player).ifPresent(PawnshopCurios::clear);
    }

    private static void clear(ICuriosItemHandler handler) {
        for (ICurioStacksHandler stacks : handler.getCurios().values()) {
            clear(stacks.getStacks());
            clear(stacks.getCosmeticStacks());
        }
    }

    private static void clear(IDynamicStackHandler stacks) {
        for (int i = 0; i < stacks.getSlots(); i++) {
            if (!stacks.getStackInSlot(i).isEmpty()) {
                stacks.setStackInSlot(i, ItemStack.EMPTY);
            }
        }
    }

    private PawnshopCurios() {
    }
}
