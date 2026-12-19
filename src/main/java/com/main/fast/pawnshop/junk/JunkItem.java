package com.main.fast.pawnshop.junk;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 旧货。
 *
 * <p>本身只是个带价的普通物品，处理方式分两种：</p>
 * <ul>
 *   <li><b>能直接开</b>：快递 / 工业箱右键把产物装进 Create 包裹放在身前（装了 Create 时），
 *       麻袋右键直接走 {@link JunkPools#roll} 发到背包；</li>
 *   <li><b>不能直接开</b>（矿石 / 古物 / 零件 / 家具 / 设备）：右键只提示需要处理台，
 *       实际处理走 {@link JunkProcessor#process}（处理台与机械动力入口共用同一份 {@code roll}）。</li>
 * </ul>
 *
 * <p>抽取失败（配置缺失、产物池为空）时<b>不消耗物品</b>，只发一条提示，
 * 免得数据写错就变成「右键吞旧货」。</p>
 */
public class JunkItem extends Item {

    /** 快递 / 工业箱生成的 Create 包裹上的标记：拆开前不显示内容物。 */
    public static final String PACKAGE_TAG = "fast:junk_package";

    /** 右键使用的路线 id；null = 不允许直接开。 */
    private final String useRoute;

    /** 处理台的处理方式（清洗 / 拆解 / 自带开箱）。 */
    private final JunkKind kind;

    /** 右键是否把产物装进 Create 包裹放下（快递 / 工业箱）。 */
    private final boolean packageOnUse;

    public JunkItem(@Nullable String useRoute, JunkKind kind) {
        this(useRoute, kind, false);
    }

    public JunkItem(@Nullable String useRoute, JunkKind kind, boolean packageOnUse) {
        super(new Properties().stacksTo(16));
        this.useRoute = useRoute;
        this.kind = kind;
        this.packageOnUse = packageOnUse;
    }

    @Nullable
    public String useRoute() {
        return useRoute;
    }

    public JunkKind kind() {
        return kind;
    }

    /** 右键是否把产物装进 Create 包裹放下。 */
    public boolean packageOnUse() {
        return packageOnUse;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        if (useRoute == null) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.fast.junk.need_station"), true);
            }
            return InteractionResultHolder.pass(stack);
        }

        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.pass(stack);
        }

        JunkPools.Pool pool = JunkPools.poolOf(stack.getItem());
        if (pool == null) {
            serverPlayer.displayClientMessage(Component.translatable("message.fast.junk.broken"), true);
            return InteractionResultHolder.fail(stack);
        }

        // 先抽再扣：抽不出来就原样留着
        List<ItemStack> drops = JunkPools.roll(pool, useRoute, serverPlayer.getRandom());
        if (drops.isEmpty()) {
            serverPlayer.displayClientMessage(Component.translatable("message.fast.junk.broken"), true);
            return InteractionResultHolder.fail(stack);
        }

        if (packageOnUse && ModList.get().isLoaded("create")) {
            // 产物装进 Create 包裹放在身前，拆开前不显示里面是什么
            JunkPackages.place(serverPlayer, drops);
            stack.shrink(1);
            return InteractionResultHolder.sidedSuccess(stack, false);
        }

        stack.shrink(1);
        for (ItemStack drop : drops) {
            give(serverPlayer, drop);
        }
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    /** 发放产物：背包放不下就掉在脚下，不会静默吞掉。 */
    public static void give(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        int max = Math.max(1, stack.getMaxStackSize());
        int left = stack.getCount();
        while (left > 0) {
            int take = Math.min(max, left);
            ItemStack one = stack.copyWithCount(take);
            if (!player.getInventory().add(one)) {
                player.drop(one, false);
            }
            left -= take;
        }
    }

    /**
     * 潜行右键也照常交给方块处理。
     *
     * <p>原版 {@code ServerPlayerGameMode#useItemOn} 在「潜行 + 手上有东西」时会直接跳过
     * 方块的 {@code use}，落到物品自己的 {@code useOn} —— 那样对着处理台潜行右键只会收到
     * 「需要处理台」的提示。旧货本来就不会放方块，这里声明绕过即可。</p>
     */
    @Override
    public boolean doesSneakBypassUse(ItemStack stack, LevelReader level, BlockPos pos, Player player) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (key == null) {
            return;
        }
        String path = key.getPath();
        tooltip.add(Component.translatable("tooltip.fast." + path + ".desc"));
        tooltip.add(Component.translatable("tooltip.fast." + path + ".hint"));
    }
}
