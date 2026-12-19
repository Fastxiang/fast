package com.main.fast.pawnshop.junk;

import com.main.fast.Fast;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * 旧货包裹的 tooltip 兜底。
 *
 * <p>Mixin 负责取消 Create 自带的物品列表；这里再收一次口：
 * 带 {@link JunkItem#PACKAGE_TAG} 的包裹只保留物品名和一行「内容物：？」，
 * 避免 Create 换版本导致内容物在 tooltip / JEI 里泄露。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class JunkPackageClientEvents {

    private JunkPackageClientEvents() {
    }

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        CompoundTag tag = event.getItemStack().getTag();
        if (tag == null || !tag.getBoolean(JunkItem.PACKAGE_TAG)) {
            return;
        }
        List<Component> tooltip = event.getToolTip();
        while (tooltip.size() > 1) {
            tooltip.remove(tooltip.size() - 1);
        }
        tooltip.add(Component.translatable("tooltip.fast.junk_package.unknown"));
    }
}
