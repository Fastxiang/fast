package com.main.fast.compat.cookery;

import com.main.fast.Fast;
import com.main.fast.mixin.FoodPropertiesEffectsAccessor;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

/**
 * 把森罗物语食物上的「饱腹代偿」（{@code kaleidoscope_cookery:satiated_shield}）换成农夫乐事的「滋养」
 * （{@code farmersdelight:nourishment}）。
 *
 * <p>森罗这个效果是纯标记，真正的减伤逻辑在 {@code SatiatedShieldEvent} 里按效果是否存在判断；
 * 它唯一的获取渠道是食物，所以只要把食物携带的效果换掉，就得从「护盾减伤」变成「滋养」。</p>
 *
 * <p>食物效果有两份副本，必须一起换，否则会出现「吃了是滋养、tooltip 还写着饱腹代偿」：</p>
 * <ul>
 *   <li>{@link FoodProperties} 内部的 effects Supplier 表 —— 吃的时候真正生效的那份，品质重算也从这里读；</li>
 *   <li>{@code FoodWithEffectsItem} / {@code BowlFoodBlockItem} 构造时缓存的 {@code effectInstances}
 *       —— tooltip 显示的那份。</li>
 * </ul>
 *
 * <p>放在 {@link FMLLoadCompleteEvent}：此时所有注册表都填完了，跨模组的 effect 一定拿得到；
 * 而 tooltip 的 effect 缓存虽然是在物品构造时就复制好的，但那份 List 本身可变，原地替换即可。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SatiatedShieldToNourishment {

    private static final Logger logger = LogUtils.getLogger();

    private static final ResourceLocation satiatedShieldId = new ResourceLocation("kaleidoscope_cookery", "satiated_shield");
    private static final ResourceLocation nourishmentId = new ResourceLocation("farmersdelight", "nourishment");
    private static final String cookeryNamespace = "kaleidoscope_cookery";

    private SatiatedShieldToNourishment() {
    }

    @SubscribeEvent
    public static void onLoadComplete(FMLLoadCompleteEvent event) {
        if (!ModList.get().isLoaded("kaleidoscope_cookery") || !ModList.get().isLoaded("farmersdelight")) {
            return;
        }

        MobEffect satiatedShield = ForgeRegistries.MOB_EFFECTS.getValue(satiatedShieldId);
        MobEffect nourishment = ForgeRegistries.MOB_EFFECTS.getValue(nourishmentId);
        if (satiatedShield == null || nourishment == null) {
            logger.warn("[fast] 找不到饱腹代偿或滋养效果，跳过替换（satiated={}, nourishment={}）", satiatedShield, nourishment);
            return;
        }

        int foods = 0;
        int tooltips = 0;
        for (Item item : ForgeRegistries.ITEMS) {
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
            if (id == null || !cookeryNamespace.equals(id.getNamespace())) {
                continue;
            }
            FoodProperties food = foodProperties(item);
            if (food == null) {
                continue;
            }
            if (replaceFoodEffects(food, satiatedShield, nourishment)) {
                foods++;
            }
            if (replaceTooltipEffects(item, satiatedShield, nourishment)) {
                tooltips++;
            }
        }

        // 放在地上啃的「方块菜」用的是另一份 FoodProperties（FoodBiteBlock#foodProperties），
        // 不走物品那份，必须单独换。
        int blockFoods = 0;
        for (Block block : ForgeRegistries.BLOCKS) {
            ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
            if (id == null || !cookeryNamespace.equals(id.getNamespace())) {
                continue;
            }
            FoodProperties food = foodPropertiesOf(block);
            if (food != null && replaceFoodEffects(food, satiatedShield, nourishment)) {
                blockFoods++;
            }
        }

        logger.info("[fast] 饱腹代偿已替换为滋养：物品食物 {} 份，方块食物 {} 份，tooltip 缓存 {} 份",
                foods, blockFoods, tooltips);
    }

    @SuppressWarnings("deprecation")
    private static FoodProperties foodProperties(Item item) {
        return item.getFoodProperties();
    }

    private static boolean replaceFoodEffects(FoodProperties food, MobEffect from, MobEffect to) {
        List<Pair<Supplier<MobEffectInstance>, Float>> effects = ((FoodPropertiesEffectsAccessor) food).fast$effects();
        boolean changed = false;
        for (int i = 0; i < effects.size(); i++) {
            Pair<Supplier<MobEffectInstance>, Float> pair = effects.get(i);
            MobEffectInstance original;
            try {
                original = pair.getFirst().get();
            } catch (Throwable throwable) {
                continue;
            }
            if (original == null || original.getEffect() != from) {
                continue;
            }
            int duration = original.getDuration();
            int amplifier = original.getAmplifier();
            Supplier<MobEffectInstance> replacement = () -> new MobEffectInstance(to, duration, amplifier);
            effects.set(i, Pair.of(replacement, pair.getSecond()));
            changed = true;
        }
        return changed;
    }

    /**
     * 方块菜（{@code FoodBiteBlock} 及其子类）把 FoodProperties 存在自己的 {@code foodProperties} 字段上。
     * 第三方 mod 的类不混淆，沿父类链按字段名找。
     */
    private static FoodProperties foodPropertiesOf(Block block) {
        for (Class<?> type = block.getClass(); type != null && type != Block.class; type = type.getSuperclass()) {
            Field field;
            try {
                field = type.getDeclaredField("foodProperties");
            } catch (NoSuchFieldException ignored) {
                continue;
            }
            try {
                field.setAccessible(true);
                Object value = field.get(block);
                return value instanceof FoodProperties food ? food : null;
            } catch (Throwable throwable) {
                return null;
            }
        }
        return null;
    }

    /**
     * tooltip 的那份缓存是森罗物品类里的 {@code private final List<MobEffectInstance> effectInstances}。
     * 第三方 mod 的类不混淆，字段名可以直接反射；父类链上找，直到原版 Item 为止。
     */
    private static boolean replaceTooltipEffects(Item item, MobEffect from, MobEffect to) {
        for (Class<?> type = item.getClass(); type != null && type != Item.class; type = type.getSuperclass()) {
            Field field;
            try {
                field = type.getDeclaredField("effectInstances");
            } catch (NoSuchFieldException ignored) {
                continue;
            }
            try {
                field.setAccessible(true);
                Object value = field.get(item);
                if (!(value instanceof List<?> rawList)) {
                    return false;
                }
                @SuppressWarnings("unchecked")
                List<MobEffectInstance> instances = (List<MobEffectInstance>) rawList;
                boolean changed = false;
                for (int i = 0; i < instances.size(); i++) {
                    MobEffectInstance instance = instances.get(i);
                    if (instance == null || instance.getEffect() != from) {
                        continue;
                    }
                    instances.set(i, new MobEffectInstance(to, instance.getDuration(), instance.getAmplifier()));
                    changed = true;
                }
                return changed;
            } catch (Throwable throwable) {
                logger.warn("[fast] 读取 {} 的效果缓存失败：{}", item, throwable.toString());
                return false;
            }
        }
        return false;
    }
}
