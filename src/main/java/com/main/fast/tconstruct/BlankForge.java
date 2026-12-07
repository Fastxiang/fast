package com.main.fast.tconstruct;

import com.main.fast.registry.FastSounds;
import com.main.fast.tconstruct.anvil.ForgeAnvilBlockEntity;
import com.main.fast.tconstruct.api.FastBlank;
import com.main.fast.tconstruct.forge.Forge;
import com.main.fast.tconstruct.forge.ForgeOutcome;
import com.main.fast.tconstruct.forge.ForgePerk;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Block;

import java.util.Map;

/**
 * 胚在铁砧上的服务端那一半：摆、敲、收。
 *
 * <p>状态就存在铁砧自己的方块实体里（{@link ForgeAnvilBlockEntity}），改完调一次
 * {@code refresh()} 就同步给所有正在看这个区块的人 —— 没有自定义同步包、没有客户端缓存表。
 * 谁都能左键敲（敲的是砧面上那颗，不认是谁摆的）；退游戏、区块卸载都不丢；
 * 铁砧被拆/炸时由 {@code AnvilBlockMixin#onRemove} 把东西掉出来。</p>
 */
public final class BlankForge {

    private static final double reach = 6.0;

    private BlankForge() {
    }

    // ------------------------------------------------------------------ 摆 / 敲 / 收

    /** 右键铁砧：把手里那颗胚消耗掉，摆到砧面上。 */
    public static void place(ServerPlayer player, BlockPos pos, byte hand) {
        ForgeAnvilBlockEntity anvil = anvilAt(player, pos);
        if (anvil == null || !anvil.stack().isEmpty()) {
            // 已经有东西、或者这儿根本不是铁砧：BE 的同步本来就把真实状态推给客户端了
            return;
        }

        InteractionHand interactionHand = hand == 1 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack held = player.getItemInHand(interactionHand);
        if (!FastBlank.isBlank(held)) {
            return;
        }

        ServerLevel level = player.serverLevel();
        ItemStack taken = held.split(1);
        player.setItemInHand(interactionHand, held);
        player.containerMenu.broadcastChanges();

        anvil.setStack(taken);
        anvil.markStruck(level.getGameTime(), (byte) 0);
        anvil.refresh();
        level.playSound(null, pos, SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.4F, 1.35F);
    }

    /** 左键铁砧：敲一下砧面上那颗胚，谁敲都算数。 */
    public static void strike(ServerPlayer player, BlockPos pos) {
        ForgeAnvilBlockEntity anvil = anvilAt(player, pos);
        if (anvil == null) {
            return;
        }
        ItemStack current = anvil.stack();
        if (current.isEmpty() || !FastBlank.isBlank(current)) {
            return;
        }

        ServerLevel level = player.serverLevel();
        Map<ForgePerk, Float> perks = Forge.marksOf(FastBlank.resultOf(current));
        long now = level.getGameTime();
        if (now - anvil.strikeTime() < Forge.cooldown(perks, FastBlank.inInsight(current, now))) {
            return;
        }

        Forge.Strike strike = Forge.strike(current, perks, now, level.random);

        if (strike.destroyed()) {
            for (ItemStack refund : strike.refund()) {
                Block.popResource(level, pos.above(), refund);
            }
            anvil.clear();
            anvil.markStruck(now, (byte) (ForgeOutcome.broken.ordinal() + 1));
            anvil.refresh();

            level.playSound(null, pos, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 1.2F, 0.85F);
            level.sendParticles(player, ParticleTypes.LARGE_SMOKE, true,
                    pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 12, 0.2, 0.2, 0.2, 0.02);
            return;
        }

        FastBlank.addStrike(strike.stack());
        anvil.setStack(strike.stack());
        anvil.markStruck(now, (byte) (strike.outcome().ordinal() + 1));
        anvil.refresh();

        level.playSound(null, pos, FastSounds.BLANK_STRIKE.get(), SoundSource.BLOCKS,
                4.0F, 0.90F + level.random.nextFloat() * 0.16F);
        if (strike.outcome() == ForgeOutcome.great) {
            level.playSound(null, pos, FastSounds.BLANK_FORM.get(), SoundSource.BLOCKS, 1.6F, 1.15F);
            level.sendParticles(player, ParticleTypes.ENCHANT, true,
                    pos.getX() + 0.5, pos.getY() + 1.15, pos.getZ() + 0.5, 16, 0.3, 0.25, 0.3, 0.1);
        }
    }

    /** 空手右键：收走。还是胚就当场成型（等级与材料加成写进成品）。 */
    public static void take(ServerPlayer player, BlockPos pos) {
        ForgeAnvilBlockEntity anvil = anvilAt(player, pos);
        if (anvil == null) {
            return;
        }
        ItemStack stack = anvil.stack();
        if (stack.isEmpty()) {
            return;
        }

        ServerLevel level = player.serverLevel();
        ItemStack given = FastBlank.isBlank(stack) ? FastBlank.form(player, stack) : stack;
        if (given.isEmpty()) {
            given = stack;
        }
        anvil.clear();
        anvil.refresh();

        if (!player.getInventory().add(given)) {
            player.drop(given, false);
        }
        level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.4F, 1.2F);
    }

    // ------------------------------------------------------------------ 工具

    /** 准星对着的那张铁砧上的胚（存活/距离/方块类型校验都在这里）。 */
    private static ForgeAnvilBlockEntity anvilAt(ServerPlayer player, BlockPos pos) {
        if (!player.isAlive() || player.isSpectator()) {
            return null;
        }
        if (!(player.level().getBlockState(pos).getBlock() instanceof AnvilBlock)) {
            return null;
        }
        double dx = player.getX() - (pos.getX() + 0.5);
        double dy = player.getY() - (pos.getY() + 0.5);
        double dz = player.getZ() - (pos.getZ() + 0.5);
        if (dx * dx + dy * dy + dz * dz > reach * reach) {
            return null;
        }
        return anvilAt(player.level(), pos);
    }

    /** 某个坐标上的胚（不是铁砧就返回 null）。客户端 HUD 也用这个。 */
    public static ForgeAnvilBlockEntity anvilAt(Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof ForgeAnvilBlockEntity anvil ? anvil : null;
    }
}
