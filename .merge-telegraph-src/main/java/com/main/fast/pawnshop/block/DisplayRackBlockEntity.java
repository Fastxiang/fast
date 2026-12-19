package com.main.fast.pawnshop.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 展示柜的数据：每个方块自己存 4 格（对应模型里 2×2 的四个展示位），
 * 连成一体的结构由 {@link #structure()} 按「从上到下、从左到右」拼成一个容器。
 *
 * <p>数据分散在各块而不是集中在主方块，好处是拆掉一块只丢它自己的 4 格，
 * 剩下的柜子不用做数据搬迁，结构随时可以变。</p>
 */
public class DisplayRackBlockEntity extends BlockEntity {

    /** 每个方块的展示位：2 列 × 2 层。 */
    public static final int SLOTS = 4;
    /** 扫描结构时的安全上限，防止异常数据把客户端拖死。 */
    private static final int MAX_BLOCKS = 4096;

    private final ItemStackHandler inventory = new ItemStackHandler(SLOTS) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            if (level != null && !level.isClientSide) {
                level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), 3);
                // 塞进/拿走厨师牌要立刻生效，别等 PawnshopSigns 的 1 秒缓存过期
                if (level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
                    com.main.fast.pawnshop.trade.PawnshopSigns.invalidateAt(serverLevel, getBlockPos());
                }
            }
        }

        @Override
        public int getSlotLimit(int slot) {
            return 64;
        }
    };

    private LazyOptional<IItemHandler> handler = LazyOptional.empty();

    public DisplayRackBlockEntity(BlockPos pos, BlockState state) {
        super(com.main.fast.registry.FastBlockEntities.DISPLAY_RACK.get(), pos, state);
    }

    public int slots() {
        return SLOTS;
    }

    public ItemStack getStack(int slot) {
        return slot >= 0 && slot < SLOTS ? inventory.getStackInSlot(slot) : ItemStack.EMPTY;
    }

    public void setStack(int slot, ItemStack stack) {
        if (slot < 0 || slot >= SLOTS) {
            return;
        }
        inventory.setStackInSlot(slot, stack);
        // 收藏套装是「摆出来的」：柜子内容一变就重算一次，拿走一件立即失效
        if (level != null && !level.isClientSide) {
            com.main.fast.pawnshop.collectible.PawnshopCollectibles.onRackChanged(this);
        }
    }

    public IItemHandler handler() {
        return inventory;
    }

    /**
     * 和自己连成一体的所有柜子，按「从上到下、从左到右」排好。
     *
     * <p>左右方向以玩家面对柜子时的视角为准：{@code FACING} 的逆时针方向是左。</p>
     */
    public List<DisplayRackBlockEntity> structure() {
        List<DisplayRackBlockEntity> found = new ArrayList<>();
        if (level == null) {
            found.add(this);
            return found;
        }
        for (BlockPos pos : DisplayRackBlock.structurePositions(level, getBlockPos())) {
            if (level.getBlockEntity(pos) instanceof DisplayRackBlockEntity rack) {
                found.add(rack);
            }
        }
        if (found.isEmpty()) {
            found.add(this);
        }
        return found;
    }

    /** 把这一块自己的 4 格掉出去（拆柜子时调用）。 */
    public void dropContents() {
        if (level == null) {
            return;
        }
        for (int i = 0; i < SLOTS; i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (!stack.isEmpty()) {
                inventory.setStackInSlot(i, ItemStack.EMPTY);
                Block.popResource(level, getBlockPos(), stack);
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
        for (int i = 0; i < SLOTS; i++) {
            items.set(i, inventory.getStackInSlot(i));
        }
        ContainerHelper.saveAllItems(tag, items);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items);
        for (int i = 0; i < SLOTS; i++) {
            inventory.setStackInSlot(i, items.get(i));
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Nullable
    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @NotNull
    @Override
    public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            if (!handler.isPresent()) {
                handler = LazyOptional.of(() -> inventory);
            }
            return handler.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        handler.invalidate();
    }
}
