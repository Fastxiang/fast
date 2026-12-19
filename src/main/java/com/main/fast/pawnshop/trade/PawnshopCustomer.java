package com.main.fast.pawnshop.trade;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;

import java.util.ArrayList;
import java.util.List;

/**
 * 上门顾客：继承女仆做成「白板 NPC」。
 *
 * <p>外观<b>两套并存</b>：{@code -1} 走女仆渲染器（女仆模型包 / YSM 模型，都挂在
 * {@code EntityMaid} 的同步数据上 —— {@code setModelId} / {@code setIsYsmModel} +
 * {@code setYsmModel}），{@code >= 0} 走自己的渲染器（原版 64×64 默认皮肤 + {@code PlayerModel}）。
 * 继承女仆正是为了能直接复用前一套，不必重写皮肤、动画、渲染三层。</p>
 *
 * <p>白板的做法：不注册任何 AI 目标（{@code registerGoals} 空实现）、不跑 brain
 * （{@code customServerAiStep} 空实现）、不受伤、不死亡、不消失。
 * 行为只有两条 —— 站在店门口等玩家右键，<b>什么时候走全看玩家点「送客」</b>：
 * 预算花光、货被买光都不会自己离场，也没有超时。</p>
 */
public class PawnshopCustomer extends EntityMaid implements PawnshopTrader,
        com.main.fast.pawnshop.npc.SpecialNpcHost {

    /** 卖家：带一批货上门，玩家出星银买。 */
    public static final int SELLER = 1;
    /** 买家：想收某件货，玩家把背包里的卖给他。 */
    public static final int BUYER = 2;

    /** 默认货架格数；特殊 NPC 带货超过一页时会按 9 的倍数扩。 */
    private static final int defaultShelfSize = 9;

    /**
     * 交易界面上的中文名（模型名 + 职业后缀）。
     *
     * <p>必须走同步数据：这个名字只在服务端生成时写一次，客户端实体拿不到普通字段，
     * 之前界面上显示的其实是 {@link #getYsmModelName()} / {@link #getModelId()} 的英文 id。</p>
     */
    private static final net.minecraft.network.syncher.EntityDataAccessor<String> DATA_TRADE_NAME =
            net.minecraft.network.syncher.SynchedEntityData.defineId(
                    PawnshopCustomer.class, net.minecraft.network.syncher.EntityDataSerializers.STRING);

    /**
     * 特殊 NPC 的注册 id（{@code com.main.fast.pawnshop.npc.SpecialNpc#id()}）。
     *
     * <p>空串 = 普通上门客人，右键开交易界面；非空 = 特殊 NPC（魔理沙这种），右键走对话界面。
     * 和 {@link PawnshopGuest} 上的同名字段一个意思，只是这个壳穿的是女仆模型。</p>
     */
    private static final net.minecraft.network.syncher.EntityDataAccessor<String> DATA_NPC_ID =
            net.minecraft.network.syncher.SynchedEntityData.defineId(
                    PawnshopCustomer.class, net.minecraft.network.syncher.EntityDataSerializers.STRING);

    private int kind = SELLER;
    private int budget;
    /** 批发折扣百分比（5~35，生成时随机摇一次，整个交易期固定）。 */
    private int discount = 20;
    private String teamId = "";
    /** 买家收的品类（{@code 食物} / {@code 材料}；卖家为空）。 */
    private String category = "";
    private final List<ItemStack> stock = new ArrayList<>();

    /** 清仓客人的报价与成交状态（普通客人一直是空状态）。 */
    private final LiquidationState liquidation = new LiquidationState();

    @SuppressWarnings("unchecked")
    public PawnshopCustomer(EntityType<? extends EntityMaid> type, Level level) {
        super((EntityType<EntityMaid>) (EntityType<?>) type, level);
        this.setInvulnerable(true);
        this.setPersistenceRequired();
        this.setTame(true);
        this.setHealth(this.getMaxHealth());
        for (int i = 0; i < defaultShelfSize; i++) {
            stock.add(ItemStack.EMPTY);
        }
    }

    // ------------------------------------------------------------------
    // 同步数据
    // ------------------------------------------------------------------

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_TRADE_NAME, "");
        this.entityData.define(DATA_NPC_ID, "");
    }

    /** 特殊 NPC 的注册 id；空串表示普通客人。 */
    @Override
    public String specialId() {
        return entityData.get(DATA_NPC_ID);
    }

    public void setSpecialId(String specialId) {
        entityData.set(DATA_NPC_ID, specialId == null ? "" : specialId);
    }

    /** 是不是特殊 NPC（魔理沙这种），不算进「店里还有客人」的判定。 */
    @Override
    public boolean isSpecialNpc() {
        return !specialId().isEmpty();
    }

    // ------------------------------------------------------------------
    // 数据
    // ------------------------------------------------------------------

    @Override
    public net.minecraft.world.entity.Entity entity() {
        return this;
    }

    public int kind() {
        return kind;
    }

    public void setKind(int kind) {
        this.kind = kind;
    }

    public int budget() {
        return budget;
    }

    public void setBudget(int budget) {
        this.budget = budget;
    }

    public String category() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category == null ? "" : category;
    }

    public String teamId() {
        return teamId;
    }

    public void setTeamId(String teamId) {
        this.teamId = teamId;
    }

    public List<ItemStack> stock() {
        return stock;
    }

    public void setStock(List<ItemStack> items) {
        // 货超过一页（9 格）时按整页扩容，交易界面的翻页才装得下
        int slots = Math.max(defaultShelfSize,
                ((Math.max(items.size(), 1) + PawnshopTradeLayout.slotsPerPage - 1)
                        / PawnshopTradeLayout.slotsPerPage) * PawnshopTradeLayout.slotsPerPage);
        while (stock.size() < slots) {
            stock.add(ItemStack.EMPTY);
        }
        for (int i = 0; i < stock.size(); i++) {
            stock.set(i, i < items.size() ? items.get(i).copy() : ItemStack.EMPTY);
        }
    }

    /** 整架货的原价合计（不打折的总价，卖家带货额度就是按它算的）。 */
    public int bundlePrice() {
        // 走价格层：特殊 NPC（收购商）的折扣也要体现在批发价上
        return com.main.fast.pawnshop.pricing.PawnshopPricing.totalPrice(
                null, this, stock, com.main.fast.pawnshop.pricing.PriceSide.BUY);
    }

    public int discount() {
        return discount;
    }

    public void setDiscount(int discount) {
        this.discount = Math.max(0, Math.min(90, discount));
    }

    /** 批发价：原价合计按这位客人的随机折扣减一次（-5% ~ -35%，生成时定死）。 */
    public int wholesalePrice() {
        int bundle = bundlePrice();
        if (bundle <= 0) {
            return 0;
        }
        return Math.max(1, bundle * (100 - discount) / 100);
    }

    @Override
    public LiquidationState liquidation() {
        return liquidation;
    }

    // ------------------------------------------------------------------
    // 白板化
    // ------------------------------------------------------------------

    @Override
    protected void registerGoals() {
        // 白板：不注册任何 AI 目标，站着不动
    }

    @Override
    protected void customServerAiStep() {
        // 白板：不跑女仆的 brain / 吟唱推进；物理和同步仍走父类 tick
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    /**
     * 对外一律按「未驯服」回答。
     *
     * <p>女仆模组的 Jade / TOP 信息面板
     * （{@code compat.jade.provider.MaidProvider}、{@code compat.top.provider.MaidProvider}）
     * 的判定都是 {@code entity instanceof EntityMaid && maid.isTame()}，命中才追加
     * 任务 / 日程 / 好感度 / 下一级点数。顾客不该有这些，所以这里直接返回 false；
     * 内部照旧按驯服状态初始化，渲染和交互都不看这个标记。</p>
     */
    @Override
    public boolean isTame() {
        return false;
    }

    @Override
    public void die(DamageSource source) {
        // 不会死
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean canChangeDimensions() {
        return false;
    }

    @Override
    public boolean canBeLeashed(Player player) {
        return false;
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getAmbientSound() {
        return null;
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getHurtSound(DamageSource source) {
        return null;
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getDeathSound() {
        return null;
    }

    /** 顾客离开：一小团烟 + 关门声，然后消失。 */
    public void leave() {
        if (level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.CLOUD,
                    getX(), getY() + 1.0, getZ(), 12, 0.25, 0.6, 0.25, 0.02);
            playSound(SoundEvents.WOODEN_DOOR_CLOSE, 0.6F, 0.9F);
        }
        discard();
    }

    // ------------------------------------------------------------------
    // 交互
    // ------------------------------------------------------------------

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (level().isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            if (isSpecialNpc()) {
                // 特殊 NPC：先说话，选项由行为决定（魔理沙走这条路）
                com.main.fast.pawnshop.npc.SpecialNpcSession.open(serverPlayer, this);
                playSound(SoundEvents.BELL_BLOCK, 0.4F, 1.2F);
                return InteractionResult.SUCCESS;
            }
            openTrade(serverPlayer);
        }
        return InteractionResult.SUCCESS;
    }

    /** 打开交易界面（普通客人右键，也是特殊 NPC「看看货」用的入口）。 */
    public void openTrade(ServerPlayer serverPlayer) {
        NetworkHooks.openScreen(serverPlayer,
                new net.minecraft.world.SimpleMenuProvider(
                        (id, inventory, p) -> new PawnshopTradeMenu(id, inventory, this),
                        getDisplayName()),
                // kind 决定买家 5 页；货架格数随包带过去，客户端实体上没有这个字段
                buffer -> {
                    buffer.writeVarInt(getId());
                    buffer.writeVarInt(kind());
                    buffer.writeVarInt(shelf().size());
                });
        playSound(SoundEvents.BELL_BLOCK, 0.5F, 1.4F);
    }

    /** 交易界面用的中文名（跟外观走，由生成时写入；客户端从同步数据读）。 */
    public String tradeName() {
        return entityData.get(DATA_TRADE_NAME);
    }

    public void setTradeName(String tradeName) {
        entityData.set(DATA_TRADE_NAME, tradeName == null ? "" : tradeName);
    }

    /**
     * 名字统一走 {@link #getDisplayName()}。
     *
     * <p>Jade / 部分 mod 的信息面板读的是 {@code getName()}（{@code EntityMaid} 会把它接到
     * 模型名上），不覆盖的话会出现「模型和名字对不上」。</p>
     */
    @Override
    public Component getName() {
        return getDisplayName();
    }

    @Override
    public Component getDisplayName() {
        String name = tradeName();
        if (!name.isEmpty()) {
            return PawnshopCustomerSkins.displayTradeName(name);
        }
        String model = getYsmModelName() == null ? "" : getYsmModelName().getString();
        if (model.isEmpty()) {
            model = getModelId() == null ? "" : getModelId();
        }
        int colon = model.indexOf(':');
        if (colon >= 0) {
            model = model.substring(colon + 1);
        }
        return model.isEmpty() ? Component.translatable("npc.fast.visitor") : Component.literal(model);
    }

    // ------------------------------------------------------------------
    // 存档
    // ------------------------------------------------------------------

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("FastKind", kind);
        tag.putInt("FastBudget", budget);
        tag.putInt("FastDiscount", discount);
        tag.putString("FastTeam", teamId);
        tag.putString("FastTag", this.category);
        tag.putString("FastName", tradeName());
        tag.putString("FastNpc", specialId());
        if (liquidation.active()) {
            tag.put("FastLiquidation", liquidation.save());
        }
        ListTag list = new ListTag();
        for (ItemStack stack : stock) {
            if (!stack.isEmpty()) {
                list.add(stack.save(new CompoundTag()));
            }
        }
        tag.put("FastStock", list);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        kind = tag.getInt("FastKind");
        budget = tag.getInt("FastBudget");
        discount = tag.contains("FastDiscount") ? tag.getInt("FastDiscount") : 20;
        teamId = tag.getString("FastTeam");
        this.category = tag.getString("FastTag");
        setTradeName(tag.getString("FastName"));
        setSpecialId(tag.getString("FastNpc"));
        if (tag.contains("FastLiquidation")) {
            liquidation.load(tag.getCompound("FastLiquidation"));
        }
        ListTag list = tag.getList("FastStock", Tag.TAG_COMPOUND);
        int slots = Math.max(defaultShelfSize,
                ((Math.max(list.size(), 1) + PawnshopTradeLayout.slotsPerPage - 1)
                        / PawnshopTradeLayout.slotsPerPage) * PawnshopTradeLayout.slotsPerPage);
        while (stock.size() < slots) {
            stock.add(ItemStack.EMPTY);
        }
        for (int i = 0; i < stock.size(); i++) {
            stock.set(i, i < list.size() ? ItemStack.of(list.getCompound(i)) : ItemStack.EMPTY);
        }
    }

    /** 商店界面里给顾客货架用的拷贝。 */
    public List<ItemStack> shelf() {
        List<ItemStack> copy = new ArrayList<>(stock.size());
        for (ItemStack stack : stock) {
            copy.add(stack.copy());
        }
        return copy;
    }

    /** 服务端把货架改动写回实体。 */
    public void updateShelfFrom(List<ItemStack> items) {
        for (int i = 0; i < stock.size(); i++) {
            stock.set(i, i < items.size() ? items.get(i).copy() : ItemStack.EMPTY);
        }
    }

    public static boolean isCustomer(Mob mob) {
        return mob instanceof PawnshopCustomer;
    }
}
