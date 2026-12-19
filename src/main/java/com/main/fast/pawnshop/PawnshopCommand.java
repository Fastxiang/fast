package com.main.fast.pawnshop;

import com.main.fast.Fast;
import com.main.fast.pawnshop.npc.SpecialNpcRegistry;
import com.main.fast.pawnshop.trade.PawnshopCustomerSpawner;
import com.main.fast.pawnshop.trade.StarSilver;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 调试指令，只留三条：
 *
 * <ul>
 *   <li>{@code /pawnshop resetall} —— 全部重置；</li>
 *   <li>{@code /pawnshop give money <数量>} —— 往钱包里加星银；</li>
 *   <li>{@code /pawnshop summon npc <编号>} —— 在店门口召唤一位特殊 NPC。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class PawnshopCommand {

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("pawnshop")
                .then(Commands.literal("resetall")
                        .requires(source -> source.hasPermission(2))
                        .executes(context -> {
                            int cleared = PawnshopReset.resetAll(context.getSource().getServer());
                            context.getSource().sendSuccess(() -> Component.translatable(
                                    "message.fast.pawnshop.cmd.resetall", cleared), true);
                            return 1;
                        }))
                .then(Commands.literal("give")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("money")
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
                .then(Commands.literal("summon")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("npc")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .suggests((context, builder) -> {
                                            for (String id : SpecialNpcRegistry.ids()) {
                                                builder.suggest(id);
                                            }
                                            return builder.buildFuture();
                                        })
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayer();
                                            if (player == null) {
                                                return 0;
                                            }
                                            String id = StringArgumentType.getString(context, "id");
                                            if (!PawnshopCustomerSpawner.summonSpecial(player, id)) {
                                                player.sendSystemMessage(Component.translatable(
                                                        "message.fast.pawnshop.cmd.summon_unknown", id));
                                                return 0;
                                            }
                                            player.sendSystemMessage(Component.translatable(
                                                    "message.fast.pawnshop.cmd.summon", id));
                                            return 1;
                                        })))));
    }

    private PawnshopCommand() {
    }
}
