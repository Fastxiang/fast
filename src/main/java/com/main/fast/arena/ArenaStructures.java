package com.main.fast.arena;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.WaterlilyBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 用真实建筑结构搭 BOSS 战场地。
 *
 * <p>流程：挑图（{@link ArenaMaps}）→ 清场 → 居中放置结构 → 铺一层石头底 →
 * 外围砌 75 格高的屏障墙并封顶 → 找战斗中心 / 出生点。</p>
 *
 * <p>屏障墙是硬边界：这些图本身是公园 / 神社 / 裂谷，没有封闭外墙，
 * 玩家在虚空维度里一个跳跃或鞘翅就能飞出去。墙从地板一直砌到 75 格高，
 * 顶上再盖一层屏障，把整块场地封成一个盒子。</p>
 */
public final class ArenaStructures {

    private static final Logger LOGGER = LoggerFactory.getLogger("Fast/Arena");

    /** 屏障墙高度：从地板（FLOOR_Y）往上 75 格，最后一格是天花板 */
    private static final int wallHeight = 75;

    /** 场地外沿和屏障墙之间的余量（给水面 / 树叶留一点流动空间） */
    private static final int margin = 3;

    /** 清场半宽：按最大的一张图（100×100 → 半径 50）再放余量 */
    private static final int wipeHalf = 58;

    private ArenaStructures() {
    }

    /**
     * 一块建好的场地。
     *
     * @param plotCenter   场地中心（槽位中心，给回收 / 边界判定用）
     * @param combatCenter 战斗中心（地图中心附近能找到的实地，副本实例开在这里，BOSS 也刷在这）
     * @param spawn        玩家出生点（地图南门那一侧，已经算上旋转）
     * @param radius       场地半径（含屏障墙，给拴怪 / 收掉落用）
     * @param map          用的哪张图
     */
    public record Site(BlockPos plotCenter, BlockPos combatCenter, BlockPos spawn, int radius, ArenaMap map) {
    }

    /**
     * 搭一块带结构的场地；找不到结构 / 结构为空时返回 null，让调用方退回代码场地。
     */
    public static Site build(ServerLevel level, BlockPos center, String dungeonId) {
        // 一局一个随机种子：本局用哪张图、朝哪边、结构里的随机方块都从它来
        long runSeed = level.getRandom().nextLong();
        ArenaMap map = ArenaMaps.pick(dungeonId, runSeed);
        if (map == null) return null;

        StructureTemplateManager manager = level.getStructureManager();
        StructureTemplate template = manager.get(map.structure()).orElse(null);
        if (template == null) {
            LOGGER.warn("[Fast/Arena] 找不到场地结构 {}（{}），退回代码场地", map.structure(), dungeonId);
            return null;
        }

        Vec3i size = template.getSize();
        if (size.getX() < 1 || size.getY() < 1 || size.getZ() < 1) {
            LOGGER.warn("[Fast/Arena] 场地结构 {} 是空的，退回代码场地", map.structure());
            return null;
        }

        Rotation rotation = ArenaMaps.rotationFor(runSeed);
        // 绕结构中心旋转：枢轴取本地中心，放下去以后整张图正好以槽位中心对称
        BlockPos pivot = new BlockPos(size.getX() / 2, 0, size.getZ() / 2);
        BlockPos anchor = center.offset(-pivot.getX(), 0, -pivot.getZ());
        StructurePlaceSettings settings = new StructurePlaceSettings()
                .setRotation(rotation)
                .setRotationPivot(pivot)
                .setIgnoreEntities(false);

        wipe(level, center);
        clearLooseEntities(level, center);
        boolean placed = template.placeInWorld(level, anchor, anchor, settings,
                RandomSource.create(runSeed), 2);
        if (!placed) {
            LOGGER.warn("[Fast/Arena] 场地结构 {} 放置失败，退回代码场地", map.structure());
            return null;
        }

        BoundingBox box = template.getBoundingBox(settings, anchor);
        int minX = box.minX() - margin;
        int maxX = box.maxX() + margin;
        int minZ = box.minZ() - margin;
        int maxZ = box.maxZ() + margin;

        buildBase(level, minX, maxX, minZ, maxZ);
        buildShell(level, minX, maxX, minZ, maxZ);

        BlockPos combatCenter = findCombatCenter(level, center);
        if (combatCenter == null) {
            LOGGER.warn("[Fast/Arena] 场地结构 {} 找不到能站的中心（全水/熔岩？），退回代码场地", map.structure());
            return null;
        }
        BlockPos spawn = findSpawn(level, combatCenter);
        // 铺底 / 砌墙 / 放结构时被挤掉的花草、沙砾会变成掉落物，收一遍再放人进来
        clearLooseEntities(level, center);
        int radius = Math.max(
                Math.max(maxX - center.getX(), center.getX() - minX),
                Math.max(maxZ - center.getZ(), center.getZ() - minZ)) + 4;

        LOGGER.info("[Fast/Arena] {} 使用场地 {}（{}×{}×{}，{}，半径 {}，seed {}）",
                dungeonId, map.id(), size.getX(), size.getY(), size.getZ(), rotation, radius, runSeed);
        return new Site(center.immutable(), combatCenter, spawn, radius, map);
    }

