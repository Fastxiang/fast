package com.main.fast.wishing;

import com.alessandro.astages.api.holder.AHolder;
import com.alessandro.astages.api.util.AStagesUtils;
import com.main.fast.Fast;
import com.main.fast.event.WishingFountainForgeEvent;
import io.github.poisonsheep.wishingfountain.recipe.WFRecipe;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 许愿池的许愿逻辑。
 *
 * <p>KubeJS 侧只注册 {@code wishing_fountain:wishing_fountain_recipe}（{@code fast:keyN}，
 * 投进去的原料和目标都是同一个通关凭证，纯钩子配方）；这里负责真正的结算：</p>
 *
 * <ul>
 *   <li>第一次许愿给玩家解锁 AStages 阶段 {@code keyN} —— 商店里那把钥匙的购买权限；</li>
 *   <li>{@code wishing_fountain_data} 里按配方 id 记次；</li>
 *   <li>不满 100 次报进度，满 100 次在玩家脚下生成 {@code fast:no_shrink_keyN}（无限钥匙）；</li>
 *   <li>拦掉原配方产出（否则等于凭空复制通关凭证）。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class WishingFountainHandler {

    /** 玩家持久化数据里存许愿次数的根 key（与脚本时期保持一致，老存档计数不丢） */
    private static final String WISH_DATA = "wishing_fountain_data";

    /** 许愿配方 id 里带这个片段才算副本钥匙 */
    private static final String KEY_MARK = "key";

    /** 满多少次给无限钥匙 */
    private static final int REWARD_WISHES = 100;

    /** 许愿音效的收听半径（格），对齐脚本时期的 PlayersPlaySound */
    private static final double SOUND_RADIUS = 50.0D;

    private WishingFountainHandler() {
    }

    @SubscribeEvent
    public static void onWish(WishingFountainForgeEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }

        WFRecipe recipe = event.getRecipe();
        if (recipe == null) {
            return;
        }

        ResourceLocation id = recipe.getId();
        String path = id.getPath();

        // 金币许愿：当前没有可换的末影饰品，原样返还
        if ("coin_gold".equals(path)) {
            player.displayClientMessage(Component.translatable("message.fast.wishing.no_bauble"), false);
            return;
        }

        if (!path.contains(KEY_MARK)) {
            return;
        }

        unlockPurchase(player, path);

        int wishes = addWish(player, id);

        if (wishes < REWARD_WISHES) {
            Component keyName = Component.translatable("item.fast." + path);
            player.displayClientMessage(
                    Component.translatable("message.fast.wishing.progress", keyName, wishes, REWARD_WISHES),
                    false);
        } else {
            giveInfiniteKey(player, path);
            player.displayClientMessage(Component.translatable("message.fast.wishing.granted"), false);
        }

        playPickup(player);
        event.setCanceled(true);
    }

    /** 第一次许愿解锁该副本钥匙的商店购买权限（阶段名就是配方路径，和 AStagesKeys 的映射一致） */
    private static void unlockPurchase(ServerPlayer player, String path) {
        AHolder holder = AHolder.player(player);

        if (!AStagesUtils.hasStage(holder, path)) {
            AStagesUtils.addStage(holder, path, false);
        }
    }

    private static int addWish(ServerPlayer player, ResourceLocation recipeId) {
        CompoundTag persistent = player.getPersistentData();
        CompoundTag data = persistent.getCompound(WISH_DATA);

        String key = recipeId.toString();
        int wishes = data.getInt(key) + 1;
        data.putInt(key, wishes);

        persistent.put(WISH_DATA, data);
        return wishes;
    }

    private static void giveInfiniteKey(ServerPlayer player, String path) {
        ResourceLocation id = new ResourceLocation("fast", "no_shrink_" + path);
        Item item = BuiltInRegistries.ITEM.get(id);
        if (item == Items.AIR) {
            return;
        }

        ItemEntity drop = new ItemEntity(
                player.level(), player.getX(), player.getY(), player.getZ(), new ItemStack(item));
        drop.setDefaultPickUpDelay();
        player.level().addFreshEntity(drop);
    }

    private static void playPickup(ServerPlayer source) {
        double radiusSq = SOUND_RADIUS * SOUND_RADIUS;

        for (ServerPlayer player : source.server.getPlayerList().getPlayers()) {
            if (player.level() != source.level()) {
                continue;
            }
            if (player.distanceToSqr(source) > radiusSq) {
                continue;
            }
            player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 1.0F, 1.0F);
        }
    }
}
