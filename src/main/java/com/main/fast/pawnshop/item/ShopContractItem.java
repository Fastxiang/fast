package com.main.fast.pawnshop.item;

import com.main.fast.pawnshop.PawnshopLayout;
import com.main.fast.pawnshop.PawnshopManager;
import com.main.fast.pawnshop.PawnshopSavedData;
import com.main.fast.pawnshop.network.PawnshopNetwork;
import com.main.fast.pawnshop.trade.PawnshopTeams;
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
 * 店铺契约：在主世界右键，先弹出选店界面，选完样式再送进当铺街。
 *
 * <p>没有签约过的玩家走「选样式 → {@link PawnshopManager#choose} 贴楼 → 传送到店门口」；
 * 已经签约过的直接回自己店门口，不重复贴楼。</p>
 */
public class ShopContractItem extends Item {

    public ShopContractItem() {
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
        if (level.dimension().equals(PawnshopLayout.dimension)) {
            serverPlayer.sendSystemMessage(Component.translatable("message.fast.shop_contract.already_in_street"));
            return InteractionResultHolder.sidedSuccess(stack, false);
        }

        PawnshopSavedData data = PawnshopSavedData.get(serverPlayer.server);
        int globalSlot = data.assignSlotForTeam(PawnshopTeams.teamId(serverPlayer), serverPlayer.getUUID());
        String style = data.styleOf(globalSlot);
        if (style != null && !style.isEmpty()) {
            PawnshopManager.enter(serverPlayer);
            return InteractionResultHolder.sidedSuccess(stack, false);
        }

        PawnshopNetwork.sendOpenPicker(serverPlayer);
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.fast.shop_contract.desc"));
        tooltip.add(Component.translatable("tooltip.fast.shop_contract.desc2"));
    }
}
