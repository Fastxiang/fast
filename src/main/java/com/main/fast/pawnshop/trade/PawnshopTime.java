package com.main.fast.pawnshop.trade;

import com.main.fast.Fast;
import com.main.fast.pawnshop.PawnshopLayout;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

/**
 * 当铺维度的固定昼夜：营业时锁定白天，讲台打烊后切到黑夜，睡醒再回到白天。
 *
 * <p>1.20.1 里非主世界维度用的都是 {@code DerivedLevelData}，它的
 * {@code getDayTime}/{@code setDayTime} 会直接转发主世界的数据（{@code setDayTime} 还是空实现），
 * 所以当铺原来完全跟着主世界时间走。这里把当铺的 {@code dayTime} 单独记一份，
 * 由 {@link com.main.fast.mixin.pawnshop.DerivedLevelDataMixin} 在 {@code DerivedLevelData}
 * 上拦下来：只有当铺维度读写这份值，主世界和其它维度保持原版。</p>
 *
 * <p>非主世界维度的 {@code ServerLevel} 本来就不 tick 时间（构造时 {@code tickTime=false}），
 * 所以这份值只要不主动改就一直是锁定的。客户端每 20 tick 会收到本维度的
 * {@code ClientboundSetTimePacket}，看到的也是同一份时间。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class PawnshopTime {

    /** 营业中的白天（上午）。 */
    public static final long DAY = 1000L;

    /** 打烊后的黑夜（午夜）。 */
    public static final long NIGHT = 18000L;

    private static long dayTime = DAY;

    private PawnshopTime() {
    }

    public static long dayTime() {
        return dayTime;
    }

    /** 由 mixin 转发过来的写入（例如原版睡觉结算、/time set）。 */
    public static void setDayTime(long time) {
        dayTime = Math.floorMod(time, 24000L);
    }

    /** 进店 / 在当铺里重连时按自己账本对齐一次：打烊还没睡 = 黑夜，其余白天。 */
    public static void refresh(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (!PawnshopLayout.dimension.equals(level.dimension())) {
            return;
        }
        set(StarSilver.account(player).closedToday ? NIGHT : DAY, level);
    }

    public static void setDay(ServerLevel level) {
        set(DAY, level);
    }

    public static void setNight(ServerLevel level) {
        set(NIGHT, level);
    }

    private static void set(long time, ServerLevel level) {
        dayTime = time;
        if (level != null) {
            // 正常同步是每 20 tick 一次，这里立刻推一次，打烊/睡醒时天色马上切换
            level.getServer().forceTimeSynchronization();
        }
    }

    /**
     * 这个 {@code DerivedLevelData} 是不是当铺维度的那一份。
     *
     * <p>每个非主世界维度在 {@code MinecraftServer#createLevels} 里各 new 一个
     * {@code DerivedLevelData}，所以拿 {@code ServerLevel#getLevelData()} 做同一性判断就够了。</p>
     */
    public static boolean isPawnshopData(Object levelData) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return false;
        }
        ServerLevel level = server.getLevel(PawnshopLayout.dimension);
        return level != null && level.getLevelData() == levelData;
    }

    /** 换存档 / 重开服务器时回到白天。 */
    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        dayTime = DAY;
    }
}
