package com.main.fast.pawnshop;

import com.github.tartaricacid.touhoulittlemaid.api.backpack.IBackpackData;
import com.github.tartaricacid.touhoulittlemaid.api.backpack.IMaidBackpack;
import com.github.tartaricacid.touhoulittlemaid.entity.backpack.BackpackManager;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.inventory.handler.MaidBackpackHandler;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;

/**
 * 女仆的物品快照：四个容器 + 主副手 + 护甲 + 背包类型。
 *
 * <p>{@code DungeonMaids.travel} 搬女仆时走的是 {@code restoreFrom(entity)}，
 * 也就是把整份 NBT 复制到新实体。所以隔离只要在搬之前把旧实体的东西全换掉，
 * 搬过去的那只自然是空的；搬回来之前恢复即可。</p>
 *
 * <p><b>四个容器一个都不能漏</b>：{@code getMaidInv()}（36 格）、{@code getMaidBauble()}（饰品）、
 * {@code getHideInv()}（隐藏栏）、{@code getTaskInv()}（任务栏），再加上主副手和四格护甲。</p>
 *
 * <p><b>背包（大/中/小）不是容器里的物品</b>：类型存在 {@code EntityMaid.backpack} 字段 /
 * {@code BACKPACK_TYPE} 同步数据里，{@code MaidInv} 第 5 格只是渲染用的展示物品。
 * 所以类型和展示物品必须单独存；只按第 5 格推断会把背包判成空的。</p>
 *
 * <p><b>背包数据要单独存</b>：熔炉背包的输入/燃料/产物、储罐背包的桶与流体都放在
 * {@code EntityMaid.backpackData}（存档标签 {@code MaidBackpackData}）里，不在四个容器内。
 * 换背包类型时 {@code setMaidBackpackType} 会直接丢掉旧的数据对象，不存快照就是丢物品。</p>
 */
public final class PawnshopMaidState {

    public static CompoundTag capture(EntityMaid maid) {
        CompoundTag tag = new CompoundTag();
        tag.put("Inventory", maid.getMaidInv().serializeNBT());
        tag.put("Bauble", maid.getMaidBauble().serializeNBT());
        tag.put("Hide", maid.getHideInv().serializeNBT());
        tag.put("Task", maid.getTaskInv().serializeNBT());
        tag.put("MainHand", maid.getMainHandItem().save(new CompoundTag()));
        tag.put("OffHand", maid.getOffhandItem().save(new CompoundTag()));

        IMaidBackpack backpack = maid.getMaidBackpackType();
        tag.putString("BackpackType", backpack == null ? "" : backpack.getId().toString());
        tag.put("BackpackShow", maid.getBackpackShowItem().save(new CompoundTag()));

        // 熔炉背包 / 储罐背包的槽位与流体系在 backpackData 上，换背包类型会被整个丢掉
        IBackpackData backpackData = maid.getBackpackData();
        if (backpackData != null) {
            CompoundTag data = new CompoundTag();
            backpackData.save(data, maid);
            tag.put("BackpackData", data);
        }

        ListTag armor = new ListTag();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.getType() != EquipmentSlot.Type.ARMOR) {
                continue;
            }
            ItemStack stack = maid.getItemBySlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            CompoundTag one = new CompoundTag();
            one.putByte("Slot", (byte) slot.getIndex());
            stack.save(one);
            armor.add(one);
        }
        tag.put("Armor", armor);
        return tag;
    }

    public static void clear(EntityMaid maid) {
        clearHandler(maid.getMaidInv());
        clearHandler(maid.getMaidBauble());
        clearHandler(maid.getHideInv());
        clearHandler(maid.getTaskInv());
        maid.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        maid.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.getType() == EquipmentSlot.Type.ARMOR) {
                maid.setItemSlot(slot, ItemStack.EMPTY);
            }
        }
        // 背包类型是实体字段，清容器不会动它，必须显式归空
        maid.setMaidBackpackType(BackpackManager.getEmptyBackpack());
        maid.setBackpackShowItem(ItemStack.EMPTY);
    }

    public static void restore(EntityMaid maid, CompoundTag tag) {
        maid.getMaidInv().deserializeNBT(tag.getCompound("Inventory"));
        maid.getMaidBauble().deserializeNBT(tag.getCompound("Bauble"));
        maid.getHideInv().deserializeNBT(tag.getCompound("Hide"));
        maid.getTaskInv().deserializeNBT(tag.getCompound("Task"));
        maid.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.of(tag.getCompound("MainHand")));
        maid.setItemInHand(InteractionHand.OFF_HAND, ItemStack.of(tag.getCompound("OffHand")));

        // deserializeNBT 不触发 MaidBackpackHandler#onContentsChanged(5)，背包类型要自己恢复。
        // 优先读存档里的类型 id；旧档没有时退回按第 5 格展示物品推断。
        String typeId = tag.getString("BackpackType");
        IMaidBackpack type;
        if (!typeId.isEmpty()) {
            ResourceLocation id = ResourceLocation.tryParse(typeId);
            type = id == null
                    ? BackpackManager.getEmptyBackpack()
                    : BackpackManager.findBackpack(id).orElse(BackpackManager.getEmptyBackpack());
        } else {
            ItemStack legacy = maid.getMaidInv().getStackInSlot(MaidBackpackHandler.BACKPACK_ITEM_SLOT);
            type = BackpackManager.findBackpack(legacy).orElse(BackpackManager.getEmptyBackpack());
        }
        maid.setMaidBackpackType(type);

        CompoundTag show = tag.getCompound("BackpackShow");
        if (show.contains("id")) {
            maid.setBackpackShowItem(ItemStack.of(show));
        } else {
            maid.setBackpackShowItem(maid.getMaidInv().getStackInSlot(MaidBackpackHandler.BACKPACK_ITEM_SLOT));
        }

        // 背包数据必须在类型恢复之后再 load：setMaidBackpackType 会新建对应类型的数据对象
        if (tag.contains("BackpackData", Tag.TAG_COMPOUND)) {
            IBackpackData backpackData = maid.getBackpackData();
            if (backpackData != null) {
                backpackData.load(tag.getCompound("BackpackData"), maid);
            }
        }

        ListTag armor = tag.getList("Armor", Tag.TAG_COMPOUND);
        for (int i = 0; i < armor.size(); i++) {
            CompoundTag one = armor.getCompound(i);
            int index = one.getByte("Slot") & 255;
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (slot.getType() == EquipmentSlot.Type.ARMOR && slot.getIndex() == index) {
                    maid.setItemSlot(slot, ItemStack.of(one));
                    break;
                }
            }
        }
    }

    private static void clearHandler(ItemStackHandler handler) {
        for (int i = 0; i < handler.getSlots(); i++) {
            handler.setStackInSlot(i, ItemStack.EMPTY);
        }
    }

    private PawnshopMaidState() {
    }
}
