package com.main.fast.pawnshop.item;

import com.main.fast.pawnshop.trade.HouseDeedSettlement;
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
 * 房契：从房东手里买下店铺后获得。
 *
 * <p>右键打开结算页面，确认后把「交给房东的钱 ÷ 2 + 额外星银的 5%」折算成主世界钱币，
 * 并重置当铺维度结算。</p>
 */
public class HouseDeedItem extends Item {

    public HouseDeedItem() {
        super(new Item.Properties().stacksTo(1).rarity(Rarity.RARE));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player rawPlayer, InteractionHand hand) {
        ItemStack stack = rawPlayer.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        if (!(rawPlayer instanceof ServerPlayer player)) {
            return InteractionResultHolder.pass(stack);
        }
        if (!HouseDeedSettlement.open(player)) {
            return InteractionResultHolder.fail(stack);
        }
        return InteractionResultHolder.success(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.fast.house_deed"));
    }
}
