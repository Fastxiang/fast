package com.main.fast.pawnshop.item;

import com.main.fast.pawnshop.network.PawnshopNetwork;
import com.main.fast.pawnshop.worksite.WorksiteAccess;
import com.main.fast.pawnshop.worksite.WorksiteBuilder;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.List;

/**
 * 扩建锤：工头卖的唯一一件东西，用来把工作区域往一个方向再接一块 50×50。
 *
 * <p>用法：站在自己的作业区里，面朝想扩的那一面，右键（对方块或空气都行）。
 * 锤子是一次性的 —— 工头每周只卖一把，所以扩建是有节奏的扩张，不是随便铺。</p>
 *
 * <p>只能扩自己的地：格子归属在 {@link com.main.fast.pawnshop.worksite.WorksiteSavedData}
 * 里全局登记，别人占着的那一面会直接拒绝，不会重叠。</p>
 */
public class ExpansionHammerItem extends Item {

    private static final Logger logger = LogUtils.getLogger();

    public ExpansionHammerItem() {
        super(new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON));
    }

    /** 对着方块右键。 */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        // 客户端只负责挥手，真正的判定全在服务端，免得预测出错消耗掉锤子
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(context.getPlayer() instanceof ServerPlayer player) || !(level instanceof ServerLevel)) {
            return InteractionResult.PASS;
        }
        return expandFrom(player, context.getClickedPos(), context.getHorizontalDirection(),
                context.getItemInHand());
    }

    /**
     * 对着空气右键：用脚下的位置找地。
     *
     * <p>补这条是因为「右键没打中方块」时只有 {@link #use} 会触发 —— 玩家站在空地上
     * 随手一挥也该能扩，而不是必须精准点中地面。</p>
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player rawPlayer, InteractionHand hand) {
        ItemStack stack = rawPlayer.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        if (!(rawPlayer instanceof ServerPlayer player)) {
            return InteractionResultHolder.pass(stack);
        }
        expandFrom(player, player.blockPosition(), player.getDirection(), stack);
        return InteractionResultHolder.success(stack);
    }

    /**
     * 真正干活的地方：两种右键入口共用。
     *
     * @param from 用来判断「在哪一块地上」的坐标（点中的方块 / 玩家脚下）
     */
    private static InteractionResult expandFrom(ServerPlayer player, BlockPos from, Direction dir, ItemStack stack) {
        Long cell = WorksiteAccess.cellOf(player, from);
        logger.info("[fast/worksite] 扩建锤：player={} from={} dir={} cell={}",
                player.getGameProfile().getName(), from, dir, cell);
        if (cell == null) {
            // 聊天栏 + 物品栏上方各提示一次：很多人右键没反应时不会去看聊天栏
            player.sendSystemMessage(Component.translatable(
                    "message.fast.worksite.not_here_chat", from.toShortString()));
            player.displayClientMessage(Component.translatable(
                    "message.fast.worksite.not_here_actionbar"), true);
            return InteractionResult.PASS;
        }

        WorksiteBuilder.Result result = WorksiteBuilder.expand(player, cell, dir);
        logger.info("[fast/worksite] 扩建结果：{}", result);
        switch (result) {
            case OK -> {
                if (!player.isCreative()) {
                    stack.shrink(1);
                }
                player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.ANVIL_PLACE,
                        SoundSource.BLOCKS, 0.9F, 0.7F);
                player.sendSystemMessage(Component.translatable(
                        "message.fast.worksite.expanded",
                        Component.translatable(directionName(dir))));
                // 扩完马上把新的格子同步给客户端，否则本地挖掘判定会以为还在外面
                PawnshopNetwork.sendWorksite(player);
            }
            case ALREADY -> player.sendSystemMessage(Component.translatable(
                    "message.fast.worksite.already"));
            case OCCUPIED -> player.sendSystemMessage(Component.translatable(
                    "message.fast.worksite.occupied"));
            case OUT_OF_RANGE -> player.sendSystemMessage(Component.translatable(
                    "message.fast.worksite.out_of_range"));
            case NOT_ON_SITE -> player.sendSystemMessage(Component.translatable(
                    "message.fast.worksite.not_on_site"));
            default -> player.sendSystemMessage(Component.translatable(
                    "message.fast.worksite.failed"));
        }
        return InteractionResult.SUCCESS;
    }

    private static String directionName(Direction direction) {
        return switch (direction) {
            case EAST -> "message.fast.direction.east";
            case WEST -> "message.fast.direction.west";
            case SOUTH -> "message.fast.direction.south";
            default -> "message.fast.direction.north";
        };
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level,
                                List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.fast.expansion_hammer.line1"));
        tooltip.add(Component.translatable("tooltip.fast.expansion_hammer.line2"));
        tooltip.add(Component.translatable("tooltip.fast.expansion_hammer.line3"));
    }
}
