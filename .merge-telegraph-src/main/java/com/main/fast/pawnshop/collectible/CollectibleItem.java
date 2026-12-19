package com.main.fast.pawnshop.collectible;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 收藏品：不能合成、没有随机品质、没有耐久，只有一段来历。
 *
 * <p>可以重复获得，可以直接卖给收购商，也可以摆进展示柜 —— 摆齐一整套会点亮
 * {@link PawnshopCollectibles#displayedSeries} 的套装识别。</p>
 */
public class CollectibleItem extends Item {

    private final String seriesId;

    public CollectibleItem(String seriesId) {
        // 能叠：同一件收藏品重复获得不会把仓库塞爆
        super(new Properties().stacksTo(64));
        this.seriesId = seriesId;
    }

    public String seriesId() {
        return seriesId;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (key == null) {
            return;
        }
        tooltip.add(Component.translatable("tooltip.fast." + key.getPath() + ".story")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        CollectibleSeries series = CollectibleSeries.byId(seriesId);
        if (series != null) {
            tooltip.add(Component.translatable("tooltip.fast.collectible.series",
                    Component.translatable(series.nameKey())).withStyle(ChatFormatting.GOLD));
        }
    }
}
