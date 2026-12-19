package com.main.fast.maid.cook;

import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.IChatBubbleData;
import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.implement.TextChatBubbleData;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.google.common.collect.ImmutableMap;
import com.main.fast.pawnshop.item.OilJarItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 厨师女仆的干活行为：守着炒锅，倒油 → 投料 → 翻炒 → 装盘。
 *
 * <p>所有跟锅的交互都走森罗官方的 {@code IPot}（见 {@link CookeryBridge}），顺序和玩家手动做菜一致：
 * 锅上没油先倒油，油有了按菜谱一样一样投料，料齐了铲一下开炒，炒的过程中继续翻
 * （{@code stir_fry_count} 翻不够会变「可疑炒菜」），炒好了拿碗/锅铲出锅。</p>
 *
 * <p>缺东西时走女仆自带的气泡接口开口说话，而不是自己发聊天栏消息 —— 玩家离得近才看得到，
 * 和女仆其余自言自语（「两手都满了」）是同一套表现。</p>
 */
public class CookBehavior extends Behavior<EntityMaid> {

    /** 站到离锅多近就动手（炒锅判定半径 2 格，留一点余量）。 */
    private static final double REACH = 2.6D;
    private static final float SPEED = 0.55F;
    /** 两次操作之间的间隔，看起来像真的在一勺一勺下料。 */
    private static final int ACTION_INTERVAL = 10;
    /** 找锅的横向/纵向范围。 */
    private static final int SEARCH_RADIUS = 6;
    private static final int SEARCH_HEIGHT = 4;
    /** 找锅的冷却；找不到锅时别每 tick 扫一遍方块。 */
    private static final int SEARCH_INTERVAL = 20;
    /** 同一条抱怨至少隔这么久才再说一次。 */
    private static final int BUBBLE_INTERVAL = 160;

    private static final String KEY_NO_POT = "chat_bubble.fast.cook.no_pot";
    private static final String KEY_NO_HEAT = "chat_bubble.fast.cook.no_heat";
    private static final String KEY_NO_OIL = "chat_bubble.fast.cook.no_oil";
    private static final String KEY_NO_CARRIER = "chat_bubble.fast.cook.no_carrier";
    private static final String KEY_MISSING = "chat_bubble.fast.cook.missing";
    private static final String KEY_DONE = "chat_bubble.fast.cook.done";

    private BlockPos potPos;
    private int searchCooldown;
    private int actionCooldown;
    private long nextBubbleTick = -1L;

    private ItemStack cachedBook = ItemStack.EMPTY;
    private CookRecipe cachedRecipe;

    public CookBehavior() {
        super(ImmutableMap.of(
                MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED,
                MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED
        ), Integer.MAX_VALUE);
    }

