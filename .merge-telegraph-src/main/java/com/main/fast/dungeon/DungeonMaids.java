package com.main.fast.dungeon;

import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityTombstone;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.world.data.MaidInfo;
import com.github.tartaricacid.touhoulittlemaid.world.data.MaidWorldData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 副本 / 竞技场与女仆的联动：玩家进出副本时把参战玩家的女仆、以及女仆墓碑一起搬。
 *
 * <p><b>为什么跨维度要自己搬：</b>女仆模组 1.5.3 把 {@code EntityMaid#changeDimension}
 * 整个重写成了空实现（原地随机瞬移 16 次 + 飘浮 5 秒，最后 {@code return null}），
 * 它自己的 {@code MaidFollowOwnerTask}、区块卸载兜底也都硬判「主人和女仆同一维度」，
 * 所以女仆身上<b>没有任何跨维度能力</b>。进出竞技场（{@code fast:boss_arena}）只能由这里搬。</p>
 *
 * <p>搬运流程照抄原版 {@code Entity#changeDimension} 的内部实现：
 * {@code getType().create(目标维度)} → {@code restoreFrom}（UUID / NBT / ForgeCaps 全带上）
 * → {@code moveTo} → {@code addDuringTeleport}，最后把旧实体标成 {@code CHANGED_DIMENSION} 移除。
 * 同维度则直接 {@code teleportTo}。</p>
 *
 * <p>墓碑要额外维护 {@link MaidWorldData}：女仆模组在那里面记着「每座墓碑在哪个维度的哪个坐标」，
 * 搬完不更新的话女仆列表 / 复活界面还指着竞技场那只虚空维度。</p>
 */
public final class DungeonMaids {

    private static final Logger LOGGER = LoggerFactory.getLogger("Fast/Dungeon");

    /** 进 / 出场时认领女仆的半径（和副本参与者扫描、提示广播的 50 格一致） */
    public static final double ESCORT_RADIUS = 50.0D;

    private DungeonMaids() {
    }

    /**
     * 认领：level 里以 center 为中心 {@value #ESCORT_RADIUS} 格内、属于 owner 的女仆（+ 墓碑）。
     *
     * <p>必须在玩家传送<b>之前</b>调用：玩家一走，原维度那边的区块随时可能卸载，
     * 之后再找就找不到了。</p>
     *
     * @param withTombstones 进场传 false（门口的墓碑不跟着进战场），出场传 true
     */
    public static List<Entity> captured(ServerLevel level, Vec3 center, double radius,
                                        ServerPlayer owner, boolean withTombstones) {
        List<Entity> escorts = new ArrayList<>();
        if (level == null || center == null || owner == null) return escorts;
        AABB box = AABB.ofSize(center, radius * 2.0D, radius * 2.0D, radius * 2.0D);
        for (EntityMaid maid : level.getEntitiesOfClass(EntityMaid.class, box)) {
            if (isOwnedBy(maid, owner)) escorts.add(maid);
        }
        if (!withTombstones) return escorts;
        for (EntityTombstone tombstone : level.getEntitiesOfClass(EntityTombstone.class, box)) {
            if (isOwnedBy(tombstone, owner)) escorts.add(tombstone);
        }
        return escorts;
    }

    /**
     * 认领<b>整个维度</b>里属于 owner 的女仆 + 墓碑。
     *
     * <p>竞技场这种一整个维度只用来打仗的地方按主人认领就够了：同一个人同一时间只有一场挑战，
     * 不会误搬别的槽位里别人家的女仆。</p>
     */
    public static List<Entity> captured(ServerLevel level, ServerPlayer owner) {
        List<Entity> escorts = new ArrayList<>();
        if (level == null || owner == null) return escorts;
        // 先收成列表再动实体：搬运过程会把实体从维度里摘掉，边遍历边改会 CME
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof EntityMaid maid && isOwnedBy(maid, owner)) {
                escorts.add(maid);
            } else if (entity instanceof EntityTombstone tombstone && isOwnedBy(tombstone, owner)) {
                escorts.add(tombstone);
            }
        }
        return escorts;
    }

    /** 女仆：活着、主人对、而且没开「家」模式 */
    private static boolean isOwnedBy(EntityMaid maid, ServerPlayer owner) {
        // 开了「家」模式的女仆本来就该待在家里：她的日程坐标是家里的，
        // 带去竞技场会按那套坐标往回传送，虚空维度里直接掉出世界
        return maid != null && maid.isAlive() && !maid.isHomeModeEnable()
                && owner.getUUID().equals(maid.getOwnerUUID());
    }

    private static boolean isOwnedBy(EntityTombstone tombstone, ServerPlayer owner) {
        return tombstone != null && !tombstone.isRemoved() && owner.getUUID().equals(tombstone.getOwnerId());
    }

    /**
     * 把这一批东西（女仆 / 女仆墓碑）搬到主人身边（主人换过维度也能跟过去）。
     *
     * <p>落点带一点随机偏移，几只女仆不会叠在同一个方块上。</p>
     *
     * @return 成功搬走的数量
     */
    public static int follow(ServerPlayer owner, Collection<? extends Entity> escorts) {
        if (owner == null || escorts == null || escorts.isEmpty()) return 0;
        if (owner.isDeadOrDying()) return 0;
        if (!(owner.level() instanceof ServerLevel level)) return 0;

        int moved = 0;
        for (Entity escort : escorts) {
            if (escort == null || escort.isRemoved()) continue;
            double angle = owner.getRandom().nextDouble() * Math.PI * 2.0D;
            double distance = 1.5D + owner.getRandom().nextDouble() * 1.5D;
            double x = owner.getX() + Math.cos(angle) * distance;
            double z = owner.getZ() + Math.sin(angle) * distance;

            Entity result;
            if (escort instanceof EntityTombstone tombstone) {
                result = moveTombstone(tombstone, level, x, owner.getY(), z, owner.getYRot());
            } else {
                result = travel(escort, level, x, owner.getY(), z, owner.getYRot());
            }
            if (result != null) moved++;
        }
        return moved;
    }

    /**
     * 没有在线主人时，把这一批女仆 / 墓碑直接搬到目标维度的指定位置。
     *
     * <p>当铺整维重置会清掉维度里的实体：主人离线时没法 {@link #follow}，但也不能直接丢弃
     * （女仆身上的物品、墓碑里的遗物会一起没了）。这里统一撤到主世界出生点，
     * 主人登录后女仆的跟随任务会把她自己带回主人身边，墓碑也能在女仆列表里找回。</p>
     *
     * @return 成功搬走的数量
     */
    public static int relocate(Collection<? extends Entity> escorts, ServerLevel target,
                               double x, double y, double z) {
        if (escorts == null || target == null) return 0;
        int moved = 0;
        for (Entity escort : escorts) {
            if (escort == null || escort.isRemoved()) continue;
            Entity result = escort instanceof EntityTombstone tombstone
                    ? moveTombstone(tombstone, target, x, y, z, 0.0F)
                    : travel(escort, target, x, y, z, 0.0F);
            if (result != null) moved++;
        }
        return moved;
    }

    /** 墓碑：先删掉旧维度那条「墓碑在哪」的记录，搬完按新坐标重新登记 */
    private static Entity moveTombstone(EntityTombstone tombstone, ServerLevel target,
                                        double x, double y, double z, float yaw) {
        MaidWorldData data = MaidWorldData.get(tombstone.level());
        if (data != null) data.removeTombstones(tombstone);

        Entity moved = travel(tombstone, target, x, y, z, yaw);
        if (moved instanceof EntityTombstone relocated) {
            if (data != null) {
                data.addTombstones(new MaidInfo(
                        target.dimension().location().toString(),
                        relocated.blockPosition(),
                        relocated.getOwnerId(),
                        relocated.getUUID(),
                        System.currentTimeMillis(),
                        relocated.getMaidName()));
            }
            LOGGER.info("[Fast/Dungeon] 女仆墓碑 {} 已跟着送回 {}",
                    relocated.getUUID(), target.dimension().location());
        }
        return moved;
    }

    /**
     * 把一只实体搬到 target 维度的指定位置。
     *
     * @return 搬完之后的实体（同维度就是它自己，跨维度是新造的那只）；失败返回 null
     */
    public static Entity travel(Entity entity, ServerLevel target,
                                double x, double y, double z, float yaw) {
        if (entity == null || target == null || entity.isRemoved()) return null;

        if (entity.level() == target) {
            entity.teleportTo(x, y, z);
            entity.setPortalCooldown(0);
            entity.setDeltaMovement(Vec3.ZERO);
            entity.fallDistance = 0.0F;
            return entity;
        }

        Entity moved = entity.getType().create(target);
        if (moved == null) {
            LOGGER.warn("[Fast/Dungeon] {} 跨维度失败：无法在 {} 重建实体",
                    entity.getUUID(), target.dimension().location());
            return null;
        }

        moved.restoreFrom(entity);
        moved.moveTo(x, y, z, yaw, entity.getXRot());
        moved.setDeltaMovement(Vec3.ZERO);
        moved.fallDistance = 0.0F;
        moved.setPortalCooldown(0);
        if (moved instanceof Mob mob) mob.setPersistenceRequired();

        // 先摘旧实体再放新实体：女仆模组卸载时会给 MaidWorldData 记一条「这只在哪」，
        // 新增时会自动消掉；顺序反过来就会留下一条指向旧维度的脏记录。
        String from = entity.level().dimension().location().toString();
        Entity.RemovalReason reason = Entity.RemovalReason.CHANGED_DIMENSION;
        entity.setRemoved(reason);
        target.addDuringTeleport(moved);

        LOGGER.info("[Fast/Dungeon] {} 跟随换维度 {} -> {}",
                moved.getUUID(), from, target.dimension().location());
        return moved;
    }

    /** 墓碑 / 女仆的主人（离线返回 null，交给下一次登录后的兜底扫描） */
    public static ServerPlayer ownerOf(Entity escort) {
        if (escort instanceof EntityMaid maid) {
            return maid.getOwner() instanceof ServerPlayer player ? player : null;
        }
        if (escort instanceof EntityTombstone tombstone) {
            if (!(tombstone.level() instanceof ServerLevel level) || level.getServer() == null) return null;
            return level.getServer().getPlayerList().getPlayer(tombstone.getOwnerId());
        }
        return null;
    }
}
