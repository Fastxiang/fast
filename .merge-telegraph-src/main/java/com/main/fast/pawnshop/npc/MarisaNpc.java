package com.main.fast.pawnshop.npc;

import com.main.fast.pawnshop.trade.PawnshopTradeData;
import com.main.fast.pawnshop.trade.StarSilver;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * 雾雨魔理沙：雾雨魔法店的店主，第 4 个营业日固定上门。
 *
 * <p>为什么是她：东方里开店的本来就少（香霖堂的霖之助是男性），魔理沙在
 * 官方设定里确实经营着「雾雨魔法店」——虽然客人不多，但她到处收东西、倒腾道具，卖一套
 * 「女仆祭坛大礼包」正是她会干的买卖；御币的来路她也懒得解释。</p>
 *
 * <p>礼包 {@value #bundlePrice} 星银，四样东西：</p>
 * <ul>
 *   <li>{@value #bundleLogs} 根原木 + {@value #bundleWool} 块红羊毛 —— 正好是 TLM 四个朝向模板的数量；</li>
 *   <li>一把<b>博丽的御币</b> —— 自己搭祭坛时激活用；</li>
 *   <li>一台<b>祭坛放置器</b> —— 右键两次自动把上述材料摆成祭坛。</li>
 * </ul>
 *
 * <p>壳是 {@link com.main.fast.pawnshop.trade.PawnshopCustomer}（女仆模型
 * {@code touhou_little_maid:kirisame_marisa}），和普通客人的原版皮肤区分开。
 * 接待过一次（买过东西或送客）之后不再排进名单，见 {@link com.main.fast.pawnshop.trade.PawnshopRoster}。</p>
 */
public final class MarisaNpc implements SpecialNpc {

    /** 注册 id。 */
    public static final String npcId = "marisa";
    /** 单例：行为无状态，状态全在账户里。 */
    public static final MarisaNpc INSTANCE = new MarisaNpc();

    /** 女仆模型 id（TLM 内置模型包，见 {@code config/yes_steve_model} 以外的那批内置皮）。 */
    public static final String modelId = "touhou_little_maid:kirisame_marisa";

    /** 一整套祭坛大礼包的价钱。 */
    public static final int bundlePrice = 300;

    /**
     * 一套祭坛材料的数量。
     *
     * <p>TLM 的 altar_south / altar_north / altar_east / altar_west 四个模板都是
     * 18 根原木 + 20 块红羊毛（原木 = 御柱，红羊毛 = 鸟居），朝向只改位置不改数量。</p>
     */
    public static final int bundleLogs = 18;
    public static final int bundleWool = 20;

    /** TLM 的博丽御币（激活祭坛的道具）。 */
    private static final ResourceLocation goheiId =
            new ResourceLocation("touhou_little_maid", "hakurei_gohei");

    private MarisaNpc() {
    }

    @Override
    public String id() {
        return npcId;
    }

    @Override
    public Component title(ServerPlayer player, SpecialNpcHost self) {
        return Component.translatable("npc.fast.marisa.title");
    }

    @Override
    public List<Component> lines(ServerPlayer player, SpecialNpcHost self) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("npc.fast.marisa.line.intro_1"));
        lines.add(Component.translatable("npc.fast.marisa.line.intro_2",
                bundleLogs, bundleWool));
        lines.add(Component.translatable("npc.fast.marisa.line.intro_3"));
        lines.add(Component.translatable("npc.fast.marisa.line.price", StarSilver.format(bundlePrice)));
        if (account.marisaNextDay > account.businessDay) {
            lines.add(Component.translatable("npc.fast.marisa.line.next_day", account.marisaNextDay));
        }
        lines.add(Component.translatable("npc.fast.marisa.line.wallet", StarSilver.format(account.wallet)));
        return lines;
    }

    @Override
    public void onOpen(ServerPlayer player, SpecialNpcHost self) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        if (!account.marisaMet) {
            account.marisaMet = true;
            PawnshopTradeData.get(player.server).markDirty();
        }
    }

    @Override
    public boolean repeatVisit(ServerPlayer player, SpecialNpcHost self) {
        // 聊过一次之后，以后每次搭话都只回一句短的
        return StarSilver.account(player).marisaMet;
    }

    @Override
    public List<Component> repeatLines(ServerPlayer player, SpecialNpcHost self) {
        return List.of(Component.translatable("npc.fast.marisa.line.repeat"));
    }

    @Override
    public List<SpecialNpcOption> options(ServerPlayer player, SpecialNpcHost self) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        boolean canBuy = account.wallet >= bundlePrice;
        return List.of(
                new SpecialNpcOption("bundle",
                        Component.translatable("npc.fast.marisa.option.bundle", StarSilver.format(bundlePrice)),
                        Component.translatable("npc.fast.marisa.hint.bundle", bundleLogs, bundleWool),
                        canBuy),
                new SpecialNpcOption("nextweek",
                        Component.translatable("npc.fast.marisa.option.next_week"),
                        Component.translatable("npc.fast.marisa.hint.next_week", account.businessDay + 7), true),
                new SpecialNpcOption("leave",
                        Component.translatable("npc.fast.option.leave"),
                        Component.translatable("npc.fast.marisa.hint.leave"), true)
        );
    }

    @Override
    public void onChoose(ServerPlayer player, SpecialNpcHost self, String optionId) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        switch (optionId) {
            case "bundle" -> {
                if (!StarSilver.take(player, bundlePrice)) {
                    player.sendSystemMessage(Component.translatable(
                            "message.fast.marisa.not_enough", StarSilver.format(bundlePrice)));
                    return;
                }
                give(player, new ItemStack(Items.OAK_LOG, bundleLogs));
                give(player, new ItemStack(Items.RED_WOOL, bundleWool));
                give(player, new ItemStack(gohei()));
                give(player, new ItemStack(com.main.fast.registry.FastItems.ALTAR_PLACER.get()));
                player.sendSystemMessage(Component.translatable(
                        "message.fast.marisa.bundle_ok", bundleLogs, bundleWool));
            }
            case "nextweek" -> {
                schedule(account, player, account.businessDay + 7);
                self.leave();
            }
            default -> {
                // 送客：不约下次，以后不再排进名单
                schedule(account, player, Integer.MAX_VALUE);
                self.leave();
            }
        }
    }

    /** 约好下次上门的营业日；{@code Integer.MAX_VALUE} 表示不再来。 */
    private static void schedule(PawnshopTradeData.Account account, ServerPlayer player, int day) {
        account.marisaNextDay = day;
        PawnshopTradeData.get(player.server).markDirty();
    }

    /** 博丽御币；女仆模组没加载时返回空（礼包里少这一样，不影响其它东西）。 */
    private static Item gohei() {
        Item item = BuiltInRegistries.ITEM.get(goheiId);
        return item == Items.AIR ? Items.AIR : item;
    }

    /** 发放若干份同种物品，超过一组就拆组，装不下就掉在脚边。 */
    private static void give(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }
}
