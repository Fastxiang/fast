package com.main.fast.skill.api;

import com.main.fast.skill.client.telegraph.TelegraphRenderer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** 服务端调用。每个施法者可并发多个槽位；同槽新预警覆盖旧预警。此类不执行伤害。 */
public final class BossTelegraph {
    public static final int WARNING = 0xA8FF351C;
    public static final int SHARE = 0xBBFFB82E;
    public static final int SOAK = 0xAC42DDFF;
    public static final int SAFE = 0xB3379AFF;
    public static final int HEAL = 0xAE37EF9B;
    public static final int METEOR = 0xC89752FF;
    // 新形状使用新的枚举编号，禁止不认识这些编号的旧客户端进入。
    private static final String VERSION = "2";

    /** 快捷连招入口。一个技能实例只创建一次，由 Boss 的服务端动画帧推进。
     * <pre>
     * // 起手：预留 100 至 108 号槽，左、右各一次，再追地火四次，最后三层地震。
     * combo = BossTelegraph.sequence(boss, 100)
     *     .alternate(0, 18, 20, 2, 8, true)
     *     .chase(40, 16, 8, 4, target, 3)
     *     .ripples(84, 16, 10, 3, boss.position(), 4);
     * // 从第 0 帧开始每 tick 调用，onHit 是自己的结算方法。中断时 combo.cancel()。
     * boolean done = combo.tick(frame, this::onHit);
     * // 在 onHit(TelegraphSequence.Hit hit) 里使用 hit.contains(player, 2)
     * // 或 hit.count(players, 2)；hit.index() 从 0 开始，按排招顺序编号。
     * </pre>
     */
    public static TelegraphSequence sequence(Entity boss, int firstSlot) {
        return new TelegraphSequence(boss, firstSlot);
    }

    /** 进圈避险、踩塔、治疗和陨石有独立图案，颜色不是判定依据。 */
    public static int colorFor(Area area) {
        return switch (area.kind()) {
            case SAFE -> SAFE;
            case HEAL -> HEAL;
            case TOWER -> SOAK;
            case STACK -> SHARE;
            case METEOR -> METEOR;
            default -> WARNING;
        };
    }

    public static void at(Level level, Vec3 center, float yaw, Area area, int ticks) {
        at(level, center, yaw, area, ticks, colorFor(area));
    }

    public static void follow(Entity owner, Area area, int ticks) {
        follow(owner, area, ticks, colorFor(area));
    }
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("fast", "boss_telegraph"), () -> VERSION, VERSION::equals, VERSION::equals);
    private BossTelegraph() {}

    public static void init() {
        CHANNEL.messageBuilder(Cast.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Cast::write).decoder(Cast::read)
                .consumerMainThread((cast, ctx) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> TelegraphRenderer.accept(cast))).add();
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> TelegraphRenderer::register);
    }

    /** 固定在世界坐标。yaw=0 指向 +Z，90 指向 -X。 */
    public static void at(Level level, Vec3 center, float yaw, Area area, int ticks, int argb) {
        send(level, new Cast(area, -1, 0, false, center, yaw, ticks, ticks, argb));
    }

    /** 位置和朝向跟随实体。 */
    public static void follow(Entity owner, Area area, int ticks, int argb) {
        show(owner, 0, true, owner.position(), 0, area, ticks, ticks, argb);
    }

    /** 固定冲刺起终点，宽度为半宽。 */
    public static void dash(Level level, Vec3 start, Vec3 end, float halfWidth, int ticks, int argb) {
        double dx = end.x - start.x, dz = end.z - start.z;
        float length = (float) Math.hypot(dx, dz);
        if (length < 0.001f) return;
        at(level, start, (float) Math.toDegrees(Math.atan2(-dx, dz)), Area.dash(length, halfWidth), ticks, argb);
    }

    /**
     * follow=true 时 yaw 是相对视线的偏转，center 是初始位置；否则两者为锁定坐标和绝对朝向。
     * slot >= 0；windup 是读条时长，lifetime 是含淡出的总时长。传相同值表示结算时立即撤掉。
     */
    public static void show(Entity owner, int slot, boolean follow, Vec3 center, float yaw,
                            Area area, int windup, int lifetime, int argb) {
        if (slot < 0 || area == null) throw new IllegalArgumentException("请指定预警形状和非负槽位");
        send(owner.level(), new Cast(area, owner.getId(), slot, follow, center, yaw, windup, lifetime, argb));
    }

    public static void clear(Entity owner) { clear(owner, -1); }

    public static void clear(Entity owner, int slot) {
        send(owner.level(), new Cast(null, owner.getId(), slot, false, owner.position(), 0, 0, 0, 0));
    }

    private static void send(Level level, Cast cast) {
        if (level.isClientSide) return;
        // 可撤销的定点圈可能远离施法者，撤销需覆盖同维度内原接收者。
        if (cast.area == null || cast.ownerId >= 0 && !cast.follow) {
            CHANNEL.send(PacketDistributor.DIMENSION.with(level::dimension), cast);
        } else {
            Vec3 p = cast.origin;
            double range = 96 + Math.hypot(cast.area.reach(), cast.area.halfWidth());
            CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(
                    p.x, p.y, p.z, range, level.dimension())), cast);
        }
    }

    /** area 为空表示撤销；ownerId 为 -1 的无主定点提示互不覆盖。 */
    public record Cast(Area area, int ownerId, int slot, boolean follow, Vec3 origin, float yaw,
                       int windup, int lifetime, int color) {
        public Cast {
            if (!Float.isFinite(yaw) || !Double.isFinite(origin.x) || !Double.isFinite(origin.y)
                    || !Double.isFinite(origin.z)) throw new IllegalArgumentException("无效预警坐标");
            windup = Math.max(0, windup);
            lifetime = Math.max(windup, lifetime);
        }

        private void write(FriendlyByteBuf b) {
            b.writeBoolean(area != null);
            if (area != null) {
                b.writeEnum(area.kind());
                b.writeFloat(area.reach()).writeFloat(area.inner()).writeFloat(area.halfWidth()).writeFloat(area.halfAngle());
            }
            b.writeVarInt(ownerId).writeVarInt(slot).writeBoolean(follow);
            b.writeDouble(origin.x).writeDouble(origin.y).writeDouble(origin.z).writeFloat(yaw);
            b.writeVarInt(windup).writeVarInt(lifetime).writeInt(color);
        }

        private static Cast read(FriendlyByteBuf b) {
            Area area = b.readBoolean() ? new Area(b.readEnum(Area.Kind.class), b.readFloat(), b.readFloat(),
                    b.readFloat(), b.readFloat()) : null;
            return new Cast(area, b.readVarInt(), b.readVarInt(), b.readBoolean(),
                    new Vec3(b.readDouble(), b.readDouble(), b.readDouble()), b.readFloat(),
                    b.readVarInt(), b.readVarInt(), b.readInt());
        }
    }
}
