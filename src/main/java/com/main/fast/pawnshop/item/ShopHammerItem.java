package com.main.fast.pawnshop.item;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * 退筑魔镐：店铺里用的万能拆除工具，镐 + 斧 + 锹一把顶。
 *
 * <p>真正的加速在 {@link ShopHammerHandler}：只有站在<b>自己认领的槽位</b>里、手持这把锤子时，
 * 挖掘速度才会按硬度的 60 倍拉满（黑曜石也是一下），并且任何方块都算「正确工具」能掉东西。
 * 基岩、屏障、命令方块这类硬度为 -1 的方块依然挖不动。</p>
 *
 * <p>两种模式，右键切换：</p>
 * <ul>
 *   <li><b>精准采集</b>（默认）：方块掉本体，玻璃、冰、草方块都原样收；</li>
 *   <li><b>普通挖掘</b>：按正常掉落表走（石头掉圆石那种）。</li>
 * </ul>
 *
 * <p>实现方式是给物品挂上或摘掉「精准采集」附魔 —— 掉落逻辑全部交给原版处理，
 * 箱子、刷怪笼这类带方块实体的方块也不会丢内容。</p>
 */
public class ShopHammerItem extends Item {

    /** 模式标记：true = 精准采集；没有这个 tag 时也按精准采集算。 */
    private static final String tagSilk = "FastSilk";
    /** 有没有初始化过默认附魔。 */
    private static final String tagInit = "FastHammerInit";

    public ShopHammerItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    }

    /** 第一次进店时发一把（和接客铃一样是必带品，只发一次）。 */
    public static void giveHammer(net.minecraft.server.level.ServerPlayer player) {
        if (player.getPersistentData().getBoolean("FastShopHammer")) {
            return;
        }
        player.getPersistentData().putBoolean("FastShopHammer", true);
        ItemStack stack = new ItemStack(com.main.fast.registry.FastItems.SHOP_HAMMER.get());
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
        player.sendSystemMessage(Component.translatable("message.fast.shop_hammer.given"));
    }

    // ------------------------------------------------------------------
    // 模式
    // ------------------------------------------------------------------

    public static boolean isSilk(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(tagSilk) || tag.getBoolean(tagSilk);
    }

    public static void setSilk(ItemStack stack, boolean silk) {
        stack.getOrCreateTag().putBoolean(tagSilk, silk);
        Map<Enchantment, Integer> enchantments = EnchantmentHelper.getEnchantments(stack);
        enchantments.remove(Enchantments.SILK_TOUCH);
        if (silk) {
            enchantments.put(Enchantments.SILK_TOUCH, 1);
        }
        EnchantmentHelper.setEnchantments(enchantments, stack);
    }

    /** 第一次进背包时补上默认的精准采集附魔。 */
    private static void ensureDefault(ItemStack stack) {
        CompoundTag tag = stack.getOrCreateTag();
        if (tag.getBoolean(tagInit)) {
            return;
        }
        tag.putBoolean(tagInit, true);
        setSilk(stack, isSilk(stack));
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slotId, boolean isSelected) {
        ensureDefault(stack);
    }

    @Override
    public void onCraftedBy(ItemStack stack, Level level, Player player) {
        ensureDefault(stack);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            boolean silk = !isSilk(stack);
            setSilk(stack, silk);
            player.displayClientMessage(Component.translatable(silk
                    ? "message.fast.shop_hammer.silk"
                    : "message.fast.shop_hammer.normal"), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    // ------------------------------------------------------------------
    // 杂项
    // ------------------------------------------------------------------

    @Override
    public boolean isCorrectToolForDrops(ItemStack stack, BlockState state) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable(isSilk(stack)
                ? "tooltip.fast.shop_hammer.silk"
                : "tooltip.fast.shop_hammer.normal"));
        tooltip.add(Component.translatable("tooltip.fast.shop_hammer.desc"));
        tooltip.add(Component.translatable("tooltip.fast.shop_hammer.desc2"));
        tooltip.add(Component.translatable("tooltip.fast.shop_hammer.switch"));
    }
}
