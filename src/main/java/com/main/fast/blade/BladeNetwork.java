package com.main.fast.blade;

import com.main.fast.Fast;

import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 双剑的战斗同步。
 *
 * <p>只有两条线：客户端把「左键 / 右键」发上去（{@link #twinInput}），
 * 服务端把「现在第几式、第几 tick」发下来（{@link #syncTwin}）。
 * 刀的姿态不传，客户端用同一个 {@link TwinBladeRig} 自己采。</p>
 *
 * <p>大剑的整套战斗已经在前置模组（{@code fast_irons_spellbooks_addition}）里，
 * 这里不再保留大剑的 strike / pose 包。</p>
 */
final class BladeNetwork {

    private static final String VERSION = "1";

    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            Fast.id("twin_blade"),
            () -> VERSION,
            VERSION::equals,
            VERSION::equals
    );

    private BladeNetwork() {
    }

    static void register() {
        CHANNEL.messageBuilder(TwinInput.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder((input, buffer) -> buffer.writeBoolean(input.starburst()))
                .decoder(buffer -> new TwinInput(buffer.readBoolean()))
                .consumerMainThread((input, context) -> {
                    context.get().setPacketHandled(true);
                    ServerPlayer player = context.get().getSender();
                    if (player != null) TwinBladeCombat.request(player, input.starburst());
                })
                .add();

        CHANNEL.messageBuilder(TwinPose.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(TwinPose::write)
                .decoder(TwinPose::read)
                .consumerMainThread((pose, context) -> {
                    context.get().setPacketHandled(true);
                    DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                            () -> () -> TwinBladeClient.acceptPose(pose));
                })
                .add();
    }

    static void twinInput(boolean starburst) {
        CHANNEL.sendToServer(new TwinInput(starburst));
    }

    static void syncTwin(ServerPlayer player, int move, int age, int previous, int previousAge, ServerPlayer watcher) {
        TwinPose pose = new TwinPose(player.getUUID(), move, age, previous, previousAge);
        if (watcher == null) {
            CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), pose);
        } else {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher), pose);
        }
    }

    private record TwinInput(boolean starburst) {
    }

    record TwinPose(UUID player, int move, int age, int previous, int previousAge) {
        void write(FriendlyByteBuf buffer) {
            buffer.writeUUID(player);
            buffer.writeByte(move);
            buffer.writeVarInt(age);
            buffer.writeByte(previous);
            buffer.writeVarInt(previousAge);
        }

        static TwinPose read(FriendlyByteBuf buffer) {
            return new TwinPose(buffer.readUUID(), buffer.readUnsignedByte(), buffer.readVarInt(),
                    buffer.readUnsignedByte(), buffer.readVarInt());
        }
    }
}
