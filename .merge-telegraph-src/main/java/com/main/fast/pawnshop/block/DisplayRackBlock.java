package com.main.fast.pawnshop.block;

import com.main.fast.pawnshop.block.DisplayRackBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

/**
 * 展示柜：单个方块是 2×2 的展示格，并排/上下堆叠时自动连成一个大柜子。
 *
 * <p>四个 {@code link_*} 属性记录四个方向有没有同朝向的邻居，blockstate 按 16 种组合选模型：
 * 连接的那一侧会去掉前框立柱和侧板，上下连接时还会去掉顶板/底板并把侧板、背板、中缝板
 * 延伸到方块边界，所以两块相接处是完全对齐的，不会露缝。</p>
 *
 * <p>连成一体的柜子共享一个容器（见 {@link DisplayRackBlockEntity#structure()}），
 * 右键打开的就是整个结构的格子。</p>
 */
public class DisplayRackBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LINK_LEFT = BooleanProperty.create("link_left");
    public static final BooleanProperty LINK_RIGHT = BooleanProperty.create("link_right");
    public static final BooleanProperty LINK_UP = BooleanProperty.create("link_up");
    public static final BooleanProperty LINK_DOWN = BooleanProperty.create("link_down");

    public DisplayRackBlock() {
        super(Properties.of()
                .mapColor(MapColor.WOOD)
                .strength(2.0F)
                .sound(SoundType.WOOD)
                .noOcclusion());
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(LINK_LEFT, false)
                .setValue(LINK_RIGHT, false)
                .setValue(LINK_UP, false)
                .setValue(LINK_DOWN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LINK_LEFT, LINK_RIGHT, LINK_UP, LINK_DOWN);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.block();
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite());
        return link(state, context.getLevel(), context.getClickedPos(), null);
    }

    /**
     * 邻居变化时重算自己的连接状态。
     *
     * <p>照森罗厨架 {@code KitchenShelfBlock} 的做法：<b>不覆写 onPlace / onRemove 去主动
     * setBlock 邻居</b>，只靠 updateShape 返回新状态，由原版自己处理 —— 主动 setBlock 会打乱
     * 客户端的本地预测，放置时连挥手动画都会被吞掉。</p>
     */
    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor,
                                  LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return link(state, level, pos, null);
    }

    private BlockState link(BlockState state, BlockGetter level, BlockPos pos, @Nullable BlockPos ignore) {
        Direction facing = state.getValue(FACING);
        return state
                .setValue(LINK_LEFT, connects(level, pos.relative(facing.getCounterClockWise()), facing, ignore))
                .setValue(LINK_RIGHT, connects(level, pos.relative(facing.getClockWise()), facing, ignore))
                .setValue(LINK_UP, connects(level, pos.above(), facing, ignore))
                .setValue(LINK_DOWN, connects(level, pos.below(), facing, ignore));
    }

    private boolean connects(BlockGetter level, BlockPos pos, Direction facing, @Nullable BlockPos ignore) {
        if (pos.equals(ignore)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        return state.is(this) && state.getValue(FACING) == facing;
    }

    /**
     * 扫描以 {@code start} 为起点、连成一体的所有柜子，按「从上到下、从左到右」排好。
     *
     * <p>只看 blockstate（不看方块实体），所以客户端也能算出和服务器一模一样的结果 ——
     * 界面槽位数量必须两端一致，否则容器会错位。</p>
     */
    public static java.util.List<BlockPos> structurePositions(BlockGetter level, BlockPos start) {
        BlockState own = level.getBlockState(start);
        java.util.List<BlockPos> found = new java.util.ArrayList<>();
        if (!(own.getBlock() instanceof DisplayRackBlock)) {
            found.add(start);
            return found;
        }
        Direction facing = own.getValue(FACING);
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        java.util.ArrayDeque<BlockPos> queue = new java.util.ArrayDeque<>();
        queue.add(start);
        seen.add(start);

        while (!queue.isEmpty() && found.size() < 4096) {
            BlockPos pos = queue.poll();
            found.add(pos);
            for (Direction side : new Direction[]{
                    facing.getCounterClockWise(), facing.getClockWise(),
                    Direction.UP, Direction.DOWN}) {
                BlockPos next = pos.relative(side);
                if (!seen.add(next)) {
                    continue;
                }
                BlockState state = level.getBlockState(next);
                if (state.is(own.getBlock()) && state.getValue(FACING) == facing) {
                    queue.add(next);
                }
            }
        }

        Direction left = facing.getCounterClockWise();
        found.sort(java.util.Comparator
                .comparingInt((BlockPos pos) -> -pos.getY())
                .thenComparingInt(pos -> {
                    BlockPos offset = pos.subtract(start);
                    return -(offset.getX() * left.getStepX() + offset.getZ() * left.getStepZ());
                }));
        return found;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DisplayRackBlockEntity(pos, state);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(level.getBlockEntity(pos) instanceof DisplayRackBlockEntity rack)) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            NetworkHooks.openScreen(serverPlayer, new MenuProvider() {
                @Override
                public Component getDisplayName() {
                    return Component.translatable("block.fast.display_rack");
                }

                @Nullable
                @Override
                public AbstractContainerMenu createMenu(int id, Inventory inventory, Player p) {
                    return new DisplayRackMenu(id, inventory, level, pos);
                }
            }, buffer -> buffer.writeBlockPos(pos));
        }
        // 必须返回 SUCCESS：InteractionResult#shouldSwing() 只对 SUCCESS 为 true，
        // 返回 CONSUME 的话客户端不播挥手动画（Minecraft#startUseItem 里判的就是 shouldSwing）。
        return InteractionResult.SUCCESS;
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof DisplayRackBlockEntity rack) {
            rack.dropContents();
        }
        super.playerWillDestroy(level, pos, state, player);
    }
}
