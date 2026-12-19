package com.main.fast;

import com.main.fast.entity.FastBossEntity;
import com.main.fast.registry.*;
import com.main.fast.shop.network.ShopNetwork;
import com.main.fast.skill.network.PhantomTelegraphPacket;
import com.main.fast.skill.network.SkillIndicatorPacket;
import com.main.fast.skill.network.SkillLinePacket;
import com.main.fast.spell.network.SkillNetwork;
import com.mojang.logging.LogUtils;

import net.minecraft.resources.ResourceLocation;

import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;

import com.main.fast.event.ArrowEventsHandler;
import com.main.fast.event.PlayerEventsHandler;

@Mod(Fast.MODID)
public class Fast {

    public static final String MODID = "fast";

    private static final Logger LOGGER = LogUtils.getLogger();


    public Fast(FMLJavaModLoadingContext context) {

        IEventBus bus = context.getModEventBus();


        FastBlocks.BLOCKS.register(bus);

        FastBlockEntities.BLOCK_ENTITIES.register(bus);

        FastItems.ITEMS.register(bus);

        FastSounds.SOUNDS.register(bus);

        FastEntities.ENTITIES.register(bus);

        // 桐人双剑（阐释者 / 逐暗者）：代码从独立的大剑集模组搬来，只留双剑这一支
        com.main.fast.blade.BladeRegistry.init(bus);

        FastAttributes.ATTRIBUTES.register(bus);

        FastCreativeTabs.TABS.register(bus);

        FastMenus.MENUS.register(bus);

        // 机械动力（原型）：旧货的鼓风机水洗 / 动力锯配方。没装 Create 时不加载相关类。
        if (net.minecraftforge.fml.ModList.get().isLoaded("create")) {
            com.main.fast.pawnshop.junk.create.JunkCreateRecipes.register(bus);
        }


        PlayerEventsHandler.register();

        ArrowEventsHandler.register();

        com.main.fast.maid.event.MaidCombatEvents.register();

        ShopNetwork.init();

        com.main.fast.pawnshop.network.PawnshopNetwork.init();

        // 特殊 NPC（房东等）的行为注册表
        com.main.fast.pawnshop.npc.SpecialNpcRegistry.bootstrap();

        // 畜牧业：交配不当场生崽，留到打烊结算
        com.main.fast.pawnshop.husbandry.HusbandryEvents.register();

        // 当铺维度内的 FTB 任务使用独立进度，离开当铺后切回主世界进度
        com.main.fast.pawnshop.ftb.PawnshopQuestEvents.register();

        // FTB 队伍入队 / 离队时立即结算店铺合并
        com.main.fast.pawnshop.trade.PawnshopTeamEvents.register();

        // 特殊 NPC 对话走 ChatBox：注册自定义点击事件
        com.main.fast.pawnshop.npc.ChatBoxNpcDialogue.register();

        // 价格修正（收购商压价这类场合性涨跌幅）
        com.main.fast.pawnshop.pricing.PawnshopPricing.bootstrap();

        // 当铺随机事件：涨幅不进价格修正行，改由 tooltip 展示
        com.main.fast.pawnshop.event.PawnshopEvents.registerRule();

        SkillNetwork.init();

        // 登记给晴雪UI，让它扫到 FastShopUIBridge 上的 @KJSBindings。
        com.main.fast.compat.apricity.ApricityCompat.init();

        SkillIndicatorPacket.init();

        PhantomTelegraphPacket.init();

        SkillLinePacket.init();

        // 胚在铁砧上：摆 / 敲 / 收（客户端取消了原版左键，得自己发包）
        com.main.fast.tconstruct.network.BlankNetwork.init();

        MinecraftForge.EVENT_BUS.register(this);
    }



    /**
     * 客户端事件
     * 重要：
     * 这个类不要放任何客户端 import 到主类
     */
    @Mod.EventBusSubscriber(
            modid = MODID,
            bus = Mod.EventBusSubscriber.Bus.MOD,
            value = net.minecraftforge.api.distmarker.Dist.CLIENT
    )
    public static class ClientModEvents {


        @SubscribeEvent
        public static void onRegisterBlockEntityRenderers(
                net.minecraftforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
            event.registerBlockEntityRenderer(
                    FastBlockEntities.DISPLAY_RACK.get(),
                    com.main.fast.pawnshop.block.client.DisplayRackRenderer::new);
            event.registerBlockEntityRenderer(
                    FastBlockEntities.FORGE_ANVIL.get(),
                    com.main.fast.tconstruct.client.ForgeAnvilRenderer::new);
        }


