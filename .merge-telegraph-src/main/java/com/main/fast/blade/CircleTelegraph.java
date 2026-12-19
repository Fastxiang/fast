package com.main.fast.blade;

import com.main.fast.Fast;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 圆形地面红圈。
 *
 * <p>和 fast 原有的方形 {@code SkillIndicator} 不同，这里画的是正圆：
 * 黑衣剑士每次出手的范围判定本来就是「以自身为圆心的圆」，
 * 圆圈半径 = 判定半径，玩家看到圈就知道站哪里会挨打。</p>
 *
 * <p>传入 {@code owner} 时圆圈会跟着实体走（星爆气流斩整段使用同一个圈）。</p>
 */
public final class CircleTelegraph {

    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            Fast.id("circle_telegraph"),
            () -> VERSION,
            VERSION::equals,
            VERSION::equals
    );

    /** 半透明警告红 */
    public static final int COLOR_WARNING = 0x8CFF1414;

    /** 命中瞬间的高亮红 */
    public static final int COLOR_FLASH = 0xFFFF2020;

    private CircleTelegraph() {
    }

    public static void init() {
        CHANNEL.messageBuilder(Packet.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Packet::write)
                .decoder(Packet::read)
                .consumerMainThread((packet, context) -> {
                    context.get().setPacketHandled(true);
                    DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                            () -> () -> CircleTelegraphRenderer.add(packet));
                })
                .add();
    }

    /**
     * 以实体为中心的圈。
     *
     * @param duration 提示保持的时间（tick），客户端按剩余时间粗略渐隐
     */
    public static void follow(Level level, Entity owner, float radius, int duration, int color) {
        if (level == null || level.isClientSide || owner == null) return;
        send(level, owner.position(), owner.getId(), radius, duration, color);
    }

    /** 固定在某个坐标的圈 */
    public static void at(Level level, Vec3 center, float radius, int duration, int color) {
        if (level == null || level.isClientSide) return;
        send(level, center, -1, radius, duration, color);
    }

    /** 抹掉某个实体残留的圈（连段被打断时调用） */
    public static void clear(Level level, Entity owner) {
        if (level == null || level.isClientSide || owner == null) return;
        send(level, owner.position(), owner.getId(), 0.0F, 0, 0);
    }

    private static void send(Level level, Vec3 center, int ownerId, float radius, int duration, int color) {
        PacketDistributor.TargetPoint target = new PacketDistributor.TargetPoint(
                center.x, center.y, center.z, 96.0D, level.dimension()
        );
        CHANNEL.send(PacketDistributor.NEAR.with(() -> target),
                new Packet(center, ownerId, radius, duration, color));
    }

    record Packet(Vec3 center, int ownerId, float radius, int duration, int color) {
        void write(FriendlyByteBuf buffer) {
            buffer.writeDouble(center.x);
            buffer.writeDouble(center.y);
            buffer.writeDouble(center.z);
            buffer.writeVarInt(ownerId);
            buffer.writeFloat(radius);
            buffer.writeVarInt(duration);
            buffer.writeInt(color);
        }

        static Packet read(FriendlyByteBuf buffer) {
            return new Packet(
                    new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()),
                    buffer.readVarInt(),
                    buffer.readFloat(),
                    buffer.readVarInt(),
                    buffer.readInt()
            );
        }
    }
}
