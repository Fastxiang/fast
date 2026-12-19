package com.main.fast.pawnshop.item;

import com.main.fast.pawnshop.trade.PawnshopGoOut;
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
 * 「出门」：打烊后发给玩家的一次性道具。
 *
 * <p>只有打烊后才能用，每天最多出一次门；出门后第二天基础客流 -1。
 * 睡觉时还没用掉的话会被自动清除。右键后弹出选项界面（目前有「池塘钓鱼」），
 * 选中后由 {@link PawnshopGoOut#choosePond(ServerPlayer)} 执行。</p>
 */
public class GoOutItem extends Item {

    public GoOutItem() {
        super(new Properties().stacksTo(1));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.pass(stack);
        }
        if (!PawnshopGoOut.canUse(serverPlayer)) {
            return InteractionResultHolder.fail(stack);
        }
        PawnshopGoOut.openOptions(serverPlayer);
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.fast.go_out.desc"));
        tooltip.add(Component.translatable("tooltip.fast.go_out.desc2"));
    }
}
