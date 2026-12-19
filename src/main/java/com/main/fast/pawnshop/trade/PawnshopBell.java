package com.main.fast.pawnshop.trade;

import com.main.fast.Fast;
import com.main.fast.pawnshop.PawnshopLayout;
import com.main.fast.pawnshop.PawnshopManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 接客铃：机械动力的桌面铃（{@code create:desk_bell}），由玩家自己摆，右键开张。
 *
 * <p>模组不再自动往柜台上放铃，只在玩家第一次进店时把铃塞进背包（没装 Create 就发原版钟）。
 * 判定只看「当铺维度 + 在自己槽位内 + 方块是铃」，摆在店里哪儿都认。</p>
 *
 * <p>按一下就是「下一位」：店里还站着客人就先自动送客（和交易界面的「送客」同一个动作），
 * 再请名单上的下一位进门，不用玩家先进界面把人赶走。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class PawnshopBell {

    /** Create 的桌面铃；没装时是空气，一律回落到原版钟。 */
    private static Block deskBell;
    private static boolean deskBellResolved;

    private PawnshopBell() {
    }

    public static Block deskBell() {
        if (!deskBellResolved) {
            deskBellResolved = true;
            Block found = BuiltInRegistries.BLOCK.get(new ResourceLocation("create", "desk_bell"));
            deskBell = found == Blocks.AIR ? null : found;
        }
        return deskBell;
    }

    /** 接客铃物品：Create 桌面铃，没有就原版钟。 */
    public static ItemStack bellItem() {
        Block bell = deskBell();
        return bell == null ? new ItemStack(Items.BELL) : new ItemStack(bell.asItem());
    }

    /** 第一次进店时发一只；之后不再补（丢了可以 /pawnshop bell 再拿）。 */
    public static void giveBell(ServerPlayer player) {
        if (com.main.fast.pawnshop.PawnshopPlayerState.flag(player, "FastPawnshopBell")) {
            return;
        }
        com.main.fast.pawnshop.PawnshopPlayerState.setFlag(player, "FastPawnshopBell");
        giveBellStack(player);
    }

    public static void giveBellStack(ServerPlayer player) {
        ItemStack stack = bellItem();
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    /** 是不是接客铃（Create 桌面铃或原版钟）。 */
    public static boolean isBell(BlockState state) {
        if (state.is(Blocks.BELL)) {
            return true;
        }
        Block bell = deskBell();
        return bell != null && state.is(bell);
    }

    @SubscribeEvent
    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (!level.dimension().equals(PawnshopLayout.dimension)) {
            return;
        }
        BlockPos pos = event.getPos();
        if (!isBell(level.getBlockState(pos))) {
            return;
        }
        int slot = PawnshopManager.slotOf(player);
        if (slot < 0 || !PawnshopLayout.inSlot(pos, slot)) {
            return;
        }

        event.setCanceled(true);
        level.playSound(null, pos, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 0.7F, 1.1F);

        // 讲台已经打烊、还没睡觉过天：不能再叫新客人
        PawnshopTradeData.Account account = StarSilver.account(player);
        PawnshopLedger.ensure(player, account);
        if (account.closedToday) {
            player.sendSystemMessage(Component.translatable("message.fast.pawnshop.bell_closed"));
            return;
        }

        // 按铃就是「下一位」：店里还站着客人就先自动送客，再叫下一位进门
        for (PawnshopTrader trader : PawnshopCustomerSpawner.waiting(level, player)) {
            trader.leave();
        }

        // 睡醒后的新一天：第一次按铃才算开业。展示柜买家名单在这一刻定死，
        // 开业前摆进柜子的东西都算数，开业后再改要等次日。
        if (!account.openedToday) {
            account.openedToday = true;
            PawnshopTradeData.get(player.server).markDirty();
            PawnshopRoster.extras(player);
        }

        PawnshopCustomerSpawner.summon(player, pos);
    }
}
