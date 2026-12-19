package com.main.fast.pawnshop.item;

import com.main.fast.pawnshop.network.PawnshopNetwork;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 营生牌：店铺的「职业选择」道具，右键打开营生界面。
 *
 * <p>契约首次进店时发放。营生<b>只能选一次</b>，选完牌子就没了；初始工具与初始资金只在选定时发一份。</p>
 */
public class TradeBadgeItem extends Item {

    public TradeBadgeItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }
        if (player instanceof ServerPlayer serverPlayer) {
            PawnshopNetwork.sendOpenProfessionPicker(serverPlayer);
        }
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.fast.trade_badge.desc"));
        tooltip.add(Component.translatable("tooltip.fast.trade_badge.desc2"));
    }
}
