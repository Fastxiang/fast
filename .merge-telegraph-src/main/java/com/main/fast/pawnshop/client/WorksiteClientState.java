package com.main.fast.pawnshop.client;

import com.main.fast.pawnshop.worksite.WorksiteLayout;
import com.main.fast.pawnshop.worksite.WorksiteShape;
import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 客户端缓存的「自己队伍的工场格子」。
 *
 * <p>只服务一个判定：{@code PlayerEvent.BreakSpeed} 在客户端要不要把挖掘速度归零。
 * 判据和服务端 {@code WorksiteAccess#canEdit} 保持一致 —— 在自己的格子里、且这一格不是
 * 结构自带的边界方块，就放行；其余一律归零（挖别人的地、挖边界都挖不动）。</p>
 */
@OnlyIn(Dist.CLIENT)
public final class WorksiteClientState {

    private static long[] cells = new long[0];

    public static void accept(long[] value) {
        cells = value == null ? new long[0] : value;
    }

    public static boolean canEdit(BlockPos pos) {
        if (pos.getY() > WorksiteLayout.buildHeight) {
            return false;
        }
        for (long cell : cells) {
            BlockPos anchor = WorksiteLayout.anchorOf(cell);
            // 和服务端 WorksiteAccess 保持一致：整块地都算，不只结构那 12 层。
            // 用 inModule 会把玩家自己往上盖的楼层判成不可挖，普通工具/空手全部挖不动。
            if (WorksiteLayout.inFootprint(pos, anchor) && !WorksiteShape.isStructure(pos, anchor)) {
                return true;
            }
        }
        return false;
    }

    private WorksiteClientState() {
    }
}
