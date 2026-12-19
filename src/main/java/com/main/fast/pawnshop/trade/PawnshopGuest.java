package com.main.fast.pawnshop.trade;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;

import java.util.ArrayList;
import java.util.List;

/**
 * 原版皮肤客人：<b>独立实体，不继承女仆</b>。
 *
 * <p>外观是 Minecraft 默认 9 个角色的 64×64 皮肤，由 {@code PawnshopGuestRenderer} 用
 * {@code PlayerModel} 渲染。和 {@link PawnshopCustomer}（女仆 / YSM 模型）完全分开：
 * 各写各的字段、各走各的渲染器，只在 {@link PawnshopTrader} 这套交易接口上汇合。</p>
 *
 * <p>行为也是白板：不注册 AI 目标、不受伤、不死亡、不消失、没有超时。
 * 什么时候走全看玩家在交易界面点「送客」。</p>
 */
public class PawnshopGuest extends PathfinderMob implements PawnshopTrader,
        com.main.fast.pawnshop.npc.SpecialNpcHost {

    /** 卖家：带一批货上门，玩家出星银买。 */
    public static final int SELLER = 1;
    /** 买家：想收某件货，玩家把背包里的卖给他。 */
    public static final int BUYER = 2;

    private static final int shelfSize = PawnshopLiquidation.maxStacks;

    private static final EntityDataAccessor<String> DATA_TRADE_NAME =
            SynchedEntityData.defineId(PawnshopGuest.class, EntityDataSerializers.STRING);

    /** 原版皮肤下标（见 {@link PawnshopCustomerSkins}），客户端渲染器按它取贴图。 */
    private static final EntityDataAccessor<Integer> DATA_SKIN =
            SynchedEntityData.defineId(PawnshopGuest.class, EntityDataSerializers.INT);

    /**
     * 特殊 NPC 的注册 id（{@code com.main.fast.pawnshop.npc.SpecialNpc#id()}）。
     *
     * <p>空串 = 普通上门客人，走交易界面；非空 = 特殊 NPC（房东这种），右键走对话界面。
     * 皮肤、名牌、货架都照常用 —— 特殊 NPC 只是给这具白板壳挂了一段行为。</p>
     */
    private static final EntityDataAccessor<String> DATA_NPC_ID =
            SynchedEntityData.defineId(PawnshopGuest.class, EntityDataSerializers.STRING);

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

    public PawnshopGuest(EntityType<? extends PawnshopGuest> type, Level level) {
        super(type, level);
        this.setInvulnerable(true);
        this.setPersistenceRequired();
        this.setHealth(this.getMaxHealth());
        for (int i = 0; i < shelfSize; i++) {
            stock.add(ItemStack.EMPTY);
        }
    }

    /** 属性：站着不动、不掉血。 */
    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.0D);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_TRADE_NAME, "");
        this.entityData.define(DATA_SKIN, 0);
        this.entityData.define(DATA_NPC_ID, "");
    }

    /** 特殊 NPC 的注册 id；空串表示普通客人。 */
    public String specialId() {
        return entityData.get(DATA_NPC_ID);
    }

    public void setSpecialId(String specialId) {
        entityData.set(DATA_NPC_ID, specialId == null ? "" : specialId);
    }

    /** 是不是特殊 NPC（房东之类），不算进「店里还有客人」的判定。 */
    public boolean isSpecialNpc() {
        return !specialId().isEmpty();
    }

    // ------------------------------------------------------------------
    // 白板化
    // ------------------------------------------------------------------

    @Override
    protected void registerGoals() {
        // 白板：不注册任何 AI 目标，站着不动
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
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
    @Override
    public void leave() {
        if (level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.CLOUD,
                    getX(), getY() + 1.0, getZ(), 12, 0.25, 0.6, 0.25, 0.02);
            playSound(SoundEvents.WOODEN_DOOR_CLOSE, 0.6F, 0.9F);
        }
        discard();
    }

    // ------------------------------------------------------------------
    // 交易数据
    // ------------------------------------------------------------------

    @Override
    public net.minecraft.world.entity.Entity entity() {
        return this;
    }

    @Override
    public int kind() {
        return kind;
    }

    public void setKind(int kind) {
        this.kind = kind;
    }

    @Override
    public int budget() {
        return budget;
    }

    @Override
    public void setBudget(int budget) {
        this.budget = budget;
    }

    @Override
    public int discount() {
        return discount;
    }

    public void setDiscount(int discount) {
        this.discount = Math.max(0, Math.min(90, discount));
    }

    @Override
    public String category() {
        return category;
    }

    @Override
    public void setCategory(String category) {
        this.category = category == null ? "" : category;
    }

    @Override
    public String teamId() {
        return teamId;
    }

    @Override
    public void setTeamId(String teamId) {
        this.teamId = teamId == null ? "" : teamId;
    }

    /**
     * 货架内容：只返回有货的格子。
     *
     * <p>仓库最多 {@link PawnshopLiquidation#maxStacks} 格（清仓客人一整屋子的货要摆三页），
     * 但普通卖家只带几件 —— 去掉空格之后再交给界面，普通客人还是一页，不会平白多出两页空货架。</p>
     */
    @Override
    public List<ItemStack> shelf() {
        List<ItemStack> copy = new ArrayList<>();
        for (ItemStack stack : stock) {
            if (!stack.isEmpty()) {
                copy.add(stack.copy());
            }
        }
        return copy;
    }

    @Override
    public void setStock(List<ItemStack> items) {
        for (int i = 0; i < shelfSize; i++) {
            stock.set(i, i < items.size() ? items.get(i).copy() : ItemStack.EMPTY);
        }
    }

    /** 整架货的原价合计。 */
    @Override
    public int bundlePrice() {
        // 走价格层：特殊 NPC（收购商）的折扣也要体现在批发价上
        return com.main.fast.pawnshop.pricing.PawnshopPricing.totalPrice(
                null, this, stock, com.main.fast.pawnshop.pricing.PriceSide.BUY);
    }

    /** 批发价：原价合计按这位客人的随机折扣减一次（-5% ~ -35%，生成时定死）。 */
    @Override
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
    // 外观
    // ------------------------------------------------------------------

    /** 交易界面 / 头顶名牌用的中文名。 */
    public String tradeName() {
        return entityData.get(DATA_TRADE_NAME);
    }

    public void setTradeName(String tradeName) {
        entityData.set(DATA_TRADE_NAME, tradeName == null ? "" : tradeName);
    }

    public int skin() {
        return entityData.get(DATA_SKIN);
    }

    public void setSkin(int skin) {
        entityData.set(DATA_SKIN, Math.max(0, skin));
    }

    @Override
    public Component getDisplayName() {
        return PawnshopCustomerSkins.displayTradeName(tradeName());
    }

    @Override
    public Component getName() {
        return getDisplayName();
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
                // 特殊 NPC：先说话，选项由行为决定（房东收租就走这条路）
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
        tag.putString("FastTag", category);
        tag.putString("FastName", tradeName());
        tag.putInt("FastSkin", skin());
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
        category = tag.getString("FastTag");
        setTradeName(tag.getString("FastName"));
        setSkin(tag.contains("FastSkin") ? tag.getInt("FastSkin") : 0);
        setSpecialId(tag.getString("FastNpc"));
        if (tag.contains("FastLiquidation")) {
            liquidation.load(tag.getCompound("FastLiquidation"));
        }
        ListTag list = tag.getList("FastStock", Tag.TAG_COMPOUND);
        for (int i = 0; i < shelfSize; i++) {
            stock.set(i, i < list.size() ? ItemStack.of(list.getCompound(i)) : ItemStack.EMPTY);
        }
    }
}
