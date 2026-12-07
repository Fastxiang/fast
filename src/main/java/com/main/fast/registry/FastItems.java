package com.main.fast.registry;

import com.main.fast.Fast;
import com.main.fast.item.EnderPouchItem;
import com.main.fast.shop.item.MaidFoodAutoSellTokenItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class FastItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, Fast.MODID);

    public static final RegistryObject<Item> ENDER_POUCH = ITEMS.register("ender_pouch",
            () -> new EnderPouchItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> MAID_FOOD_AUTO_SELL_TOKEN = ITEMS.register("maid_food_auto_sell_token",
            MaidFoodAutoSellTokenItem::new);

    public static final RegistryObject<Item> SHOP_CONTRACT = ITEMS.register("shop_contract",
            com.main.fast.pawnshop.item.ShopContractItem::new);

    public static final RegistryObject<Item> SHOP_HAMMER = ITEMS.register("shop_hammer",
            com.main.fast.pawnshop.item.ShopHammerItem::new);

    public static final RegistryObject<Item> TRADE_BADGE = ITEMS.register("trade_badge",
            com.main.fast.pawnshop.item.TradeBadgeItem::new);

    public static final RegistryObject<Item> OIL_JAR = ITEMS.register("oil_jar",
            com.main.fast.pawnshop.item.OilJarItem::new);

    public static final RegistryObject<Item> INGREDIENT_PACK = ITEMS.register("ingredient_pack",
            com.main.fast.pawnshop.item.IngredientPackItem::new);

    public static final RegistryObject<Item> COOKING_RECIPE_BOOK = ITEMS.register("cooking_recipe_book",
            com.main.fast.pawnshop.item.CookingRecipeBookItem::new);

    public static final RegistryObject<Item> CHEF_SIGN = ITEMS.register("chef_sign",
            com.main.fast.pawnshop.item.ChefSignItem::new);

    public static final RegistryObject<Item> ALTAR_PLACER = ITEMS.register("altar_placer",
            com.main.fast.pawnshop.item.AltarPlacerItem::new);

    /** 扩建锤：工头卖的唯一一件东西，用来把工作区域往一个方向再接一块。 */
    public static final RegistryObject<Item> EXPANSION_HAMMER = ITEMS.register("expansion_hammer",
            com.main.fast.pawnshop.item.ExpansionHammerItem::new);

    /** 工场通行证：在当铺店门口和自家作业区之间往返。 */
    public static final RegistryObject<Item> WORKSITE_PASS = ITEMS.register("worksite_pass",
            com.main.fast.pawnshop.item.WorksitePassItem::new);

    /** 博丽灵梦的赛钱箱：放下去后右键打开赛钱箱界面。 */
    public static final RegistryObject<Item> HAKUREI_SAISEN_BOX = ITEMS.register("hakurei_saisen_box",
            () -> new BlockItem(FastBlocks.HAKUREI_SAISEN_BOX.get(), new Item.Properties()));

    public static final RegistryObject<Item> DISPLAY_RACK = ITEMS.register("display_rack",
            () -> new net.minecraft.world.item.BlockItem(FastBlocks.DISPLAY_RACK.get(),
                    new Item.Properties()));

    /** 胚：匠魂工匠台产出的工具会先变成它，得放到铁砧上敲成型。 */
    public static final RegistryObject<Item> BLANK = ITEMS.register("blank",
            () -> new com.main.fast.tconstruct.BlankItem(new Item.Properties().stacksTo(1)));
}