package com.main.fast.registry;

import com.main.fast.Fast;
import com.main.fast.pawnshop.block.DisplayRackBlock;
import com.main.fast.pawnshop.block.SaisenBoxBlock;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** 方块注册表。 */
public final class FastBlocks {

    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, Fast.MODID);

    /** 展示柜（当铺里摆货用）。 */
    public static final RegistryObject<Block> DISPLAY_RACK =
            BLOCKS.register("display_rack", DisplayRackBlock::new);

    /** 博丽灵梦的赛钱箱（右键打开赛钱箱界面）。 */
    public static final RegistryObject<Block> HAKUREI_SAISEN_BOX =
            BLOCKS.register("hakurei_saisen_box", SaisenBoxBlock::new);

    /** 旧货处理台（手持旧货右键手动清洗 / 拆解）。 */
    public static final RegistryObject<Block> JUNK_STATION =
            BLOCKS.register("junk_station", com.main.fast.pawnshop.block.JunkStationBlock::new);

    private FastBlocks() {
    }
}
