package com.main.fast.pawnshop.trade.client;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.common.capabilities.Capability;

import java.lang.reflect.Field;

/**
 * 读 YSM 的实体能力，判断这个女仆能不能被 YSM 画出来。
 *
 * <p>YSM 的女仆渲染入口是 {@code maid.getCapability(YSM_CAP).ifPresent(cap -> render(...))}，
 * 能力不在就整段不执行。能力本身由 YSM 自己的 {@code AttachCapabilitiesEvent} 挂（只要是
 * {@link EntityMaid} 且在客户端就会挂），所以这里<b>只读不挂</b> —— 两边同时 addCapability
 * 会撞出 {@code Duplicate Capability Key: yes_steve_model:ysm_maid}，客户端实体直接创建失败。</p>
 *
 * <p>YSM 2.6.5 的混淆名：能力与 provider 同类
 * {@code com.elfmcys.yesstevemodel.OO0oo0O00O0Oo0O00000o0oO}，字段
 * {@code Oo0Oo0o00O00Oo0OOoOOoooo}。换版本反射失败时静默返回 false，渲染器回落女仆模型。</p>
 */
@OnlyIn(Dist.CLIENT)
public final class PawnshopYsmBridge {

    private static boolean resolved;
    private static Capability<?> capability;

    private PawnshopYsmBridge() {
    }

    private static synchronized void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        try {
            Class<?> provider = Class.forName("com.elfmcys.yesstevemodel.OO0oo0O00O0Oo0O00000o0oO");
            Field field = provider.getField("Oo0Oo0o00O00Oo0OOoOOoooo");
            capability = (Capability<?>) field.get(null);
        } catch (Throwable ignored) {
            capability = null;
        }
    }

    public static boolean available() {
        resolve();
        return capability != null;
    }

    /** 这个女仆身上有没有 YSM 的渲染能力；没有就说明渲染入口会被整段跳过。 */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static boolean present(EntityMaid maid) {
        if (!available()) {
            return false;
        }
        try {
            return ((net.minecraftforge.common.util.LazyOptional) maid.getCapability((Capability) capability))
                    .isPresent();
        } catch (Throwable ignored) {
            return false;
        }
    }
}
