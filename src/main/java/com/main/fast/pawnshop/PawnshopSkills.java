package com.main.fast.pawnshop;

import com.mojang.logging.LogUtils;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;

import net.puffish.skillsmod.api.SkillsAPI;

import org.slf4j.Logger;

/**
 * 当铺维度里让 Pufferfish's Skills 完全失效。
 *
 * <p>技能效果不是只有属性一种：tag、计分板、指令、点数都是奖励。这里不改技能数据，
 * 只在奖励刷新时让次数变成 0（见 {@code PuffishRewardContextMixin}），puffish 自己
 * 就会把属性修饰符、tag、计分板分数等全部撤掉；出店再刷新一次，按真实次数全部挂回。</p>
 *
 * <p>进出维度、在当铺里重连、在当铺里重生时各调一次 {@link #refresh} 即可；
 * 解锁/重置技能等 puffish 自己的刷新也会走同样的次数判断，当铺里不会漏挂。</p>
 */
public final class PawnshopSkills {

    private static final Logger logger = LogUtils.getLogger();
    private static final boolean PRESENT = ModList.get().isLoaded("puffish_skills");

    /**
     * 刷新玩家的所有技能奖励（不分类别）。
     *
     * <p>在当铺维度里是「全部撤掉」，在别处是「全部挂回」。</p>
     */
    public static void refresh(ServerPlayer player) {
        if (!PRESENT) {
            return;
        }
        try {
            SkillsAPI.updateRewards(player, reward -> true);
        } catch (Throwable throwable) {
            logger.error("[fast] 刷新技能奖励失败", throwable);
        }
    }

    private PawnshopSkills() {
    }
}
