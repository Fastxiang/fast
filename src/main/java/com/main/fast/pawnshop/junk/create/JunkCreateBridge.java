package com.main.fast.pawnshop.junk.create;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Create 的加工链里，「匹配配方」和「结算产物」是两个分开的调用，
 * 结算方法 {@code rollResults(...)} 拿不到 Level，所以用一个线程内上下文把 Level 接力过去。
 *
 * <p>只在服务端线程上有意义：客户端 / JEI 预览不会调用 {@code matches}，读不到上下文时
 * 调用方会回退到 Create 原本的静态产物，保证不消耗随机数。</p>
 */
public final class JunkCreateBridge {

    private static final ThreadLocal<Level> LEVEL = new ThreadLocal<>();
    private static final ThreadLocal<ItemStack> MATCHED_INPUT = new ThreadLocal<>();

    private JunkCreateBridge() {
    }

    public static void accept(Level level, ItemStack matchedInput) {
        LEVEL.set(level);
        MATCHED_INPUT.set(matchedInput.copy());
    }

    @Nullable
    public static Level level() {
        return LEVEL.get();
    }

    /** 仅用于日志核对「每次加工是不是只处理了 1 个」；真正取池子的输入来自配方本身。 */
    @Nullable
    public static ItemStack matchedInput() {
        return MATCHED_INPUT.get();
    }

    public static void clear() {
        LEVEL.remove();
        MATCHED_INPUT.remove();
    }
}
