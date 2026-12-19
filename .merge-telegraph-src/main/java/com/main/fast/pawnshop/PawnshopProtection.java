package com.main.fast.pawnshop;

import com.main.fast.Fast;
import com.main.fast.pawnshop.client.PawnshopClientState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.EntityMobGriefingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;

/**
 * 当铺街的领地保护：照 {@code arena/ArenaProtection} 的那一套写，只把判定从
 * 「整个维度都禁」换成「只放行自己认领的槽位」。
 *
 * <p>覆盖范围和竞技场一致，都是「只拦会改动世界的操作」：</p>
 * <ul>
 *   <li>挖掘：{@link PlayerEvent.BreakSpeed} 归零（两端都归零，压住裂纹动画）
 *       + {@link BlockEvent.BreakEvent} 兜底；</li>
 *   <li>放置：方块、桶、点火、骨粉（{@code RightClickBlock/Item} 只按物品类型拦，
 *       不整块取消右键，免得铁魔法/TACZ 对着方块时哑火）；</li>
 *   <li>流体生成方块：{@link BlockEvent.FluidPlaceBlockEvent}；</li>
 *   <li>爆炸：只清掉槽位外的方块，自己店里炸没事；</li>
 *   <li>怪物破坏：当铺维度内一律 DENY。</li>
 * </ul>
 *
 * <p>OP（权限等级 2）绕过，方便调试街区。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class PawnshopProtection {

    private PawnshopProtection() {
    }

    private static boolean inPawnshop(LevelAccessor level) {
        // 客户端也要命中：BreakSpeed 两端都会触发，客户端不归零会先出裂纹
        return level instanceof Level l && l.dimension().equals(PawnshopLayout.dimension);
    }

    /** 挖掘进度归零：客户端不会累积裂纹，也不影响左键开枪/施法。 */
    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        Player player = event.getEntity();
        if (!inPawnshop(player.level())) {
            return;
        }
        BlockPos pos = event.getPosition().orElse(null);
        // 地基（y=0 那层石头）任何情况都不给挖，OP 也一样
        if (pos != null && PawnshopLayout.isFloor(pos)) {
            event.setNewSpeed(0.0F);
            return;
        }
        if (pos != null && canEdit(player, pos)) {
            return;
        }
        event.setNewSpeed(0.0F);
    }

    @SubscribeEvent
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!inPawnshop(event.getLevel())) {
            return;
        }
        if (PawnshopLayout.isFloor(event.getPos())) {
            event.setCanceled(true);
            return;
        }
        if (canEdit(event.getPlayer(), event.getPos())) {
            return;
        }
        event.setCanceled(true);
    }

    /**
     * 自己的地里，任何工具或空手都能正常收获（掉落）。
     *
     * <p>原版对「工具不对」的方块只给挖掘速度惩罚、不给掉落；这里把收获判定放行，
     * 退筑魔镐就只是「挖得快 + 精准采集」的便利工具，而不是唯一能挖出东西的手段。</p>
     */
    @SubscribeEvent
    public static void onHarvestCheck(PlayerEvent.HarvestCheck event) {
        Player player = event.getEntity();
        if (!inPawnshop(player.level())) {
            return;
        }
        HitResult hit = player.pick(6.0D, 1.0F, false);
        if (hit instanceof BlockHitResult blockHit && canEdit(player, blockHit.getBlockPos())) {
            event.setCanHarvest(true);
        }
    }

    @SubscribeEvent
    public static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        // 客户端预测阶段也会走这里，缓存没同步时会误取消，导致放置没有动画。只服务端拦。
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (!inPawnshop(event.getLevel())) {
            return;
        }
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (canEdit(player, event.getPos())) {
            return;
        }
        event.setCanceled(true);
    }

    /** 流体把岩浆变成黑曜石/石头这类，按目标格判定。 */
    @SubscribeEvent
    public static void onFluidPlace(BlockEvent.FluidPlaceBlockEvent event) {
        if (!inPawnshop(event.getLevel())) {
            return;
        }
        if (belongsToAnySlot(event.getLevel(), event.getPos())) {
            return;
        }
        event.setCanceled(true);
    }

    /** 只拦「用物品改方块」：放方块 / 倒流体 / 点火 / 骨粉。法术、枪、食物全部放行。 */
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        // 客户端不拦：客户端靠登录时下发的槽位缓存判权限，重启后缓存是 null，
        // 会把右键整体 cancel 掉 —— 表现就是方块放了（服务端放行）但本地没挥手动画。
        // 权限判定只在服务端做，客户端预测错了服务端会纠正。
        if (event.getLevel().isClientSide) {
            return;
        }
        if (!inPawnshop(event.getLevel())) {
            return;
        }
        // 放方块时 getPos() 是「被点的方块」，真正的落点是它沿点击面的相邻格。
        // 工作区的地坪本身属于结构方块（不可拆），只判 getPos() 会把「对着自己地坪放方块」
        // 误判成拆边界，右键被整个取消 —— 所以两个位置都要看，任一可编辑就放行。
        BlockPos placePos = event.getPos().relative(event.getFace());
        if (canEdit(event.getEntity(), event.getPos()) || canEdit(event.getEntity(), placePos)) {
            return;
        }
        if (changesBlock(event.getItemStack(), event.getLevel().getBlockState(event.getPos()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        // 同上：客户端不拦，避免缓存未同步时把交互整个 cancel 掉
        if (event.getLevel().isClientSide) {
            return;
        }
        if (!inPawnshop(event.getLevel())) {
            return;
        }
        if (canEdit(event.getEntity(), event.getEntity().blockPosition())) {
            return;
        }
        if (changesBlock(event.getItemStack(), null)) {
            event.setCanceled(true);
        }
    }

    /** 爆炸只取消槽位外的方块破坏，实体伤害保留。 */
    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        if (!inPawnshop(event.getLevel())) {
            return;
        }
        PawnshopSavedData data = PawnshopSavedData.get(event.getLevel().getServer());
        // 槽位外的方块照旧清掉；地基层永远不进爆炸名单
        event.getAffectedBlocks().removeIf(pos ->
                PawnshopLayout.isFloor(pos)
                        || com.main.fast.pawnshop.worksite.WorksiteAccess.inAnyWorksite(event.getLevel(), pos)
                        || com.main.fast.pawnshop.fishing.PawnshopFishingPond.inFootprint(pos)
                        || !belongsToAnySlot(data, pos));
    }

    /** 当铺维度内所有怪物都不许破坏方块（玩家带进来的苦力怕/凋灵同理）。 */
    @SubscribeEvent
    public static void onMobGriefing(EntityMobGriefingEvent event) {
        Entity entity = event.getEntity();
        if (entity == null || !inPawnshop(entity.level())) {
            return;
        }
        event.setResult(Event.Result.DENY);
    }

    /**
     * 给魔镐之类的外部系统复用：这一格这个人能不能改。
     *
     * <p>必须和领地保护共用同一套判定，否则加速和保护会互相覆盖 ——
     * 保护把速度归零、魔镐又拉满，表现就是对着边界一直出裂纹却挖不掉。</p>
     */
    public static boolean isEditable(Player player, BlockPos pos) {
        return canEdit(player, pos);
    }

    /**
     * 判定某一格能不能被这个玩家改。
     * 服务端查存档里的槽位；客户端查登录时下发的槽位缓存（只用于 BreakSpeed）。
     */
    private static boolean canEdit(Player player, BlockPos pos) {
        if (player == null) {
            return false;
        }
        if (player.level().isClientSide) {
            Integer slot = DistExecutor.unsafeCallWhenOn(Dist.CLIENT, () -> PawnshopClientState::slot);
            if (slot != null && PawnshopLayout.inSlot(pos, slot)) {
                return true;
            }
            // 工作区：客户端缓存里只放着自己的格子，够判「该不该归零挖掘速度」
            Boolean worksite = DistExecutor.unsafeCallWhenOn(Dist.CLIENT,
                    () -> () -> com.main.fast.pawnshop.client.WorksiteClientState.canEdit(pos));
            return Boolean.TRUE.equals(worksite);
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return false;
        }
        if (PawnshopLayout.inSlot(pos, PawnshopManager.slotOf(serverPlayer))) {
            return true;
        }
        // 工作区：自己的地 + 非结构方块才给改；别人的地、以及边界方块一律不行
        return com.main.fast.pawnshop.worksite.WorksiteAccess.canEdit(serverPlayer, pos);
    }

    private static boolean belongsToAnySlot(LevelAccessor level, BlockPos pos) {
        if (!(level instanceof Level l) || l.getServer() == null) {
            return false;
        }
        return belongsToAnySlot(PawnshopSavedData.get(l.getServer()), pos);
    }

    private static boolean belongsToAnySlot(PawnshopSavedData data, BlockPos pos) {
        for (int slot : data.assignedSlots()) {
            if (PawnshopLayout.inSlot(pos, slot)) {
                return true;
            }
        }
        return false;
    }

    private static boolean changesBlock(ItemStack stack, BlockState target) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        if (item instanceof BlockItem) {
            return true;
        }
        if (item instanceof BucketItem) {
            return true;
        }
        if (item instanceof FlintAndSteelItem) {
            return true;
        }
        if (item instanceof FireChargeItem) {
            return true;
        }
        if (item instanceof BoneMealItem) {
            return target != null && target.isRandomlyTicking();
        }
        return false;
    }
}
