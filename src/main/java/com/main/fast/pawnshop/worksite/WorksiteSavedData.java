package com.main.fast.pawnshop.worksite;

import com.main.fast.pawnshop.PawnshopStorage;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 工作区域的存档：谁（哪个队伍）拥有哪些格子。
 *
 * <p>和当铺其它存档一起存在当铺维度的 {@code data/fast_pawnshop_worksite.dat}
 * （旧版本在主世界的那份会自动迁过来）。<b>格子编号全局唯一</b>，
 * 一个格子只能被一个队伍占 —— 这是「多人服务器不串台、不重叠」的硬保证：
 * 扩建前先查占用表，被别人占了就拒绝，绝不会两块地贴到一起。</p>
 *
 * <p>占用表（{@code owners}）不单独写盘，读档时由各队伍的格子列表重建，
 * 所以不存在两边不一致的问题。</p>
 */
public class WorksiteSavedData extends SavedData {

    private static final String dataName = "fast_pawnshop_worksite";
    private static final Logger logger = LogUtils.getLogger();

    private final Map<UUID, Worksite> byTeam = new HashMap<>();
    private final Map<Long, UUID> owners = new HashMap<>();

    public static WorksiteSavedData get(MinecraftServer server) {
        return PawnshopStorage.get(server, dataName, WorksiteSavedData::load, WorksiteSavedData::new);
    }

    public static WorksiteSavedData load(CompoundTag tag) {
        WorksiteSavedData data = new WorksiteSavedData();
        ListTag teams = tag.getList("teams", Tag.TAG_COMPOUND);
        for (int i = 0; i < teams.size(); i++) {
            CompoundTag one = teams.getCompound(i);
            try {
                UUID team = UUID.fromString(one.getString("team"));
                Worksite worksite = new Worksite(team);
                worksite.setOrigin(one.getLong("origin"));
                long[] cells = one.getLongArray("cells");
                for (long cell : cells) {
                    worksite.cells().add(cell);
                    data.owners.put(cell, team);
                }
                if (!worksite.cells().isEmpty()) {
                    data.byTeam.put(team, worksite);
                }
            } catch (Exception ignored) {
                // 单条损坏不影响其它队伍
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag teams = new ListTag();
        for (Worksite worksite : byTeam.values()) {
            CompoundTag one = new CompoundTag();
            one.putString("team", worksite.team().toString());
            one.putLong("origin", worksite.origin());
            long[] cells = worksite.cells().stream().mapToLong(Long::longValue).toArray();
            one.put("cells", new LongArrayTag(cells));
            teams.add(one);
        }
        tag.put("teams", teams);
        return tag;
    }

    @Nullable
    public Worksite worksite(UUID team) {
        return byTeam.get(team);
    }

    /** 所有队伍的工作区（重置/统计用）。 */
    public java.util.Collection<Worksite> teams() {
        return byTeam.values();
    }

    /** 这个格子现在归谁；没人占返回 null。 */
    @Nullable
    public UUID ownerOf(long cell) {
        return owners.get(cell);
    }

    public boolean occupied(long cell) {
        return owners.containsKey(cell);
    }

    /**
     * 世界坐标落在谁的工场里；不在任何工场返回 null。
     *
     * <p>步长比结构宽度小，坐标没法靠除法直接反推格子（接缝那 3 格同时属于两块），
     * 所以直接遍历登记表。格子总数 = 队伍数 × 每队块数，通常几十个，
     * 而且只有爆炸/流体这类低频事件才走全局查询 —— 玩家自己的权限判定走
     * {@link WorksiteAccess} 里那份更短的「只遍历自己格子」的版本。</p>
     */
    @Nullable
    public UUID ownerAt(BlockPos pos) {
        for (Map.Entry<Long, UUID> entry : owners.entrySet()) {
            if (WorksiteLayout.inFootprint(pos, WorksiteLayout.anchorOf(entry.getKey()))) {
                return entry.getValue();
            }
        }
        return null;
    }

    /**
     * 登记一格。占用了就返回 false（调用方据此拒绝扩建）。
     */
    public boolean claim(UUID team, long cell) {
        if (owners.containsKey(cell)) {
            return false;
        }
        Worksite worksite = byTeam.computeIfAbsent(team, Worksite::new);
        worksite.cells().add(cell);
        owners.put(cell, team);
        setDirty();
        return true;
    }

    /** 记下第一块的编号（只在首次开辟时写）。 */
    public void setOrigin(UUID team, long cell) {
        Worksite worksite = byTeam.computeIfAbsent(team, Worksite::new);
        if (worksite.origin() == 0L && worksite.cells().size() <= 1) {
            worksite.setOrigin(cell);
            setDirty();
        }
    }

    /** 贴图失败时把刚占的格子退回去。 */
    public void release(UUID team, long cell) {
        Worksite worksite = byTeam.get(team);
        if (worksite == null) {
            return;
        }
        worksite.cells().remove(cell);
        owners.remove(cell, team);
        if (worksite.cells().isEmpty()) {
            byTeam.remove(team);
        }
        setDirty();
    }

    /**
     * 给一个还没开辟工场的队伍找一块空地：从 slot 算出的候选位置开始，
     * 由近到远扫一块「自己 + 四周八格都空」的位置，保证起手就能往四面扩。
     *
     * @return 找到的格子；网格满了返回 null
     */
    @Nullable
    public Long findFreeOrigin(int slot) {
        // 按槽位摊成 16 列 × 8 行，每格留 8 个模块的间距：
        // 相邻当铺之间至少空 5 块地，起手往任何一面扩建都不会立刻撞到邻居。
        int startX = Math.floorMod(slot, 16) * 8 - 64;
        int startZ = Math.floorMod(Math.floorDiv(slot, 16), 8) * 8 - 28;
        for (int radius = 0; radius <= 24; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    // 只看当前这一圈的边，圈内的上一轮已经看过
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) {
                        continue;
                    }
                    int gx = startX + dx;
                    int gz = startZ + dz;
                    if (!WorksiteLayout.inRange(gx, gz)) {
                        continue;
                    }
                    if (neighborhoodFree(gx, gz)) {
                        return WorksiteLayout.cellKey(gx, gz);
                    }
                }
            }
        }
        return null;
    }

    /** 自己 + 八邻都空，才允许拿来当第一块。 */
    private boolean neighborhoodFree(int gx, int gz) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!WorksiteLayout.inRange(gx + dx, gz + dz)) {
                    return false;
                }
                if (occupied(WorksiteLayout.cellKey(gx + dx, gz + dz))) {
                    return false;
                }
            }
        }
        return true;
    }

    /** 调试用：清掉所有工作区记录（不动已经贴好的方块）。 */
    public void resetAll() {
        logger.info("[fast] 清空工作区记录：{} 个队伍、{} 格", byTeam.size(), owners.size());
        byTeam.clear();
        owners.clear();
        setDirty();
    }
}
