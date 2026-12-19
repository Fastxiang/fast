package com.main.fast.pawnshop.block;

import com.main.fast.registry.FastMenus;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import org.slf4j.Logger;

import java.util.List;

/**
 * 展示柜界面：连成一体的柜子共用一个容器，每个方块画 2×2 格，位置和游戏里看到的一致。
 *
 * <p>槽位下标 = 方块在结构里的序号 × 4 + 格内序号（0 左上、1 右上、2 左下、3 右下），
 * 和模型里四个展示位一一对应。结构不规则（比如 L 形）时，缺的方块位置留空。</p>
 */
public class DisplayRackMenu extends AbstractContainerMenu {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** 格子边长（和原版槽位一致）。 */
    public static final int cell = 18;
    /** 原版箱子界面宽（textures/gui/container/generic_54.png）。 */
    public static final int imageWidth = 176;
    /** 原版箱子界面里第一行槽位的 y。 */
    public static final int gridTop = 18;

    private final Level level;
    private final Container container;
    private final BlockPos originPos;
    private final int gridCols;
    private final int gridRows;
    private final int rackSlots;

    public static DisplayRackMenu fromNetwork(int id, Inventory inventory, FriendlyByteBuf buffer) {
        BlockPos pos = buffer.readBlockPos();
        return new DisplayRackMenu(id, inventory,
                inventory.player.level(), pos);
    }

