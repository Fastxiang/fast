package com.main.fast.pawnshop.npc;

import com.main.fast.pawnshop.trade.PawnshopGuest;
import com.main.fast.pawnshop.trade.PawnshopTradeData;
import com.main.fast.pawnshop.trade.StarSilver;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * 河城荷取：妖怪之山的河童工程师，每个经营周的第 5 天固定来店里做客（不需要解锁）。
 *
 * <p>卖的是固定的几样机械动力材料，卖完不补：</p>
 * <ul>
 *   <li>动力杆 ×32、安山合金 ×16、锌锭 ×8、铜锭 ×16；</li>
 *   <li>一台<b>带烈焰人的燃烧室</b>（{@code BlockEntityTag.fuelLevel = 1}，放下就是普通火力的烈焰人）；</li>
 *   <li>精妙存储的箱子（普通 / 铁 / 金 / 钻石）各 1 个，堆叠升级 T1 与磁铁升级各 1 个。</li>
 * </ul>
 *
 * <p>到访规则在 {@link com.main.fast.pawnshop.trade.PawnshopRoster}：每个经营周的第 5 天
 * （第 5、12、19… 天）必到；她属于额外客源，不占普通顾客名额。</p>
 *
 * <p>壳用 TLM 的东方女仆模型 {@code touhou_little_maid:kawasiro_nitori}（同魔理沙、灵梦），
 * 交易界面直接复用 {@link com.main.fast.pawnshop.trade.PawnshopCustomer} 的货架。</p>
 */
public final class NitoriNpc implements SpecialNpc {

    /** 注册 id。 */
    public static final String npcId = "nitori";
    /** 单例：行为无状态，状态全在账户里。 */
    public static final NitoriNpc INSTANCE = new NitoriNpc();

    /** 女仆模型 id（TLM 模型包里的河城荷取）。 */
    public static final String modelId = "touhou_little_maid:kawasiro_nitori";

    private NitoriNpc() {
    }

    @Override
    public String id() {
        return npcId;
    }

    @Override
    public Component title(ServerPlayer player, SpecialNpcHost self) {
        return Component.translatable("npc.fast.nitori.title");
    }

    @Override
    public List<Component> lines(ServerPlayer player, SpecialNpcHost self) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("npc.fast.nitori.line.intro_1"));
        lines.add(Component.translatable("npc.fast.nitori.line.intro_2"));
        lines.add(Component.translatable("npc.fast.nitori.line.wallet", StarSilver.format(account.wallet)));
        return lines;
    }

    @Override
    public List<SpecialNpcOption> options(ServerPlayer player, SpecialNpcHost self) {
        return List.of(
                new SpecialNpcOption("trade",
                        Component.translatable("npc.fast.nitori.option.trade"),
                        Component.translatable("npc.fast.nitori.hint.trade"), true),
                SpecialNpcOption.of("leave", Component.translatable("npc.fast.option.leave"))
        );
    }

    @Override
    public void onChoose(ServerPlayer player, SpecialNpcHost self, String optionId) {
        if ("trade".equals(optionId)) {
            if (self instanceof PawnshopGuest guest) {
                guest.openTrade(player);
            } else if (self instanceof com.main.fast.pawnshop.trade.PawnshopCustomer customer) {
                customer.openTrade(player);
            }
        } else {
            self.leave();
        }
    }

    /** 「看看货」会打开交易界面，别再回推对话把它顶掉。 */
    @Override
    public boolean closesDialog(String optionId) {
        return "trade".equals(optionId);
    }

    /**
     * 固定货架，卖完不补。
     *
     * <p>{@code SpecialNpcSession#fillStock} 只在第一次搭话时摆一次货，
     * 之后再聊不会刷新 —— 想补货得等下一次造访。</p>
     */
    @Override
    public List<ItemStack> goods(ServerPlayer player, SpecialNpcHost self) {
        List<ItemStack> goods = new ArrayList<>();
        goods.add(item("create:shaft", 32));
        goods.add(item("create:andesite_alloy", 16));
        goods.add(item("create:zinc_ingot", 8));
        goods.add(item("minecraft:copper_ingot", 16));
        goods.add(blazeBurner());
        goods.add(item("sophisticatedstorage:chest", 1));
        goods.add(item("sophisticatedstorage:iron_chest", 1));
        goods.add(item("sophisticatedstorage:gold_chest", 1));
        goods.add(item("sophisticatedstorage:diamond_chest", 1));
        goods.add(item("sophisticatedstorage:stack_upgrade_tier_1", 1));
        goods.add(item("sophisticatedstorage:magnet_upgrade", 1));
        goods.removeIf(ItemStack::isEmpty);
        return goods;
    }

    private static ItemStack item(String id, int count) {
        Item item = BuiltInRegistries.ITEM.get(new ResourceLocation(id));
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, count);
    }

    /**
     * 带烈焰人的燃烧室：{@code BlockEntityTag.fuelLevel = 1}（NORMAL）。
     *
     * <p>Create 的 {@code BlazeBurnerBlockEntity} 用 {@code fuelLevel} 记 0=空 / 1=普通 / 2=超级，
     * 物品放下时读的就是这一份 NBT。</p>
     */
    private static ItemStack blazeBurner() {
        Item item = BuiltInRegistries.ITEM.get(new ResourceLocation("create", "blaze_burner"));
        if (item == Items.AIR) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(item);
        CompoundTag be = new CompoundTag();
        be.putInt("fuelLevel", 1);
        CompoundTag tag = new CompoundTag();
        tag.put("BlockEntityTag", be);
        stack.setTag(tag);
        return stack;
    }
}
