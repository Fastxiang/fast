package com.main.fast.registry;

import com.main.fast.Fast;
import com.main.fast.pawnshop.block.DisplayRackBlockEntity;
import com.main.fast.tconstruct.anvil.ForgeAnvilBlockEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** 方块实体注册表。 */
public final class FastBlockEntities {

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, Fast.MODID);

    public static final RegistryObject<BlockEntityType<DisplayRackBlockEntity>> DISPLAY_RACK =
            BLOCK_ENTITIES.register("display_rack",
                    () -> BlockEntityType.Builder.of(DisplayRackBlockEntity::new,
                            FastBlocks.DISPLAY_RACK.get()).build(null));

    /**
     * 铁砧上的胚。绑到原版三种铁砧上（{@code AnvilBlockMixin} 让 {@code AnvilBlock}
     * 实现 {@code EntityBlock}），状态存 BE、同步走 {@code getUpdatePacket}，
     * 和森罗物语的锅同一个机制，不需要自定义同步包。
     */
    public static final RegistryObject<BlockEntityType<ForgeAnvilBlockEntity>> FORGE_ANVIL =
            BLOCK_ENTITIES.register("forge_anvil",
                    () -> BlockEntityType.Builder.of(ForgeAnvilBlockEntity::new,
                            Blocks.ANVIL, Blocks.CHIPPED_ANVIL, Blocks.DAMAGED_ANVIL).build(null));

    private FastBlockEntities() {
    }
}
