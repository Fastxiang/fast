package com.main.fast.mixin;

import com.main.fast.tconstruct.api.FastBlank;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import slimeknights.tconstruct.tables.block.entity.table.TinkerStationBlockEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * 工匠台的产出改成胚，顺手把这一炉投进去的零件记进胚的 NBT。
 *
 * <p>{@code calcResult} 是工匠台算结果的唯一出口：结果槽显示什么、玩家拿走什么、
 * 客户端同步什么，全都是这一个返回值。这里把匠魂工具（{@code IModifiable}）包成
 * {@code fast:blank}，零件输入照样被消耗，只是出来的不再是成品。</p>
 *
 * <p>只认「工具槽空着 + 零件在输入槽」的组装，工具槽里有东西（改装 / 修理）一律放过。</p>
 */
@Mixin(value = TinkerStationBlockEntity.class, remap = false)
public abstract class TinkerStationBlockEntityMixin {

    @Inject(method = "calcResult", at = @At("RETURN"), cancellable = true)
    private void fast$blankifyResult(Player player, CallbackInfoReturnable<ItemStack> cir) {
        ItemStack result = cir.getReturnValue();
        if (!FastBlank.shouldBlank(result)) {
            return;
        }

        TinkerStationBlockEntity station = (TinkerStationBlockEntity) (Object) this;
        if (!station.getItem(0).isEmpty()) {
            return;
        }

        List<ItemStack> parts = new ArrayList<>();
        int slots = station.getContainerSize();
        for (int i = 1; i < slots; i++) {
            ItemStack slot = station.getItem(i);
            if (!slot.isEmpty()) {
                parts.add(slot.copy());
            }
        }
        cir.setReturnValue(FastBlank.create(result, parts));
    }
}
