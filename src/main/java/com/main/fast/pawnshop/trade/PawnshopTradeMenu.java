package com.main.fast.pawnshop.trade;

import com.main.fast.registry.FastMenus;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 顾客交易界面。
 *
 * <p>上面是顾客的货架（卖家：带来的货；买家：玩家上架区），一页 9 格，多出来的翻页看，
 * 下面 36 格是玩家背包。所有成交都在服务端 {@link #clicked} 里算完，客户端只负责画 ——
 * 货架用原版槽位同步，钱包/预算/批发价用 {@link ContainerData} 同步，不需要额外的交易包。</p>
 *
 * <p><b>翻页只是客户端自己摆</b>：槽位一开就全建好（下标 = 页号 × 9 + 格号），只有当前页那 9 格
 * 摆在货架行上，其余摆到屏幕外；换页时按同一容器、同一格号重建那几个槽位对象。
 * 服务端只认槽位下标，所以换页不用发包；页面高度变化由
 * {@link PawnshopTradeLayout#height(int)} 统一算，两边不会错位。</p>
 *
 * <p>操作：卖家模式下点货架 = 买那一叠；「批发」= 整架货按这位客人的随机折扣全收。
 * 买家模式下把货拖到货架再点「确认卖出」。两种模式都用「送客」结束交易 ——
 * 客人预算花光或货被买光都不会自己走。</p>
 */
public class PawnshopTradeMenu extends AbstractContainerMenu {

    /** 买家上架区：5 页，一次能摆 45 叠。卖家只带 2~5 种货，一页就够。 */
    public static final int buyerShelfSize = PawnshopTradeLayout.slotsPerPage * 5;

    /** 不在当前页的槽位挪到屏幕外：位置是客户端自己摆的，服务端只认下标。 */
    private static final int hiddenSlot = -10000;
    /** 客户端点「送客」时用的伪槽位号，服务端只认这一个值。 */
    public static final int skipSlot = -1000;
    /** 客户端点「确认卖出」时的伪槽位号：服务端把买家货架上的货整批结算。 */
    public static final int sellSlot = -1001;
    /** 客户端点「批发」按钮时的伪槽位号：整架货 67 折全收。 */
    public static final int wholesaleSlot = -1002;
    /** 客户端点「整批买下」时的伪槽位号：清仓客人一次结清整批货。 */
    public static final int liquidationSlot = -1003;

    /** 数据槽下标。 */
    public static final int dataKind = 0;
    public static final int dataBudget = 1;
    public static final int dataWallet = 2;
    public static final int dataBundle = 3;
    public static final int dataWholesale = 4;
    public static final int dataCustomersLeft = 5;
    public static final int dataCategory = 6;
    /** 9 个货架格的单价，紧接着标签下标往后排（按买家上架区的容量留满 45 格）。 */
    public static final int dataPriceBase = 7;
    /** 清仓客人的整批报价；不是清仓客人时为 0。 */
    public static final int dataLiquidationQuote = dataPriceBase + buyerShelfSize;
    /** 清仓客人的身份下标（决定台词）。 */
    public static final int dataLiquidationIdentity = dataLiquidationQuote + 1;
    /** 清仓客人的报价倾向下标（决定台词语气）。 */
    public static final int dataLiquidationMood = dataLiquidationIdentity + 1;
    public static final int dataCount = dataLiquidationMood + 1;

    private final PawnshopTrader trader;
    private final Player owner;
    private final int shelfSlots;
    private final SimpleContainer shelf;
    private final int[] data = new int[dataCount];

    public static PawnshopTradeMenu fromNetwork(int id, Inventory inventory, FriendlyByteBuf buffer) {
        Entity entity = inventory.player.level().getEntity(buffer.readVarInt());
        // 货架格数要和服务端一致：kind / 货架数量都是普通字段，客户端实体上没有，只能随开界面的包带过来
        int kind = buffer.readVarInt();
        int shelfItems = buffer.readVarInt();
        return new PawnshopTradeMenu(id, inventory,
                entity instanceof PawnshopTrader trader ? trader : null, kind, shelfItems);
    }

    public PawnshopTradeMenu(int id, Inventory inventory, PawnshopTrader trader) {
        this(id, inventory, trader, trader == null ? 0 : trader.kind(),
                trader == null ? 0 : trader.shelf().size());
    }

    public PawnshopTradeMenu(int id, Inventory inventory, PawnshopTrader trader, int kind) {
        this(id, inventory, trader, kind, trader == null ? 0 : trader.shelf().size());
    }

    public PawnshopTradeMenu(int id, Inventory inventory, PawnshopTrader trader, int kind, int shelfItems) {
        super(FastMenus.PAWNSHOP_TRADE.get(), id);
        this.trader = trader;
        this.owner = inventory.player;
        // 买家固定 5 页；卖家按实际带货量按整页扩容，超过 9 格才出现翻页
        this.shelfSlots = kind == PawnshopTrader.BUYER
                ? buyerShelfSize : shelfSlotsFor(shelfItems);
        this.shelf = new SimpleContainer(shelfSlots);

        if (trader != null) {
            List<ItemStack> items = trader.shelf();
            for (int i = 0; i < shelfSlots && i < items.size(); i++) {
                shelf.setItem(i, items.get(i));
            }
        }

        // 货架：第一页摆在货架行，其余先挪到屏幕外，等客户端换页时再摆进来。
        for (int i = 0; i < shelfSlots; i++) {
            int page = i / PawnshopTradeLayout.slotsPerPage;
            int column = i % PawnshopTradeLayout.slotsPerPage;
            int x = page == 0
                    ? PawnshopTradeLayout.slotStartX + column * PawnshopTradeLayout.slotSize
                    : hiddenSlot;
            addSlot(shelfSlot(i, x, page == 0 ? PawnshopTradeLayout.shelfY : hiddenSlot));
        }

        // 玩家背包 3 行 + 快捷栏
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9,
                        PawnshopTradeLayout.slotStartX + col * PawnshopTradeLayout.slotSize,
                        PawnshopTradeLayout.bagY(pageCount()) + row * PawnshopTradeLayout.slotSize));
            }
        }
        for (int i = 0; i < 9; i++) {
            addSlot(new Slot(inventory, i,
                    PawnshopTradeLayout.slotStartX + i * PawnshopTradeLayout.slotSize,
                    PawnshopTradeLayout.hotbarY(pageCount())));
        }

        addDataSlots(new ContainerData() {
            @Override
            public int get(int index) {
                return index >= 0 && index < data.length ? data[index] : 0;
            }

            @Override
            public void set(int index, int value) {
                if (index >= 0 && index < data.length) {
                    data[index] = value;
                }
            }

            @Override
            public int getCount() {
                return data.length;
            }
        });

        refreshData();
    }

    public PawnshopTrader trader() {
        return trader;
    }

    /** 货架总格数：卖家按带货量按页扩容，买家五页。 */
    public int shelfSlots() {
        return shelfSlots;
    }

    /** 卖家货架格数：至少一页，超过一页时按 9 的倍数扩。 */
    private static int shelfSlotsFor(int shelfItems) {
        int pages = Math.max(1,
                (Math.max(shelfItems, 0) + PawnshopTradeLayout.slotsPerPage - 1)
                        / PawnshopTradeLayout.slotsPerPage);
        return pages * PawnshopTradeLayout.slotsPerPage;
    }

    /** 货架页数：一页 9 格。 */
    public int pageCount() {
        return Math.max(1,
                (shelfSlots + PawnshopTradeLayout.slotsPerPage - 1) / PawnshopTradeLayout.slotsPerPage);
    }

    /**
     * 货架上实际有内容的页数（至少 1）。
     *
     * <p>买家上架区固定留 5 页，但只有真的摆到第 10 格以后才存在第二页；
     * 没有下一页时界面不显示翻页键，滚轮也不响应。</p>
     */
    public int usedPages() {
        int last = -1;
        for (int i = 0; i < shelf.getContainerSize(); i++) {
            if (!shelf.getItem(i).isEmpty()) {
                last = i;
            }
        }
        return last < 0 ? 1 : last / PawnshopTradeLayout.slotsPerPage + 1;
    }

    /**
     * 客户端换页：把这一页的 9 格摆回货架行，其余挪到屏幕外。
     *
     * <p>1.20.1 的 {@code Slot#x/y} 是 {@code final}，坐标改不了，只能按同一个容器、同一个格号
     * 重建槽位对象再塞回 {@link #slots}。这只动客户端自己那份 —— 服务端点击只认槽位下标，
     * 所以换页不用发包；面板高度由 {@link PawnshopTradeLayout#height(int)} 按页数算，两边对得上。</p>
     */
    public void showShelfPage(int page) {
        int base = Math.floorMod(page, pageCount()) * PawnshopTradeLayout.slotsPerPage;
        for (int i = 0; i < shelfSlots; i++) {
            int column = i - base;
            boolean visible = column >= 0 && column < PawnshopTradeLayout.slotsPerPage;
            int x = visible
                    ? PawnshopTradeLayout.slotStartX + column * PawnshopTradeLayout.slotSize
                    : hiddenSlot;
            Slot slot = shelfSlot(i, x, visible ? PawnshopTradeLayout.shelfY : hiddenSlot);
            // 直接 set 回列表不会经过 addSlot，菜单下标要自己补上（点击/快捷移动都靠它）
            slot.index = i;
            slots.set(i, slot);
        }
    }

    /** 货架格：卖家模式只读（顾客的货）；买家模式是玩家自己的上架区，可放可拿。 */
    private Slot shelfSlot(int index, int x, int y) {
        return new Slot(shelf, index, x, y) {
            @Override
            public boolean mayPickup(Player player) {
                // 卖家模式下点击货架会被 clicked 拦成「购买」，这里放开不影响；
                // 买家模式必须放开，否则玩家没法把货拖上架。
                return trader != null;
            }

            @Override
            public boolean mayPlace(ItemStack stack) {
                return trader != null;
            }
        };
    }

    public int kind() {
        return data[dataKind];
    }

    public int budget() {
        return data[dataBudget];
    }

    public int wallet() {
        return data[dataWallet];
    }

    public int bundlePrice() {
        return data[dataBundle];
    }

    public int wholesalePrice() {
        return data[dataWholesale];
    }

    public int customersLeft() {
        return data[dataCustomersLeft];
    }

    /** 第 index 个货架格的单价；不在范围内返回 0。 */
    public int unitPrice(int index) {
        return index >= 0 && index < buyerShelfSize ? data[dataPriceBase + index] : 0;
    }

    /** 买家收的店铺标签；卖家返回空串。 */
    /** 买家收的品类（{@code 食物} / {@code 材料}）。 */
    public String category() {
        java.util.List<String> groups = PawnshopCategories.synced();
        int index = data[dataCategory];
        return index >= 0 && index < groups.size() ? groups.get(index) : "";
    }

    /** 清仓客人的整批报价；不是清仓客人返回 0。 */
    public int liquidationQuote() {
        return data[dataLiquidationQuote];
    }

    /** 清仓客人的身份下标（对话用）。 */
    public int liquidationIdentity() {
        return data[dataLiquidationIdentity];
    }

    /** 清仓客人的报价倾向下标（对话用）。 */
    public int liquidationMood() {
        return data[dataLiquidationMood];
    }

    // ------------------------------------------------------------------
    // 成交
    // ------------------------------------------------------------------

    @Override
    public void clicked(int slotIndex, int button, ClickType type, Player player) {
        if (player instanceof ServerPlayer serverPlayer && trader != null) {
            // 「送客」：只送客，不召唤 —— 下一位要玩家自己按接客铃才会进门
            if (slotIndex == skipSlot) {
                trader.leave();
                serverPlayer.closeContainer();
                serverPlayer.sendSystemMessage(Component.translatable("message.fast.pawnshop.trade.skip_sent"));
                return;
            }
            // 「确认卖出」：结算买家货架上的货
            if (slotIndex == sellSlot) {
                sellShelf(serverPlayer);
                return;
            }
            // 清仓客人：只认「整批买下」，批发价 / 单件购买 / 货架格一律不认
            if (trader.kind() == PawnshopTrader.LIQUIDATION) {
                if (slotIndex == liquidationSlot) {
                    buyLiquidation(serverPlayer);
                }
                // 货架格和伪槽位到此为止；背包格照常交给原版（玩家还要整理背包）
                if (slotIndex < shelfSlots) {
                    return;
                }
            }
            // 「批发」按钮：整架货按批发价全收
            if (slotIndex == wholesaleSlot) {
                buyAll(serverPlayer);
                return;
            }
            // 卖家货架只认普通左右键；Shift 左键不接（要批发请用「批发」按钮）
            if (trader.kind() == PawnshopTrader.SELLER && slotIndex >= 0 && slotIndex < shelfSlots) {
                if (type != ClickType.PICKUP) {
                    return;
                }
                buy(serverPlayer, slotIndex);
                return;
            }
        }
        // 买家模式：货架与背包之间的拖拽交给原版
        super.clicked(slotIndex, button, type, player);
    }

    /** 整架货按批发价全收（「批发」按钮）。 */
    private void buyAll(ServerPlayer player) {
        int price = trader.wholesalePrice();
        if (price <= 0) {
            return;
        }
        if (!StarSilver.take(player, price)) {
            player.sendSystemMessage(Component.translatable(
                    "message.fast.pawnshop.trade.wholesale_no_money", StarSilver.format(price)));
            return;
        }
        for (ItemStack stack : trader.shelf()) {
            if (!stack.isEmpty()) {
                give(player, stack.copy());
            }
        }
        trader.setStock(List.of());
        PawnshopLedger.record(player, price, null);
        syncShelf();
        // 货架空了也不送客 —— 由玩家点「送客」决定什么时候走
    }

    /**
     * 清仓客人：整批一次结清。
     *
     * <p>流程固定为「查锁 → 抢锁 → 扣款（失败解锁） → 发货」，全在服务端主线程里跑，
     * 两位玩家同时点也只有一个能成：第二个人读到的已经是 {@code claimed=true}。</p>
     *
     * <p>扣款走队伍账户（{@link StarSilver}），报价是生成时定死的整数 —— 既不会按当前价格
     * 重算，也不会因为界面重开而变化。</p>
     */
    private void buyLiquidation(ServerPlayer player) {
        LiquidationState state = trader.liquidation();
        if (state.claimed()) {
            // 别人已经买走了：顺手把这个窗口的货架也清掉，别留着幽灵货
            syncShelf();
            player.sendSystemMessage(Component.translatable(
                    "message.fast.pawnshop.liquidation.gone"));
            return;
        }
        List<ItemStack> batch = trader.shelf();
        int quote = state.quote();
        if (batch.isEmpty() || quote <= 0) {
            return;
        }
        if (!batch.stream().anyMatch(stack -> !stack.isEmpty())) {
            return;
        }

        // 先抢锁：抢不到就不会走到扣款那一步
        state.setClaimed(true);
        if (!StarSilver.take(player, quote)) {
            state.setClaimed(false);
            player.sendSystemMessage(Component.translatable(
                    "message.fast.pawnshop.trade.buy_no_money", StarSilver.format(quote)));
            return;
        }

        trader.setStock(List.of());
        for (ItemStack stack : batch) {
            if (!stack.isEmpty()) {
                give(player, stack.copy());
            }
        }
        PawnshopLedger.record(player, quote, null);
        syncShelf();
        player.sendSystemMessage(Component.translatable(
                "message.fast.pawnshop.liquidation.bought", StarSilver.format(quote)));
        // 买完也不送客 —— 什么时候走由玩家点「送客」决定
    }

    /** 买这一格的一叠，按原价。 */
    private void buy(ServerPlayer player, int index) {
        List<ItemStack> stock = trader.shelf();
        if (index < 0 || index >= stock.size()) {
            return;
        }
        ItemStack goods = stock.get(index);
        if (goods.isEmpty()) {
            return;
        }
        int price = com.main.fast.pawnshop.pricing.PawnshopPricing.stackPrice(
                player, trader, goods, com.main.fast.pawnshop.pricing.PriceSide.BUY);
        if (price <= 0) {
            return;
        }
        if (!StarSilver.take(player, price)) {
            player.sendSystemMessage(Component.translatable(
                    "message.fast.pawnshop.trade.buy_no_money", StarSilver.format(price)));
            return;
        }
        give(player, goods.copy());
        stock.set(index, ItemStack.EMPTY);
        trader.setStock(stock);
        PawnshopLedger.record(player, price, goods);
        syncShelf();
    }

    /** 买家模式：把货架上玩家自己放的货按标签和预算整批卖掉。 */
    private void sellShelf(ServerPlayer player) {
        if (trader == null || trader.kind() != PawnshopTrader.BUYER) {
            return;
        }
        String group = trader.category();
        if (group.isEmpty()) {
            player.sendSystemMessage(Component.translatable("message.fast.pawnshop.trade.no_category"));
            return;
        }

        // 收购商（友商）不设预算：负数字段 = 无限收
        boolean unlimited = trader.budget() < 0;
        int budget = unlimited ? Integer.MAX_VALUE : Math.max(0, trader.budget());
        int sold = 0;
        int earnedTotal = 0;

        for (int i = 0; i < shelfSlots; i++) {
            ItemStack stack = shelf.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (!PawnshopCategories.inGroup(player.level(), group, stack)) {
                player.sendSystemMessage(Component.translatable(
                        "message.fast.pawnshop.trade.not_in_group",
                        stack.getHoverName(), PawnshopCategories.display(group)));
                continue;
            }
            int unit = com.main.fast.pawnshop.pricing.PawnshopPricing.unitPrice(
                    player, trader, stack, com.main.fast.pawnshop.pricing.PriceSide.SELL);
            if (unit <= 0) {
                player.sendSystemMessage(Component.translatable(
                        "message.fast.pawnshop.trade.no_price", stack.getHoverName()));
                continue;
            }
            int affordable = unlimited ? stack.getCount() : budget / unit;
            if (affordable <= 0) {
                player.sendSystemMessage(Component.translatable(
                        "message.fast.pawnshop.trade.budget_short", stack.getHoverName()));
                break;
            }
            int count = Math.min(stack.getCount(), affordable);
            int earned = unit * count;
            ItemStack soldStack = stack.copyWithCount(count);

            stack.shrink(count);
            shelf.setItem(i, stack.isEmpty() ? ItemStack.EMPTY : stack);

            if (!unlimited) {
                budget -= earned;
            }
            sold += count;
            earnedTotal += earned;
            StarSilver.add(player, earned);
            PawnshopLedger.record(player, earned, soldStack);
        }

        trader.setBudget(unlimited ? -1 : Math.max(0, budget));
        refreshData();
        broadcastChanges();

        if (sold > 0) {
            player.sendSystemMessage(Component.translatable(
                    "message.fast.pawnshop.trade.sold", sold, StarSilver.format(earnedTotal)));
        } else {
            player.sendSystemMessage(Component.translatable("message.fast.pawnshop.trade.nothing"));
        }
        // 预算花光也不送客 —— 玩家点「送客」才走
    }

    /** 关界面时把买家货架上没卖掉的货退回背包，别让物品卡在容器里丢掉。 */
    @Override
    public void removed(Player player) {
        super.removed(player);
        if (trader == null || trader.kind() != PawnshopTrader.BUYER) {
            return;
        }
        if (player.level().isClientSide) {
            return;
        }
        for (int i = 0; i < shelfSlots; i++) {
            ItemStack stack = shelf.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            shelf.setItem(i, ItemStack.EMPTY);
            if (!player.getInventory().add(stack)) {
                player.drop(stack, false);
            }
        }
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    private void syncShelf() {
        List<ItemStack> items = trader.shelf();
        for (int i = 0; i < shelfSlots; i++) {
            shelf.setItem(i, i < items.size() ? items.get(i) : ItemStack.EMPTY);
        }
        broadcastChanges();
    }

    private void refreshData() {
        if (trader == null) {
            return;
        }
        // 清仓客人：市值 / 批发价 / 单价一律不同步，界面上只剩一个整批报价
        boolean liquidation = trader.kind() == PawnshopTrader.LIQUIDATION;
        data[dataKind] = trader.kind();
        data[dataBudget] = trader.budget();
        data[dataWallet] = owner instanceof ServerPlayer serverPlayer ? StarSilver.wallet(serverPlayer) : 0;
        data[dataBundle] = liquidation ? 0 : trader.bundlePrice();
        data[dataWholesale] = liquidation ? 0 : trader.wholesalePrice();
        data[dataCustomersLeft] = owner instanceof ServerPlayer serverPlayer
                ? PawnshopLedger.customersLeft(serverPlayer) : 0;
        data[dataCategory] = PawnshopCategories.synced().indexOf(trader.category());
        data[dataLiquidationQuote] = liquidation ? trader.liquidationQuote() : 0;
        data[dataLiquidationIdentity] = liquidation ? trader.liquidation().identityIndex() : 0;
        data[dataLiquidationMood] = liquidation ? trader.liquidation().moodIndex() : 0;
        // 价表按买家上架区的最大容量留满，客户端/服务端的 dataCount 才固定不变
        boolean buyerMode = trader.kind() == PawnshopTrader.BUYER;
        List<ItemStack> stock = buyerMode ? List.of() : trader.shelf();
        for (int i = 0; i < buyerShelfSize; i++) {
            ItemStack stack = buyerMode
                    ? shelf.getItem(i)
                    : (i < stock.size() ? stock.get(i) : ItemStack.EMPTY);
            data[dataPriceBase + i] = liquidation ? 0
                    : com.main.fast.pawnshop.pricing.PawnshopPricing.unitPrice(
                            owner, trader, stack,
                            trader.kind() == PawnshopTrader.BUYER
                                    ? com.main.fast.pawnshop.pricing.PriceSide.SELL
                                    : com.main.fast.pawnshop.pricing.PriceSide.BUY);
        }
    }

    @Override
    public void broadcastChanges() {
        refreshData();
        super.broadcastChanges();
    }

    @Override
    public boolean stillValid(Player player) {
        return trader == null || (trader.entity().isAlive() && trader.entity().distanceTo(player) <= 10.0F);
    }

    /**
     * Shift 左键：买家模式下就是原版容器的搬运 —— 背包 ↔ 上架区两端互移。
     *
     * <p>卖家货架的 Shift 左键在 {@link #clicked} 里就被拦成「买下这一叠」，
     * 走不到这里；其余情况保持禁用，避免把顾客的货直接扒进背包。</p>
     */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (trader == null || trader.kind() != PawnshopTrader.BUYER) {
            return ItemStack.EMPTY;
        }
        if (index < 0 || index >= slots.size()) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }

        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        boolean moved = index < shelfSlots
                ? moveItemStackTo(stack, shelfSlots, slots.size(), true)  // 上架区 → 背包
                : moveItemStackTo(stack, 0, shelfSlots, false);           // 背包 → 上架区
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }
}
