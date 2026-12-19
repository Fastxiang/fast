package com.main.fast.pawnshop.item;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 厨师牌：放进展示柜的展示位，店家就会多接待「上门卖食材的厨师」。
 *
 * <p>照深空当铺的霓虹灯牌规则：<b>每块牌每天 75% 概率占掉 1 个普通顾客名额、把那位客人
 * 换成专属卖家</b> —— 不增加顾客总数。卖家随机是「畜牧业老板」（肉类原料）或「农夫」（植物类原料）。</p>
 *
 * <p>牌子本身不消耗，放在柜子里一直生效；拆掉柜子或取走牌子，第二天就没有厨师来了。</p>
 */
public class ChefSignItem extends Item {

    public ChefSignItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.fast.chef_sign.desc"));
        tooltip.add(Component.translatable("tooltip.fast.chef_sign.desc2"));
        tooltip.add(Component.translatable("tooltip.fast.chef_sign.desc3"));
    }
}
