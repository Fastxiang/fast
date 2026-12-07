package com.main.fast.registry;

import com.main.fast.Fast;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.eventbus.api.IEventBus;

public class FastCreativeTabs {

    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Fast.MODID);

    public static final RegistryObject<CreativeModeTab> FAST_TAB = TABS.register("maid_travel_camera", () ->
            CreativeModeTab.builder()
                    .icon(() -> new ItemStack(FastItems.ENDER_POUCH.get()))
                    .title(Component.translatable("itemGroup.fast"))
                    .displayItems((params, output) -> {
                        output.accept(new ItemStack(FastItems.ENDER_POUCH.get()));
                        output.accept(new ItemStack(FastItems.MAID_FOOD_AUTO_SELL_TOKEN.get()));
                        output.accept(new ItemStack(FastItems.SHOP_CONTRACT.get()));
                        output.accept(new ItemStack(FastItems.SHOP_HAMMER.get()));
                        output.accept(new ItemStack(FastItems.TRADE_BADGE.get()));
                        output.accept(new ItemStack(FastItems.OIL_JAR.get()));
                        output.accept(new ItemStack(FastItems.INGREDIENT_PACK.get()));
                        output.accept(new ItemStack(FastItems.COOKING_RECIPE_BOOK.get()));
                        output.accept(new ItemStack(FastItems.CHEF_SIGN.get()));
                        output.accept(new ItemStack(FastItems.ALTAR_PLACER.get()));
                        output.accept(new ItemStack(FastItems.HAKUREI_SAISEN_BOX.get()));
                        output.accept(new ItemStack(FastItems.DISPLAY_RACK.get()));
                    })
                    .build()
    );


}