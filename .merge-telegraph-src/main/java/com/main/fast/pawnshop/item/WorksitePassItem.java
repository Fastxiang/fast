package com.main.fast.pawnshop.item;

import com.main.fast.pawnshop.worksite.WorksiteAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * 工场通行证：开店时随「开辟工作区域」一起发下来，<b>右键往返工场与店铺</b>。
 *
 * <p>工作区在当铺维度 z 负方向很远处（跟街区完全分开），走是走不过去的，
 * 所以留了这张证做唯一入口：在街里右键去工场，站自己地里右键回店门口。
 * 不消耗，掉进虚空也不会丢（工作区就在旁边，随时能捡回来）。</p>
 */
public class WorksitePassItem extends Item {

    public WorksitePassItem() {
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
        if (WorksiteAccess.standingOnOwnSite(player)) {
            WorksiteAccess.teleportToShop(player);
        } else {
            WorksiteAccess.teleportToWorksite(player);
        }
        player.getCooldowns().addCooldown(this, 20);
        return InteractionResultHolder.success(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @org.jetbrains.annotations.Nullable Level level,
                                List<Component> tooltip, net.minecraft.world.item.TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.fast.worksite_pass.line1"));
        tooltip.add(Component.translatable("tooltip.fast.worksite_pass.line2"));
    }
}
