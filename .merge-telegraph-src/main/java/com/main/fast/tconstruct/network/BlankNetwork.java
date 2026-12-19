package com.main.fast.tconstruct.network;

import com.main.fast.Fast;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 胚系统的网络通道：只有客户端发往服务端的三条动作（摆/敲/收）。
 *
 * <p>状态从服务端回客户端不再走这里 —— 它存在铁砧的方块实体里，由原版
 * {@code ClientboundBlockEntityDataPacket} 负责同步。</p>
 */
public final class BlankNetwork {

    private static final String protocol = "1";

    public static final SimpleChannel channel = NetworkRegistry.newSimpleChannel(
            Fast.id("blank_forge"),
            () -> protocol,
            protocol::equals,
            protocol::equals
    );

    private BlankNetwork() {
    }

    public static void init() {
        channel.registerMessage(0, BlankActionPacket.class,
                BlankActionPacket::encode, BlankActionPacket::decode, BlankActionPacket::handle);
    }
}
