package com.main.fast.pawnshop.worksite;

import net.minecraft.core.BlockPos;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 一个当铺（一个队伍）的工作区域：已经开辟的格子 + 第一块的编号。
 *
 * <p>「以当铺为单位作为拥有者」——归属键是队伍 id（和店铺槽位、账本用的是同一个），
 * 队员共享，别的队伍碰不到。格子只增不减：扩建就是把旁边一格登记进来。</p>
 */
public final class Worksite {

    private final UUID team;
    private final Set<Long> cells = new LinkedHashSet<>();
    /** 第一块的格子编号，通行证和「去我的工场」都落到这里。 */
    private long origin;

    public Worksite(UUID team) {
        this.team = team;
    }

    public UUID team() {
        return team;
    }

    public Set<Long> cells() {
        return cells;
    }

    public long origin() {
        return origin;
    }

    public void setOrigin(long origin) {
        this.origin = origin;
    }

    public boolean owns(long cell) {
        return cells.contains(cell);
    }

    /** 开辟/扩建的全部方块数：给对话界面报「你已经有 N 块地」。 */
    public int size() {
        return cells.size();
    }

    /** 第一块的锚点（通行证 / 传送用）。 */
    public BlockPos originAnchor() {
        return WorksiteLayout.anchorOf(origin);
    }
}