    public DisplayRackMenu(int id, Inventory inventory, Level level, BlockPos pos) {
        super(FastMenus.DISPLAY_RACK.get(), id);
        this.level = level;
        this.originPos = pos;
        List<BlockPos> positions = DisplayRackBlock.structurePositions(level, pos);
        this.rackSlots = positions.size() * DisplayRackBlockEntity.SLOTS;
        this.container = new StructureContainer(level, positions);

        Direction facing = level.getBlockState(pos).getBlock() instanceof DisplayRackBlock
                ? level.getBlockState(pos).getValue(DisplayRackBlock.FACING) : Direction.NORTH;
        // 玩家站在柜子开口那一侧看进来时：右 = 前 × 上 = facing.getCounterClockWise()。
        // 列号沿玩家右手递增（col 越大越靠右），和渲染里 cells[0] 用模型 +X 当「左」是同一套朝向。
        Direction playerRight = facing.getCounterClockWise();

        int minCol = 0;
        int minRow = 0;
        int maxCol = 0;
        int maxRow = 0;
        int[][] grid = new int[positions.size()][2];
        for (int i = 0; i < positions.size(); i++) {
            BlockPos offset = positions.get(i).subtract(pos);
            int col = offset.getX() * playerRight.getStepX() + offset.getZ() * playerRight.getStepZ();
            int row = -offset.getY();
            grid[i][0] = col;
            grid[i][1] = row;
            minCol = Math.min(minCol, col);
            minRow = Math.min(minRow, row);
            maxCol = Math.max(maxCol, col);
            maxRow = Math.max(maxRow, row);
        }
        this.gridCols = maxCol - minCol + 1;
        this.gridRows = maxRow - minRow + 1;

        logLight(level, pos, facing);

        for (int i = 0; i < positions.size(); i++) {
            int baseCol = grid[i][0] - minCol;
            int baseRow = grid[i][1] - minRow;
            for (int slot = 0; slot < DisplayRackBlockEntity.SLOTS; slot++) {
                int x = gridX() + (baseCol * 2 + slot % 2) * cell;
                int y = gridTop + (baseRow * 2 + slot / 2) * cell;
                addSlot(new Slot(container, i * DisplayRackBlockEntity.SLOTS + slot, x, y));
            }
        }

        int bagX = (imageWidth - 9 * cell) / 2;
        int bagY = bagTop();
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, bagX + col * cell, bagY + row * cell));
            }
        }
        for (int i = 0; i < 9; i++) {
            addSlot(new Slot(inventory, i, bagX + i * cell, bagY + 3 * cell + 4));
        }
    }

    /**
     * 打开界面时打印光照诊断：柜子自身格、开口正前方那格、上面那格的方块光/天空光。
     *
     * <p>渲染器取的是「开口正前方」那格，所以这里把三个位置一起打出来，能立刻看出是
     * 前面被方块挡住、房间本来就没光，还是朝向反了。</p>
     */
    private static void logLight(Level level, BlockPos pos, Direction facing) {
        StringBuilder sb = new StringBuilder("[display_rack] open side=")
                .append(level.isClientSide ? "client" : "server")
                .append(" pos=").append(pos)
                .append(" facing=").append(facing);
        appendLight(sb, "self", level, pos);
        appendLight(sb, "front", level, pos.relative(facing));
        appendLight(sb, "above", level, pos.above());
        LOGGER.info(sb.toString());
    }

    private static void appendLight(StringBuilder sb, String tag, Level level, BlockPos pos) {
        int block = level.getBrightness(LightLayer.BLOCK, pos);
        int sky = level.getBrightness(LightLayer.SKY, pos);
        sb.append(" | ").append(tag).append('=').append(pos)
                .append(" block=").append(block)
                .append(" sky=").append(sky)
                .append(" packed=").append(sky << 20 | block << 4)
                .append(" state=").append(level.getBlockState(pos));
    }

    /** 结构占的格子宽度（像素）。 */
    public int gridWidth() {
        return gridCols * 2 * cell;
    }
    /** 结构占的格子高度（像素）。 */
    public int gridHeight() {
        return gridRows * 2 * cell;
    }

    /** 格子区左上角的 x：比界面窄就居中，超宽就贴左边。 */
    public int gridX() {
        return Math.max(8, (imageWidth - gridWidth()) / 2);
    }

    /** 玩家背包第一行的 y（相对界面左上角）：箱子区高度 + 背包区的 14 像素边框。 */
    public int bagTop() {
        return gridHeight() + 17 + 14;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        boolean moved = index < rackSlots
                ? moveItemStackTo(stack, rackSlots, slots.size(), true)
                : moveItemStackTo(stack, 0, rackSlots, false);
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    @Override
    public boolean stillValid(Player player) {
        return level.getBlockState(originPos).getBlock() instanceof DisplayRackBlock
                && player.distanceToSqr(originPos.getX() + 0.5, originPos.getY() + 0.5, originPos.getZ() + 0.5) <= 64.0;
    }

    /** 把整个结构的格子当成一个容器：第 i 块的第 j 格 = 第 i*4+j 个槽。 */
    private record StructureContainer(Level level, List<BlockPos> positions) implements Container {

        private DisplayRackBlockEntity rack(int index) {
            if (index < 0 || index >= positions.size()) {
                return null;
            }
            return level.getBlockEntity(positions.get(index)) instanceof DisplayRackBlockEntity found ? found : null;
        }

        @Override
        public int getContainerSize() {
            return positions.size() * DisplayRackBlockEntity.SLOTS;
        }

        @Override
        public boolean isEmpty() {
            for (int i = 0; i < getContainerSize(); i++) {
                if (!getItem(i).isEmpty()) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public ItemStack getItem(int slot) {
            DisplayRackBlockEntity found = rack(slot / DisplayRackBlockEntity.SLOTS);
            return found == null ? ItemStack.EMPTY : found.getStack(slot % DisplayRackBlockEntity.SLOTS);
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            ItemStack stack = getItem(slot);
            if (stack.isEmpty()) {
                return ItemStack.EMPTY;
            }
            ItemStack taken = stack.split(amount);
            setItem(slot, stack);
            return taken;
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            ItemStack stack = getItem(slot);
            setItem(slot, ItemStack.EMPTY);
            return stack;
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            DisplayRackBlockEntity found = rack(slot / DisplayRackBlockEntity.SLOTS);
            if (found != null) {
                found.setStack(slot % DisplayRackBlockEntity.SLOTS, stack);
            }
        }

        @Override
        public void setChanged() {
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }

        @Override
        public void clearContent() {
            for (BlockPos pos : positions) {
                if (level.getBlockEntity(pos) instanceof DisplayRackBlockEntity found) {
                    for (int i = 0; i < DisplayRackBlockEntity.SLOTS; i++) {
                        found.setStack(i, ItemStack.EMPTY);
                    }
                }
            }
        }
    }
}
