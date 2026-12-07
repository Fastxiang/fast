package com.main.fast.event;

import com.main.fast.Fast;
import com.main.fast.util.EntityOwners;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 击杀记账：主人是玩家的东西（女仆、召唤怪、驯服生物）补的最后一刀，按玩家击杀算。
 *
 * <p><b>为什么需要这一步：</b>1.20.1 的 {@code minecraft:killed_by_player} 战利品条件只看
 * {@code LootContextParams.LAST_DAMAGE_PLAYER}（见 {@code LootItemKilledByPlayerCondition#test}），
 * 而 {@code LivingEntity#dropAllDeathLoot} 只在 {@code lastHurtByPlayerTime > 0} 时才把它写进
 * LootParams。女仆补刀时这两项是 {@code null} / {@code 0}，于是所有带这个条件的掉落池
 * （铁魔法朽王的血之杖 / 死灵之书、灰烬镰刀，原版的凋灵骷髅头等）永远 roll 不到；
 * <b>经验也不掉</b> —— {@code dropAllDeathLoot} 里经验同样要求 {@code lastHurtByPlayerTime > 0}。</p>
 *
 * <p>{@link LivingDeathEvent} 在 {@code dropAllDeathLoot} <b>之前</b>触发，所以在这里把主人顶成
 * {@code lastHurtByPlayer}，后面掉落 / 经验就都按玩家击杀走。死亡播报用的是 {@code lastHurtByMob}，
 * 不会被改，仍然显示是女仆打死的。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class KillCreditHandler {

    private KillCreditHandler() {
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide || dead instanceof Player) return;
        if (!(event.getSource().getEntity() instanceof LivingEntity killer)) return;
        if (killer == dead) return;

        // 玩家本人补的刀本来就已经记上了，只有召唤物 / 女仆才需要补
        ServerPlayer owner = EntityOwners.resolvePlayerOwner(killer);
        if (owner == null || owner == killer) return;

        dead.setLastHurtByPlayer(owner);
    }
}
