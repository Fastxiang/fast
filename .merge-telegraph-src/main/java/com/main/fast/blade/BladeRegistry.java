package com.main.fast.blade;

import com.main.fast.Fast;

import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 桐人双剑（阐释者 / 逐暗者）的注册入口。
 *
 * <p>两把剑的动画来自「大剑集」示例模组，整套动画实现已经收进前置模组的
 * {@code api.blade}；大剑的物品与武装法术以前置那份为准，这里不再注册第二套。</p>
 *
 * <p>注册必须在 fast 构造里调用 {@link #init(IEventBus)}，
 * 不能靠 {@code @EventBusSubscriber} 静态注册（DeferredRegister 会错过注册窗口）。</p>
 */
public final class BladeRegistry {

    private static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, Fast.MODID);

    /** 阐释者（黑剑，右手） */
    public static final RegistryObject<TwinBladeItem> ELUCIDATOR =
            ITEMS.register("elucidator", () -> new TwinBladeItem(false));

    /** 逐暗者（青绿剑，左手） */
    public static final RegistryObject<TwinBladeItem> DARK_REPULSER =
            ITEMS.register("dark_repulser", () -> new TwinBladeItem(true));

    private BladeRegistry() {
    }

    public static void init(IEventBus bus) {
        ITEMS.register(bus);
        BladeNetwork.register();
        CircleTelegraph.init();
        bus.addListener(BladeRegistry::addToCombatTab);
    }

    private static void addToCombatTab(BuildCreativeModeTabContentsEvent event) {
        if (!event.getTabKey().equals(CreativeModeTabs.COMBAT)) return;
        event.accept(ELUCIDATOR.get());
        event.accept(DARK_REPULSER.get());
    }
}
