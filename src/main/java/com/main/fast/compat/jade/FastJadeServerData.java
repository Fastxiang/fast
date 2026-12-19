package com.main.fast.compat.jade;

import com.main.fast.Fast;
import com.main.fast.difficulty.MobLevels;
import com.main.fast.dungeon.api.DungeonMobData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IServerDataProvider;

/**
 * Jade 服务端数据提供者：只把「当前注视的这一只」实体的等级和末影饰品配置发下去。
 *
 * <p>旧做法是 KubeJS 每次刷完一波怪就 {@code sendData} 一份**全服所有怪物**的等级 / 饰品 JSON，
 * 客户端还要自己维护两张表。现在换成 Jade 原生的 server data：按需、单只、只在打开提示框时发。</p>
 */
public class FastJadeServerData implements IServerDataProvider<EntityAccessor> {

    public static final ResourceLocation ID = Fast.id("entity_info_data");

    /** 实体等级（int） */
    public static final String KEY_LEVEL = "fast:level";
    /** 末影饰品配置 JSON（[{id,count}]），只有副本怪有 */
    public static final String KEY_BONUS = "fast:bonus";

    /** 当铺里的畜牧动物 */
    public static final String KEY_HUSBANDRY = "fast:husbandry";
    /** 怀孕，打烊后生产 */
    public static final String KEY_PREGNANT = "fast:pregnant";
    /** 繁殖冷却中，打烊后恢复 */
    public static final String KEY_COOLDOWN = "fast:cooldown";
    /** 羊今天还能剪几次毛 */
    public static final String KEY_SHEARS = "fast:shears_left";

    @Override
    public void appendServerData(CompoundTag data, EntityAccessor accessor) {
        Entity entity = accessor.getEntity();
        if (!(entity instanceof LivingEntity living)) return;

        int level = MobLevels.getStored(living);
        if (level > 0) {
            data.putInt(KEY_LEVEL, level);
        }

        if (living instanceof net.minecraft.world.entity.AgeableMob mob
                && com.main.fast.pawnshop.husbandry.Husbandry.isShopLevel(mob.level())) {
            data.putBoolean(KEY_HUSBANDRY, true);
            if (com.main.fast.pawnshop.husbandry.Husbandry.isPregnant(mob)) {
                data.putBoolean(KEY_PREGNANT, true);
            } else if (!mob.isBaby() && mob.getAge() > 0) {
                data.putBoolean(KEY_COOLDOWN, true);
            }
            if (mob instanceof net.minecraft.world.entity.animal.Sheep sheep) {
                data.putInt(KEY_SHEARS,
                        com.main.fast.pawnshop.husbandry.Husbandry.shearsLeft(sheep));
            }
        }

        DungeonMobData dungeonMob = DungeonMobData.of(living);
        if (dungeonMob != null) {
            String bonus = dungeonMob.getEnderBonusJson();
            if (bonus != null && !bonus.isEmpty()) {
                data.putString(KEY_BONUS, bonus);
            }
        }
    }

    @Override
    public ResourceLocation getUid() {
        return ID;
    }
}
