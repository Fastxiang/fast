package com.main.fast.compat.jei.junk;

import com.main.fast.pawnshop.junk.JunkItem;
import com.main.fast.pawnshop.junk.JunkKind;
import com.main.fast.pawnshop.junk.JunkPools;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 从 {@link JunkPools} 的配置生成旧货 JEI 条目，不写死任何产物或概率。
 *
 * <p>只展示需要处理台的旧货（矿石 / 古物 / 零件 / 家具 / 设备），
 * 快递 / 麻袋 / 工业箱这类能直接用的不在这里展示。</p>
 *
 * <p>概率按 {@code 1-(1-权重占比)^平均抽数} 估算「大概多少概率能看到」，
 * 数量范围直接取配置的 min~max；实际产出仍由 {@link JunkPools#roll} 决定。</p>
 */
public final class JunkJeiRecipes {

    private JunkJeiRecipes() {
    }

    public static List<JunkJeiRecipe> buildAll() {
        List<Item> items = new ArrayList<>(JunkPools.junkItems());
        items.sort(Comparator.comparing(item -> BuiltInRegistries.ITEM.getKey(item).toString()));

        List<JunkJeiRecipe> recipes = new ArrayList<>();
        for (Item item : items) {
            if (!(item instanceof JunkItem junk)) {
                continue;
            }
            JunkPools.Pool pool = JunkPools.poolOf(item);
            if (pool == null || junk.kind() == JunkKind.OPEN) {
                continue;
            }

            JunkPools.Route route = pool.route("manual");
            if (route == null || route.entries().isEmpty()) {
                continue;
            }
            double total = route.entries().stream().mapToDouble(JunkPools.Entry::weight).sum();
            if (total <= 0.0D) {
                continue;
            }
            double draws = (route.drawMin() + route.drawMax()) / 2.0D;

            List<JunkJeiOutput> outputs = new ArrayList<>();
            for (JunkPools.Entry entry : route.entries()) {
                double share = entry.weight() / total;
                float chance = (float) Math.min(1.0D, 1.0D - Math.pow(1.0D - share, draws));
                outputs.add(new JunkJeiOutput(
                        new ItemStack(entry.item(), Math.max(1, entry.min())),
                        chance, entry.min(), entry.max()));
            }
            recipes.add(new JunkJeiRecipe(new ItemStack(item), junk.kind().needsWater(),
                    route.drawMin(), route.drawMax(), List.copyOf(outputs)));
        }
        return recipes;
    }
}
