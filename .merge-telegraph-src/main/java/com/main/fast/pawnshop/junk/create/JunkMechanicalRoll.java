package com.main.fast.pawnshop.junk.create;

import com.main.fast.pawnshop.junk.JunkItem;
import com.main.fast.pawnshop.junk.JunkPools;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 机械处理的随机结算：完全复用 {@link JunkPools}，不复制抽奖算法。
 *
 * <p>输入物品从配方自身的 {@code ingredients} 推导，避免依赖「上一次匹配的输入」；
 * 随机源取服务端 {@link ServerLevel#random}，不使用 Create 自带的静态 Random。</p>
 */
final class JunkMechanicalRoll {

    /** 与 junk_pools.json 里的机械路线 id 一致。 */
    static final String MACHINE_ROUTE = "machine";

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AtomicLong SEQ = new AtomicLong();
    private static final java.util.Set<String> WARNED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private JunkMechanicalRoll() {
    }

    /**
     * JEI 展示用：把 machine 路线的权重折算成「大约多少概率能看到这个产物」。
     *
     * <p>只用于显示，不参与实际抽取；实际分布始终由 {@link JunkPools#roll} 决定。
     * 概率按 {@code 1-(1-权重占比)^期望抽数} 估算，数量取该条目的平均值（大致数量）。</p>
     */
    static List<com.simibubi.create.content.processing.recipe.ProcessingOutput> displayResults(
            Recipe<?> recipe, String machine) {
        ItemStack input = firstIngredient(recipe);
        if (input == null || !(input.getItem() instanceof JunkItem junk)) {
            return List.of();
        }
        JunkPools.Pool pool = JunkPools.poolOf(junk);
        if (pool == null) {
            return List.of();
        }
        JunkPools.Route route = pool.route(MACHINE_ROUTE);
        if (route == null || route.entries().isEmpty()) {
            return List.of();
        }
        double total = route.entries().stream().mapToDouble(JunkPools.Entry::weight).sum();
        if (total <= 0) {
            return List.of();
        }
        double draws = (route.drawMin() + route.drawMax()) / 2.0D;
        List<com.simibubi.create.content.processing.recipe.ProcessingOutput> display = new ArrayList<>();
        for (JunkPools.Entry entry : route.entries()) {
            double share = entry.weight() / total;
            float chance = (float) Math.min(1.0D, 1.0D - Math.pow(1.0D - share, draws));
            display.add(new com.simibubi.create.content.processing.recipe.ProcessingOutput(
                    displayStack(entry), chance));
        }
        return display;
    }

    /**
     * JEI 槽位只能渲染一个固定数量，所以数量显示区间平均值；
     * 真实区间写进自定义 NBT，由 {@code CreateJeiChanceTooltipMixin} 在概率行之后补一行。
     */
    private static ItemStack displayStack(JunkPools.Entry entry) {
        int min = entry.min();
        int max = entry.max();
        ItemStack stack = new ItemStack(entry.item(),
                Math.max(1, Math.round((min + max) / 2.0F)));
        if (min < max) {
            CompoundTag tag = stack.getOrCreateTag();
            tag.putInt(JunkJeiTags.MIN, min);
            tag.putInt(JunkJeiTags.MAX, max);
        }
        return stack;
    }

    /** 兜底路径用：去掉展示用标记，避免真的产出带说明的物品。 */
    static List<ItemStack> stripDisplay(List<ItemStack> stacks) {
        for (ItemStack stack : stacks) {
            CompoundTag tag = stack.getTag();
            if (tag != null) {
                tag.remove("display");
                tag.remove(JunkJeiTags.MIN);
                tag.remove(JunkJeiTags.MAX);
            }
        }
        return stacks;
    }

    @Nullable
    static List<ItemStack> roll(Recipe<?> recipe, String machine) {
        {
            ItemStack input = firstIngredient(recipe);
            if (input == null || !(input.getItem() instanceof JunkItem junk)) {
                LOGGER.error("[junk-proto] {} 配方输入不是旧货，跳过随机结算", machine);
                return null;
            }

            Level level = JunkCreateBridge.level();
            net.minecraft.util.RandomSource random;
            if (level instanceof ServerLevel serverLevel) {
                random = serverLevel.random;
            } else {
                // 原型兜底：锯子如果缓存了配方、没再走 matches，就退回主世界服务端随机源，
                // 日志里会留 warn，方便判断是否需要补 Mixin。
                net.minecraft.server.MinecraftServer server =
                        net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
                if (server == null) {
                    LOGGER.error("[junk-proto] {} 没有服务端随机源，回退静态产物", machine);
                    return null;
                }
                if (WARNED.add(machine)) {
                    LOGGER.warn("[junk-proto] {} 缺少匹配上下文，暂时使用主世界服务端随机源（只提示一次）", machine);
                }
                random = server.overworld().random;
            }

            JunkPools.Pool pool = JunkPools.poolOf(junk);
            if (pool == null) {
                LOGGER.error("[junk-proto] {} 找不到旧货产物池: {}", machine,
                        BuiltInRegistries.ITEM.getKey(input.getItem()));
                return null;
            }

            long seq = SEQ.incrementAndGet();
            ItemStack matched = JunkCreateBridge.matchedInput();
            int matchedCount = matched == null || matched.isEmpty() ? -1 : matched.getCount();

            List<ItemStack> rolled = JunkPools.roll(pool, MACHINE_ROUTE, random);
            List<ItemStack> safe = new ArrayList<>(rolled.size());
            for (ItemStack stack : rolled) {
                if (stack.getItem() instanceof JunkItem) {
                    LOGGER.error("[junk-proto] {} 池子产出了旧货，已丢弃: {}", machine,
                            BuiltInRegistries.ITEM.getKey(stack.getItem()));
                    continue;
                }
                safe.add(stack);
            }

            LOGGER.info("[junk-proto] #{} {} 输入={} 匹配栈数量={} 产出={}", seq, machine,
                    BuiltInRegistries.ITEM.getKey(input.getItem()), matchedCount, describe(safe));
            return safe;
        }
    }

    @Nullable
    private static ItemStack firstIngredient(Recipe<?> recipe) {
        List<Ingredient> ingredients = recipe.getIngredients();
        if (ingredients.isEmpty()) {
            return null;
        }
        ItemStack[] items = ingredients.get(0).getItems();
        return items.length == 0 ? null : items[0];
    }

    private static String describe(List<ItemStack> stacks) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < stacks.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            ItemStack stack = stacks.get(i);
            sb.append(BuiltInRegistries.ITEM.getKey(stack.getItem())).append('x').append(stack.getCount());
        }
        return sb.append(']').toString();
    }
}
