package com.main.fast.pawnshop;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 当铺街的存档级状态：哪些街区已经铺过路、每个玩家分到哪个槽位、槽位上选了哪种店。
 *
 * <p>存在当铺维度（{@code fast:pawnshop}）自己的 {@code data/fast_pawnshop.dat} 里，
 * 重启/掉线都不丢。旧版本放在主世界的那份会在首次读取时自动迁过来。
 * 槽位编号是全局的（{@code 街区 * 6 + 槽位}），所以「玩家位置不同、进度不同」天然成立。</p>
 */
public class PawnshopSavedData extends SavedData {

    private static final String dataName = "fast_pawnshop";

    private final Set<Integer> generatedStreets = new HashSet<>();
    /** 已经补过两侧台阶的街区，旧存档进服后会补一次，之后不再重复检查。 */
    private final Set<Integer> steppedStreets = new HashSet<>();
    private final Map<UUID, Integer> playerSlots = new HashMap<>();
    private final Map<Integer, String> shopStyles = new HashMap<>();
    /** 进当铺前的主世界状态快照；在当铺维度期间才有值。 */
    private final Map<UUID, CompoundTag> origins = new HashMap<>();
    /**
     * 重置删掉的主世界档备份。
     *
     * <p>离线玩家还停在当铺维度里时，{@code origins} 是他主世界物品的唯一一份；
     * 整维重置 / 房契交割清掉之前先抄一份到这里（不随 resetAll 清理），
     * 玩家登录时由 {@link PawnshopTravel#onLoggedIn} 还原到身上。</p>
     */
    private final Map<UUID, CompoundTag> backupOrigins = new HashMap<>();
    /** 当铺维度里的背包状态；离开时保存，下次进来恢复。 */
    private final Map<UUID, CompoundTag> shopStates = new HashMap<>();
    /** 女仆的物品栏 + 饰品栏 + 手持 + 护甲；键是女仆实体 UUID。主世界与当铺各存一套。 */
    private final Map<UUID, CompoundTag> maidOrigins = new HashMap<>();
    private final Map<UUID, CompoundTag> maidShopStates = new HashMap<>();
    /** 进当铺前的原版重生点；在当铺里死亡时用来还原，避免出生点被改到店外。 */
    private final Map<UUID, CompoundTag> respawns = new HashMap<>();
    /** 进当铺前站的位置；出店时按这个点送回，而不是固定出生点。 */
    private final Map<UUID, CompoundTag> travelBacks = new HashMap<>();

    public static PawnshopSavedData get(MinecraftServer server) {
        return PawnshopStorage.get(server, dataName, PawnshopSavedData::load, PawnshopSavedData::new);
    }

    public static PawnshopSavedData load(CompoundTag tag) {
        PawnshopSavedData data = new PawnshopSavedData();

        ListTag streets = tag.getList("streets", Tag.TAG_INT);
        for (int i = 0; i < streets.size(); i++) {
            data.generatedStreets.add(streets.getInt(i));
        }

        ListTag stepped = tag.getList("steppedStreets", Tag.TAG_INT);
        for (int i = 0; i < stepped.size(); i++) {
            data.steppedStreets.add(stepped.getInt(i));
        }

        ListTag players = tag.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < players.size(); i++) {
            CompoundTag entry = players.getCompound(i);
            try {
                data.playerSlots.put(UUID.fromString(entry.getString("uuid")), entry.getInt("slot"));
            } catch (Exception ignored) {
                // 单条损坏不影响其它玩家
            }
        }

        ListTag styles = tag.getList("styles", Tag.TAG_COMPOUND);
        for (int i = 0; i < styles.size(); i++) {
            CompoundTag entry = styles.getCompound(i);
            data.shopStyles.put(entry.getInt("slot"), entry.getString("style"));
        }

        ListTag origins = tag.getList("origins", Tag.TAG_COMPOUND);
        for (int i = 0; i < origins.size(); i++) {
            CompoundTag entry = origins.getCompound(i);
            try {
                data.origins.put(UUID.fromString(entry.getString("uuid")), entry.getCompound("state"));
            } catch (Exception ignored) {
                // 单条损坏不影响其它玩家
            }
        }

