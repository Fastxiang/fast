package com.main.fast.pawnshop.item;

import com.main.fast.pawnshop.client.AltarPreviewHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 祭坛放置器：右键两次把女仆祭坛摆好。
 *
 * <ul>
 *   <li>第一次：按玩家朝向要一份结构预览，世界里画出半透明的原木 / 红羊毛；</li>
 *   <li>第二次（同一个位置）：服务端遍历背包扣 18 根原木 + 20 块红羊毛，摆好并交给 TLM 建造。</li>
 * </ul>
 *
 * <p>材料不够时预览不收起，补完材料再点一次即可；换位置右键则把预览挪过去。</p>
 */
public class AltarPlacerItem extends Item {

    public AltarPlacerItem() {
        super(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() == null) {
            return InteractionResult.PASS;
        }
        Direction facing = Direction.fromYRot(context.getPlayer().getYRot());
        BlockPos base = context.getClickedPos().relative(context.getClickedFace());
        // 结构 8×8，锚点取「面前 5 格」当中心：玩家站在结构后沿外，不会被自己的祭坛埋住
        BlockPos anchor = base.relative(facing, 5);
        if (context.getLevel().isClientSide) {
            boolean shift = context.getPlayer().isShiftKeyDown();
            return DistExecutor.unsafeRunForDist(
                    () -> () -> shift
                            ? AltarPreviewHandler.place(anchor, facing)
                            : AltarPreviewHandler.toggle(),
                    () -> () -> InteractionResult.SUCCESS);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.fast.altar_placer.first")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.fast.altar_placer.second")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.fast.altar_placer.cost")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
