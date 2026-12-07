package com.main.fast.pawnshop;

import com.main.fast.Fast;
import com.main.fast.pawnshop.trade.PawnshopBell;
import com.main.fast.pawnshop.trade.PawnshopCustomer;
import com.main.fast.pawnshop.trade.PawnshopCustomerSpawner;
import com.main.fast.pawnshop.trade.PawnshopLedger;
import com.main.fast.pawnshop.trade.PawnshopRoster;
import com.main.fast.pawnshop.trade.PawnshopTeams;
import com.main.fast.pawnshop.trade.PawnshopTradeData;
import com.main.fast.pawnshop.trade.StarSilver;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * {@code /pawnshop enter|leave|choose <style>|info|reset}
 * <br>{@code /pawnshop wallet [add <n>]|ledger|hire <seller|buyer>|bell}
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class PawnshopCommand {

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("pawnshop")
                .then(Commands.literal("enter").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayer();
                    if (player == null) {
                        return 0;
                    }
                    PawnshopManager.enter(player);
                    return 1;
                }))
                .then(Commands.literal("leave").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayer();
                    if (player == null) {
                        return 0;
                    }
                    PawnshopManager.leave(player);
                    return 1;
                }))
                .then(Commands.literal("choose")
                        .then(Commands.argument("style", StringArgumentType.word())
                                .suggests((context, builder) -> {
                                    for (PawnshopLayout.ShopStyle style : PawnshopLayout.styles) {
                                        builder.suggest(style.id());
                                    }
                                    return builder.buildFuture();
                                })
                                .executes(context -> {
                                    ServerPlayer player = context.getSource().getPlayer();
                                    if (player == null) {
                                        return 0;
                                    }
                                    String styleId = StringArgumentType.getString(context, "style");
                                    if (PawnshopManager.choose(player, styleId)) {
                                        player.sendSystemMessage(Component.translatable(
                                                "message.fast.pawnshop.cmd.choose", styleId));
                                        return 1;
                                    }
                                    return 0;
                                })))
                .then(Commands.literal("worksite").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayer();
                    if (player == null) {
                        return 0;
                    }
                    int count = com.main.fast.pawnshop.worksite.WorksiteBuilder.refit(player);
                    player.sendSystemMessage(Component.translatable(count > 0
                            ? "message.fast.pawnshop.cmd.worksite_ok"
                            : "message.fast.pawnshop.cmd.worksite_none", count));
                    return count > 0 ? 1 : 0;
                }))
                .then(Commands.literal("reset").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayer();
                    if (player == null) {
                        return 0;
                    }
                    PawnshopSavedData.get(player.server).clearPlayerState(player.getUUID());
                    player.sendSystemMessage(Component.translatable("message.fast.pawnshop.cmd.reset_snapshot"));
                    return 1;
                }))
                .then(Commands.literal("rebuildworld")
                        .requires(source -> source.hasPermission(2))
                        .executes(context -> {
                            net.minecraft.server.MinecraftServer server = context.getSource().getServer();
                            ServerLevel level = server.getLevel(PawnshopLayout.dimension);
                            if (level != null) {
                                for (ServerPlayer player : new java.util.ArrayList<>(level.players())) {
                                    PawnshopManager.leave(player);
                                }
                            }
                            PawnshopSavedData.get(server).resetLayout();
                            com.main.fast.pawnshop.worksite.WorksiteSavedData.get(server).resetAll();
                            context.getSource().sendSuccess(() -> Component.translatable(
                                    "message.fast.pawnshop.cmd.rebuildworld"), true);
                            return 1;
                        }))
                .then(Commands.literal("resetall")
                        .requires(source -> source.hasPermission(2))
                        .executes(context -> {
                            int cleared = PawnshopReset.resetAll(context.getSource().getServer());
                            context.getSource().sendSuccess(() -> Component.translatable(
                                    "message.fast.pawnshop.cmd.resetall", cleared), true);
                            return 1;
                        }))
                .then(Commands.literal("reloadprices")
                        .requires(source -> source.hasPermission(2))
                        .executes(context -> {
                            com.main.fast.pawnshop.trade.PawnshopPrices.invalidate();
                            int count = com.main.fast.pawnshop.trade.PawnshopPrices.snapshot().size();
                            for (net.minecraft.server.level.ServerPlayer online
                                    : context.getSource().getServer().getPlayerList().getPlayers()) {
                                if (com.main.fast.pawnshop.PawnshopLayout.dimension
                                        .equals(online.level().dimension())) {
                                    com.main.fast.pawnshop.network.PawnshopNetwork.sendPrices(online);
                                    com.main.fast.pawnshop.network.PawnshopNetwork.sendTags(online);
                                }
                            }
                            context.getSource().sendSuccess(() -> Component.translatable(
                                    "message.fast.pawnshop.cmd.reloadprices", count), true);
                            return 1;
                        }))
                .then(Commands.literal("info").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayer();
                    if (player == null) {
                        return 0;
                    }
                    int globalSlot = PawnshopManager.slotOf(player);
                    if (globalSlot < 0) {
                        player.sendSystemMessage(Component.translatable("message.fast.pawnshop.cmd.no_slot"));
                        return 0;
                    }
                    int street = PawnshopLayout.streetOf(globalSlot);
                    PawnshopLayout.Slot slot = PawnshopLayout.slot(PawnshopLayout.slotIndexOf(globalSlot));
                    String style = PawnshopSavedData.get(player.server).styleOf(globalSlot);
                    player.sendSystemMessage(Component.translatable(
                            "message.fast.pawnshop.cmd.info",
                            globalSlot,
                            street,
                            Component.translatable(slot.highSide()
                                    ? "message.fast.pawnshop.cmd.side_north"
                                    : "message.fast.pawnshop.cmd.side_south"),
                            style == null ? Component.translatable("message.fast.pawnshop.cmd.empty_shop") : style,
                            PawnshopManager.allStyles()));
                    return 1;
                }))
                .then(Commands.literal("wallet")
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayer();
                            if (player == null) {
                                return 0;
                            }
                            PawnshopTradeData.Account account = StarSilver.account(player);
                            player.sendSystemMessage(Component.translatable(
                                    "message.fast.pawnshop.cmd.wallet",
                                    StarSilver.format(account.wallet),
                                    StarSilver.format(account.debt),
                                    PawnshopTeams.memberCount(player),
                                    StarSilver.scale(player)));
                            return 1;
                        })
                        .then(Commands.literal("add")
                                .requires(source -> source.hasPermission(2))
                                .then(Commands.argument("amount", IntegerArgumentType.integer(0))
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayer();
                                            if (player == null) {
                                                return 0;
                                            }
                                            int amount = IntegerArgumentType.getInteger(context, "amount");
                                            StarSilver.add(player, amount);
                                            player.sendSystemMessage(Component.translatable(
                                                    "message.fast.pawnshop.cmd.wallet_add",
                                                    StarSilver.format(amount),
                                                    StarSilver.format(StarSilver.wallet(player))));
                                            return 1;
                                        }))))
                .then(Commands.literal("ledger").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayer();
                    if (player == null) {
                        return 0;
                    }
                    PawnshopTradeData.Account account = StarSilver.account(player);
                    PawnshopLedger.ensure(player, account);
                    int scale = StarSilver.scale(player);
                    Component demand = account.demandItem.isEmpty()
                            ? Component.translatable("message.fast.pawnshop.cmd.demand_none")
                            : Component.translatable("message.fast.pawnshop.cmd.demand_value",
                                    com.main.fast.pawnshop.trade.PawnshopCategories.display(account.demandItem),
                                    account.demandCount, account.demandDone);
                    player.sendSystemMessage(Component.translatable("message.fast.pawnshop.cmd.ledger",
                            StarSilver.format(account.wallet),
                            account.debt,
                            account.week,
                            StarSilver.format(account.rentDue),
                            StarSilver.format(account.rentAmount),
                            account.rentGrace,
                            StarSilver.format(account.weekDone),
                            StarSilver.format(500 * scale),
                            demand,
                            account.customersToday,
                            PawnshopLedger.dailyLimit(player),
                            PawnshopLedger.customersLeft(player),
                            account.extraBuyersToday,
                            PawnshopRoster.extras(player).length,
                            account.businessDay,
                            PawnshopLedger.baseCustomers(player)));
                    return 1;
                }))
                .then(Commands.literal("hire")
                        .then(Commands.literal("seller").executes(context -> hire(context.getSource().getPlayer(),
                                PawnshopCustomer.SELLER)))
                        .then(Commands.literal("buyer").executes(context -> hire(context.getSource().getPlayer(),
                                PawnshopCustomer.BUYER))))
                .then(Commands.literal("bell").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayer();
                    if (player == null) {
                        return 0;
                    }
                    PawnshopBell.giveBellStack(player);
                    return 1;
                }))
                .then(Commands.literal("day").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayer();
                    if (player == null) {
                        return 0;
                    }
                    PawnshopLedger.endDay(player);
                    return 1;
                })));
    }

    private static int hire(ServerPlayer player, int kind) {
        if (player == null) {
            return 0;
        }
        var pos = player.blockPosition().relative(player.getDirection(), 2);
        boolean ok = PawnshopCustomerSpawner.summonAt(player, pos, kind);
        return ok ? 1 : 0;
    }

    private PawnshopCommand() {
    }
}
