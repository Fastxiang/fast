package com.main.fast.pawnshop.npc;

import com.main.fast.pawnshop.trade.PawnshopCategories;
import com.main.fast.pawnshop.trade.PawnshopCustomer;
import com.main.fast.pawnshop.trade.PawnshopGuest;
import com.main.fast.pawnshop.trade.PawnshopTradeData;
import com.main.fast.pawnshop.trade.StarSilver;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 收购商 · 山城高岭：收租日当天排在房东前面、把玩家滞销货按折价收走的那位。
 *
 * <p>以前是随机原版皮肤的普通买家；现在固定用 TLM 的山城高岭模型，右键先走对话，
 * 选「把货拿上来」才进交易界面。收购品类为「任意」、预算无限、折扣交给
 * {@code PawnshopPricing} 里的收购商规则（-15%）。</p>
 *
 * <p>台词按条件分支，每次搭话在对应分类里随机抽 1 条：</p>
 * <ul>
 *   <li>初次见面 / 常规登场：第一次和这位收购商说话；</li>
 *   <li>察觉到玩家极度缺钱：{@code 房租未付清 且 钱包不够交租}；</li>
 *   <li>孤高与调侃：其余情况；</li>
 *   <li>彩蛋：见过面之后有 10% 概率，从 2 条里随机抽 1 条。</li>
 * </ul>
 */
public final class AcquirerNpc implements SpecialNpc {

    /** 注册 id。 */
    public static final String npcId = "acquirer";
    /** 单例：状态全在账户 / 本次会话临时表里。 */
    public static final AcquirerNpc INSTANCE = new AcquirerNpc();

    /** 女仆模型 id（TLM 模型包里的山城高岭）。 */
    public static final String modelId = "touhou_little_maid:yamashiro_takane";

    /** 彩蛋台词出现概率（百分比）。 */
    private static final int eggChance = 10;

    private enum Branch {
        /** 初次见面 / 常规登场。 */
        FIRST,
        /** 极度缺钱，催得紧。 */
        BROKE,
        /** 山童的孤高与调侃。 */
        NORMAL,
        /** 稀有彩蛋。 */
        EGG
    }

    /** 本次搭话选的分类，以及该分类里抽中的第几条（ordinal * 10 + index）。 */
    private static final Map<UUID, Integer> picked = new HashMap<>();

    private AcquirerNpc() {
    }

    @Override
    public String id() {
        return npcId;
    }

    @Override
    public Component title(ServerPlayer player, SpecialNpcHost self) {
        return Component.translatable("npc.fast.acquirer.title");
    }

    @Override
    public void onOpen(ServerPlayer player, SpecialNpcHost self) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        if (!account.acquirerMet) {
            account.acquirerMet = true;
            PawnshopTradeData.get(player.server).markDirty();
        }
    }

    /** 每次打开对话时决定这次说哪个分类的哪一条，整段对话内保持不变。 */
    @Override
    public boolean repeatVisit(ServerPlayer player, SpecialNpcHost self) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        Branch branch;
        if (!account.acquirerMet) {
            branch = Branch.FIRST;
        } else if (player.getRandom().nextInt(100) < eggChance) {
            branch = Branch.EGG;
        } else if (account.rentDue > 0 && account.wallet < account.rentDue) {
            branch = Branch.BROKE;
        } else {
            branch = Branch.NORMAL;
        }
        int count = branch == Branch.EGG ? 2 : 3;
        picked.put(player.getUUID(), branch.ordinal() * 10 + player.getRandom().nextInt(count));
        return false;
    }

    @Override
    public List<Component> lines(ServerPlayer player, SpecialNpcHost self) {
        int pick = picked.getOrDefault(player.getUUID(), 0);
        Branch branch = Branch.values()[pick / 10];
        int index = pick % 10;
        String prefix = switch (branch) {
            case FIRST -> "npc.fast.acquirer.line.first_";
            case BROKE -> "npc.fast.acquirer.line.broke_";
            case NORMAL -> "npc.fast.acquirer.line.normal_";
            case EGG -> "npc.fast.acquirer.line.egg_";
        };
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(prefix + (index + 1)));
        return lines;
    }

    @Override
    public List<SpecialNpcOption> options(ServerPlayer player, SpecialNpcHost self) {
        return List.of(
                new SpecialNpcOption("trade",
                        Component.translatable("npc.fast.acquirer.option.trade"),
                        Component.translatable("npc.fast.acquirer.hint.trade"), true),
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

    /** 「把货拿上来」会打开交易界面，别再回推对话把它顶掉。 */
    @Override
    public boolean closesDialog(String optionId) {
        return "trade".equals(optionId);
    }

    /** 收购商不摆货架，只收货。 */
    @Override
    public String buyCategory(ServerPlayer player, SpecialNpcHost self) {
        return PawnshopCategories.any;
    }

    @Override
    public List<ItemStack> goods(ServerPlayer player, SpecialNpcHost self) {
        return List.of();
    }
}
