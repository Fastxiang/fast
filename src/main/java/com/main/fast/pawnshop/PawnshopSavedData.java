package com.main.fast.pawnshop;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 当铺街的存档级状态：哪些街区已经铺过路、每个玩家分到哪个槽位、槽位上选了哪种店。
 *
 * <p>存在主世界 {@code data/fast_pawnshop.dat}，重启/掉线都不丢。
 * 槽位编号是全局的（{@code 街区 * 6 + 槽位}），所以「玩家位置不同、进度不同」天然成立。</p>
 */
public class PawnshopSavedData extends SavedData {

    private static final String dataName = "fast_pawnshop";

    private final Set<Integer> generatedStreets = new HashSet<>();
    private final Map<UUID, Integer> playerSlots = new HashMap<>();
    private final Map<Integer, String> shopStyles = new HashMap<>();
    /** 进当铺前的主世界状态快照；在当铺维度期间才有值。 */
    private final Map<UUID, CompoundTag> origins = new HashMap<>();
    /** 当铺维度里的背包状态；离开时保存，下次进来恢复。 */
    private final Map<UUID, CompoundTag> shopStates = new HashMap<>();
    /** 女仆的物品栏 + 饰品栏 + 手持 + 护甲；键是女仆实体 UUID。主世界与当铺各存一套。 */
    private final Map<UUID, CompoundTag> maidOrigins = new HashMap<>();
    private final Map<UUID, CompoundTag> maidShopStates = new HashMap<>();

    public static PawnshopSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(PawnshopSavedData::load, PawnshopSavedData::new, dataName);
    }

    public static PawnshopSavedData load(CompoundTag tag) {
        PawnshopSavedData data = new PawnshopSavedData();

        ListTag streets = tag.getList("streets", Tag.TAG_INT);
        for (int i = 0; i < streets.size(); i++) {
            data.generatedStreets.add(streets.getInt(i));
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

        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag streets = new ListTag();
        for (int street : generatedStreets) {
            streets.add(net.minecraft.nbt.IntTag.valueOf(street));
        }
        tag.put("streets", streets);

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

    /** 已分配的槽位，没有则返回 -1。 */
    public int slotOf(UUID uuid) {
        return playerSlots.getOrDefault(uuid, -1);
    }

    /**
     * 按队伍取槽位；队伍还没有档时，把玩家自己的旧档迁过去。
     *
     * <p>旧版本按玩家 UUID 存槽位，FTB Teams 的队伍 id 在单人时通常就等于玩家 UUID，
     * 但组队后是另一个 id。迁移只做一次：迁完仍保留旧 key，免得同一格被重复分配。</p>
     */
    public int slotOfTeam(UUID teamId, UUID playerId) {
        Integer team = playerSlots.get(teamId);
        if (team != null) {
            return team;
        }
        Integer legacy = playerSlots.get(playerId);
        if (legacy != null && !teamId.equals(playerId)) {
            playerSlots.put(teamId, legacy);
            setDirty();
            return legacy;
        }
        return -1;
    }

    /** 给队伍分配槽位：已有就返回，没有就取最小的空号并迁移旧档。 */
    public int assignSlotForTeam(UUID teamId, UUID playerId) {
        int existing = slotOfTeam(teamId, playerId);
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
        playerSlots.clear();
        shopStyles.clear();
        origins.clear();
        shopStates.clear();
        maidOrigins.clear();
        maidShopStates.clear();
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
        origins.put(uuid, state);
        setDirty();
    }

    public void clearOrigin(UUID uuid) {
        if (origins.remove(uuid) != null) {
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
        boolean changed = origins.remove(uuid) != null;
        changed |= shopStates.remove(uuid) != null;
        if (changed) {
            setDirty();
        }
    }
}
