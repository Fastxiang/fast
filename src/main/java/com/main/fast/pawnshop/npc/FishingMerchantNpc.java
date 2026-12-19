package com.main.fast.pawnshop.npc;

import com.main.fast.pawnshop.trade.PawnshopCustomer;
import com.main.fast.pawnshop.trade.PawnshopGuest;
import com.main.fast.pawnshop.trade.PawnshopTradeData;
import com.main.fast.pawnshop.trade.StarSilver;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 渔具商 · 牛崎润美：来过钓池之后才会出现的固定卖家。
 *
 * <p>到访规则在 {@link com.main.fast.pawnshop.trade.PawnshopRoster}：玩家第一次来过钓池后，
 * 第二天必定上门，之后每周固定在同一个星期几来；属于额外客源，不占普通顾客名额。</p>
 *
 * <p>卖固定的一批鱼竿与渔具，明码标价（价格表见 {@code PawnshopPrices} 的固定价）：</p>
 * <ul>
 *   <li>铁钓竿 100、海王钓竿 300、勇者之竿 600；</li>
 *   <li>软木 / 陷阱 / 声呐 / 宝藏 / 品质浮标各 1 个。</li>
 * </ul>
 *
 * <p>对话分三段：首次见面（撞见玩家在钓鱼的推销）、隔天/再次光顾的开场白、
 * 同一天反复搭话时轮换的三句短台词。首次见面与隔天开场白都会把当天记到账本里，
 * 所以同一天再点只走短台词。</p>
 *
 * <p>壳用 TLM 的东方女仆模型 {@code touhou_little_maid:ushizaki_urumi}，交易界面复用
 * {@link PawnshopCustomer} 的货架。</p>
 */
public final class FishingMerchantNpc implements SpecialNpc {

    /** 注册 id。 */
    public static final String npcId = "fishing_merchant";
    /** 单例：行为无状态，状态全在账户 / 本次会话的临时表里。 */
    public static final FishingMerchantNpc INSTANCE = new FishingMerchantNpc();

    /** 女仆模型 id（TLM 模型包里的牛崎润美）。 */
    public static final String modelId = "touhou_little_maid:ushizaki_urumi";

    /** 本次搭话该说哪一套。 */
    private enum Talk {
        /** 第一次见面。 */
        FIRST,
        /** 隔天 / 再次光顾的开场白。 */
        SECOND,
        /** 同一天反复搭话：短台词轮换。 */
        REPEAT
    }

    /** 本次搭话的状态（repeatVisit 判定，lines 使用）。 */
    private static final Map<UUID, Talk> talkState = new HashMap<>();
    /** 本次短台词用哪一句（0..2）。 */
    private static final Map<UUID, Integer> repeatVariant = new HashMap<>();

    private FishingMerchantNpc() {
    }

    @Override
    public String id() {
        return npcId;
    }

    @Override
    public Component title(ServerPlayer player, SpecialNpcHost self) {
        return Component.translatable("npc.fast.fishing_merchant.title");
    }

    @Override
    public void onOpen(ServerPlayer player, SpecialNpcHost self) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        if (!account.fishingMerchantMet || account.fishingMerchantTalkDay != account.businessDay) {
            account.fishingMerchantMet = true;
            account.fishingMerchantTalkDay = account.businessDay;
            PawnshopTradeData.get(player.server).markDirty();
        }
    }

    @Override
    public boolean repeatVisit(ServerPlayer player, SpecialNpcHost self) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        Talk talk;
        if (!account.fishingMerchantMet) {
            talk = Talk.FIRST;
        } else if (account.fishingMerchantTalkDay != account.businessDay) {
            talk = Talk.SECOND;
        } else {
            talk = Talk.REPEAT;
        }
        UUID id = player.getUUID();
        talkState.put(id, talk);
        repeatVariant.put(id, player.getRandom().nextInt(3));
        return talk == Talk.REPEAT;
    }

    @Override
    public List<Component> lines(ServerPlayer player, SpecialNpcHost self) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        UUID id = player.getUUID();
        Talk talk = talkState.get(id);
        if (talk == null) {
            if (!account.fishingMerchantMet) {
                talk = Talk.FIRST;
            } else if (account.fishingMerchantTalkDay != account.businessDay) {
                talk = Talk.SECOND;
            } else {
                talk = Talk.REPEAT;
            }
        }
        List<Component> lines = new ArrayList<>();
        switch (talk) {
            case FIRST -> {
                lines.add(Component.translatable("npc.fast.fishing_merchant.line.first_1"));
                lines.add(Component.translatable("npc.fast.fishing_merchant.line.first_2"));
            }
            case SECOND -> {
                lines.add(Component.translatable("npc.fast.fishing_merchant.line.second_1"));
                lines.add(Component.translatable("npc.fast.fishing_merchant.line.second_2"));
            }
            case REPEAT -> lines.add(Component.translatable("npc.fast.fishing_merchant.line.repeat_"
                    + (repeatVariant.getOrDefault(id, 0) + 1)));
        }
        if (talk != Talk.REPEAT) {
            lines.add(Component.translatable("npc.fast.fishing_merchant.line.wallet",
                    StarSilver.format(account.wallet)));
        }
        return lines;
    }

    @Override
    public List<SpecialNpcOption> options(ServerPlayer player, SpecialNpcHost self) {
        return List.of(
                new SpecialNpcOption("trade",
                        Component.translatable("npc.fast.fishing_merchant.option.trade"),
                        Component.translatable("npc.fast.fishing_merchant.hint.trade"), true),
                SpecialNpcOption.of("leave", Component.translatable("npc.fast.option.leave"))
        );
    }

    @Override
    public void onChoose(ServerPlayer player, SpecialNpcHost self, String optionId) {
        if ("trade".equals(optionId)) {
            if (self instanceof PawnshopGuest guest) {
                guest.openTrade(player);
            } else if (self instanceof PawnshopCustomer customer) {
                customer.openTrade(player);
            }
        } else {
            self.leave();
        }
    }

    /** 「看看渔具」会打开交易界面，别再回推对话把它顶掉。 */
    @Override
    public boolean closesDialog(String optionId) {
        return "trade".equals(optionId);
    }

    /** 固定货架，卖完不补，下一次造访再摆一次。 */
    @Override
    public List<ItemStack> goods(ServerPlayer player, SpecialNpcHost self) {
        List<ItemStack> goods = new ArrayList<>();
        goods.add(item("aquaculture:iron_fishing_rod", 1));
        goods.add(item("aquaculture:neptunium_fishing_rod", 1));
        goods.add(item("fast:the_hero_fishing_rod", 1));
        goods.add(item("stardew_fishing:cork_bobber", 1));
        goods.add(item("stardew_fishing:trap_bobber", 1));
        goods.add(item("stardew_fishing:sonar_bobber", 1));
        goods.add(item("stardew_fishing:treasure_bobber", 1));
        goods.add(item("stardew_fishing:quality_bobber", 1));
        goods.removeIf(ItemStack::isEmpty);
        return goods;
    }

    private static ItemStack item(String id, int count) {
        Item item = BuiltInRegistries.ITEM.get(new ResourceLocation(id));
        return item == net.minecraft.world.item.Items.AIR ? ItemStack.EMPTY : new ItemStack(item, count);
    }
}
