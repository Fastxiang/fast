package com.main.fast.registry;

import com.main.fast.Fast;
import com.main.fast.pawnshop.block.DisplayRackMenu;
import com.main.fast.pawnshop.trade.PawnshopTradeMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 容器菜单注册。
 *
 * <p>当铺顾客的交易界面走原版 {@link MenuType}：货架内容用槽位同步、钱包/预算用
 * {@code ContainerData} 同步，不额外开网络包。</p>
 */
public final class FastMenus {

    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(ForgeRegistries.MENU_TYPES, Fast.MODID);

    public static final RegistryObject<MenuType<PawnshopTradeMenu>> PAWNSHOP_TRADE =
            MENUS.register("pawnshop_trade",
                    () -> net.minecraftforge.common.extensions.IForgeMenuType.create(PawnshopTradeMenu::fromNetwork));

    public static final RegistryObject<MenuType<DisplayRackMenu>> DISPLAY_RACK =
            MENUS.register("display_rack",
                    () -> net.minecraftforge.common.extensions.IForgeMenuType.create(DisplayRackMenu::fromNetwork));

    public static final RegistryObject<MenuType<com.main.fast.pawnshop.trade.CookingRecipeMenu>> COOKING_RECIPE =
            MENUS.register("cooking_recipe",
                    () -> net.minecraftforge.common.extensions.IForgeMenuType.create(
                            com.main.fast.pawnshop.trade.CookingRecipeMenu::fromNetwork));

    /** 厨师女仆的工作页面：女仆原版任务配置页 + 一格菜谱。 */
    public static final RegistryObject<MenuType<com.main.fast.maid.cook.CookTaskMenu>> COOK_TASK =
            MENUS.register("cook_task",
                    () -> net.minecraftforge.common.extensions.IForgeMenuType.create(
                            com.main.fast.maid.cook.CookTaskMenu::fromNetwork));

    private FastMenus() {
    }
}