    /**
     * 把槽位清回空气。按最大图 + 墙高来清，上一场无论用的哪张图、旋转多少度都能清干净。
     */
    private static void wipe(ServerLevel level, BlockPos center) {
        BlockState air = Blocks.AIR.defaultBlockState();
        int bottom = ArenaDimensions.FLOOR_Y - 8;
        int top = ArenaDimensions.FLOOR_Y + wallHeight + 8;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = bottom; y <= top; y++) {
            for (int x = -wipeHalf; x <= wipeHalf; x++) {
                for (int z = -wipeHalf; z <= wipeHalf; z++) {
                    cursor.set(center.getX() + x, y, center.getZ() + z);
                    if (!level.getBlockState(cursor).isAir()) {
                        level.setBlock(cursor, air, 2);
                    }
                }
            }
        }
    }

    /** 地板下面铺一层石头，兜住图里的水池 / 熔岩池，别让它们漏进虚空 */
    private static void buildBase(ServerLevel level, int minX, int maxX, int minZ, int maxZ) {
        BlockState stone = Blocks.STONE.defaultBlockState();
        int y = ArenaDimensions.FLOOR_Y - 1;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                level.setBlock(new BlockPos(x, y, z), stone, 2);
            }
        }
    }

    /** 75 格高的屏障墙 + 顶层盖板 */
    private static void buildShell(ServerLevel level, int minX, int maxX, int minZ, int maxZ) {
        BlockState barrier = Blocks.BARRIER.defaultBlockState();
        int floorY = ArenaDimensions.FLOOR_Y;

        for (int y = floorY; y < floorY + wallHeight; y++) {
            for (int x = minX; x <= maxX; x++) {
                level.setBlock(new BlockPos(x, y, minZ), barrier, 2);
                level.setBlock(new BlockPos(x, y, maxZ), barrier, 2);
            }
            for (int z = minZ; z <= maxZ; z++) {
                level.setBlock(new BlockPos(minX, y, z), barrier, 2);
                level.setBlock(new BlockPos(maxX, y, z), barrier, 2);
            }
        }

        int ceilingY = floorY + wallHeight;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                level.setBlock(new BlockPos(x, ceilingY, z), barrier, 2);
            }
        }
    }

    /**
     * 是不是花草 / 树苗 / 藤蔓 / 睡莲这类“被挤掉就会掉一地”的植物掉落物。
     *
     * <p>判断的是物品对应的方块类型，不维护清单：花草（BushBlock）、睡莲、藤蔓/海带、发光地衣、
     * 甘蔗、竹子、仙人掌都算；Boss 掉的武器 / 饰品 / 眼睛不会命中。</p>
     */
    public static boolean isPlantDrop(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        // 树叶碎屑：树苗是方块物品，会走下面的判断；木棍 / 苹果不是方块物品，单独列
        if (stack.is(Items.STICK) || stack.is(Items.APPLE)) return true;
        if (!(stack.getItem() instanceof BlockItem blockItem)) return false;
        return blockItem.getBlock() instanceof BushBlock
                || blockItem.getBlock() instanceof WaterlilyBlock
                || blockItem.getBlock() instanceof GrowingPlantBlock
                || blockItem.getBlock() instanceof VineBlock
                || blockItem.getBlock() instanceof MultifaceBlock
                || blockItem.getBlock() instanceof CarpetBlock
                || blockItem.getBlock() instanceof SugarCaneBlock
                || blockItem.getBlock() instanceof BambooStalkBlock
                || blockItem.getBlock() instanceof CactusBlock;
    }

    /**
     * 清掉槽位里散落的掉落物 / 经验球 / 下落中的方块。
     *
     * <p>清场和贴结构都会挤掉花草、沙砾，这些会变成掉落物留在地上；
     * 下一场开门时玩家就会看到「上一场的花瓣 / 树苗」。这里按清场范围一次性收掉。</p>
     */
    public static void clearLooseEntities(ServerLevel level, BlockPos center) {
        int r = wipeHalf + 6;
        AABB box = new AABB(
                center.getX() - r, ArenaDimensions.FLOOR_Y - 8, center.getZ() - r,
                center.getX() + r, ArenaDimensions.FLOOR_Y + wallHeight + 8, center.getZ() + r);
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, box)) {
            item.discard();
        }
        for (ExperienceOrb orb : level.getEntitiesOfClass(ExperienceOrb.class, box)) {
            orb.discard();
        }
        for (FallingBlockEntity falling : level.getEntitiesOfClass(FallingBlockEntity.class, box)) {
            falling.discard();
        }
        // 上一场插在墙上 / 地上的箭也一起清掉
        for (AbstractArrow arrow : level.getEntitiesOfClass(AbstractArrow.class, box)) {
            arrow.discard();
        }
    }

    /**
     * 地图中心附近找一块能站人的开阔实地。
     *
     * <p>优先级：头顶 6 格空气 + 3×3 平台 → 头顶 4 格 → 头顶 2 格。
     * 水、熔岩、岩浆块、屏障都不算地面；从上往下扫，桥面 / 祭坛 / 广场会先于桥下 / 河床被选中。</p>
     */
    private static BlockPos findCombatCenter(ServerLevel level, BlockPos center) {
        BlockPos best = findOpenCenter(level, center, 6, true);
        if (best != null) return best;
        best = findOpenCenter(level, center, 4, false);
        if (best != null) return best;
        return findOpenCenter(level, center, 2, false);
    }

    private static BlockPos findOpenCenter(ServerLevel level, BlockPos center, int headroom, boolean requirePlatform) {
        int search = 16;
        BlockPos best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (int dx = -search; dx <= search; dx++) {
            for (int dz = -search; dz <= search; dz++) {
                int distance = dx * dx + dz * dz;
                if (distance > search * search || distance >= bestDistance) continue;
                BlockPos ground = openGround(level, center.getX() + dx, center.getZ() + dz,
                        ArenaDimensions.FLOOR_Y + 16, headroom);
                if (ground == null) continue;
                if (requirePlatform && !isPlatform(level, ground)) continue;
                best = ground;
                bestDistance = distance;
            }
        }
        return best;
    }

    /**
     * 出生点：战斗中心周围 5~10 格的一圈实地，优先 +Z（南侧），别再跑到地图外圈去。
     *
     * <p>落点必须在平台上、和战斗中心高差不超过 2 格；找不到就退回战斗中心本身（它已经过开阔校验）。</p>
     */
    private static BlockPos findSpawn(ServerLevel level, BlockPos combatCenter) {
        BlockPos best = null;
        int bestScore = Integer.MAX_VALUE;

        for (int dx = -10; dx <= 10; dx++) {
            for (int dz = -10; dz <= 10; dz++) {
                int distance = dx * dx + dz * dz;
                if (distance < 25 || distance > 100) continue;
                BlockPos ground = openGround(level, combatCenter.getX() + dx, combatCenter.getZ() + dz,
                        combatCenter.getY() + 10, 4);
                if (ground == null) continue;
                if (Math.abs(ground.getY() - combatCenter.getY()) > 2) continue;
                if (!isPlatform(level, ground)) continue;
                // 同样距离优先南侧（+Z），别把人放在中心正上方 / 北侧尽头
                int score = distance + (dz < 0 ? 30 : 0);
                if (score < bestScore) {
                    best = ground;
                    bestScore = score;
                }
            }
        }

        BlockPos ground = best == null ? combatCenter : best;
        return ground.above();
    }

    /**
     * 某一列从上往下找的「头顶够空」的实地（返回地面方块本身，不是脚站的那一格）。
     *
     * <p>为什么从上往下：桥面在河床上面、祭坛在熔岩上面，先碰到的一定是能站的那一层；
     * 找「从下往上第一块」会钻到桥底 / 河床 / 岩架下面去。</p>
     *
     * <p>跳过水 / 熔岩 / 岩浆块 / 屏障；头顶必须连续 {@code headroom} 格空气，
     * 桥下、屋檐下这种低矮空间会被刷掉。</p>
     */
    private static BlockPos openGround(ServerLevel level, int x, int z, int maxY, int headroom) {
        int top = Math.min(maxY, level.getMaxBuildHeight() - headroom - 2);
        for (int y = top; y >= ArenaDimensions.FLOOR_Y; y--) {
            BlockPos pos = new BlockPos(x, y, z);
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) continue;
            if (state.is(Blocks.BARRIER)) continue;
            if (!state.getFluidState().isEmpty()) continue;
            if (state.is(Blocks.MAGMA_BLOCK)) continue;
            if (!state.isSolidRender(level, pos)) continue;
            if (!hasHeadroom(level, pos.above(), headroom)) continue;
            return pos;
        }
        return null;
    }

    private static boolean hasHeadroom(ServerLevel level, BlockPos feet, int headroom) {
        for (int i = 0; i < headroom; i++) {
            if (!level.getBlockState(feet.above(i)).isAir()) return false;
        }
        return true;
    }

    /** 3×3 里至少 3 个水平方向是实地：排除树干、1 格窄柱、悬空方块 */
    private static boolean isPlatform(ServerLevel level, BlockPos ground) {
        int solid = 0;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos neighbor = ground.relative(direction);
            BlockState state = level.getBlockState(neighbor);
            if (state.isSolidRender(level, neighbor) && state.getFluidState().isEmpty()) {
                solid++;
                if (solid >= 3) return true;
            }
        }
        return false;
    }

    /** 战斗中心附近找一块实地，给刷怪 / 拴怪用（从中心一圈圈往外扫，中心是水池也能找到岸） */
    public static BlockPos groundNear(ServerLevel level, int centerX, int centerZ, int radius, RandomSource random) {
        BlockPos center = openGround(level, centerX, centerZ, ArenaDimensions.FLOOR_Y + 16, 3);
        if (center != null) return center;

        for (int r = 1; r <= radius; r++) {
            int samples = Math.max(8, r * 8);
            int start = random.nextInt(samples);
            for (int i = 0; i < samples; i++) {
                double angle = (start + i) * Math.PI * 2.0D / samples;
                int x = centerX + (int) Math.round(Math.cos(angle) * r);
                int z = centerZ + (int) Math.round(Math.sin(angle) * r);
                BlockPos ground = openGround(level, x, z, ArenaDimensions.FLOOR_Y + 16, 2);
                if (ground != null) return ground;
            }
        }
        return null;
    }

    /**
     * 把一个泡在水 / 熔岩里的活体拉回最近的实地。
     *
     * <p>事件驱动（{@link ArenaFluidGuard}）调用，不做周期扫描。先就近找岸，找不到再扩大范围；
     * 玩家会收到一条 actionbar 提示。</p>
     */
    public static void resetToGround(ServerLevel level, net.minecraft.world.entity.LivingEntity entity) {
        boolean lava = entity.isInLava();
        RandomSource random = level.getRandom();
        BlockPos ground = groundNear(level, entity.getBlockX(), entity.getBlockZ(), 24, random);
        if (ground == null) {
            ground = groundNear(level, entity.getBlockX(), entity.getBlockZ(), 48, random);
        }

        double x = entity.getX();
        double y = entity.getY() + 2.0D;
        double z = entity.getZ();
        if (ground != null) {
            x = ground.getX() + 0.5D;
            y = ground.getY() + 1.0D;
            z = ground.getZ() + 0.5D;
        }

        if (entity.isPassenger()) entity.stopRiding();
        entity.teleportTo(x, y, z);
        entity.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        entity.fallDistance = 0.0F;
        if (entity instanceof net.minecraft.world.entity.Mob mob && mob.getNavigation() != null) {
            mob.getNavigation().stop();
        }
        if (entity instanceof net.minecraft.server.level.ServerPlayer player) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                    "message.fast.arena.pulled_from",
                    net.minecraft.network.chat.Component.translatable(lava
                            ? "message.fast.arena.lava"
                            : "message.fast.arena.water")), true);
        }
        LOGGER.info("[Fast/Arena] {} 泡在{}里，已拉回", entity.getType(), lava ? "熔岩" : "水");
    }
}
