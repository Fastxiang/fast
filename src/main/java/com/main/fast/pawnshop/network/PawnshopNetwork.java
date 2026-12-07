package com.main.fast.pawnshop.network;

import com.main.fast.pawnshop.trade.PawnshopPrices;
import com.main.fast.pawnshop.trade.PawnshopCategories;
import com.main.fast.pawnshop.trade.network.PacketSyncPawnshopPrices;
import com.main.fast.pawnshop.trade.network.PacketSyncPawnshopCategories;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 当铺街自己的网络通道（与商店的 {@code fast:main} 分开，避免版本号互相牵连）。
 */
public final class PawnshopNetwork {

    private static final String version = "1";

    public static final SimpleChannel channel = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("fast", "pawnshop"),
            () -> version,
            version::equals,
            version::equals
    );

    private static int id = 0;

    public static void init() {
        channel.registerMessage(
                id++,
                PacketPawnshopSlot.class,
                PacketPawnshopSlot::encode,
                PacketPawnshopSlot::decode,
                PacketPawnshopSlot::handle
        );
        channel.registerMessage(
                id++,
                PacketSyncPawnshopPrices.class,
                PacketSyncPawnshopPrices::encode,
                PacketSyncPawnshopPrices::decode,
                PacketSyncPawnshopPrices::handle
        );
        channel.registerMessage(
                id++,
                PacketSyncPawnshopCategories.class,
                PacketSyncPawnshopCategories::encode,
                PacketSyncPawnshopCategories::decode,
                PacketSyncPawnshopCategories::handle
        );
        channel.registerMessage(
                id++,
                PacketOpenShopPicker.class,
                PacketOpenShopPicker::encode,
                PacketOpenShopPicker::decode,
                PacketOpenShopPicker::handle
        );
        channel.registerMessage(
                id++,
                PacketChooseShopStyle.class,
                PacketChooseShopStyle::encode,
                PacketChooseShopStyle::decode,
                PacketChooseShopStyle::handle
        );
        channel.registerMessage(
                id++,
                PacketOpenProfessionPicker.class,
                PacketOpenProfessionPicker::encode,
                PacketOpenProfessionPicker::decode,
                PacketOpenProfessionPicker::handle
        );
        channel.registerMessage(
                id++,
                PacketChooseProfession.class,
                PacketChooseProfession::encode,
                PacketChooseProfession::decode,
                PacketChooseProfession::handle
        );
        channel.registerMessage(
                id++,
                PacketCookingRefresh.class,
                PacketCookingRefresh::encode,
                PacketCookingRefresh::decode,
                PacketCookingRefresh::handle
        );
        channel.registerMessage(
                id++,
                PacketOpenSpecialNpc.class,
                PacketOpenSpecialNpc::encode,
                PacketOpenSpecialNpc::decode,
                PacketOpenSpecialNpc::handle
        );
        channel.registerMessage(
                id++,
                PacketSpecialNpcChoice.class,
                PacketSpecialNpcChoice::encode,
                PacketSpecialNpcChoice::decode,
                PacketSpecialNpcChoice::handle
        );
        channel.registerMessage(
                id++,
                PacketAltarAction.class,
                PacketAltarAction::encode,
                PacketAltarAction::decode,
                PacketAltarAction::handle
        );
        channel.registerMessage(
                id++,
                PacketAltarPreview.class,
                PacketAltarPreview::encode,
                PacketAltarPreview::decode,
                PacketAltarPreview::handle
        );
        channel.registerMessage(
                id++,
                PacketOpenSaisen.class,
                PacketOpenSaisen::encode,
                PacketOpenSaisen::decode,
                PacketOpenSaisen::handle
        );
        channel.registerMessage(
                id++,
                PacketBuySaisen.class,
                PacketBuySaisen::encode,
                PacketBuySaisen::decode,
                PacketBuySaisen::handle
        );
        channel.registerMessage(
                id++,
                PacketSyncWorksite.class,
                PacketSyncWorksite::encode,
                PacketSyncWorksite::decode,
                PacketSyncWorksite::handle
        );
    }

    /** 把整张价表推给玩家（进当铺 / 在当铺里重连时）。 */
    public static void sendPrices(ServerPlayer player) {
        channel.send(PacketDistributor.PLAYER.with(() -> player),
                new PacketSyncPawnshopPrices(PawnshopPrices.snapshot()));
    }

    /** 把每件货的店铺标签推给玩家（tooltip 要和服务端判定一致）。 */
    public static void sendTags(ServerPlayer player) {
        channel.send(PacketDistributor.PLAYER.with(() -> player),
                new PacketSyncPawnshopCategories(PawnshopCategories.snapshot(player.level())));
    }

    /** 让客户端弹出「选择店铺样式」界面（店铺契约）。 */
    public static void sendOpenPicker(ServerPlayer player) {
        channel.send(PacketDistributor.PLAYER.with(() -> player), new PacketOpenShopPicker());
    }

    /** 让客户端弹出「选择营生」界面（营生牌）。 */
    public static void sendOpenProfessionPicker(ServerPlayer player) {
        channel.send(PacketDistributor.PLAYER.with(() -> player), new PacketOpenProfessionPicker());
    }

    public static void sendSlot(ServerPlayer player, int slot) {
        channel.send(PacketDistributor.PLAYER.with(() -> player), new PacketPawnshopSlot(slot));
    }

    /** 显示 / 收起祭坛结构预览（{@code clear = true} 表示收起）。 */
    public static void sendAltarPreview(ServerPlayer player, boolean clear,
                                        java.util.List<PacketAltarPreview.Group> groups,
                                        String message) {
        channel.send(PacketDistributor.PLAYER.with(() -> player),
                new PacketAltarPreview(clear, groups, message));
    }

    /** 打开 / 刷新灵梦的赛钱箱界面（项目状态由服务端现算）。 */
    public static void sendSaisen(ServerPlayer player) {
        com.main.fast.pawnshop.trade.PawnshopTradeData.Account account =
                com.main.fast.pawnshop.trade.StarSilver.account(player);
        channel.send(PacketDistributor.PLAYER.with(() -> player),
                new PacketOpenSaisen(com.main.fast.pawnshop.saisen.SaisenProjects.entries(account),
                        account.wallet, ""));
    }

    /**
     * 把自己队伍的工场格子推给客户端（进维度 / 开辟 / 扩建时）。
     *
     * <p>客户端只拿得到自己那份，挖掘判定靠它；权限的真正结论仍在服务端。</p>
     */
    public static void sendWorksite(ServerPlayer player) {
        com.main.fast.pawnshop.worksite.Worksite worksite =
                com.main.fast.pawnshop.worksite.WorksiteSavedData.get(player.server)
                        .worksite(com.main.fast.pawnshop.trade.PawnshopTeams.teamId(player));
        long[] cells = worksite == null ? new long[0]
                : worksite.cells().stream().mapToLong(Long::longValue).toArray();
        channel.send(PacketDistributor.PLAYER.with(() -> player), new PacketSyncWorksite(cells));
    }

    private PawnshopNetwork() {
    }
}