        ListTag backupOrigins = tag.getList("backupOrigins", Tag.TAG_COMPOUND);
        for (int i = 0; i < backupOrigins.size(); i++) {
            CompoundTag entry = backupOrigins.getCompound(i);
            try {
                data.backupOrigins.put(UUID.fromString(entry.getString("uuid")), entry.getCompound("state"));
            } catch (Exception ignored) {
                // 同上
            }
        }

        ListTag shopStates = tag.getList("shopStates", Tag.TAG_COMPOUND);
        for (int i = 0; i < shopStates.size(); i++) {
            CompoundTag entry = shopStates.getCompound(i);
            try {
                data.shopStates.put(UUID.fromString(entry.getString("uuid")), entry.getCompound("state"));
            } catch (Exception ignored) {
                // 同上
            }
        }

        ListTag maidOrigins = tag.getList("maidOrigins", Tag.TAG_COMPOUND);
        for (int i = 0; i < maidOrigins.size(); i++) {
            CompoundTag entry = maidOrigins.getCompound(i);
            try {
                data.maidOrigins.put(UUID.fromString(entry.getString("uuid")), entry.getCompound("state"));
            } catch (Exception ignored) {
                // 同上
            }
        }

        ListTag maidShopStates = tag.getList("maidShopStates", Tag.TAG_COMPOUND);
        for (int i = 0; i < maidShopStates.size(); i++) {
            CompoundTag entry = maidShopStates.getCompound(i);
            try {
                data.maidShopStates.put(UUID.fromString(entry.getString("uuid")), entry.getCompound("state"));
            } catch (Exception ignored) {
                // 同上
            }
        }

        ListTag respawns = tag.getList("respawns", Tag.TAG_COMPOUND);
        for (int i = 0; i < respawns.size(); i++) {
            CompoundTag entry = respawns.getCompound(i);
            try {
                data.respawns.put(UUID.fromString(entry.getString("uuid")), entry.getCompound("state"));
            } catch (Exception ignored) {
                // 同上
            }
        }

        ListTag travelBacks = tag.getList("travelBacks", Tag.TAG_COMPOUND);
        for (int i = 0; i < travelBacks.size(); i++) {
            CompoundTag entry = travelBacks.getCompound(i);
            try {
                data.travelBacks.put(UUID.fromString(entry.getString("uuid")), entry.getCompound("state"));
            } catch (Exception ignored) {
                // 同上
            }
        }

        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag streets = new ListTag();
        for (int street : generatedStreets) {
            streets.add(net.minecraft.nbt.IntTag.valueOf(street));
        }
        tag.put("streets", streets);

        ListTag stepped = new ListTag();
        for (int street : steppedStreets) {
            stepped.add(net.minecraft.nbt.IntTag.valueOf(street));
        }
        tag.put("steppedStreets", stepped);

        ListTag players = new ListTag();
        for (Map.Entry<UUID, Integer> entry : playerSlots.entrySet()) {
            CompoundTag one = new CompoundTag();
            one.putString("uuid", entry.getKey().toString());
            one.putInt("slot", entry.getValue());
            players.add(one);
        }
        tag.put("players", players);

        ListTag styles = new ListTag();
        for (Map.Entry<Integer, String> entry : shopStyles.entrySet()) {
            CompoundTag one = new CompoundTag();
            one.putInt("slot", entry.getKey());
            one.putString("style", entry.getValue());
            styles.add(one);
        }
        tag.put("styles", styles);

        ListTag origins = new ListTag();
        for (Map.Entry<UUID, CompoundTag> entry : this.origins.entrySet()) {
            CompoundTag one = new CompoundTag();
            one.putString("uuid", entry.getKey().toString());
            one.put("state", entry.getValue());
            origins.add(one);
        }
        tag.put("origins", origins);

