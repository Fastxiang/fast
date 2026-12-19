package com.main.fast.dungeon.api.event;

import com.main.fast.dungeon.DungeonDefinition;
import com.main.fast.dungeon.DungeonDifficulty;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.Cancelable;
import net.minecraftforge.eventbus.api.Event;

/**
 * 玩家用钥匙开启副本之前触发。取消即可阻止开启（钥匙不会被消耗）。
 */
@Cancelable
public class DungeonPreStartEvent extends Event {

    private final ServerPlayer player;
    private final ServerLevel level;
    private final BlockPos pos;
    private final DungeonDefinition definition;
    private final ItemStack keyStack;
    private final DungeonDifficulty difficulty;

    public DungeonPreStartEvent(ServerPlayer player, ServerLevel level, BlockPos pos,
                                DungeonDefinition definition, ItemStack keyStack) {
        this(player, level, pos, definition, keyStack, DungeonDifficulty.NORMAL);
    }

    public DungeonPreStartEvent(ServerPlayer player, ServerLevel level, BlockPos pos,
                                DungeonDefinition definition, ItemStack keyStack,
                                DungeonDifficulty difficulty) {
        this.player = player;
        this.level = level;
        this.pos = pos;
        this.definition = definition;
        this.keyStack = keyStack;
        this.difficulty = difficulty == null ? DungeonDifficulty.NORMAL : difficulty;
    }

    public ServerPlayer getPlayer() {
        return player;
    }

    public ServerLevel getLevel() {
        return level;
    }

    public BlockPos getPos() {
        return pos;
    }

    public DungeonDefinition getDefinition() {
        return definition;
    }

    public String getType() {
        return definition.getId();
    }

    public ItemStack getKeyStack() {
        return keyStack;
    }

    /** 这把钥匙开启副本时使用的难度 */
    public DungeonDifficulty getDifficulty() {
        return difficulty;
    }
}
