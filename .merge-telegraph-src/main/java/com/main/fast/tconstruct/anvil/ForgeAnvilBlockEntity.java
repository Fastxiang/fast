package com.main.fast.tconstruct.anvil;

import com.main.fast.registry.FastBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 铁砧上摆着的那件东西。
 *
 * <p>照森罗物语 {@code BaseBlockEntity} 的路子：状态只存这一份，改完调一次 {@link #refresh()}
 * （= {@code setChanged()} + {@code sendBlockUpdated(pos, state, state, 3)}），
 * 追踪这个区块的所有客户端自动收到 {@link ClientboundBlockEntityDataPacket}。
 * 没有自定义同步包、没有客户端缓存表、没有轮询 —— 存档里也天然带着它。</p>
 */
public class ForgeAnvilBlockEntity extends BlockEntity {

    private static final String itemKey = "Blank";
    private static final String strikeTimeKey = "StrikeTime";
    private static final String outcomeKey = "Outcome";

    private ItemStack stack = ItemStack.EMPTY;
    /** 上一次落锤的 gameTime；客户端靠它算弹跳。 */
    private long strikeTime = -1L;
    /** 上一锤的结果序号（{@code ForgeOutcome.ordinal() + 1}，0 = 没有）。 */
    private byte outcome;

    public ForgeAnvilBlockEntity(BlockPos pos, BlockState state) {
        super(FastBlockEntities.FORGE_ANVIL.get(), pos, state);
    }

    public ItemStack stack() {
        return stack;
    }

    public void setStack(ItemStack stack) {
        this.stack = stack == null ? ItemStack.EMPTY : stack;
        setChanged();
    }

    public long strikeTime() {
        return strikeTime;
    }

    public byte outcome() {
        return outcome;
    }

    public void markStruck(long time, byte outcome) {
        this.strikeTime = time;
        this.outcome = outcome;
    }

    public void clear() {
        stack = ItemStack.EMPTY;
        strikeTime = -1L;
        outcome = 0;
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        // 空铁砧不留任何数据 —— 全世界每张砧子都挂着这个 BE，不能白占存档
        if (stack.isEmpty()) {
            return;
        }
        tag.put(itemKey, stack.save(new CompoundTag()));
        tag.putLong(strikeTimeKey, strikeTime);
        tag.putByte(outcomeKey, outcome);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        // 客户端每次收到同步都会走这里，所以缺失的键必须显式清成空，不能沿用旧值
        stack = tag.contains(itemKey) ? ItemStack.of(tag.getCompound(itemKey)) : ItemStack.EMPTY;
        strikeTime = tag.getLong(strikeTimeKey);
        outcome = tag.getByte(outcomeKey);
    }

    /** 同步给客户端的那份：哪怕已经敲碎（stack 空）也要带上这一锤的结果，否则飘字拿不到。 */
    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        if (!stack.isEmpty()) {
            tag.put(itemKey, stack.save(new CompoundTag()));
        }
        tag.putLong(strikeTimeKey, strikeTime);
        tag.putByte(outcomeKey, outcome);
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** 改完状态调一次：标脏存档 + 同步给所有正在看这个区块的人。 */
    public void refresh() {
        setChanged();
        if (level != null) {
            BlockState state = level.getBlockState(worldPosition);
            level.sendBlockUpdated(worldPosition, state, state, 3);
        }
    }
}
