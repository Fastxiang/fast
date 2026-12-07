package com.main.fast.pawnshop.network;

import com.main.fast.pawnshop.trade.PawnshopProfessions;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 -&gt; 服务端：玩家在营生界面选了某个职业。
 */
public class PacketChooseProfession {

    private final String profession;

    public PacketChooseProfession(String profession) {
        this.profession = profession;
    }

    public static void encode(PacketChooseProfession msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.profession, 32);
    }

    public static PacketChooseProfession decode(FriendlyByteBuf buf) {
        return new PacketChooseProfession(buf.readUtf(32));
    }

    public static void handle(PacketChooseProfession msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        ServerPlayer player = context.getSender();
        context.enqueueWork(() -> {
            if (player == null) {
                return;
            }
            if (!PawnshopProfessions.professionOf(player.server, player).isEmpty()) {
                player.sendSystemMessage(Component.translatable("message.fast.profession.already"));
                return;
            }
            PawnshopProfessions.Profession profession = PawnshopProfessions.choose(player, msg.profession);
            if (profession != null) {
                player.sendSystemMessage(Component.translatable("message.fast.profession.chosen",
                        Component.translatable(profession.nameKey())));
            } else {
                player.sendSystemMessage(Component.translatable("message.fast.profession.no_badge"));
            }
        });
        context.setPacketHandled(true);
    }
}
