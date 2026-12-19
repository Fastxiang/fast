package com.main.fast.pawnshop.network;

import com.main.fast.pawnshop.saisen.SaisenProjects;
import com.main.fast.pawnshop.trade.PawnshopTradeData;
import com.main.fast.pawnshop.trade.StarSilver;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 -&gt; 服务端：在赛钱箱界面点了某个项目（投香火钱）。
 *
 * <p>钱和状态全在服务端算，客户端只负责发 id、收刷新包。</p>
 */
public class PacketBuySaisen {

    private final String project;

    public PacketBuySaisen(String project) {
        this.project = project == null ? "" : project;
    }

    public static void encode(PacketBuySaisen msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.project, 32);
    }

    public static PacketBuySaisen decode(FriendlyByteBuf buf) {
        return new PacketBuySaisen(buf.readUtf(32));
    }

    public static void handle(PacketBuySaisen msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        ServerPlayer player = context.getSender();
        if (player == null) {
            context.setPacketHandled(true);
            return;
        }
        context.enqueueWork(() -> {
            SaisenProjects.BuyResult result = SaisenProjects.buy(player, msg.project);
            SaisenProjects.Project project = SaisenProjects.of(msg.project);
            Component name = project == null ? Component.empty() : Component.translatable(project.nameKey());
            Component message = switch (result) {
                case OK -> Component.translatable("message.fast.saisen.buy_ok", name);
                case OWNED -> Component.translatable("message.fast.saisen.buy_owned", name);
                case COOLDOWN -> Component.translatable("message.fast.saisen.buy_cooldown");
                case NO_MONEY -> Component.translatable("message.fast.saisen.buy_no_money");
                default -> Component.translatable("message.fast.saisen.buy_unknown");
            };
            player.sendSystemMessage(message);
            PawnshopTradeData.Account account = StarSilver.account(player);
            PawnshopNetwork.channel.send(
                    net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player),
                    new PacketOpenSaisen(SaisenProjects.entries(account), account.wallet, ""));
        });
        context.setPacketHandled(true);
    }
}
