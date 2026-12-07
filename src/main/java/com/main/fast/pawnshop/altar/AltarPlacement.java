package com.main.fast.pawnshop.altar;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;

/**
 * 「一键摆放女仆祭坛」的服务端结算：查空间 → 查背包 → 扣料 → 摆原木/红羊毛 → 交给 TLM 激活。
 *
 * <p>两个阶段都在服务端完成：原木 / 红羊毛先真真切切摆到世界里，再调
 * {@link com.github.tartaricacid.touhoulittlemaid.block.multiblock.MultiBlockAltar#build}
 * 把它们替换成 altar 方块群（等价于玩家拿御币点那一下）。所以从玩家视角就是「两次右键，
 * 祭坛直接立起来」；礼包里的御币是给玩家自己搭祭坛时备用的。</p>
 */
public final class AltarPlacement {

    private AltarPlacement() {
    }

    /**
     * 在 {@code anchor}（结构地面中心）按玩家朝向摆一座祭坛。
     *
     * @return 是否成功；失败原因已经发给玩家
     */
    public static boolean place(ServerPlayer player, BlockPos anchor, Direction direction) {
        ServerLevel level = player.serverLevel();
        if (player.blockPosition().distSqr(anchor) > 16.0 * 16.0) {
            player.sendSystemMessage(Component.translatable("message.fast.altar.too_far"));
            return false;
        }
        AltarStructure.Layout layout = AltarStructure.layout(level, anchor, direction);
        if (layout == null) {
            player.sendSystemMessage(Component.translatable("message.fast.altar.no_template"));
            return false;
        }
        // 1) 空间：每一格都要能替换，且不能压在玩家身上
        AABB playerBox = player.getBoundingBox();
        int blocked = 0;
        for (AltarStructure.Cell cell : layout.cells()) {
            BlockPos pos = cell.pos();
            if (level.isOutsideBuildHeight(pos) || !level.getBlockState(pos).canBeReplaced()) {
                blocked++;
                continue;
            }
            if (playerBox.intersects(new AABB(pos))) {
                player.sendSystemMessage(Component.translatable("message.fast.altar.player_in_way"));
                return false;
            }
        }
        if (blocked > 0) {
            player.sendSystemMessage(Component.translatable("message.fast.altar.blocked", blocked));
            return false;
        }

        // 2) 材料：原木 / 红羊毛都要够
        int logs = count(player, true);
        int wool = count(player, false);
        if (logs < layout.logs() || wool < layout.wool()) {
            net.minecraft.network.chat.MutableComponent missing =
                    Component.translatable("message.fast.altar.missing_header");
            if (logs < layout.logs()) {
                missing.append(Component.translatable("message.fast.altar.missing_logs",
                        logs, layout.logs()).append("  "));
            }
            if (wool < layout.wool()) {
                missing.append(Component.translatable("message.fast.altar.missing_wool",
                        wool, layout.wool()));
            }
            player.sendSystemMessage(missing);
            return false;
        }

        // 3) 扣料
        Block logBlock = takeLogs(player, layout.logs());
        takeWool(player, layout.wool());

        // 4) 按模板摆原木 / 红羊毛（先摆真方块，TLM 才能把原状态记进 altar 方块）
        for (AltarStructure.Cell cell : layout.cells()) {
            BlockState state = cell.log()
                    ? logBlock.defaultBlockState()
                    : Blocks.RED_WOOL.defaultBlockState();
            level.setBlock(cell.pos(), state, Block.UPDATE_ALL);
        }

        // 5) 交给 TLM 建造（等价于用御币点那一下，把占位方块换成 altar 方块群）
        try {
            StructureTemplate template = AltarStructure.template(level, direction);
            if (template == null) {
                throw new IllegalStateException("template missing");
            }
            com.github.tartaricacid.touhoulittlemaid.block.multiblock.MultiBlockAltar altar =
                    AltarStructure.altar();
            if (altar == null) {
                throw new IllegalStateException("altar behavior missing");
            }
            altar.build(level, layout.origin(), direction, template);
        } catch (Throwable failed) {
            player.sendSystemMessage(Component.translatable("message.fast.altar.not_activated"));
            return false;
        }

        // 6) 音效 + 粒子
        level.playSound(null, anchor, SoundEvents.END_PORTAL_FRAME_FILL,
                SoundSource.BLOCKS, 0.7F, 1.3F);
        level.playSound(null, anchor, SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.BLOCKS, 0.9F, 1.1F);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER,
                anchor.getX() + 0.5, anchor.getY() + 1.0, anchor.getZ() + 0.5,
                36, 3.0, 2.0, 3.0, 0.05);
        player.sendSystemMessage(Component.translatable("message.fast.altar.built"));
        return true;
    }

    /** 背包里原木 / 红羊毛的总数。 */
    private static int count(ServerPlayer player, boolean logs) {
        Inventory inventory = player.getInventory();
        int total = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && matches(stack, logs)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static boolean matches(ItemStack stack, boolean logs) {
        return logs ? stack.is(ItemTags.LOGS) : stack.is(Blocks.RED_WOOL.asItem());
    }

    /** 扣原木，返回第一种原木的方块（用来决定摆下去的样子）。 */
    private static Block takeLogs(ServerPlayer player, int count) {
        Inventory inventory = player.getInventory();
        Block first = Blocks.OAK_LOG;
        boolean found = false;
        int left = count;
        for (int i = 0; i < inventory.getContainerSize() && left > 0; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty() || !stack.is(ItemTags.LOGS)) {
                continue;
            }
            if (!found && stack.getItem() instanceof BlockItem blockItem) {
                first = blockItem.getBlock();
                found = true;
            }
            int take = Math.min(left, stack.getCount());
            stack.shrink(take);
            if (stack.isEmpty()) {
                inventory.setItem(i, ItemStack.EMPTY);
            }
            left -= take;
        }
        return first;
    }

    /** 扣红羊毛。 */
    private static void takeWool(ServerPlayer player, int count) {
        Inventory inventory = player.getInventory();
        int left = count;
        for (int i = 0; i < inventory.getContainerSize() && left > 0; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty() || !stack.is(Blocks.RED_WOOL.asItem())) {
                continue;
            }
            int take = Math.min(left, stack.getCount());
            stack.shrink(take);
            if (stack.isEmpty()) {
                inventory.setItem(i, ItemStack.EMPTY);
            }
            left -= take;
        }
    }
}
