package com.main.fast.pawnshop.fishing;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 柳湾公共钓池：固定坐标的钓鱼场地。
 *
 * <p>结构尺寸 65×18×51（nbt 自带 DataVersion 3465，与 1.20.1 一致）。</p>
 *
 * <p>导出时作者是在已经铺好草方块的世界里搭的，脚下的草方块没进 nbt；
 * 所以放置前先按结构尺寸补一层土 + 草方块，不然钓池四周会光秃秃地悬在虚空上。</p>
 *
 * <p>位置刻意选在当铺街（z 0..51）与零号工场网格（z ≤ -2048）之外的正 Z 远端，
 * 并且只贴一次；之后这个区域不会被工地扩建、店铺槽位或其它系统覆盖。</p>
 */
public final class PawnshopFishingPond {

    /** 结构西北角（nbt 的 0,0,0）对应的世界坐标。 */
    public static final BlockPos anchor = new BlockPos(0, 80, 4096);

    /** 结构宽、高、深，与 nbt 的 size 一致。 */
    private static final int sizeX = 65;
    private static final int sizeY = 18;
    private static final int sizeZ = 51;

    /** 钓池栈台落点：nbt (41,4,32)，脚下 (41,3,32) 是深色橡木木板。 */
    private static final BlockPos dockOffset = new BlockPos(41, 4, 32);

    private static final ResourceLocation structure =
            new ResourceLocation("fast", "pawnshop/fishing_pond");

    private PawnshopFishingPond() {
    }

    /** 玩家进入钓池后的站立点。 */
    public static BlockPos dockSpot() {
        return anchor.offset(dockOffset);
    }

    /** 坐标是否在钓池范围内（用于保护，避免爆炸等外部因素破坏）。 */
    public static boolean inFootprint(BlockPos pos) {
        return pos.getX() >= anchor.getX() && pos.getX() < anchor.getX() + sizeX
                && pos.getY() >= anchor.getY() && pos.getY() < anchor.getY() + sizeY
                && pos.getZ() >= anchor.getZ() && pos.getZ() < anchor.getZ() + sizeZ;
    }

    /** 当前结构版本：补草方块后 +1，旧存档会重贴一次把地面补全。 */
    private static final int version = 2;

    /**
     * 确保钓池已经贴好、地面已经补齐。
     *
     * <p>结构里的草方块是作者世界原有的地面，没有进 nbt，所以放置前先在整块区域
     * 补土 + 草方块；旧版本贴过的存档会按新版本重贴一次。</p>
     *
     * @return 结构可用
     */
    public static boolean ensurePlaced(ServerLevel level) {
        PlacedData data = PlacedData.get(level);
        boolean dock = level.getBlockState(dockSpot().below()).is(Blocks.DARK_OAK_PLANKS);
        if (data.version >= version && dock) {
            return true;
        }
        fillGround(level);
        StructureTemplate template = level.getStructureManager().get(structure).orElse(null);
        if (template == null) {
            return false;
        }
        StructurePlaceSettings settings = new StructurePlaceSettings()
                .setMirror(Mirror.NONE)
                .setRotation(Rotation.NONE)
                .setIgnoreEntities(false);
        if (!template.placeInWorld(level, anchor, anchor, settings, level.getRandom(), Block.UPDATE_ALL)) {
            return false;
        }
        data.version = version;
        data.setDirty();
        return true;
    }

    /**
     * 把结构占地范围的空位补成「土 + 草方块」。
     *
     * <p>只补空气：结构自带的木板、水面、土路会被随后贴上的 nbt 覆盖，
     * 草方块则留在 nbt 没记录的原地面位置。</p>
     */
    private static void fillGround(ServerLevel level) {
        for (int x = 0; x < sizeX; x++) {
            for (int z = 0; z < sizeZ; z++) {
                BlockPos base = anchor.offset(x, 0, z);
                if (level.getBlockState(base).isAir()) {
                    level.setBlock(base, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                BlockPos middle = base.above();
                if (level.getBlockState(middle).isAir()) {
                    level.setBlock(middle, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                BlockPos top = base.above(2);
                if (level.getBlockState(top).isAir()) {
                    level.setBlock(top, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    /** 该维度里钓池的放置版本。 */
    private static final class PlacedData extends SavedData {

        private static final String dataName = "fast_fishing_pond";

        private int version;

        static PlacedData get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(PlacedData::load, PlacedData::new, dataName);
        }

        static PlacedData load(CompoundTag tag) {
            PlacedData data = new PlacedData();
            data.version = tag.getInt("version");
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            tag.putInt("version", version);
            return tag;
        }
    }
}
