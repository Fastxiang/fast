package com.main.fast.pawnshop.trade.client;

import com.main.fast.pawnshop.trade.PawnshopCategories;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 买家上架区的统计：合规货 / 不合规货分开算。
 *
 * <p>界面和服务端判定必须用同一套规则（{@link PawnshopCategories#inGroup}），否则会出现
 * 「界面算进合计、服务端点确认却不收」的错位。</p>
 */
public final class PawnshopShelfSummary {

    /** 合规件数。 */
    public final int count;
    /** 合规总价（按客户端同步下来的价表算）。 */
    public final int total;
    /** 不合规的货（原样，交给界面列名字用）。 */
    public final List<ItemStack> invalid;

    private PawnshopShelfSummary(int count, int total, List<ItemStack> invalid) {
        this.count = count;
        this.total = total;
        this.invalid = invalid;
    }

    public static PawnshopShelfSummary of(List<Slot> slots, int shelfSize, String category,
                                          java.util.function.IntUnaryOperator unitPrice) {
        int count = 0;
        int total = 0;
        List<ItemStack> invalid = new ArrayList<>();

        for (int i = 0; i < shelfSize && i < slots.size(); i++) {
            ItemStack stack = slots.get(i).getItem();
            if (stack.isEmpty()) {
                continue;
            }
            if (!PawnshopCategories.inGroup(net.minecraft.client.Minecraft.getInstance().level, category, stack)) {
                invalid.add(stack.copy());
                continue;
            }
            count += stack.getCount();
            // 单价走菜单同步下来的实价（已经叠过价格修正，和服务端结算一致）
            total += unitPrice.applyAsInt(i) * stack.getCount();
        }
        return new PawnshopShelfSummary(count, total, invalid);
    }

    /** 不合规物品的展示名，例如「铁锭 ×5、泥土 ×2」。 */
    public String invalidNames() {
        StringBuilder builder = new StringBuilder();
        for (ItemStack stack : invalid) {
            if (builder.length() > 0) {
                builder.append("、");
            }
            builder.append(stack.getHoverName().getString()).append(" ×").append(stack.getCount());
        }
        return builder.toString();
    }
}
