package com.main.fast.pawnshop.trade;

import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * FTB Teams 反射桥。
 *
 * <p>店铺按队伍归属：单人时 FTB 给每个玩家一个 player team，组队后成员共享同一个
 * {@code Team}。这里只取三样东西 —— 队伍 id、成员集合、成员数，够用就停。</p>
 *
 * <p>FTB Teams 是整合包自带、但本模组没有编译依赖，所以走反射；
 * 找不到类或调用失败时一律回落成「玩家自己一个人一队」，不影响单机流程。</p>
 */
public final class PawnshopTeams {

    private static boolean resolved;
    private static Method apiMethod;
    private static Method getManagerMethod;
    private static Method isManagerLoadedMethod;
    private static Method getTeamForPlayerMethod;
    private static Method getIdMethod;
    private static Method getMembersMethod;
    private static Method getOwnerMethod;

    private PawnshopTeams() {
    }

    /** 队伍 id；没有 FTB Teams 或没队伍时用玩家 UUID。 */
    public static UUID teamId(ServerPlayer player) {
        Object team = teamOf(player);
        if (team == null) {
            return player.getUUID();
        }
        try {
            return (UUID) getIdMethod.invoke(team);
        } catch (Throwable ignored) {
            return player.getUUID();
        }
    }

    /** 队伍成员；没有队伍时只有自己。 */
    @SuppressWarnings("unchecked")
    public static Set<UUID> members(ServerPlayer player) {
        Object team = teamOf(player);
        if (team == null) {
            return Collections.singleton(player.getUUID());
        }
        try {
            Object value = getMembersMethod.invoke(team);
            if (value instanceof Set<?> set) {
                return new HashSet<>((Set<UUID>) set);
            }
        } catch (Throwable ignored) {
            // 回落单人
        }
        return Collections.singleton(player.getUUID());
    }

    /** 人数，至少 1。 */
    public static int memberCount(ServerPlayer player) {
        return Math.max(1, members(player).size());
    }

    /** 队长 UUID；没有队伍或取不到时返回 null。 */
    public static UUID owner(ServerPlayer player) {
        resolve();
        if (getOwnerMethod == null) {
            return null;
        }
        Object team = teamOf(player);
        if (team == null) {
            return null;
        }
        try {
            Object value = getOwnerMethod.invoke(team);
            return value instanceof UUID uuid ? uuid : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object teamOf(ServerPlayer player) {
        resolve();
        if (apiMethod == null) {
            return null;
        }
        try {
            Object api = apiMethod.invoke(null);
            if (api == null) {
                return null;
            }
            Object manager = getManagerMethod.invoke(api);
            if (manager == null) {
                return null;
            }
            if (isManagerLoadedMethod != null) {
                Object loaded = isManagerLoadedMethod.invoke(api);
                if (loaded instanceof Boolean b && !b) {
                    return null;
                }
            }
            Optional<?> team = (Optional<?>) getTeamForPlayerMethod.invoke(manager, player);
            return team == null ? null : team.orElse(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static synchronized void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        try {
            Class<?> apiClass = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI");
            Class<?> apiInterface = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI$API");
            Class<?> managerInterface = Class.forName("dev.ftb.mods.ftbteams.api.TeamManager");
            Class<?> teamInterface = Class.forName("dev.ftb.mods.ftbteams.api.Team");

            apiMethod = apiClass.getMethod("api");
            getManagerMethod = apiInterface.getMethod("getManager");
            isManagerLoadedMethod = apiInterface.getMethod("isManagerLoaded");
            getTeamForPlayerMethod = managerInterface.getMethod("getTeamForPlayer", ServerPlayer.class);
            getIdMethod = teamInterface.getMethod("getId");
            getMembersMethod = teamInterface.getMethod("getMembers");
        } catch (Throwable ignored) {
            apiMethod = null;
        }
        // 队长单独解析：取不到也不影响队伍 id / 成员这些主流程
        try {
            getOwnerMethod = Class.forName("dev.ftb.mods.ftbteams.api.Team").getMethod("getOwner");
        } catch (Throwable ignored) {
            getOwnerMethod = null;
        }
    }
}
