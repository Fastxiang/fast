package com.main.fast.client;

import com.main.fast.Fast;
import com.main.fast.pawnshop.PawnshopLayout;

import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 当铺维度里的技能树界面收尾。
 *
 * <p>打开入口已经被 {@code PuffishSkillsScreenMixin} 拦住了；这里只处理一种漏网情况：
 * 玩家开着技能树界面被传送进当铺（界面不会自己关）。发现当前界面是 puffish 的技能树
 * 且人在当铺维度时，直接关掉。用类名字符串判断，没装 puffish 也不会出问题。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PawnshopSkillsClient {

    private static final String SKILLS_SCREEN = "net.puffish.skillsmod.client.gui.SkillsScreen";

    private PawnshopSkillsClient() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.screen == null) {
            return;
        }
        if (!PawnshopLayout.dimension.equals(minecraft.player.level().dimension())) {
            return;
        }
        if (SKILLS_SCREEN.equals(minecraft.screen.getClass().getName())) {
            minecraft.setScreen(null);
        }
    }
}
