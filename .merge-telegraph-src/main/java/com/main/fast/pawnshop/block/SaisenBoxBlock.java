package com.main.fast.pawnshop.block;

import com.main.fast.pawnshop.network.PawnshopNetwork;
import com.main.fast.registry.FastItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * 博丽灵梦的赛钱箱：摆进当铺后，右键打开赛钱箱界面。
 *
 * <p>模型正面是挂着神社帷幔的一侧，放置时朝向玩家。</p>
 */
public class SaisenBoxBlock extends Block {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public SaisenBoxBlock() {
        super(Properties.of()
                .mapColor(MapColor.WOOD)
                .strength(2.0F)
                .sound(SoundType.WOOD)
                .noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            PawnshopNetwork.sendSaisen(serverPlayer);
        }
        return InteractionResult.SUCCESS;
    }

    /** 背包里没有就发一个（首次见面、以及每次进当铺时的补发）。 */
    public static void giveIfMissing(ServerPlayer player) {
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(FastItems.HAKUREI_SAISEN_BOX.get())) {
                return;
            }
        }
        ItemStack box = new ItemStack(FastItems.HAKUREI_SAISEN_BOX.get());
        if (!player.getInventory().add(box)) {
            player.drop(box, false);
        }
    }
}
