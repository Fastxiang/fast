package com.main.fast.pawnshop.junk;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 旧货处理台的服务端处理逻辑。
 *
 * <p>这里<b>只做流程</b>：判定处理方式 → 调 {@link JunkPools#roll} 抽产物 → 扣 1 份 → 发放。
 * 抽奖算法本身完全复用旧货框架的产物池，不在这里重复实现。</p>
 *
 * <p>处理台方块（{@code JunkStationBlock}）走 {@link #process} 与 {@link #playFeedback}；
 * 以后的女仆店员工作模式也调这两个方法即可，不需要另写一套。</p>
 */
public final class JunkProcessor {

    /** 处理台 / 机械动力共用的手动路线 id，对应 junk_pools.json 里的 {@code routes.manual}。 */
    public static final String MANUAL_ROUTE = "manual";

    /** 找水的水平半径（格），竖直方向上下各 1 格。 */
    public static final int WATER_RADIUS = 4;

    private JunkProcessor() {
    }

    /** 这份物品在处理台上的处理方式；不是旧货时返回 null。 */
    @Nullable
    public static JunkKind kindOf(ItemStack stack) {
        return stack.getItem() instanceof JunkItem junk ? junk.kind() : null;
    }

    /**
     * 附近有没有水：水源、流动水、含水方块、装着水的炼药锅都算。
     *
     * <p>直接读流体状态而不是维护「水槽方块列表」，是最省维护的一种判定。
     * 炼药锅是例外：原版 {@link LayeredCauldronBlock} 不覆写 {@code getFluidState}，
     * 锅里就算有水也读不到水，所以单独按方块 + 水位判一次。</p>
     */
    public static boolean hasWaterNearby(LevelReader level, BlockPos center) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -WATER_RADIUS; dx <= WATER_RADIUS; dx++) {
            for (int dz = -WATER_RADIUS; dz <= WATER_RADIUS; dz++) {
                int chunkX = SectionPos.blockToSectionCoord(center.getX() + dx);
                int chunkZ = SectionPos.blockToSectionCoord(center.getZ() + dz);
                if (!level.hasChunk(chunkX, chunkZ)) {
                    continue;
                }
                for (int dy = -1; dy <= 1; dy++) {
                    cursor.setWithOffset(center, dx, dy, dz);
                    if (level.getFluidState(cursor).is(FluidTags.WATER) || isFilledWaterCauldron(level, cursor)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** 装了水的炼药锅；粉雪炼药锅同属 {@link LayeredCauldronBlock}，必须按方块本体排除。 */
    private static boolean isFilledWaterCauldron(LevelReader level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.is(Blocks.WATER_CAULDRON) && state.getValue(LayeredCauldronBlock.LEVEL) > 0;
    }

    /**
     * 服务端处理一份旧货：抽产物 → 扣 1 个 → 发放。
     *
     * <p>抽不出来（配置缺失 / 路线不存在 / 产物被限制）时<b>不消耗物品</b>，只提示一句。
     * 本次是否满足水源条件由调用方判断，这里不再重复检查。</p>
     *
     * @return 是否成功处理了一份
     */
    public static boolean process(ServerPlayer player, ItemStack stack, JunkKind kind) {
        if (kind == JunkKind.OPEN) {
            // 自带开箱的旧货不走处理台，右键物品本身即可
            return false;
        }

        JunkPools.Pool pool = JunkPools.poolOf(stack.getItem());
        if (pool == null) {
            player.displayClientMessage(Component.translatable("message.fast.junk.broken"), true);
            return false;
        }

        // 先抽再扣：抽不出来就原样留着
        List<ItemStack> drops = JunkPools.roll(pool, MANUAL_ROUTE, player.getRandom());
        if (drops.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.fast.junk.broken"), true);
            return false;
        }

        stack.shrink(1);
        for (ItemStack drop : drops) {
            JunkItem.give(player, drop);
        }
        return true;
    }

    /**
     * 处理台 / 女仆店员共用的总入口：推导处理方式 → 判水源 → 抽取发放 → 播反馈。
     *
     * <p>外部（女仆工作模式、自动化交互）只调这一个方法就不会漏掉水源检查；
     * 方块侧也走这里，避免两处各写一遍判定。</p>
     *
     * @return 是否真的处理了一份
     */
    public static boolean processAt(ServerPlayer player, BlockPos pos, ItemStack stack) {
        JunkKind kind = kindOf(stack);
        if (kind == null || kind == JunkKind.OPEN) {
            return false;
        }
        if (kind.needsWater() && !hasWaterNearby(player.serverLevel(), pos)) {
            player.displayClientMessage(Component.translatable("message.fast.junk.station.no_water"), true);
            return false;
        }
        if (!process(player, stack, kind)) {
            return false;
        }
        playFeedback(player, pos, kind);
        return true;
    }

    /** 清洗 / 拆解的音效与粒子，全部复用原版资源。 */
    public static void playFeedback(ServerPlayer player, BlockPos pos, JunkKind kind) {
        ServerLevel level = player.serverLevel();
        double x = pos.getX() + 0.5D;
        double y = pos.getY() + 1.0D;
        double z = pos.getZ() + 0.5D;

        if (kind == JunkKind.WASH) {
            level.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 0.8F, 1.05F);
            level.sendParticles(ParticleTypes.SPLASH, x, y, z, 14, 0.35D, 0.15D, 0.35D, 0.02D);
            level.sendParticles(ParticleTypes.BUBBLE, x, y, z, 6, 0.25D, 0.05D, 0.25D, 0.01D);
        } else {
            level.playSound(null, pos, SoundEvents.ITEM_BREAK, SoundSource.BLOCKS, 0.8F, 0.9F);
            level.sendParticles(ParticleTypes.CRIT, x, y, z, 10, 0.3D, 0.1D, 0.3D, 0.05D);
        }
    }
}
