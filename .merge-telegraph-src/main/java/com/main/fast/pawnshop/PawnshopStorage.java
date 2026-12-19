package com.main.fast.pawnshop;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;

import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 当铺所有 SavedData 的统一存储入口。
 *
 * <p>槽位/样式、经营账本、工作区、钓鱼外出倒计时全部存在当铺维度
 * （{@code fast:pawnshop}）自己的 {@code DataStorage} 里，不再散在主世界。
 * 旧版本放在主世界的同名档在首次读取时会自动复制一份迁过来，不会丢数据。</p>
 *
 * <p>迁移时把旧档反序列化成一个新对象再放进新位置，避免两个 DataStorage
 * 持有同一个 SavedData、写盘时互相把 dirty 清掉导致其中一份永远不更新。</p>
 */
public final class PawnshopStorage {

    private PawnshopStorage() {
    }

    /**
     * 读取（必要时创建或从主世界迁移）一份当铺存档。
     *
     * @param server  服务端
     * @param name    DataStorage 里的文件名
     * @param load    NBT 反序列化方法
     * @param factory 新建空档的方法
     */
    public static <T extends SavedData> T get(MinecraftServer server, String name,
                                              Function<CompoundTag, T> load, Supplier<T> factory) {
        ServerLevel level = server.getLevel(PawnshopLayout.dimension);
        if (level == null) {
            // 维度不可用（数据包缺失）时退回主世界，至少要能读写，别直接 NPE
            return server.overworld().getDataStorage().computeIfAbsent(load, factory, name);
        }
        DimensionDataStorage storage = level.getDataStorage();
        T existing = storage.get(load, name);
        if (existing != null) {
            return existing;
        }
        T legacy = server.overworld().getDataStorage().get(load, name);
        if (legacy != null) {
            T copy = load.apply(legacy.save(new CompoundTag()));
            storage.set(name, copy);
            copy.setDirty();
            return copy;
        }
        return storage.computeIfAbsent(load, factory, name);
    }

    /**
     * 立刻把所有当铺存档落盘（当铺维度 + 主世界）。
     *
     * <p>{@code setDirty} 只是打标记；背包快照、备份、账本一丢就是实质损失，
     * 关键节点要主动写盘。主世界那份仍然要存，账本等旧位置可能还有其它数据。</p>
     */
    public static void saveNow(MinecraftServer server) {
        ServerLevel level = server.getLevel(PawnshopLayout.dimension);
        if (level != null) {
            level.getDataStorage().save();
        }
        server.overworld().getDataStorage().save();
    }
}
