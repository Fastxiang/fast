package com.main.fast.pawnshop.trade;

import com.main.fast.Fast;
import com.main.fast.pawnshop.PawnshopLayout;
import com.main.fast.pawnshop.PawnshopManager;
import com.main.fast.pawnshop.network.PacketOpenSpecialNpc;
import com.main.fast.pawnshop.network.PawnshopNetwork;
import com.main.fast.pawnshop.npc.SpecialNpcOption;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerSleepInBedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 营业日流程：讲台「确认打烊」，床「睡觉过天」。
 *
 * <p>原版讲台右键直接过天；现在拆成两步，避免按铃刷客：</p>
 * <ol>
 *   <li>右键自己店里的讲台 → 弹营业账本选项。有客人排队时会提示
 *       「你还有 X 位客人等着你，确定要结束这一天的吗？」。点「打烊」只把今天标记成
 *       已打烊（{@link PawnshopTradeData.Account#closedToday}），<b>不推进营业日</b>；</li>
 *   <li>打烊后在店里床上睡觉 → 睡眠成功时才真正过天（营业日 +1、客流清零、动物过夜结算），
 *       见 {@link PawnshopLedger#endDay}。睡醒前按铃会被拦下。</li>
 * </ol>
 *
 * <p>床的时间判定看的是 {@code ServerPlayer#startSleepInBed} 里调用的
 * {@code ForgeEventFactory#fireSleepingTimeCheck}，mixin 只对「当铺维度 + 自己槽位内的床」
 * 放行，所以当铺里白天也能睡，主世界不受影响。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class PawnshopDayCycle {

    /** 讲台账本对话用的假实体 id；负数不会和真实实体 id 撞。 */
    public static final int LEDGER_DIALOG_ID = -2;

    /** 防连点：20 tick 内同一玩家只开一次账本。 */
    private static final Map<UUID, Integer> cooldown = new HashMap<>();

    private PawnshopDayCycle() {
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
        if (!level.getBlockState(pos).is(Blocks.LECTERN)) {
            return;
        }
        int slot = PawnshopManager.slotOf(player);
        if (slot < 0 || !PawnshopLayout.inSlot(pos, slot)) {
            return;
        }

        event.setCanceled(true);
        int now = player.tickCount;
        Integer last = cooldown.get(player.getUUID());
        if (last != null && now - last < 20) {
            return;
        }
        cooldown.put(player.getUUID(), now);
        openLedger(player);
    }

    /**
     * 上床前拦一道：自己店里还没在讲台确认打烊就不让睡。
     *
     * <p>事件在 {@code startSleepInBed} 最开头触发，这里返回 {@code OTHER_PROBLEM}
     * 会让原版静默取消（该问题没有提示文本），提示由我们自己发。</p>
     */
    @SubscribeEvent
    public static void onSleepInBed(PlayerSleepInBedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!PawnshopLayout.dimension.equals(player.level().dimension())) {
            return;
        }
        int slot = PawnshopManager.slotOf(player);
        if (slot < 0 || !PawnshopLayout.inSlot(event.getPos(), slot)) {
            return;
        }
        PawnshopTradeData.Account account = StarSilver.account(player);
        PawnshopLedger.ensure(player, account);
        if (!account.closedToday) {
            player.sendSystemMessage(Component.translatable("message.fast.pawnshop.sleep.need_close"));
            event.setResult(Player.BedSleepingProblem.OTHER_PROBLEM);
        }
    }

    /** 睡眠成功后由 {@code ServerPlayerSleepMixin} 调用，真正进入下一天。 */
    public static void onSlept(ServerPlayer player, BlockPos bedPos) {
        if (!PawnshopLayout.dimension.equals(player.level().dimension())) {
            return;
        }
        int slot = PawnshopManager.slotOf(player);
        if (slot < 0 || !PawnshopLayout.inSlot(bedPos, slot)) {
            return;
        }
        PawnshopTradeData.Account account = StarSilver.account(player);
        PawnshopLedger.ensure(player, account);
        if (account.closedToday) {
            PawnshopLedger.endDay(player);
        }
    }

    /** 讲台账本选项的回调（由 {@code PacketSpecialNpcChoice} 按假 id 路由过来）。 */
    public static void handleLedgerChoice(ServerPlayer player, String optionId) {
        closeLedger(player);
        if ("close".equals(optionId)) {
            PawnshopLedger.closeShop(player);
        }
    }

    /** 第一次进店 / 第一次签约时发一张床；之后不再补。 */
    public static void giveBed(ServerPlayer player) {
        if (com.main.fast.pawnshop.PawnshopPlayerState.flag(player, "FastPawnshopBed")) {
            return;
        }
        com.main.fast.pawnshop.PawnshopPlayerState.setFlag(player, "FastPawnshopBed");
        ItemStack bed = new ItemStack(Items.RED_BED);
        if (!player.getInventory().add(bed)) {
            player.drop(bed, false);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        cooldown.remove(event.getEntity().getUUID());
    }

    /** 拼今天的账本场景发给客户端。 */
    private static void openLedger(ServerPlayer player) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        PawnshopLedger.ensure(player, account);

        // 还没按铃开业：只提示去按铃，不碰展示柜/客人名单，避免提前把今天的买家算死
        if (!account.openedToday) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable("message.fast.pawnshop.ledger.not_open"));
            List<SpecialNpcOption> options = new ArrayList<>();
            options.add(new SpecialNpcOption("cancel",
                    Component.translatable("message.fast.pawnshop.ledger.dialog.ok"),
                    Component.empty(), true));
            PawnshopNetwork.channel.send(PacketDistributor.PLAYER.with(() -> player),
                    new PacketOpenSpecialNpc(LEDGER_DIALOG_ID,
                            Component.translatable("message.fast.pawnshop.ledger.title"),
                            lines, options, false));
            return;
        }

        int waiting = PawnshopCustomerSpawner.waiting(player.serverLevel(), player).size();
        int served = PawnshopLedger.customersToday(player);
        int left = PawnshopLedger.customersLeft(player);
        boolean rentPending = PawnshopLedger.rentPending(account);

        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("message.fast.pawnshop.ledger.dialog.header",
                account.businessDay, served, left));

        List<SpecialNpcOption> options = new ArrayList<>();
        if (account.closedToday) {
            lines.add(Component.translatable("message.fast.pawnshop.ledger.already_closed"));
            options.add(new SpecialNpcOption("cancel",
                    Component.translatable("message.fast.pawnshop.ledger.dialog.cancel"),
                    Component.empty(), true));
        } else {
            if (waiting > 0) {
                lines.add(Component.translatable("message.fast.pawnshop.ledger.customers_waiting", waiting));
            }
            if (rentPending) {
                lines.add(Component.translatable("message.fast.pawnshop.ledger.rent_first"));
            }
            options.add(new SpecialNpcOption("close",
                    Component.translatable("message.fast.pawnshop.ledger.dialog.close"),
                    rentPending
                            ? Component.translatable("message.fast.pawnshop.ledger.rent_hint")
                            : Component.empty(),
                    !rentPending));
            options.add(new SpecialNpcOption("cancel",
                    Component.translatable("message.fast.pawnshop.ledger.dialog.cancel"),
                    Component.empty(), true));
        }

        PawnshopNetwork.channel.send(PacketDistributor.PLAYER.with(() -> player),
                new PacketOpenSpecialNpc(LEDGER_DIALOG_ID,
                        Component.translatable("message.fast.pawnshop.ledger.title"),
                        lines, options, false));
    }

    private static void closeLedger(ServerPlayer player) {
        PawnshopNetwork.channel.send(PacketDistributor.PLAYER.with(() -> player),
                new PacketOpenSpecialNpc(LEDGER_DIALOG_ID, Component.empty(),
                        List.of(), List.of(), true));
    }
}
