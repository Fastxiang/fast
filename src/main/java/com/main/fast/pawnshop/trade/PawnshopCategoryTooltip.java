package com.main.fast.pawnshop.trade;

import com.main.fast.Fast;
import com.main.fast.pawnshop.PawnshopLayout;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 物品 tooltip 上补品类和价格。
 *
 * <p>只在当铺维度里加：主世界看背包不该被当铺的词缀干扰；进店以后每一件货
 * 都能直接读出「买家收不收、属于哪一类、单价多少、这一叠值多少」。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class PawnshopCategoryTooltip {

    private PawnshopCategoryTooltip() {
    }

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        Player player = event.getEntity();
        if (player == null || !player.level().dimension().equals(PawnshopLayout.dimension)) {
            return;
        }
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty()) {
            return;
        }
        java.util.List<String> names = new java.util.ArrayList<>();
        for (String category : PawnshopCategories.categoriesOf(player.level(), stack)) {
            names.add(PawnshopCategories.display(category).getString());
        }
        event.getToolTip().add(Component.translatable("tooltip.fast.pawnshop.category",
                String.join("、", names)));
        int price = player.level().isClientSide
                ? com.main.fast.pawnshop.trade.client.PawnshopClientPrices.priceOf(stack)
                : PawnshopPrices.priceOf(stack);
        if (price > 0) {
            event.getToolTip().add(Component.translatable("tooltip.fast.pawnshop.unit",
                    StarSilver.format(price)));
            // 只有堆叠才多写一行总价；单件时两行数字一样，纯占地方
            if (stack.getCount() > 1) {
                event.getToolTip().add(Component.translatable("tooltip.fast.pawnshop.total",
                        StarSilver.format(price * stack.getCount())));
            }
        }
    }
}
