package com.main.fast.pawnshop.item;

import com.main.fast.pawnshop.trade.CookingRecipeMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 炒锅食谱：右键打开「用背包里的料能做什么炒锅菜」的目录，选一道菜、放一张空白菜谱，
 * 点按钮就把菜谱写好。
 *
 * <p>列表在服务端按背包现算，跟着 {@code openScreen} 的附加数据一起发给客户端 ——
 * 客户端没有完整的 {@code RecipeManager} 配方对象，列表只能在服务端生成。</p>
 */
public class CookingRecipeBookItem extends Item {

    public CookingRecipeBookItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.pass(stack);
        }

        List<CookingRecipeMenu.Candidate> candidates = CookingRecipeMenu.scan(serverPlayer);
        NetworkHooks.openScreen(serverPlayer,
                new SimpleMenuProvider(
                        (id, inventory, owner) -> new CookingRecipeMenu(id, inventory, candidates),
                        Component.translatable("container.fast.cooking_recipe")),
                buffer -> CookingRecipeMenu.writeCandidates(buffer, candidates));
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.fast.cooking_recipe_book.desc"));
        tooltip.add(Component.translatable("tooltip.fast.cooking_recipe_book.desc2"));
    }
}