    // ---------------- 行为生命周期 ----------------

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, EntityMaid maid) {
        if (maid.isMaidInSittingPose() || maid.isPassenger() || this.inCombat(maid)) {
            return false;
        }
        if (this.recipeOf(level, maid) == null) {
            this.potPos = null;
            return false;
        }
        if (this.searchCooldown > 0) {
            this.searchCooldown--;
            return this.potPos != null && this.pot(level) != null;
        }
        this.searchCooldown = SEARCH_INTERVAL;
        if (this.potPos != null && this.pot(level) != null) {
            return true;
        }
        this.potPos = this.findPot(level, maid);
        if (this.potPos == null) {
            this.say(level, maid, KEY_NO_POT);
            return false;
        }
        return true;
    }

    @Override
    protected void start(ServerLevel level, EntityMaid maid, long gameTime) {
        this.actionCooldown = 0;
    }

    @Override
    protected boolean canStillUse(ServerLevel level, EntityMaid maid, long gameTime) {
        if (maid.isMaidInSittingPose() || maid.isPassenger()) {
            return false;
        }
        if (this.recipeOf(level, maid) == null || this.potPos == null) {
            return false;
        }
        // 打架优先：被打了先让战斗行为接管，打完再回来做菜
        if (this.inCombat(maid)) {
            return false;
        }
        if (this.pot(level) == null) {
            this.potPos = null;
            return false;
        }
        return true;
    }

    @Override
    protected void tick(ServerLevel level, EntityMaid maid, long gameTime) {
        CookeryBridge.Pot pot = this.pot(level);
        if (pot == null) {
            this.potPos = null;
            return;
        }
        Vec3 center = Vec3.atCenterOf(this.potPos);
        if (maid.distanceToSqr(center) > REACH * REACH) {
            maid.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(this.potPos, SPEED, 1));
            maid.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new BlockPosTracker(this.potPos));
            return;
        }
        maid.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        maid.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new BlockPosTracker(this.potPos));

        if (this.actionCooldown > 0) {
            this.actionCooldown--;
            return;
        }
        this.actionCooldown = ACTION_INTERVAL;
        this.step(level, maid, pot);
    }

    // ---------------- 一步一步做 ----------------

    private void step(ServerLevel level, EntityMaid maid, CookeryBridge.Pot pot) {
        CookRecipe recipe = this.recipeOf(level, maid);
        if (recipe == null) {
            return;
        }
        int status = pot.status();
        if (status == CookeryBridge.FINISHED || status == CookeryBridge.BURNT) {
            this.takeOut(level, maid, pot, recipe);
            return;
        }
        if (status == CookeryBridge.COOKING) {
            this.stir(level, maid, pot);
            return;
        }

        // status == PUT_INGREDIENT
        if (!pot.hasHeatSource(level)) {
            this.say(level, maid, KEY_NO_HEAT);
            return;
        }
        BlockState state = level.getBlockState(this.potPos);
        BooleanProperty hasOil = CookeryBridge.hasOilProperty(state);
        if (hasOil == null) {
            this.potPos = null;
            return;
        }

        List<ItemStack> inPot = pot.inputs();
        List<ItemStack> remaining = recipe.remaining(inPot);
        // 先把料和载具验一遍再倒油：不然油倒进去了才发现没料，白白浪费一锅油
        List<ItemStack> lacking = new ArrayList<>();
        for (ItemStack need : remaining) {
            if (!this.hasInInv(maid, need)) {
                lacking.add(need);
            }
        }
        if (inPot.isEmpty() && recipe.needsCarrier() && !this.hasCarrier(maid, recipe)) {
            lacking.add(this.carrierSample(recipe));
        }
        if (!lacking.isEmpty()) {
            this.sayMissing(level, maid, lacking);
            return;
        }

        if (!state.getValue(hasOil)) {
            this.placeOil(level, maid, pot);
            return;
        }
        if (remaining.isEmpty()) {
            // 料齐了：铲一下开炒
            this.stir(level, maid, pot);
            return;
        }
        this.addIngredient(level, maid, pot, remaining.get(0));
    }

    /** 倒油：先找油脂标签的物品，没有再找当铺那条「一罐油脂」。 */
    private void placeOil(ServerLevel level, EntityMaid maid, CookeryBridge.Pot pot) {
        int slot = this.findSlot(maid, stack -> stack.is(CookeryBridge.OIL));
        if (slot < 0) {
            slot = this.findSlot(maid, stack -> stack.getItem() instanceof OilJarItem);
        }
        if (slot < 0) {
            this.say(level, maid, KEY_NO_OIL);
            return;
        }
        IItemHandler inv = maid.getAvailableInv(false);
        ItemStack oil = inv.extractItem(slot, 1, false);
        if (oil.isEmpty()) {
            this.say(level, maid, KEY_NO_OIL);
            return;
        }
        boolean placed = pot.placeOil(level, maid, oil);
        if (!placed) {
            this.say(level, maid, KEY_NO_OIL);
            this.backToInv(maid, oil);
            return;
        }
        // 油脂物品被扣掉一份就空了；一罐油脂是扣耐久，没碎就把罐子还回去
        if (!oil.isEmpty() && !(oil.isDamageableItem() && oil.getDamageValue() >= oil.getMaxDamage())) {
            this.backToInv(maid, oil);
        }
    }

    /** 投一样料。容器（桶、瓶）会被森罗退回手上，所以先把主手腾空再接。 */
    private void addIngredient(ServerLevel level, EntityMaid maid, CookeryBridge.Pot pot, ItemStack need) {
        int slot = this.findSlot(maid, stack -> stack.is(need.getItem()));
        if (slot < 0) {
            return;
        }
        IItemHandler inv = maid.getAvailableInv(false);
        ItemStack one = inv.extractItem(slot, 1, false);
        if (one.isEmpty()) {
            return;
        }
        this.withFreeHand(maid, () -> pot.addIngredient(level, maid, one));
        if (!one.isEmpty()) {
            // 没投进去（锅已经被别人占住之类），原样还给她
            this.backToInv(maid, one);
            return;
        }
        maid.swing(InteractionHand.MAIN_HAND);
    }

    /**
     * 翻炒：锅里和「下料后开炒」用的是同一个接口。
     *
     * <p>有她自己的锅铲就用她的（不消耗），没有就借一把空的 —— {@code onShovelHit} 只认「手里有铲子」
     * 这个动作，接口层不校验持有物。</p>
     */
    private void stir(ServerLevel level, EntityMaid maid, CookeryBridge.Pot pot) {
        ItemStack shovel = this.shovelOf(maid);
        if (shovel.isEmpty()) {
            return;
        }
        pot.shovelHit(level, maid, shovel);
        maid.swing(InteractionHand.MAIN_HAND);
    }

    /** 她自己的锅铲；没有就借一把空的（不消耗、不入包）。 */
    private ItemStack shovelOf(EntityMaid maid) {
        ItemStack own = this.findInInv(maid, stack -> stack.is(CookeryBridge.KITCHEN_SHOVEL));
        return own.isEmpty() ? CookeryBridge.virtualShovel() : own;
    }

    /**
     * 出锅：要碗的菜端着碗取，不要碗的用锅铲直接铲出来。
     *
     * <p>「不要碗」这条路玩家是靠 {@code KitchenShovelItem#onItemUseFirst} 蹲下 + 锅铲走的，
     * 女仆复现不了蹲下这一步，所以这里直接调 {@code IPot#takeOutProduct}，
     * 手里有没有真锅铲都行（没有就借一把空的）。碗是实打实要消耗的，缺了必须说。</p>
     */
    private void takeOut(ServerLevel level, EntityMaid maid, CookeryBridge.Pot pot, CookRecipe recipe) {
        ItemStack held;
        if (recipe.needsCarrier()) {
            int count = Math.max(1, recipe.output().getCount());
            held = this.findInInv(maid, recipe.carrier()::test);
            if (held.isEmpty() || held.getCount() < count) {
                this.say(level, maid, KEY_NO_CARRIER, this.carrierName(recipe.carrier()));
                return;
            }
        } else {
            // 锅铲不当消耗品，给个副本就够
            ItemStack shovel = this.shovelOf(maid);
            held = shovel.isEmpty() ? ItemStack.EMPTY : shovel.copy();
            if (held.isEmpty()) {
                return;
            }
        }
        boolean ok = this.withFreeHand(maid, () -> pot.takeOutProduct(level, maid, held));
        if (ok) {
            this.say(level, maid, KEY_DONE, recipe.output().getHoverName());
        }
    }

    // ---------------- 找锅 / 背包 ----------------

    private BlockPos findPot(ServerLevel level, EntityMaid maid) {
        BlockPos origin = maid.blockPosition();
        BlockPos from = origin.offset(-SEARCH_RADIUS, -SEARCH_HEIGHT, -SEARCH_RADIUS);
        BlockPos to = origin.offset(SEARCH_RADIUS, SEARCH_HEIGHT, SEARCH_RADIUS);
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
            if (!this.isPotBlock(level.getBlockState(pos))) {
                continue;
            }
            CookeryBridge.Pot pot = CookeryBridge.pot(level.getBlockEntity(pos));
            if (pot == null || !pot.hasHeatSource(level)) {
                continue;
            }
            double distance = maid.distanceToSqr(Vec3.atCenterOf(pos));
            if (distance < bestDistance) {
                bestDistance = distance;
                best = pos.immutable();
            }
        }
        return best;
    }

    private boolean isPotBlock(BlockState state) {
        ResourceLocation key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return key != null && CookeryBridge.MODID.equals(key.getNamespace()) && "pot".equals(key.getPath());
    }

    private CookeryBridge.Pot pot(ServerLevel level) {
        if (this.potPos == null) {
            return null;
        }
        BlockEntity entity = level.getBlockEntity(this.potPos);
        return CookeryBridge.pot(entity);
    }

    private CookRecipe recipeOf(ServerLevel level, EntityMaid maid) {
        ItemStack book = maid.getTaskInv().getStackInSlot(0);
        if (!ItemStack.isSameItemSameTags(book, this.cachedBook)) {
            this.cachedBook = book.copy();
            this.cachedRecipe = CookRecipe.read(level, book);
        }
        return this.cachedRecipe;
    }

    private int findSlot(EntityMaid maid, Predicate<ItemStack> filter) {
        IItemHandler handler = maid.getAvailableInv(false);
        for (int i = 0; i < handler.getSlots(); i++) {
            ItemStack stack = handler.getStackInSlot(i);
            if (!stack.isEmpty() && filter.test(stack)) {
                return i;
            }
        }
        return -1;
    }

    private ItemStack findInInv(EntityMaid maid, Predicate<ItemStack> filter) {
        int slot = this.findSlot(maid, filter);
        return slot < 0 ? ItemStack.EMPTY : maid.getAvailableInv(false).getStackInSlot(slot);
    }

    private boolean hasInInv(EntityMaid maid, ItemStack need) {
        IItemHandler handler = maid.getAvailableInv(false);
        int count = 0;
        for (int i = 0; i < handler.getSlots(); i++) {
            ItemStack stack = handler.getStackInSlot(i);
            if (!stack.isEmpty() && stack.is(need.getItem())) {
                count += stack.getCount();
            }
        }
        return count >= Math.max(1, need.getCount());
    }

    private boolean hasCarrier(EntityMaid maid, CookRecipe recipe) {
        ItemStack carrier = this.findInInv(maid, recipe.carrier()::test);
        return !carrier.isEmpty() && carrier.getCount() >= Math.max(1, recipe.output().getCount());
    }

    private ItemStack carrierSample(CookRecipe recipe) {
        ItemStack[] items = recipe.carrier().getItems();
        return items.length == 0 ? ItemStack.EMPTY : items[0].copyWithCount(Math.max(1, recipe.output().getCount()));
    }

    private Component carrierName(Ingredient carrier) {
        ItemStack[] items = carrier.getItems();
        return items.length == 0 ? Component.empty() : items[0].getHoverName();
    }

    // ---------------- 杂项 ----------------

    /**
     * 主手腾空跑一段逻辑，跑完把产出的东西收回背包、原来的手持物放回去。
     *
     * <p>森罗给物品只认「主手空着就塞手上，否则掉地上」，所以接料前必须空手，否则牛奶桶、
     * 出锅的菜全掉在锅边。</p>
     */
    private boolean withFreeHand(EntityMaid maid, java.util.function.BooleanSupplier action) {
        ItemStack saved = maid.getMainHandItem();
        if (!saved.isEmpty()) {
            maid.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        boolean result;
        try {
            result = action.getAsBoolean();
        } finally {
            ItemStack produced = maid.getMainHandItem();
            if (!produced.isEmpty()) {
                maid.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                this.backToInv(maid, produced);
            }
            if (!saved.isEmpty()) {
                maid.setItemInHand(InteractionHand.MAIN_HAND, saved);
            }
        }
        return result;
    }

    private boolean inCombat(EntityMaid maid) {
        return maid.getTarget() != null || maid.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET);
    }

    /** 没用上的东西塞回背包（只进背包区，不碰手里那两格），塞不下才掉地上。 */
    private void backToInv(EntityMaid maid, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        ItemStack left = ItemHandlerHelper.insertItemStacked(maid.getAvailableBackpackInv(), stack, false);
        if (!left.isEmpty()) {
            maid.spawnAtLocation(left);
        }
    }

    /** 同一句话隔一段时间才说一次，免得每 10 tick 刷一次气泡。 */
    private void say(ServerLevel level, EntityMaid maid, String key, Object... args) {
        long now = level.getGameTime();
        if (now < this.nextBubbleTick) {
            return;
        }
        this.nextBubbleTick = now + BUBBLE_INTERVAL;
        Component text = Component.translatable(key, args);
        maid.getChatBubbleManager().addChatBubble(
                TextChatBubbleData.create(200, text, IChatBubbleData.TYPE_2, IChatBubbleData.DEFAULT_PRIORITY));
    }

    /** 「还差 生猪排×2、碗×1」—— 按物品合并计数。 */
    private void sayMissing(ServerLevel level, EntityMaid maid, List<ItemStack> lacking) {
        Map<ItemStack, Integer> grouped = new LinkedHashMap<>();
        for (ItemStack stack : lacking) {
            if (stack.isEmpty()) {
                continue;
            }
            boolean merged = false;
            for (Map.Entry<ItemStack, Integer> entry : grouped.entrySet()) {
                if (entry.getKey().is(stack.getItem())) {
                    entry.setValue(entry.getValue() + Math.max(1, stack.getCount()));
                    merged = true;
                    break;
                }
            }
            if (!merged) {
                grouped.put(stack.copyWithCount(1), Math.max(1, stack.getCount()));
            }
        }
        MutableComponent text = Component.empty();
        boolean first = true;
        for (Map.Entry<ItemStack, Integer> entry : grouped.entrySet()) {
            if (!first) {
                text.append(Component.literal("、"));
            }
            first = false;
            text.append(entry.getKey().getHoverName())
                    .append(Component.literal("×" + entry.getValue()));
        }
        this.say(level, maid, KEY_MISSING, text);
    }
}
