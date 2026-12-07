package com.main.fast.pawnshop.item;

import com.main.fast.Fast;
import com.main.fast.pawnshop.PawnshopLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 退筑魔镐的挖掘加速：只在自己认领的槽位里生效。
 *
 * <p>判定看两件事：<b>手里拿着退筑魔镐</b>、<b>这一格你有权改</b>。权限直接复用
 * {@link com.main.fast.pawnshop.PawnshopProtection#isEditable}，所以整个当铺维度都生效 ——
 * 自己店里、工场里、将来任何新的自有区域都算，不用再一处一处补 slot 判断。</p>
 *
 * <p>反过来也重要：别人的店、工场边界这些「本来就不给挖」的位置不会被拉满速度，
 * 免得出现「对着墙一直出裂纹却挖不掉」的假动作。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class ShopHammerHandler {

    private ShopHammerHandler() {
    }

    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        Player player = event.getEntity();
        BlockPos pos = event.getPosition().orElse(null);
        if (pos == null || !holdsHammer(player)
                || !com.main.fast.pawnshop.PawnshopProtection.isEditable(player, pos)) {
            return;
        }

        float hardness = event.getState().getDestroySpeed(player.level(), pos);
        if (hardness < 0.0F) {
            return; // 基岩 / 屏障 / 命令方块：硬度 -1，本来就挖不动
        }
        // 硬度 × 60 → 每 tick 的挖掘进度远超 1，石头黑曜石都是一下
        event.setNewSpeed(Math.max(event.getNewSpeed(), hardness * 60.0F + 10.0F));
    }

    private static boolean holdsHammer(Player player) {
        return player.getMainHandItem().getItem() instanceof ShopHammerItem
                || player.getOffhandItem().getItem() instanceof ShopHammerItem;
    }

    /** 当铺维度内才谈得上加速（工场、自己店铺、街道）。 */
    public static boolean inPawnshop(Player player) {
        return player != null && player.level().dimension().equals(PawnshopLayout.dimension);
    }

    /** 备用：给别的类判断手上有没有锤子用。 */
    public static boolean isHolding(Player player) {
        return player != null && holdsHammer(player);
    }

    /** 备用：手持魔镐且这一格写得了。 */
    public static boolean canDemolish(Player player, BlockPos pos) {
        return player != null && pos != null && holdsHammer(player)
                && com.main.fast.pawnshop.PawnshopProtection.isEditable(player, pos);
    }

    /** 供将来做「锤子右键整片清空」之类功能时判断手持。 */
    public static boolean isHammer(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof ShopHammerItem;
    }
}
