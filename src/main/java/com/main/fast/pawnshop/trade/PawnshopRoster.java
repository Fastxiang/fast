package com.main.fast.pawnshop.trade;

import com.main.fast.pawnshop.PawnshopManager;
import com.main.fast.pawnshop.block.DisplayRackBlockEntity;
import com.main.fast.registry.FastItems;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 今日客人名单 —— 照《深空当铺：可能是偷的》的开门结算。
 *
 * <p>原版机制（官方 wiki + 两篇攻略核对）：</p>
 * <ol>
 *   <li>普通顾客名额开局就有（我们 4 位，每满 14 天 +1，上限 6），再乘队伍人数；</li>
 *   <li><b>霓虹灯牌不增加顾客总数</b>，而是按顺序每样一天判定一次，<b>成功就占掉 1 个名额、把一名随机顾客替换成对应卖家</b>；</li>
 *   <li>失败不占名额，继续判定下一块；名额满了后面的直接跳过；</li>
 *   <li>剩下的名额才由随机顾客补上；</li>
 *   <li><b>展示柜商品买家不占名额</b>，是额外客源，见 {@link #extras(ServerPlayer)}。</li>
 * </ol>
 *
 * <p>所以名单前段是招牌换来的卖家，后段是随机客人。名单在当天第一次被读取时生成并存进
 * {@link PawnshopTradeData.Account}，中途改展示柜要等次日生效 —— 和原版「开门前摆好才算数」一致。</p>
 */
public final class PawnshopRoster {

    /** 畜牧业老板：卖肉类原料。 */
    public static final int chefMeat = 1;
    /** 农夫：卖植物类原料。 */
    public static final int chefPlant = 2;
    /** 普通食品卖家。 */
    public static final int foodSeller = 3;
    /** 普通材料卖家。 */
    public static final int materialSeller = 4;
    /** 普通食品买家。 */
    public static final int foodBuyer = 5;
    /** 普通材料买家。 */
    public static final int materialBuyer = 6;
    /** 矿物商人：卖煤炭、未烧制的原矿、宝石与矿物块（材料商人不卖矿物）。 */
    public static final int mineralSeller = 7;
    /**
     * 收购商（友商）：什么都收，但只给市场价的 85%。
     *
     * <p>照深空当铺：只出现在<b>收租日</b>，排在房东前一位 —— 给交不上房租的人一条
     * 「砸锅卖铁」的活路。</p>
     */
    public static final int acquirer = 8;
    /**
     * 房东：收租日队列的<b>最后一位</b>，走特殊 NPC 对话界面（付租 / 宽限 / 拒付）。
     *
     * <p>房东没上门之前不让打烊，所以「必定最后一位」是硬约束，不会被随机客人挤掉。</p>
     */
    public static final int landlord = 9;
    /**
     * 武器匠：带几件随机「工具类型 × 部件材质」的匠魂成品上门，价格按攻击力 × 4。
     */
    public static final int weaponsmith = 15;
    /**
     * 雾雨魔理沙：到了 {@code Account.marisaNextDay} 约好的日子就排在队列里，
     * 卖「女仆祭坛大礼包」；点「下周再来」会把日子往后推 7 天。
     */
    public static final int altarMerchant = 10;
    /**
     * 博丽灵梦：见面之前必定上门（好把御札递给你）；见过之后改成「钱包超过 500 才参与掷骰」，
     * 每个经营周只判一次，命中就在那一周的某一天来，开赛钱箱解锁营生。
     */
    public static final int shrineMaiden = 11;
    /**
     * 机械商：材料商人的分支，卖安山岩、粗铁、粗锌、粗铜和机械动力材料。
     *
     * <p>赛钱箱买了「机械入门」之后才会在随机名单里出现。</p>
     */
    public static final int createSeller = 12;
    /**
     * 伐木工人：材料商人的分支，卖各种原木。
     *
     * <p>赛钱箱买了「木材供应商」之后才会出现。</p>
     */
    public static final int lumberjack = 13;
    /**
     * 工头 · 石铁山：买了「开辟工作区域」之后，每 7 天的第 5 天固定上门（5、12、19…），
     * 只卖扩建锤，固定 1000 星银、每周一把。
     */
    public static final int worksiteForeman = 14;

    /** 厨师牌的每日判定概率，和原版食物/材料霓虹招牌一致。 */
    public static final float chefSignChance = 0.75F;

    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    private PawnshopRoster() {
    }

    /** 名单里第 index 位客人的类型；越界返回 -1。 */
    public static int typeAt(ServerPlayer player, int index) {
        int[] extras = extras(player);
        if (index >= 0 && index < extras.length) {
            return extras[index];
        }
        int[] types = types(player);
        int seat = index - extras.length;
        return seat >= 0 && seat < types.length ? types[seat] : -1;
    }

    /**
     * 今天的<b>展示柜商品买家</b> —— 照深空当铺，这是不占普通顾客名额的额外客源。
     *
     * <p>原版按「展示柜品类总价值从高到低取前 N 个品类，每个品类来一名买家」；我们只有
     * 食物 / 材料两个交易品类，所以最多两位。名单当天定死，中途改展示柜要等次日。</p>
     */
    public static int[] extras(ServerPlayer player) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        PawnshopLedger.ensure(player, account);
        if (account.extraDay == account.businessDay && account.extraBuyers != null) {
            return account.extraBuyers;
        }

        int[] built = buildExtras(player);
        account.extraBuyers = built;
        account.extraDay = account.businessDay;
        PawnshopTradeData.get(player.server).markDirty();
        if (built.length > 0) {
            LOGGER.info("[pawnshop/roster] 第 {} 天展示柜买家 {} 位：{}",
                    account.businessDay, built.length, describe(built));
        }
        return built;
    }

    /** 展示柜里有货的品类各来一位买家。 */
    private static int[] buildExtras(ServerPlayer player) {
        int globalSlot = PawnshopManager.slotOf(player);
        if (globalSlot < 0) {
            return new int[0];
        }
        ServerLevel level = player.serverLevel();
        List<Integer> list = new ArrayList<>();
        for (String group : PawnshopCategories.tradeable()) {
            if (PawnshopGoods.displayValue(level, globalSlot, group) <= 0) {
                continue;
            }
            list.add(PawnshopCategories.material.equals(group) ? materialBuyer : foodBuyer);
        }
        return list.stream().mapToInt(Integer::intValue).toArray();
    }

    /**
     * 今天的完整名单。第一次调用时生成并写进账户，之后（同一营业日）直接读存档。
     */
    public static int[] types(ServerPlayer player) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        PawnshopLedger.ensure(player, account);
        int limit = PawnshopLedger.dailyLimit(player);
        if (account.rosterDay == account.businessDay
                && account.roster != null && account.roster.length == limit) {
            return account.roster;
        }

        int[] roster = build(player, limit);
        account.roster = roster;
        account.rosterDay = account.businessDay;
        PawnshopTradeData.get(player.server).markDirty();
        LOGGER.info("[pawnshop/roster] 第 {} 天名单 {} 位：{}",
                account.businessDay, roster.length, describe(roster));
        return roster;
    }

    /** 重建名单（打烊、换营生、调试命令用）。 */
    public static void invalidate(ServerPlayer player) {
        PawnshopTradeData.Account account = StarSilver.account(player);
        account.roster = new int[0];
        account.rosterDay = -1;
        account.extraBuyers = new int[0];
        account.extraBuyersToday = 0;
        account.extraDay = -1;
        PawnshopTradeData.get(player.server).markDirty();
    }

    /** 按「招牌先、随机顾客后」拼名单。 */
    private static int[] build(ServerPlayer player, int limit) {
        if (limit <= 0) {
            return new int[0];
        }
        RandomSource random = player.getRandom();
        List<Integer> list = new ArrayList<>(limit);

        // 1) 展示柜里的厨师牌，按柜子位置的固定顺序逐块判定，每块一天一次机会
        int globalSlot = PawnshopManager.slotOf(player);
        if (globalSlot >= 0) {
            ServerLevel level = player.serverLevel();
            List<DisplayRackBlockEntity> racks = PawnshopSigns.racks(level, globalSlot);
            racks.sort(Comparator
                    .comparingInt((DisplayRackBlockEntity rack) -> -rack.getBlockPos().getY())
                    .thenComparingInt(rack -> rack.getBlockPos().getX())
                    .thenComparingInt(rack -> rack.getBlockPos().getZ()));
            int checked = 0;
            for (DisplayRackBlockEntity rack : racks) {
                for (int slot = 0; slot < DisplayRackBlockEntity.SLOTS && list.size() < limit; slot++) {
                    ItemStack stack = rack.getStack(slot);
                    if (stack.isEmpty() || !stack.is(FastItems.CHEF_SIGN.get())) {
                        continue;
                    }
                    checked++;
                    if (random.nextFloat() < chefSignChance) {
                        // 一块牌随机出「畜牧业老板」或「农夫」
                        list.add(random.nextBoolean() ? chefMeat : chefPlant);
                    }
                    if (list.size() >= limit) {
                        break;
                    }
                }
            }
            if (checked > 0) {
                LOGGER.info("[pawnshop/roster] 厨师牌 {} 块，判定成功 {} 位", checked, list.size());
            }
        }

        // 2) 剩下的名额由随机顾客补满（买卖各半；卖家在食品 / 材料 / 矿物里三选一，
        //    买家只有食品 / 材料两档 —— 矿物由材料采购照常收，不单开矿物买家）
        while (list.size() < limit) {
            if (random.nextBoolean()) {
                list.add(sellerType(player, random));
            } else {
                list.add(random.nextBoolean() ? foodBuyer : materialBuyer);
            }
        }

        // 3) 收租日：队列最后两位固定是「收购商 → 房东」，房东必定最后一位
        PawnshopTradeData.Account account = StarSilver.account(player);
        if (isRentDay(account.businessDay) && list.size() >= 2) {
            list.set(list.size() - 2, acquirer);
            list.set(list.size() - 1, landlord);
        }

        // 4) 魔理沙：到了约好的日子就排在倒数第二位（收租日让位给房东，他必须最后一位）
        if (account.businessDay >= account.marisaNextDay && list.size() >= 2
                && !isRentDay(account.businessDay)) {
            list.set(list.size() - 2, altarMerchant);
        }

        // 5) 灵梦：没见过面时必来（把御札递出去）；见过之后钱包 > 500 才有资格参与掷骰，
        //    每个经营周只掷一次，命中后定在那一周的某天（避开收租日）
        if (account.businessDay > 0 && !isRentDay(account.businessDay) && !list.isEmpty()) {
            boolean comes;
            if (!account.reimuMet) {
                comes = true;
            } else {
                int week = (account.businessDay - 1) / 7;
                if (account.reimuWeek != week) {
                    account.reimuWeek = week;
                    account.reimuThisWeek = account.wallet > 500 && random.nextFloat() < 0.45F;
                    // 一周 7 天里第 7 天是收租日，只在前 6 天里挑
                    account.reimuDay = week * 7 + 1 + random.nextInt(6);
                    PawnshopTradeData.get(player.server).markDirty();
                }
                comes = account.reimuThisWeek && account.businessDay == account.reimuDay;
            }
            if (comes) {
                list.set(list.size() - 1, shrineMaiden);
            }
        }

        // 6) 工头：买过「开辟工作区域」才有得聊，每 7 天的第 5 天来卖扩建锤
        if (account.businessDay > 0 && account.businessDay % 7 == 5 && !list.isEmpty()
                && !isRentDay(account.businessDay)
                && com.main.fast.pawnshop.saisen.SaisenProjects.bought(account).contains("worksite")) {
            list.set(list.size() - 1, worksiteForeman);
        }
        return list.stream().mapToInt(Integer::intValue).toArray();
    }

    /** 是不是收租日（第 7、14、21… 个营业日，照深空当铺每周一次）。 */
    public static boolean isRentDay(int businessDay) {
        return businessDay > 0 && businessDay % 7 == 0;
    }

    /**
     * 随机卖家的类型：食品 / 材料 / 矿物，各 1/3。
     *
     * <p>材料那一档里，材料商人、机械商、伐木工人<b>各自独立等概率</b>（都解锁时各 1/3，
     * 只解锁一个时各 1/2）—— 分支不挤占材料商人的份额。</p>
     */
    /** 随机卖家先掷这一次：命中的话来的是武器匠（概率低，别挤掉正常买卖）。 */
    public static final float weaponsmithChance = 0.08F;

    public static int sellerType(ServerPlayer player, RandomSource random) {
        if (random.nextFloat() < weaponsmithChance) {
            return weaponsmith;
        }
        int roll = random.nextInt(3);
        if (roll == 0) {
            return foodSeller;
        }
        if (roll == 2) {
            // 矿物商人要赛钱箱解锁「匠魂矿行」之后才会来；没解锁就还是普通食品商
            java.util.Set<String> unlocked = com.main.fast.pawnshop.saisen.SaisenProjects.bought(
                    StarSilver.account(player));
            return unlocked.contains("mineral_merchant") ? mineralSeller : foodSeller;
        }
        java.util.Set<String> bought = com.main.fast.pawnshop.saisen.SaisenProjects.bought(
                StarSilver.account(player));
        java.util.List<Integer> materialKinds = new java.util.ArrayList<>(3);
        materialKinds.add(materialSeller);
        if (bought.contains("create_intro")) {
            materialKinds.add(createSeller);
        }
        if (bought.contains("lumber")) {
            materialKinds.add(lumberjack);
        }
        return materialKinds.get(random.nextInt(materialKinds.size()));
    }

    /** 日志用：把类型序列翻成短名。 */
    public static String describe(int[] roster) {
        StringBuilder text = new StringBuilder();
        for (int type : roster) {
            if (text.length() > 0) {
                text.append(' ');
            }
            text.append(name(type));
        }
        return text.toString();
    }

    /** 类型的中文短名。 */
    public static String name(int type) {
        return switch (type) {
            case chefMeat -> "畜牧";
            case chefPlant -> "农夫";
            case foodSeller -> "食品卖家";
            case materialSeller -> "材料卖家";
            case mineralSeller -> "锻造材料";
            case createSeller -> "机械商";
            case lumberjack -> "伐木工";
            case acquirer -> "收购商";
            case landlord -> "房东";
            case altarMerchant -> "魔理沙";
            case shrineMaiden -> "灵梦";
            case worksiteForeman -> "工头";
            case weaponsmith -> "武器匠";
            case foodBuyer -> "食品买家";
            case materialBuyer -> "材料买家";
            default -> "?";
        };
    }

    /** 是不是卖家。 */
    public static boolean isSeller(int type) {
        return type == chefMeat || type == chefPlant || type == foodSeller || type == materialSeller
                || type == mineralSeller || type == createSeller || type == lumberjack
                || type == weaponsmith;
    }

    /** 是不是「不卖货、只说话/收货」的特殊名单位（房东、魔理沙、灵梦）。 */
    public static boolean isSpecial(int type) {
        return type == landlord || type == altarMerchant || type == shrineMaiden
                || type == worksiteForeman;
    }

    /** 是不是厨师牌的专属卖家。 */
    public static boolean isChef(int type) {
        return type == chefMeat || type == chefPlant;
    }

    /** 该类型的收货/卖货品类（收购商 = 任意；矿物商人也归「材料」大类）。 */
    public static String group(int type) {
        return switch (type) {
            case acquirer -> PawnshopCategories.any;
            case weaponsmith -> PawnshopCategories.weapon;
            case materialSeller, materialBuyer, mineralSeller, createSeller, lumberjack ->
                    PawnshopCategories.material;
            default -> PawnshopCategories.food;
        };
    }
}