        @SubscribeEvent
        public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
            event.register(com.main.fast.shop.key.ShopKeyHandler.OPEN_SHOP_KEY);
        }



        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event) {


            event.enqueueWork(() -> {


                net.minecraft.client.renderer.entity.EntityRenderers.register(
                        FastEntities.FAST_SWORD.get(),
                        com.main.fast.entity.client.FastSwordEntityRenderer::new
                );


                net.minecraft.client.renderer.entity.EntityRenderers.register(
                        FastEntities.FAST_BOSS.get(),
                        com.main.fast.entity.client.FastBossRenderer::new
                );


                net.minecraft.client.renderer.entity.EntityRenderers.register(
                        FastEntities.BOSS_ALEX.get(),
                        com.main.fast.entity.client.FastBossRenderer::new
                );


                net.minecraft.client.renderer.entity.EntityRenderers.register(
                        FastEntities.MYSTERIOUS_BLACK_CLOAKED_SWORDSMAN.get(),
                        com.main.fast.blade.BlackSwordsmanRenderer::new
                );


                net.minecraft.client.renderer.entity.EntityRenderers.register(
                        FastEntities.PHANTOM_HERO.get(),
                        com.main.fast.entity.client.PhantomHeroRenderer::new
                );


                net.minecraft.client.renderer.entity.EntityRenderers.register(
                        FastEntities.PIERCING_ARROW.get(),
                        com.main.fast.entity.client.FastArrowRenderer::new
                );


                net.minecraft.client.renderer.entity.EntityRenderers.register(
                        FastEntities.HOMING_ARROW.get(),
                        com.main.fast.entity.client.FastArrowRenderer::new
                );


                net.minecraft.client.renderer.entity.EntityRenderers.register(
                        FastEntities.MAGIC_ARROW.get(),
                        com.main.fast.entity.client.FastArrowRenderer::new
                );


                // 当铺顾客：女仆渲染器 + 自己接 YSM 分支（YSM 渲染器懒取，见渲染器注释）
                net.minecraft.client.renderer.entity.EntityRenderers.register(
                        FastEntities.PAWNSHOP_CUSTOMER.get(),
                        com.main.fast.pawnshop.trade.client.PawnshopCustomerRenderer::new
                );

                // 当铺顾客（原版皮肤版）：独立实体，PlayerModel + 64×64 默认皮肤
                net.minecraft.client.renderer.entity.EntityRenderers.register(
                        FastEntities.PAWNSHOP_GUEST.get(),
                        com.main.fast.pawnshop.trade.client.PawnshopGuestRenderer::new
                );

                net.minecraft.client.gui.screens.MenuScreens.register(
                        FastMenus.PAWNSHOP_TRADE.get(),
                        com.main.fast.pawnshop.trade.client.PawnshopTradeScreen::new
                );

                // 展示柜：2×2 展示格，连排/堆叠时界面格子跟着变多
                net.minecraft.client.gui.screens.MenuScreens.register(
                        FastMenus.DISPLAY_RACK.get(),
                        com.main.fast.pawnshop.block.client.DisplayRackScreen::new
                );

                // 炒锅食谱：左边按背包列菜，右边放空白菜谱写配方
                net.minecraft.client.gui.screens.MenuScreens.register(
                        FastMenus.COOKING_RECIPE.get(),
                        com.main.fast.pawnshop.trade.client.CookingRecipeScreen::new
                );

                // 厨师女仆的工作页面：女仆任务配置页 + 一格菜谱
                net.minecraft.client.gui.screens.MenuScreens.register(
                        FastMenus.COOK_TASK.get(),
                        com.main.fast.maid.cook.client.CookTaskScreen::new
                );


            });

        }

    }




    @Mod.EventBusSubscriber(
            modid = MODID,
            bus = Mod.EventBusSubscriber.Bus.MOD
    )
    public static class ModEntityRegisterEvents {


        @SubscribeEvent
        public static void onEntityAttributeCreate(
                EntityAttributeCreationEvent event
        ) {


            event.put(
                    FastEntities.FAST_SWORD.get(),
                    com.main.fast.entity.FastSwordEntity.getDefaultAttribute()
            );


            event.put(
                    FastEntities.FAST_BOSS.get(),
                    FastBossEntity.createAttributes().build()
            );


            event.put(
                    FastEntities.BOSS_ALEX.get(),
                    FastBossEntity.createAttributes().build()
            );

            event.put(
                    FastEntities.MYSTERIOUS_BLACK_CLOAKED_SWORDSMAN.get(),
                    com.main.fast.entity.BossMysteriousBlackCloakedSwordsman.createAttributes().build()
            );

            event.put(
                    FastEntities.PHANTOM_HERO.get(),
                    com.main.fast.entity.BossPhantomHero.createAttributes().build()
            );

            event.put(
                    FastEntities.PAWNSHOP_CUSTOMER.get(),
                    com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid.createAttributes().build()
            );

            event.put(
                    FastEntities.PAWNSHOP_GUEST.get(),
                    com.main.fast.pawnshop.trade.PawnshopGuest.createAttributes().build()
            );

        }

    }




    public static ResourceLocation id(
            @NotNull String path
    ) {

        return ResourceLocation.fromNamespaceAndPath(
                MODID,
                path
        );

    }

}