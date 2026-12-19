package com.main.fast.client;

import com.main.fast.Fast;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 本项目自定义界面统一支持「按背包键（默认 E）关闭」。
 *
 * <p>原版只有容器界面会响应背包键，自己写的 {@link Screen} 不会 —— 玩家习惯按 E
 * 退出界面，这里统一补上。容器界面（交易、展示柜、菜谱）原版已经处理，跳过即可。</p>
 *
 * <p>有输入框拿到焦点时，E 是在打字，交给界面自己处理，不关界面。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FastScreenKeyHandler {

    /** 晴雪UI 的商店页有自己的「E 先关二级菜单」逻辑，不要抢在它前面。 */
    private static final String APRICITY_SHOP_SCREEN = "com.main.fast.compat.apricity.FastShopScreen";

    private FastScreenKeyHandler() {
    }

    @SubscribeEvent
    public static void onKeyPressed(ScreenEvent.KeyPressed.Pre event) {
        Screen screen = event.getScreen();

        // 只认本项目自己的界面；容器界面原版已经支持背包键关闭
        if (!screen.getClass().getName().startsWith("com.main.fast.")
                || screen instanceof AbstractContainerScreen<?>
                || APRICITY_SHOP_SCREEN.equals(screen.getClass().getName())) {
            return;
        }

        // 输入框正在编辑时 E 是字符输入，不能拿来关界面
        if (screen.getFocused() instanceof EditBox) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.keyInventory.matches(event.getKeyCode(), event.getScanCode())) {
            event.setCanceled(true);
            screen.onClose();
        }
    }
}
