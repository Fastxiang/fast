package com.main.fast.pawnshop.item;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 一罐油脂：当成油脂用，每次挤一份消耗 1 点耐久，总共 40 份。
 *
 * <p>右键（或对着炒锅右键）挤出一份 {@code kaleidoscope_cookery:oil} 进背包，耐久见底时罐子自己碎掉。</p>
 */
public class OilJarItem extends Item {

    /** 森罗物语：厨房的油脂物品 id。 */
    private static final ResourceLocation oilId = new ResourceLocation("kaleidoscope_cookery", "oil");

    public OilJarItem() {
        super(new Properties().stacksTo(1).durability(40).rarity(Rarity.UNCOMMON));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }

        Item oil = BuiltInRegistries.ITEM.get(oilId);
        if (oil == Items.AIR) {
            player.sendSystemMessage(Component.translatable("message.fast.oil_jar.no_mod"));
            return InteractionResultHolder.fail(stack);
        }

        ItemStack portion = new ItemStack(oil, 1);
        if (!player.getInventory().add(portion)) {
            player.drop(portion, false);
        }
        if (player instanceof ServerPlayer serverPlayer) {
            stack.hurtAndBreak(1, serverPlayer, p -> p.broadcastBreakEvent(hand));
        }
        int left = stack.getMaxDamage() - stack.getDamageValue();
        player.displayClientMessage(Component.translatable("message.fast.oil_jar.poured",
                Math.max(0, left)), true);
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.fast.oil_jar.desc"));
        tooltip.add(Component.translatable("tooltip.fast.oil_jar.left",
                stack.getMaxDamage() - stack.getDamageValue()));
    }
}
