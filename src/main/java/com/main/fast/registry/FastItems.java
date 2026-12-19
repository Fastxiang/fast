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

    /** 打烊后发的「出门」：右键出门，第二天基础客流 -1。 */
    public static final RegistryObject<Item> GO_OUT = ITEMS.register("go_out",
            com.main.fast.pawnshop.item.GoOutItem::new);

    /** 出门去钓池时发的「返回」：右键立刻回店。 */
    public static final RegistryObject<Item> POND_RETURN = ITEMS.register("pond_return",
            com.main.fast.pawnshop.item.PondReturnItem::new);

    /** 房契：买下店铺后发放，右键打开结算页面。 */
    public static final RegistryObject<Item> HOUSE_DEED = ITEMS.register("house_deed",
            com.main.fast.pawnshop.item.HouseDeedItem::new);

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

    /** 旧货处理台：手持旧货右键手动清洗 / 拆解。 */
    public static final RegistryObject<Item> JUNK_STATION = ITEMS.register("junk_station",
            () -> new BlockItem(FastBlocks.JUNK_STATION.get(), new Item.Properties()));

    /** 胚：匠魂工匠台产出的工具会先变成它，得放到铁砧上敲成型。 */
    public static final RegistryObject<Item> BLANK = ITEMS.register("blank",
            () -> new com.main.fast.tconstruct.BlankItem(new Item.Properties().stacksTo(1)));

    // ------------------------------------------------------------------
    // 旧货：8 种，统一 stacksTo(16)，不带随机品质 NBT。
    // 产物池在 data/fast/pawnshop/junk_pools.json，抽取逻辑见 JunkPools。
    // 只有后三种允许右键直接开箱，其余等处理台 / 机械动力入口。
    // ------------------------------------------------------------------

    public static final RegistryObject<Item> DUSTY_ORE = ITEMS.register("dusty_ore",
            () -> new com.main.fast.pawnshop.junk.JunkItem(null,
                    com.main.fast.pawnshop.junk.JunkKind.WASH));

    public static final RegistryObject<Item> MUDDY_ANTIQUE = ITEMS.register("muddy_antique",
            () -> new com.main.fast.pawnshop.junk.JunkItem(null,
                    com.main.fast.pawnshop.junk.JunkKind.WASH));

    public static final RegistryObject<Item> RUSTY_PARTS = ITEMS.register("rusty_parts",
            () -> new com.main.fast.pawnshop.junk.JunkItem(null,
                    com.main.fast.pawnshop.junk.JunkKind.WASH));

    public static final RegistryObject<Item> OLD_FURNITURE = ITEMS.register("old_furniture",
            () -> new com.main.fast.pawnshop.junk.JunkItem(null,
                    com.main.fast.pawnshop.junk.JunkKind.DISASSEMBLE));

    public static final RegistryObject<Item> BROKEN_MACHINE = ITEMS.register("broken_machine",
            () -> new com.main.fast.pawnshop.junk.JunkItem(null,
                    com.main.fast.pawnshop.junk.JunkKind.DISASSEMBLE));

    public static final RegistryObject<Item> UNCLAIMED_PARCEL = ITEMS.register("unclaimed_parcel",
            () -> new com.main.fast.pawnshop.junk.JunkItem("box",
                    com.main.fast.pawnshop.junk.JunkKind.OPEN, true));

    public static final RegistryObject<Item> JUNK_SACK = ITEMS.register("junk_sack",
            () -> new com.main.fast.pawnshop.junk.JunkItem("box",
                    com.main.fast.pawnshop.junk.JunkKind.OPEN));

    public static final RegistryObject<Item> INDUSTRIAL_CRATE = ITEMS.register("industrial_crate",
            () -> new com.main.fast.pawnshop.junk.JunkItem("box",
                    com.main.fast.pawnshop.junk.JunkKind.OPEN, true));

    // ------------------------------------------------------------------
    // 收藏品：3 个系列 12 件，固定 id、可叠、不能合成，见 CollectibleSeries。
    // 只能从旧货 / 清仓客人 / 夜钓里低概率获得，价格偏高，可卖可摆。
    // ------------------------------------------------------------------

    public static final RegistryObject<Item> STOPPED_WATCH =
            collectible("stopped_watch", "yesterday");
    public static final RegistryObject<Item> OLD_RADIO =
            collectible("old_radio", "yesterday");
    public static final RegistryObject<Item> CHIPPED_TEACUP =
            collectible("chipped_teacup", "yesterday");
    public static final RegistryObject<Item> FADED_FAMILY_ALBUM =
            collectible("faded_family_album", "yesterday");

    public static final RegistryObject<Item> BRASS_GEAR_MK1 =
            collectible("brass_gear_mk1", "steam");
    public static final RegistryObject<Item> FACTORY_NAMEPLATE =
            collectible("factory_nameplate", "steam");
    public static final RegistryObject<Item> STEAM_PRESSURE_GAUGE =
            collectible("steam_pressure_gauge", "steam");
    public static final RegistryObject<Item> RETIRED_WORKER_MEDAL =
            collectible("retired_worker_medal", "steam");

    public static final RegistryObject<Item> DRIFT_BOTTLE =
            collectible("drift_bottle", "faraway");
    public static final RegistryObject<Item> FOREIGN_COIN =
            collectible("foreign_coin", "faraway");
    public static final RegistryObject<Item> UNSENT_POSTCARD =
            collectible("unsent_postcard", "faraway");
    public static final RegistryObject<Item> FADED_TRAVEL_MAP =
            collectible("faded_travel_map", "faraway");

    private static RegistryObject<Item> collectible(String id, String seriesId) {
        return ITEMS.register(id, () -> new com.main.fast.pawnshop.collectible.CollectibleItem(seriesId));
    }
}