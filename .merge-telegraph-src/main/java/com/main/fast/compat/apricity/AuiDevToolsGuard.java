package com.main.fast.compat.apricity;

import com.main.fast.Fast;
import com.mojang.logging.LogUtils;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import org.slf4j.Logger;

/**
 * 挡掉「未知按键」（keyCode &lt; 0，即 GLFW 的 {@code GLFW_KEY_UNKNOWN = -1}），
 * 避免晴雪UI 把这种事件当成「开关开发者工具」。
 *
 * <h2>为什么会有这个类</h2>
 * 玩家反馈：在商店里调购买数量时，有概率突然弹出开发者工具（DevTools 页面）。
 *
 * <p>根因在晴雪UI 1.2.7 自己身上，不在我们的页面里：
 * <pre>
 * Operation.handleFrameworkShortcut(int key)：
 *     if (key == AuiServices.keys().devToolsKey()) { DevTools.toggle(); return true; }
 * </pre>
 * 而 {@code devToolsKey()} 读的是它自己注册的 {@code Keybindings.DEV_TOOLS} ——
 * 这个键位默认**没有绑定**，此时 {@code KeyMapping#getKey()} 是
 * {@code InputConstants.UNKNOWN}，键码 **-1**（实例 options.txt 里就是
 * {@code key_key.apricityui.dev_tools:key.keyboard.unknown}）。
 * 于是判据退化成「key == -1」。
 *
 * <p>而 -1 是真的会来的：GLFW 的 {@code _glfwInputKey} 里，回调调用在
 * {@code key >= 0 && key <= GLFW_KEY_LAST} 这个守卫**之外**，
 * 所以找不到扫描码映射的按键会把 {@code GLFW_KEY_UNKNOWN} 原样抛给回调。
 * 中文输入法用 {@code SendInput}(KEYEVENTF_UNICODE) / {@code VK_PACKET} 注入字符时
 * 就走这条路（GLFW 只挡了 {@code VK_PROCESSKEY}，没挡 {@code VK_PACKET}）。
 * 也就是说：**数量框里用输入法打字时，偶发的一个注入按键就等于按了一下开发者工具** ——
 * 这正好对得上「有概率、自己复现不出来」。
 *
 * <h2>为什么在这里拦</h2>
 * 页面脚本拦不住：晴雪UI 是先派发给 Document、再在 Java 侧判框架快捷键的，
 * 而且它不检查「页面是否已消费」，JS 侧没有任何钩子能把这一步挡掉。
 * {@link FastShopScreen#keyPressed} 也太晚 —— 晴雪UI 在
 * {@code ScreenEvent.KeyPressed.Pre} 里就把事件取消掉了，原版根本不会再调 {@code keyPressed}。
 *
 * <p>所以在 {@code Pre} 上以 HIGHEST 优先取消：晴雪UI 的监听是默认 NORMAL 且
 * {@code receiveCanceled = false}，Forge 事件总线对已取消事件会直接跳过这类监听
 * （{@code EventBus.passCancelled}），它就再也看不到这个 -1 了。
 *
 * <p>不针对某个界面：-1 从来不是一个「真实按键」，任何界面都不该拿它当快捷键，
 * 吞掉它对玩法零影响（正常按键、输入法的字符输入走的是另一条 charTyped 通道）。
 */
@Mod.EventBusSubscriber(modid = Fast.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AuiDevToolsGuard {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** 只在第一次拦截时打一行日志，免得输入法连续注入时把日志刷满。 */
    private static boolean logged;

    private AuiDevToolsGuard() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onScreenKeyPressed(ScreenEvent.KeyPressed.Pre event) {

        if (event.getKeyCode() >= 0) {
            return;
        }

        event.setCanceled(true);

        if (!logged) {
            logged = true;

            LOGGER.info("[Fast/AUI] 已拦截未知按键（keyCode={}）：晴雪UI 的开发者工具默认键位没绑定（-1），"
                    + "会把这种按键当成快捷键，之前调购买数量时弹出的开发者工具就是它",
                    event.getKeyCode());
        }
    }
}