        ListTag backupOrigins = new ListTag();
        for (Map.Entry<UUID, CompoundTag> entry : this.backupOrigins.entrySet()) {
            CompoundTag one = new CompoundTag();
            one.putString("uuid", entry.getKey().toString());
            one.put("state", entry.getValue());
            backupOrigins.add(one);
        }
        tag.put("backupOrigins", backupOrigins);

        ListTag shopStates = new ListTag();
        for (Map.Entry<UUID, CompoundTag> entry : this.shopStates.entrySet()) {
            CompoundTag one = new CompoundTag();
            one.putString("uuid", entry.getKey().toString());
            one.put("state", entry.getValue());
            shopStates.add(one);
        }
        tag.put("shopStates", shopStates);

        ListTag maidOrigins = new ListTag();
        for (Map.Entry<UUID, CompoundTag> entry : this.maidOrigins.entrySet()) {
            CompoundTag one = new CompoundTag();
            one.putString("uuid", entry.getKey().toString());
            one.put("state", entry.getValue());
            maidOrigins.add(one);
        }
        tag.put("maidOrigins", maidOrigins);

        ListTag maidShopStates = new ListTag();
        for (Map.Entry<UUID, CompoundTag> entry : this.maidShopStates.entrySet()) {
            CompoundTag one = new CompoundTag();
            one.putString("uuid", entry.getKey().toString());
            one.put("state", entry.getValue());
            maidShopStates.add(one);
        }
        tag.put("maidShopStates", maidShopStates);

        ListTag respawns = new ListTag();
        for (Map.Entry<UUID, CompoundTag> entry : this.respawns.entrySet()) {
            CompoundTag one = new CompoundTag();
            one.putString("uuid", entry.getKey().toString());
            one.put("state", entry.getValue());
            respawns.add(one);
        }
        tag.put("respawns", respawns);

        ListTag travelBacks = new ListTag();
        for (Map.Entry<UUID, CompoundTag> entry : this.travelBacks.entrySet()) {
            CompoundTag one = new CompoundTag();
            one.putString("uuid", entry.getKey().toString());
            one.put("state", entry.getValue());
            travelBacks.add(one);
        }
        tag.put("travelBacks", travelBacks);

