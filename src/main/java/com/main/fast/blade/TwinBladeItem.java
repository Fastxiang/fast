package com.main.fast.blade;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

public final class TwinBladeItem extends SwordItem {
    final boolean darkRepulser;

    TwinBladeItem(boolean darkRepulser) {
        super(Tiers.DIAMOND, 3, -2.2F, new Properties());
        this.darkRepulser = darkRepulser;
    }

    static boolean hasPair(LivingEntity entity) {
        return entity.getMainHandItem().getItem() instanceof TwinBladeItem main
                && entity.getOffhandItem().getItem() instanceof TwinBladeItem off
                && main.darkRepulser != off.darkRepulser;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flags) {
        super.appendHoverText(stack, level, tooltip, flags);
        tooltip.add(Component.translatable("item.fast.twin_blades.controls").withStyle(ChatFormatting.GRAY));
    }
}
