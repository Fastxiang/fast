package com.main.fast.tconstruct;

import com.main.fast.Fast;
import com.main.fast.event.TinkerCastingEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 匠魂浇筑台的「特性转化」。
 *
 * <p>KubeJS 侧只负责注册 {@code tconstruct:casting_table} 配方（铸模是装备 tag、铸模消耗、
 * 流体是熔融奥术、结果是 {@code fast:special_property_*} 刻印）；这里负责配方完成时的
 * 特性搬运，两者靠「产出物品是不是特性刻印」解耦，脚本再加部位配方也不用改 Java。</p>
 *
 * <p>行为与原来的脚本一致：</p>
 * <ul>
 *   <li>从输入装备的 {@code SpecialPropertyData.SpecialPropertys} 里随机取 1 个；</li>
 *   <li>写进产出刻印的 {@code CastingData.SpecialPropertys}（可叠加，不去重）；</li>
 *   <li>装备没有特性时不产出刻印，把装备原样退回（铸模已经被消耗了）。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class TraitCastingHandler {

    /** 特性刻印的物品 id 前缀，浇筑台产出落在这里才做特性搬运 */
    private static final String CORE_PREFIX = "fast:special_property";

    /** 装备上的特性（生效用） */
    private static final String SOURCE_ROOT = "SpecialPropertyData";

    /** 刻印上的特性（待锻造用） */
    private static final String TARGET_ROOT = "CastingData";

    private static final String LIST_TAG = "SpecialPropertys";

    private TraitCastingHandler() {
    }

    @SubscribeEvent
    public static void onCasting(TinkerCastingEvent event) {
        ItemStack output = event.getOutput();
        if (output.isEmpty() || !isTraitCore(output)) {
            return;
        }

        ItemStack input = event.getInput();
        List<String> traits = readTraits(input, SOURCE_ROOT);

        // 装备没有特性：刻印做不出来，把被当成铸模消耗掉的装备退回去
        if (traits.isEmpty()) {
            event.setOutput(input.copy());
            return;
        }

        String picked = traits.get(ThreadLocalRandom.current().nextInt(traits.size()));

        ItemStack result = output.copy();
        writeTrait(result, picked);
        event.setOutput(result);
    }

    private static boolean isTraitCore(ItemStack stack) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id != null && id.toString().startsWith(CORE_PREFIX);
    }

    private static List<String> readTraits(ItemStack stack, String root) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(root, Tag.TAG_COMPOUND)) {
            return List.of();
        }

        ListTag list = tag.getCompound(root).getList(LIST_TAG, Tag.TAG_STRING);
        if (list.isEmpty()) {
            return List.of();
        }

        List<String> traits = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            String value = list.getString(i);
            if (!value.isEmpty()) {
                traits.add(value);
            }
        }
        return traits;
    }

    private static void writeTrait(ItemStack stack, String trait) {
        CompoundTag tag = stack.getOrCreateTag();

        CompoundTag data = tag.getCompound(TARGET_ROOT);
        ListTag list = data.getList(LIST_TAG, Tag.TAG_STRING);
        list.add(StringTag.valueOf(trait));
        data.put(LIST_TAG, list);

        tag.put(TARGET_ROOT, data);
    }
}
