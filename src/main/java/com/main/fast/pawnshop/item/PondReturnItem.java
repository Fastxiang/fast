package com.main.fast.pawnshop.item;

import com.main.fast.pawnshop.fishing.PawnshopPondTrip;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 钓池「返回」：进钓池时发放，右键立刻结束这次钓鱼并回到店铺。
 *
 * <p>和工场通行证一样是往返用的功能道具，不消耗；倒计时结束回店时会被自动收走。</p>
 */
public class PondReturnItem extends Item {

    public PondReturnItem() {
        super(new Item.Properties().stacksTo(1));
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
        if (!PawnshopPondTrip.returnNow(player)) {
            player.sendSystemMessage(Component.translatable("message.fast.pawnshop.go_out.return_idle"));
            return InteractionResultHolder.fail(stack);
        }
        player.getCooldowns().addCooldown(this, 20);
        return InteractionResultHolder.success(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.fast.pond_return"));
    }
}
