package com.main.fast.mixin;

import com.main.fast.tconstruct.anvil.ForgeAnvilBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

/**
 * 让原版铁砧带上方块实体。
 *
 * <p>状态（砧面上那件胚）存进 BE，同步走 {@code getUpdatePacket}，渲染交给 BER ——
 * 和森罗物语的锅、当铺的展示柜同一套机制。铁砧不是我们注册的方块，
 * 所以只能这样把 {@code EntityBlock} 补上去。</p>
 *
 * <p>{@code onRemove} 是 {@code BlockBehaviour} 声明、{@code AnvilBlock} 没覆写的方法，
 * 没法 @Inject（注入点必须是目标类自己声明的方法），所以在 mixin 里新增一个覆写：
 * 拆/炸掉铁砧时把上面的东西掉出来；活塞推动（{@code moving = true}）时物品跟着方块走，不掉。</p>
 */
@Mixin(AnvilBlock.class)
public abstract class AnvilBlockMixin extends FallingBlock implements EntityBlock {

    protected AnvilBlockMixin(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ForgeAnvilBlockEntity(pos, state);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!level.isClientSide && !moving && !state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof ForgeAnvilBlockEntity anvil && !anvil.stack().isEmpty()) {
                Block.popResource(level, pos, anvil.stack());
                anvil.clear();
            }
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