        return tag;
    }

    public boolean isGenerated(int streetIndex) {
        return generatedStreets.contains(streetIndex);
    }

    public void markGenerated(int streetIndex) {
        if (generatedStreets.add(streetIndex)) {
            setDirty();
        }
    }

    public boolean isStepped(int streetIndex) {
        return steppedStreets.contains(streetIndex);
    }

    public void markStepped(int streetIndex) {
        if (steppedStreets.add(streetIndex)) {
            setDirty();
        }
    }

    /** 已分配的槽位，没有则返回 -1。 */
    public int slotOf(UUID uuid) {
        return playerSlots.getOrDefault(uuid, -1);
    }

    /** 删掉一个旧的槽位 key（组队合并后清掉队员的单人旧档）。 */
    public void removePlayerSlot(UUID uuid) {
        if (playerSlots.remove(uuid) != null) {
            setDirty();
        }
    }

    /**
     * 解析队伍槽位：队伍已登记就直接用；否则从成员的旧档里挑一个作为队伍店铺。
     *
     * <p>优先队长（owner）的旧档，其次成员中槽位号最小的；并且优先挑已经选过店样的槽位，
     * 避免把队伍迁到一个只占位、还没建店的空槽上。挑中后登记到队伍 key，
     * 之后所有成员都解析到同一家店。</p>
     */
    public int slotOfTeam(UUID teamId, Collection<UUID> memberIds, UUID ownerId) {
        Integer team = playerSlots.get(teamId);
        if (team != null) {
            return team;
        }
        Integer chosen = pickLegacySlot(memberIds, ownerId, true);
        if (chosen == null) {
            chosen = pickLegacySlot(memberIds, ownerId, false);
        }
        if (chosen != null) {
            playerSlots.put(teamId, chosen);
            setDirty();
            return chosen;
        }
        return -1;
    }

    /** 兼容旧调用：只看单个玩家的旧档。 */
    public int slotOfTeam(UUID teamId, UUID playerId) {
        return slotOfTeam(teamId, java.util.List.of(playerId), playerId);
    }

    /** 在成员的旧档里挑一个：先看队长，再取最小槽位；{@code requireStyle} 时只挑已建店的。 */
    private Integer pickLegacySlot(Collection<UUID> memberIds, UUID ownerId, boolean requireStyle) {
        if (ownerId != null) {
            Integer own = playerSlots.get(ownerId);
            if (own != null && (!requireStyle || hasStyle(own))) {
                return own;
            }
        }
        Integer best = null;
        for (UUID member : memberIds) {
            Integer legacy = playerSlots.get(member);
            if (legacy == null || (requireStyle && !hasStyle(legacy))) {
                continue;
            }
            if (best == null || legacy < best) {
                best = legacy;
            }
        }
        return best;
    }

    private boolean hasStyle(int globalSlot) {
        String style = shopStyles.get(globalSlot);
        return style != null && !style.isEmpty();
    }

    /** 给队伍分配槽位：已有（含成员旧档）就返回，没有就取最小的空号。 */
    public int assignSlotForTeam(UUID teamId, Collection<UUID> memberIds, UUID ownerId) {
        int existing = slotOfTeam(teamId, memberIds, ownerId);
        if (existing >= 0) {
            return existing;
        }

        Set<Integer> used = new HashSet<>(playerSlots.values());
        int slot = 0;
        while (used.contains(slot)) {
            slot++;
        }
        playerSlots.put(teamId, slot);
        setDirty();
        return slot;
    }

    /** 兼容旧调用：只按单个玩家分配。 */
    public int assignSlotForTeam(UUID teamId, UUID playerId) {
        return assignSlotForTeam(teamId, java.util.List.of(playerId), playerId);
    }

    /** 所有已被认领的槽位，领地判定用。 */
    public java.util.Collection<Integer> assignedSlots() {
        return playerSlots.values();
    }

    /** 取一个空槽位；已有则直接返回。 */
    public int assignSlot(UUID uuid) {
        Integer existing = playerSlots.get(uuid);
        if (existing != null) {
            return existing;
        }

        Set<Integer> used = new HashSet<>(playerSlots.values());
        int slot = 0;
        while (used.contains(slot)) {
            slot++;
        }
        playerSlots.put(uuid, slot);
        setDirty();
        return slot;
    }

    public String styleOf(int globalSlot) {
        return shopStyles.get(globalSlot);
    }

    public void setStyle(int globalSlot, String styleId) {
        shopStyles.put(globalSlot, styleId);
        setDirty();
    }

    /** 所有建过店（有样式记录）的全局槽位号，重置方块用。 */
    public Set<Integer> styledSlots() {
        return new HashSet<>(shopStyles.keySet());
    }

    /**
     * 测试用：把当铺街的档整个清空 —— 槽位认领、店铺样式、玩家/女仆的主世界与当铺快照全删。
     * 已铺的街道保留（重复铺没意义，也不影响重新选店）。
     */
    public void resetAll() {
        // 离线玩家还停在当铺里时，origins 是他主世界物品的唯一一份：清掉前先备份。
        // 登录后由 PawnshopTravel.onLoggedIn 还原（备份本身不随重置清理）。
        backupOrigins.putAll(origins);
        playerSlots.clear();
        shopStyles.clear();
        origins.clear();
        shopStates.clear();
        maidOrigins.clear();
        maidShopStates.clear();
        respawns.clear();
        travelBacks.clear();
        setDirty();
    }

    /**
     * 只清「布局」：已铺街道的记录、槽位认领、店铺样式。
     *
     * <p>给维度改造用 —— 地形高度变了需要重新铺街，但玩家进当铺前的主世界背包
     * （{@code origins}）、当铺背包（{@code shopStates}）和女仆快照必须留着，
     * 否则一清就把人身上的东西弄没了。</p>
     */
    public void resetLayout() {
        generatedStreets.clear();
        steppedStreets.clear();
        playerSlots.clear();
        shopStyles.clear();
        setDirty();
    }

    public void clearStyle(int globalSlot) {
        if (shopStyles.remove(globalSlot) != null) {
            setDirty();
        }
    }

    public CompoundTag originOf(UUID uuid) {
        return origins.get(uuid);
    }

    public void setOrigin(UUID uuid, CompoundTag state) {
        // 新写的主世界档一定比旧备份新，备份作废
        backupOrigins.remove(uuid);
        origins.put(uuid, state);
        setDirty();
    }

    public void clearOrigin(UUID uuid) {
        if (origins.remove(uuid) != null) {
            setDirty();
        }
    }

    /** 进当铺前暂存的原版重生点。 */
    public CompoundTag respawnOf(UUID uuid) {
        return respawns.get(uuid);
    }

    public void setRespawn(UUID uuid, CompoundTag state) {
        respawns.put(uuid, state);
        setDirty();
    }

    public void clearRespawn(UUID uuid) {
        if (respawns.remove(uuid) != null) {
            setDirty();
        }
    }

    public CompoundTag shopStateOf(UUID uuid) {
        return shopStates.get(uuid);
    }

    public void setShopState(UUID uuid, CompoundTag state) {
        shopStates.put(uuid, state);
        setDirty();
    }

    /** 进当铺前站的位置（维度 + 坐标 + 朝向），出店时原路送回。 */
    public CompoundTag travelBackOf(UUID uuid) {
        return travelBacks.get(uuid);
    }

    public void setTravelBack(UUID uuid, CompoundTag state) {
        travelBacks.put(uuid, state);
        setDirty();
    }

    public void clearTravelBack(UUID uuid) {
        if (travelBacks.remove(uuid) != null) {
            setDirty();
        }
    }

    public CompoundTag maidOriginOf(UUID maidId) {
        return maidOrigins.get(maidId);
    }

    public void setMaidOrigin(UUID maidId, CompoundTag state) {
        maidOrigins.put(maidId, state);
        setDirty();
    }

    public void clearMaidOrigin(UUID maidId) {
        if (maidOrigins.remove(maidId) != null) {
            setDirty();
        }
    }

    public CompoundTag maidShopStateOf(UUID maidId) {
        return maidShopStates.get(maidId);
    }

    public void setMaidShopState(UUID maidId, CompoundTag state) {
        maidShopStates.put(maidId, state);
        setDirty();
    }

    /** 删掉某个女仆的当铺档：她第一次进当铺（或刚从魂符放出来）时应该是空的。 */
    public void clearMaidShopState(UUID maidId) {
        if (maidShopStates.remove(maidId) != null) {
            setDirty();
        }
    }

    /** 清掉某个玩家的两套快照，下次进当铺从空背包重新开始。 */
    public void clearPlayerState(UUID uuid) {
        CompoundTag origin = origins.remove(uuid);
        boolean changed = origin != null;
        // 离线玩家被重置时，origin 是主世界物品的唯一一份：清掉前留一份备份给登录还原
        if (origin != null) {
            backupOrigins.put(uuid, origin);
        }
        changed |= shopStates.remove(uuid) != null;
        if (changed) {
            setDirty();
        }
    }

    public boolean hasBackupOrigin(UUID uuid) {
        return backupOrigins.containsKey(uuid);
    }

    /**
     * 把重置时备份的主世界档放回 {@code origins}，供正常离开流程还原到玩家身上。
     *
     * @return true 表示这次确实放回了备份；已有更新的 origin 时备份直接作废
     */
    public boolean restoreBackupOrigin(UUID uuid) {
        CompoundTag backup = backupOrigins.remove(uuid);
        if (backup == null) {
            return false;
        }
        if (origins.containsKey(uuid)) {
            setDirty();
            return false;
        }
        origins.put(uuid, backup);
        setDirty();
        return true;
    }

    /** 丢掉一份没用的备份（玩家登录时已经不在当铺，物品本来就在身上）。 */
    public void dropBackupOrigin(UUID uuid) {
        if (backupOrigins.remove(uuid) != null) {
            setDirty();
        }
    }
}
