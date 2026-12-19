package com.main.fast.pawnshop.trade;

import com.main.fast.Fast;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 独立天气：当铺维度默认晴天（可用 API 手动/随机切换），深蓝之境永远晴天。
 *
 * <p>原版 1.20.1 的天气（{@code clearWeatherTime/rainTime/thunderTime/raining/thundering}）
 * 存在 {@code ServerLevelData} 里，非主世界维度用的是 {@code DerivedLevelData}，
 * 这些字段全部转发给主世界；同时每个 {@code ServerLevel} 自己的
 * {@code advanceWeatherCycle} 会把这份状态推成该维度的降雨包，所以以前主世界一下雨，
 * 当铺和深蓝之境都会跟着下雨（雨声、粒子、天空变暗、火焰熄灭等都走这套状态）。</p>
 *
 * <p>由 {@link com.main.fast.mixin.pawnshop.PawnshopWeatherMixin} 接管这两个维度的
 * {@code advanceWeatherCycle}，只维护自己的天气状态，并把渐变与天气包只发给该维度里的玩家。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class PawnshopWeather {

    /** 深蓝之境：{@code blue_realm} 传送过去的超平坦维度。设定上永远不会下雨。 */
    public static final ResourceKey<Level> DEEP_BLUE_REALM =
            ResourceKey.create(Registries.DIMENSION, new ResourceLocation("fast", "fast_flat_world"));

    private static boolean raining;
    private static boolean thundering;

    /** 本轮天气剩余 tick；{@code <= 0} 表示一直保持，直到下一次主动设置。 */
    private static int remainTicks;

    private PawnshopWeather() {
    }

    /** 是否由本系统接管天气。 */
    public static boolean handles(ResourceKey<Level> dimension) {
        return com.main.fast.pawnshop.PawnshopLayout.dimension.equals(dimension)
                || DEEP_BLUE_REALM.equals(dimension);
    }

    /** 深蓝之境恒晴，不接受任何天气切换。 */
    public static boolean isAlwaysClear(ResourceKey<Level> dimension) {
        return DEEP_BLUE_REALM.equals(dimension);
    }

    public static boolean isRaining() {
        return raining;
    }

    public static boolean isThundering() {
        return thundering;
    }

    /** 该维度当前是否应该下雨（深蓝之境恒为 false）。 */
    public static boolean currentRain(ResourceKey<Level> dimension) {
        return !isAlwaysClear(dimension) && raining;
    }

    /** 该维度当前是否应该打雷（深蓝之境恒为 false）。 */
    public static boolean currentThunder(ResourceKey<Level> dimension) {
        return currentRain(dimension) && thundering;
    }

    /**
     * 主动切换<b>当铺维度</b>的天气（深蓝之境恒晴，不受影响）。
     *
     * @param rain          是否下雨
     * @param thunder       是否打雷（下雨才会生效）
     * @param durationTicks 持续 tick 数；{@code <= 0} 表示一直保持
     */
    public static void setWeather(boolean rain, boolean thunder, int durationTicks) {
        raining = rain;
        thundering = rain && thunder;
        remainTicks = Math.max(0, durationTicks);
    }

    /** 立刻放晴（默认状态）。 */
    public static void clear() {
        setWeather(false, false, 0);
    }

    /**
     * 随机一次天气，留给以后主动调用（例如每天开门时掷一次）。
     *
     * <p>10% 下雨，其中五分之一带雷，持续 1~3 分钟。</p>
     */
    public static void randomize(RandomSource random) {
        if (random.nextInt(10) == 0) {
            setWeather(true, random.nextInt(5) == 0, 1200 + random.nextInt(2400));
        } else {
            clear();
        }
    }

    /** 替代原版 {@code ServerLevel#advanceWeatherCycle}：按维度自己的状态渐变并同步。 */
    public static void tick(ServerLevel level) {
        boolean alwaysClear = isAlwaysClear(level.dimension());
        // 深蓝之境不推进任何天气计时，恒晴；当铺按自己的状态计时
        if (!alwaysClear) {
            if (remainTicks > 0 && --remainTicks == 0) {
                raining = false;
            }
            if (!raining) {
                thundering = false;
            }
        }

        boolean wantRain = currentRain(level.dimension());
        boolean wantThunder = currentThunder(level.dimension());

        boolean wasRaining = level.isRaining();
        level.oRainLevel = level.rainLevel;
        level.rainLevel = Mth.clamp(level.rainLevel + (wantRain ? 0.01F : -0.01F), 0.0F, 1.0F);
        level.oThunderLevel = level.thunderLevel;
        level.thunderLevel = Mth.clamp(level.thunderLevel + (wantThunder ? 0.01F : -0.01F), 0.0F, 1.0F);

        if (wasRaining != level.isRaining()) {
            send(level, wasRaining
                    ? ClientboundGameEventPacket.STOP_RAINING
                    : ClientboundGameEventPacket.START_RAINING, 0.0F);
            send(level, ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, level.rainLevel);
            send(level, ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, level.thunderLevel);
        } else {
            if (level.oRainLevel != level.rainLevel) {
                send(level, ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, level.rainLevel);
            }
            if (level.oThunderLevel != level.thunderLevel) {
                send(level, ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, level.thunderLevel);
            }
        }
    }

    private static void send(ServerLevel level, ClientboundGameEventPacket.Type type, float value) {
        level.getServer().getPlayerList().broadcastAll(
                new ClientboundGameEventPacket(type, value), level.dimension());
    }

    /** 换存档 / 重开服务器时回到默认的晴天。 */
    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        clear();
    }
}
