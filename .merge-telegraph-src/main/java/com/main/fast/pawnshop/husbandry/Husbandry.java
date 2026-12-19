package com.main.fast.pawnshop.husbandry;

import com.main.fast.pawnshop.PawnshopLayout;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * 畜牧业的每日结算。
 *
 * <p>当铺维度里的时间不看世界时钟：玩家右键讲台打烊时才结算一次（见
 * {@link com.main.fast.pawnshop.trade.PawnshopLedger#endDay}）。原版动物的
 * 20 分钟成长/冷却由 {@code AgeableMobMixin} 冻结，统一交给这里翻篇：</p>
 *
 * <ul>
 *   <li>幼崽一天后长大；</li>
 *   <li>繁殖冷却也留一天；</li>
 *   <li>羊的剪毛次数清零、羊毛重新长回来（每天 3 次，见 {@code SheepMixin}）。</li>
 * </ul>
 */
public final class Husbandry {

    /** 羊当天已经剪过几次毛（存在实体 ForgeData 上）。 */
    public static final String SHEAR_USES = "fast:shear_uses";

    /** 怀孕动物身上存的幼崽 NBT（打烊时生产）。 */
    public static final String PREGNANT = "fast:husbandry_pregnant";

    /** 羊每天能剪几次羊毛。 */
    public static final int SHEARS_PER_DAY = 3;

    private Husbandry() {
    }

    /** 只处理当铺维度里的动物。 */
    public static boolean isShopLevel(Level level) {
        return level != null && PawnshopLayout.dimension.equals(level.dimension());
    }

    /** 打烊结算：幼崽长大、繁殖冷却清零、羊的剪毛次数与羊毛恢复。 */
    public static void settleDay(ServerPlayer player) {
        ServerLevel level = player.server.getLevel(PawnshopLayout.dimension);
        if (level == null) {
            return;
        }

        // 先抄一份，避免结算时动实体导致遍历问题
        List<Entity> entities = new ArrayList<>();
        level.getEntities().getAll().forEach(entities::add);

        for (Entity entity : entities) {
            if (entity instanceof AgeableMob mob) {
                // 怀孕的母兽在打烊时生产
                birth(level, mob);
                if (mob.isBaby()) {
                    mob.setBaby(false);
                } else if (mob.getAge() > 0) {
                    mob.setAge(0);
                }
            }
            if (entity instanceof Sheep sheep) {
                sheep.getPersistentData().putInt(SHEAR_USES, 0);
                sheep.setSheared(false);
            }
        }
    }

    /** 羊今天还能剪几次。 */
    public static int shearsLeft(Entity entity) {
        return Math.max(0, SHEARS_PER_DAY - entity.getPersistentData().getInt(SHEAR_USES));
    }

    public static boolean isPregnant(Entity entity) {
        return entity.getPersistentData().contains(PREGNANT);
    }

    /** 把待生产的幼崽放出来（NBT 在交配时由 HusbandryEvents 存下）。 */
    private static void birth(ServerLevel level, AgeableMob parent) {
        CompoundTag data = parent.getPersistentData();
        if (!data.contains(PREGNANT)) {
            return;
        }
        CompoundTag childTag = data.getCompound(PREGNANT);
        data.remove(PREGNANT);
        if (childTag.isEmpty()) {
            return;
        }
        EntityType.create(childTag, level).ifPresent(child -> {
            if (child instanceof AgeableMob baby) {
                baby.setBaby(true);
            }
            child.moveTo(parent.getX(), parent.getY(), parent.getZ(), parent.getYRot(), 0.0F);
            level.addFreshEntityWithPassengers(child);
        });
    }

    /**
     * 用 Mob Lassos 的<b>钻石</b>套索装一只动物（畜牧礼包用）。
     *
     * <p>套索只认 {@code StoredEntity} 里的实体 NBT；不写 {@code EntityPickUpTime}
     * 就不会触发 Mob Lassos 的持有时限，放在背包里一直有效。
     * 放下时要对着方块右键（模组的 {@code useOn} 才会放出实体）。</p>
     */
    public static ItemStack lasso(EntityType<?> type) {
        Item lasso = ForgeRegistries.ITEMS.getValue(new ResourceLocation("moblassos", "diamond_lasso"));
        if (lasso == null) {
            return ItemStack.EMPTY;
        }
        CompoundTag stored = new CompoundTag();
        stored.putString("id", EntityType.getKey(type).toString());
        CompoundTag tag = new CompoundTag();
        tag.put("StoredEntity", stored);

        ItemStack stack = new ItemStack(lasso);
        stack.setTag(tag);
        return stack;
    }
}
