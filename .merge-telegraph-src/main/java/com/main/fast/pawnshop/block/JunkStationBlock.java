package com.main.fast.pawnshop.block;

import com.main.fast.pawnshop.junk.JunkKind;
import com.main.fast.pawnshop.junk.JunkProcessor;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 旧货处理台：前期手动处理旧货的设施。
 *
 * <p>手持旧货右键：清洗类（矿石 / 古物 / 零件）要求附近有水，拆解类（家具 / 设备）直接拆；
 * 每次处理一份，产物走 {@link JunkProcessor}（和机械动力入口共用同一份抽取逻辑）。
 * 快递 / 麻袋 / 工业箱保持右键物品本身开箱，不经过这里。</p>
 */
public class JunkStationBlock extends Block {

    public JunkStationBlock() {
        super(Properties.of()
                .mapColor(MapColor.WOOD)
                .strength(2.0F)
                .sound(SoundType.WOOD)
                // 模型不是满方块（13/16 高），必须关掉遮挡剔除，否则相邻方块朝向这里的面会被剔掉
                .noOcclusion());
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        JunkKind kind = JunkProcessor.kindOf(held);

        if (kind == null || kind == JunkKind.OPEN) {
            // 不是旧货，或快递 / 麻袋 / 工业箱这类自带开箱的：不占用右键，
            // 交回原版流程（放方块、开箱等照常）
            return InteractionResult.PASS;
        }

        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.PASS;
        }

        JunkProcessor.processAt(serverPlayer, pos, held);
        return InteractionResult.SUCCESS;
    }
}
