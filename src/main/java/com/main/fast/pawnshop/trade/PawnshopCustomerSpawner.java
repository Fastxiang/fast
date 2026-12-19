package com.main.fast.pawnshop.trade;

import com.main.fast.pawnshop.PawnshopLayout;
import com.main.fast.pawnshop.PawnshopManager;
import com.main.fast.pawnshop.PawnshopSavedData;
import com.main.fast.pawnshop.PawnshopStructure;
import com.main.fast.registry.FastEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 顾客生成：右键接客铃以后，从「今日名单」里请下一位进门。
 *
 * <p>名单由 {@link PawnshopRoster} 按深空当铺的规则在当天第一次按铃时定好：
 * 展示柜里的厨师牌先按 75% 判定换掉名额，剩下的才是随机买卖家。所以这里不再现场掷骰子决定
 * 来的是谁 —— 只负责按名单把货和预算配出来。</p>
 */
public final class PawnshopCustomerSpawner {

    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    private PawnshopCustomerSpawner() {
    }

    /** 在铃旁边生成一位顾客。 */
    public static boolean summon(ServerPlayer player, BlockPos bellPos) {
        return summonAt(player, bellPos, 0);
    }

    /**
     * 同一队伍、还站在店里的客人。
     *
     * <p>「店里有没有客人」全模组只认这一个判定 —— 按铃开张、讲台打烊都用它，
     * 免得两处各写一套半径、结果一边放行一边拦。</p>
     */
    /**
     * 同一队伍、还站在当铺维度里的客人。
     *
     * <p>「店里有没有客人」全模组只认这一个判定 —— 按铃开张、讲台打烊都用它。
     * 判据是<b>同队伍 或 离玩家 48 格内</b>：队伍 id 会因为 FTB Teams 重建而变，
     * 光比 teamId 会漏掉早期召唤的旧客人，结果按铃又叠一个出来。店与店间距 512 格，
     * 距离这条不会误伤邻居。</p>
     */
    public static List<PawnshopTrader> waiting(ServerLevel level, ServerPlayer player) {
        String team = StarSilver.teamId(player).toString();
        double radiusSqr = 48.0 * 48.0;
        List<PawnshopTrader> found = new ArrayList<>();
        for (net.minecraft.world.entity.Entity entity : level.getEntities().getAll()) {
            if (!(entity instanceof PawnshopTrader trader)) {
                continue;
            }
            // 特殊 NPC（房东 / 魔理沙）不是客人：不占名额，也不会把打烊挡住
            if (entity instanceof com.main.fast.pawnshop.npc.SpecialNpcHost host && host.isSpecialNpc()) {
                continue;
            }
            if (trader.teamId().equals(team)
                    || entity.position().distanceToSqr(player.position()) <= radiusSqr) {
                found.add(trader);
            }
        }
        return found;
    }

    /** 睡觉过天时，把还留在店里的普通客人送走（discard 不会掉战利品）。 */
    public static void dismissWaiting(ServerPlayer player) {
        for (PawnshopTrader trader : waiting(player.serverLevel(), player)) {
            net.minecraft.world.entity.Entity entity = trader.entity();
            if (entity != null && !entity.isRemoved()) {
                entity.discard();
            }
        }
    }

    /**
     * 在店门口放一位特殊 NPC（房东、将来的高利贷之类）。
     *
     * <p>站位、朝向、队伍全部和普通客人共用一套；区别只有 {@code npcId} —— 右键走对话界面，
     * 不进客流统计。</p>
     *
     * @return 放下的实体；没有店铺时退回铃的位置也照样放
     */
    public static PawnshopGuest spawnSpecial(ServerPlayer player, String npcId, String name, int skin) {
        ServerLevel level = player.serverLevel();
        Stand stand = standOnStreet(player, player.blockPosition());
        PawnshopGuest guest = new PawnshopGuest(FastEntities.PAWNSHOP_GUEST.get(), level);
        guest.setSpecialId(npcId);
        guest.setSkin(skin);
        guest.setTradeName(name);
        guest.setTeamId(StarSilver.teamId(player).toString());
        guest.moveTo(stand.x(), stand.y(), stand.z(), stand.yaw(), 0.0F);
        guest.setYBodyRot(stand.yaw());
        guest.setYHeadRot(stand.yaw());
        level.addFreshEntity(guest);
        LOGGER.info("[pawnshop/npc] 特殊 NPC {} 出现在店门口（{}）", npcId, guest.blockPosition());
        return guest;
    }

    /**
     * 在店门口放一位<b>女仆模型</b>的特殊 NPC（魔理沙）。
     *
     * <p>壳换成 {@link PawnshopCustomer}，外观走 TLM 的模型包；站位、名牌、队伍和
     * {@link #spawnSpecial} 一样，右键同样进对话界面。</p>
     */
    public static PawnshopCustomer spawnSpecialMaid(ServerPlayer player, String npcId,
                                                    String name, String modelId) {
        ServerLevel level = player.serverLevel();
        Stand stand = standOnStreet(player, player.blockPosition());
        PawnshopCustomer customer = new PawnshopCustomer(FastEntities.PAWNSHOP_CUSTOMER.get(), level);
        customer.setSpecialId(npcId);
        customer.setIsYsmModel(false);
        customer.setModelId(modelId);
        customer.setTradeName(name);
        customer.setTeamId(StarSilver.teamId(player).toString());
        customer.moveTo(stand.x(), stand.y(), stand.z(), stand.yaw(), 0.0F);
        customer.setYBodyRot(stand.yaw());
        customer.setYHeadRot(stand.yaw());
        level.addFreshEntity(customer);
        LOGGER.info("[pawnshop/npc] 特殊 NPC {} 出现在店门口（{}，模型 {}）",
                npcId, customer.blockPosition(), modelId);
        return customer;
    }

    /**
     * 调试用：按编号在店门口召唤一位特殊 NPC（站位、外观和名单里来客时一致）。
     *
     * @return 编号不认识时返回 {@code false}
     */
    public static boolean summonSpecial(ServerPlayer player, String npcId) {
        switch (npcId) {
            case com.main.fast.pawnshop.npc.MarisaNpc.npcId ->
                    spawnSpecialMaid(player, npcId, "npc.fast.marisa.title",
                            com.main.fast.pawnshop.npc.MarisaNpc.modelId);
            case com.main.fast.pawnshop.npc.ShrineMaidenNpc.npcId ->
                    spawnSpecialMaid(player, npcId, "npc.fast.reimu.title",
                            com.main.fast.pawnshop.npc.ShrineMaidenNpc.modelId);
            case com.main.fast.pawnshop.npc.ForemanNpc.npcId ->
                    spawnSpecial(player, npcId, "npc.fast.foreman.title",
                            com.main.fast.pawnshop.npc.ForemanNpc.skin);
            case com.main.fast.pawnshop.npc.NitoriNpc.npcId -> {
                PawnshopCustomer nitori = spawnSpecialMaid(player, npcId, "npc.fast.nitori.title",
                        com.main.fast.pawnshop.npc.NitoriNpc.modelId);
                if (nitori != null) {
                    nitori.setDiscount(0);
                }
            }
            case com.main.fast.pawnshop.npc.FishingMerchantNpc.npcId -> {
                PawnshopCustomer merchant = spawnSpecialMaid(player, npcId,
                        "npc.fast.fishing_merchant.title",
                        com.main.fast.pawnshop.npc.FishingMerchantNpc.modelId);
                if (merchant != null) {
                    merchant.setDiscount(0);
                }
            }
            case com.main.fast.pawnshop.npc.AcquirerNpc.npcId -> {
                PawnshopCustomer acquirer = spawnSpecialMaid(player, npcId,
                        "npc.fast.acquirer.title",
                        com.main.fast.pawnshop.npc.AcquirerNpc.modelId);
                if (acquirer != null) {
                    acquirer.setKind(PawnshopCustomer.BUYER);
                    acquirer.setCategory(PawnshopCategories.any);
                    acquirer.setBudget(-1);
                    acquirer.setStock(List.of());
                    acquirer.setDiscount(0);
                }
            }
            case com.main.fast.pawnshop.npc.LandlordNpc.npcId ->
                    spawnSpecial(player, npcId, "npc.fast.landlord.title", 0);
            default -> {
                return false;
            }
        }
        return true;
    }

    /**
     * 指定类型生成（0 = 按名单，{@link PawnshopCustomer#SELLER} / {@link PawnshopCustomer#BUYER}）。
     */
    public static boolean summonAt(ServerPlayer player, BlockPos bellPos, int forcedKind) {
        ServerLevel level = player.serverLevel();

        // 名单索引 = 今天已经接待的总人数（额外客源排在最前面：荷取 / 展示柜买家）
        int index = PawnshopLedger.totalServed(player);
        int type = PawnshopRoster.typeAt(player, index);
        boolean extraSlot = index < PawnshopRoster.extras(player).length;

        // 额外客源不算普通名额：普通客人接待满了，额外的那位照样能来
        int left = PawnshopLedger.customersLeft(player);
        if (left <= 0 && !extraSlot) {
            player.sendSystemMessage(Component.translatable("message.fast.pawnshop.no_customers",
                    PawnshopLedger.dailyLimit(player)));
            return false;
        }
        if (type < 0) {
            type = PawnshopRoster.foodBuyer;
        }
        type = forced(player, type, forcedKind);

        // 清仓客人：名单里定好的清仓位，或连续 3 个营业日没来时的保底
        if (!extraSlot) {
            PawnshopTradeData.Account account = StarSilver.account(player);
            boolean seat = PawnshopRoster.isLiquidation(type);
            boolean guarantee = !seat
                    && account.liquidationAbsentDays >= PawnshopLiquidation.absentDaysForGuarantee
                    && PawnshopRoster.isOrdinarySeller(type);
            if (seat || guarantee) {
                if (account.liquidationToday >= PawnshopLiquidation.capPerDay) {
                    // 今天已经两位：这一席退回普通卖家，名额照旧由玩家自己按铃
                    type = PawnshopRoster.sellerType(player, player.getRandom());
                } else if (summonLiquidation(player, bellPos, Math.max(0, left - 1))) {
                    return true;
                } else {
                    type = PawnshopRoster.sellerType(player, player.getRandom());
                }
            }
        }

        // 特殊名单位（房东 / 魔理沙 / 灵梦）：不摆货架、不进交易界面，直接站到门口等玩家右键对话
        if (PawnshopRoster.isSpecial(type)) {
            String hint;
            if (type == PawnshopRoster.landlord) {
                if (spawnSpecial(player, com.main.fast.pawnshop.npc.LandlordNpc.npcId,
                        "npc.fast.landlord.title", 0) == null) {
                    return false;
                }
                hint = "message.fast.pawnshop.npc.landlord_arrived";
            } else if (type == PawnshopRoster.altarMerchant) {
                if (spawnSpecialMaid(player, com.main.fast.pawnshop.npc.MarisaNpc.npcId,
                        "npc.fast.marisa.title",
                        com.main.fast.pawnshop.npc.MarisaNpc.modelId) == null) {
                    return false;
                }
                hint = "message.fast.pawnshop.npc.marisa_arrived";
            } else if (type == PawnshopRoster.worksiteForeman) {
                if (spawnSpecial(player, com.main.fast.pawnshop.npc.ForemanNpc.npcId,
                        "npc.fast.foreman.title",
                        com.main.fast.pawnshop.npc.ForemanNpc.skin) == null) {
                    return false;
                }
                hint = "message.fast.pawnshop.npc.foreman_arrived";
            } else if (type == PawnshopRoster.nitori) {
                PawnshopCustomer nitori = spawnSpecialMaid(player,
                        com.main.fast.pawnshop.npc.NitoriNpc.npcId,
                        "npc.fast.nitori.title",
                        com.main.fast.pawnshop.npc.NitoriNpc.modelId);
                if (nitori == null) {
                    return false;
                }
                // 河童按件算钱，不搞批发折扣
                nitori.setDiscount(0);
                hint = "message.fast.pawnshop.npc.nitori_arrived";
            } else if (type == PawnshopRoster.fishingMerchant) {
                PawnshopCustomer merchant = spawnSpecialMaid(player,
                        com.main.fast.pawnshop.npc.FishingMerchantNpc.npcId,
                        "npc.fast.fishing_merchant.title",
                        com.main.fast.pawnshop.npc.FishingMerchantNpc.modelId);
                if (merchant == null) {
                    return false;
                }
                // 渔具明码标价，不搞批发折扣
                merchant.setDiscount(0);
                hint = "message.fast.pawnshop.npc.fishing_merchant_arrived";
            } else if (type == PawnshopRoster.acquirer) {
                PawnshopCustomer acquirer = spawnSpecialMaid(player,
                        com.main.fast.pawnshop.npc.AcquirerNpc.npcId,
                        "npc.fast.acquirer.title",
                        com.main.fast.pawnshop.npc.AcquirerNpc.modelId);
                if (acquirer == null) {
                    return false;
                }
                // 收购商：任意品类、无限预算，折价由收购价规则处理
                acquirer.setKind(PawnshopCustomer.BUYER);
                acquirer.setCategory(PawnshopCategories.any);
                acquirer.setBudget(-1);
                acquirer.setStock(List.of());
                acquirer.setDiscount(0);
                hint = "message.fast.pawnshop.npc.acquirer_arrived";
            } else {
                if (spawnSpecialMaid(player, com.main.fast.pawnshop.npc.ShrineMaidenNpc.npcId,
                        "npc.fast.reimu.title",
                        com.main.fast.pawnshop.npc.ShrineMaidenNpc.modelId) == null) {
                    return false;
                }
                hint = "message.fast.pawnshop.npc.reimu_arrived";
            }
            boolean extraGuest = index < PawnshopRoster.extras(player).length;
            PawnshopLedger.countCustomer(player, PawnshopTrader.BUYER, extraGuest);
            int rest = Math.max(0, left - 1);
            player.sendSystemMessage(Component.translatable("message.fast.pawnshop.npc_arrived",
                    Component.translatable(hint), rest));
            return true;
        }

        RandomSource random = player.getRandom();
        boolean seller = PawnshopRoster.isSeller(type);
        String group = PawnshopRoster.group(type);

        // 客人的生意规模看自家展厅的陈列价值：T1 100~150 / T2 200~250 / T3 350~450
        int shelfValue = PawnshopGoods.displayValue(level, PawnshopManager.slotOf(player), group);
        int tier = PawnshopGoods.buyerTier(shelfValue);
        int budget = PawnshopGoods.tierBudget(random, tier);

        List<ItemStack> stock = seller ? rollStock(level, type, budget, random) : List.of();
        if (seller && stock.isEmpty()) {
            // 池子空（价表缺这个品类）时换同组另一种卖家，别让玩家白按一次铃
            for (int fallback : otherSellers(type)) {
                stock = rollStock(level, fallback, budget, random);
                if (!stock.isEmpty()) {
                    type = fallback;
                    group = PawnshopRoster.group(type);
                    break;
                }
            }
        }
        if (seller && stock.isEmpty()) {
            LOGGER.warn("[pawnshop/roster] {} 的货池为空（价表共 {} 件）",
                    PawnshopRoster.name(type), PawnshopPrices.pool().size());
            player.sendSystemMessage(Component.translatable("message.fast.pawnshop.no_stock"));
            return false;
        }

        // 实体类型由 PawnshopActors 决定（女仆/YSM 或原版皮肤），这里只负责填数据
        PawnshopTrader trader = PawnshopActors.create(level, random, null);
        net.minecraft.world.entity.Entity guest = trader.entity();
        Stand stand = standOnStreet(player, bellPos);
        guest.moveTo(stand.x(), stand.y(), stand.z(), stand.yaw(), 0.0F);
        guest.setYBodyRot(stand.yaw());
        guest.setYHeadRot(stand.yaw());
        trader.setTeamId(StarSilver.teamId(player).toString());
        trader.setKind(seller ? PawnshopCustomer.SELLER : PawnshopCustomer.BUYER);
        trader.setTradeName(trader.tradeName() + "·" + profession(type));

        if (seller) {
            // 批发折扣同样当场定死：-5% ~ -35%
            trader.setDiscount(5 + random.nextInt(31));
            trader.setStock(stock);
            trader.setCategory("");
            LOGGER.info("[pawnshop/roster] 卖家 {} 品类={} 展厅价值={} 档位=T{} 带货额度={} 实际总价={} 折扣=-{}%",
                    PawnshopRoster.name(type), group, shelfValue, tier, budget,
                    trader.bundlePrice(), trader.discount());
        } else {
            // 买家预算按展示柜里该品类的累计价值分档（T1 100~150 / T2 200~250 / T3 350~450）
            trader.setStock(List.of());
            trader.setCategory(group);
            // 收购商不设预算（负数字段 = 无限收），砸锅卖铁也全收
            trader.setBudget(type == PawnshopRoster.acquirer ? -1 : budget);
            LOGGER.info("[pawnshop/roster] 买家 品类={} 展厅价值={} 档位=T{} 预算={}",
                    group, shelfValue, tier, trader.budget() < 0 ? "无限" : trader.budget());
        }
        LOGGER.info("[pawnshop/skin] 实体={} 名字={}",
                net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(guest.getType()),
                trader.tradeName());

        level.addFreshEntity(guest);
        // 展示柜商品买家不占普通顾客名额，单独计数
        boolean extra = index < PawnshopRoster.extras(player).length;
        PawnshopLedger.countCustomer(player, trader.kind(), extra);

        int rest = Math.max(0, left - 1);
        Component tail = Component.translatable("message.fast.pawnshop.special.tail", rest);
        player.sendSystemMessage(Component.translatable(seller
                ? "message.fast.pawnshop.special.spawn_seller"
                : "message.fast.pawnshop.special.spawn_buyer",
                Component.translatable(profession(type)), tail));
        return true;
    }

    /**
     * 请一位清仓客人进门：一整批混合货（普通货 + 旧货），报价在生成时按基础价定死。
     *
     * <p>货、报价、身份全部在服务端一次定完，写进实体（{@link LiquidationState}）。
     * 玩家既挑不了货，也看不到整批市值 —— 界面上只有一个整批报价。</p>
     *
     * @param rest 今天还剩几位客人（入场提示用）
     * @return 是否成功放出客人（货池空 / 报价为 0 时返回 false，名额不消耗）
     */
    private static boolean summonLiquidation(ServerPlayer player, BlockPos bellPos, int rest) {
        ServerLevel level = player.serverLevel();
        RandomSource random = player.getRandom();
        PawnshopTradeData.Account account = StarSilver.account(player);
        // 开局第一单：固定「急于处理」的 T1 小批量，给新店一个便宜的起步生意
        boolean opening = !account.liquidationOpeningDone;

        // 规模看展示柜的总陈列价值（T1/T2/T3），额度与普通卖家同一套档位预算
        int globalSlot = PawnshopManager.slotOf(player);
        int tier = opening ? 1
                : PawnshopGoods.buyerTier(PawnshopGoods.displayTotalValue(level, globalSlot));
        int budget = PawnshopGoods.tierBudget(random, tier);
        int target = opening ? budget : Math.max(1, budget * 3 / 2);

        PawnshopLiquidation.Identity identity =
                PawnshopLiquidation.rollIdentity(random, level, globalSlot);
        PawnshopLiquidation.Mood mood = opening
                ? PawnshopLiquidation.moods().get(0)
                : PawnshopLiquidation.rollMood(random);
        int rate = PawnshopLiquidation.rateOf(mood, random);
        List<ItemStack> batch = PawnshopLiquidation.rollBatch(level, identity, random, tier, rate, target,
                !opening);
        int quote = com.main.fast.pawnshop.pricing.PawnshopPricing.liquidationQuote(batch, rate);
        if (batch.isEmpty() || quote <= 0) {
            player.sendSystemMessage(Component.translatable("message.fast.pawnshop.liquidation.no_stock"));
            return false;
        }

        int identityIndex = PawnshopLiquidation.identityIndex(identity);
        int moodIndex = PawnshopLiquidation.moodIndex(mood);
        PawnshopTrader trader = PawnshopActors.create(level, random, null);
        net.minecraft.world.entity.Entity guest = trader.entity();
        Stand stand = standOnStreet(player, bellPos);
        guest.moveTo(stand.x(), stand.y(), stand.z(), stand.yaw(), 0.0F);
        guest.setYBodyRot(stand.yaw());
        guest.setYHeadRot(stand.yaw());
        trader.setTeamId(StarSilver.teamId(player).toString());
        trader.setKind(PawnshopTrader.LIQUIDATION);
        trader.setTradeName(trader.tradeName() + "·" + identity.nameKey());
        trader.setCategory(PawnshopCategories.junk);
        trader.setDiscount(0);
        trader.setStock(batch);
        trader.liquidation().setRatePercent(rate);
        trader.liquidation().setQuote(quote);
        trader.liquidation().setIdentityIndex(identityIndex);
        trader.liquidation().setMoodIndex(moodIndex);

        level.addFreshEntity(guest);
        PawnshopLedger.countCustomer(player, PawnshopTrader.LIQUIDATION, false);

        account.liquidationToday++;
        account.liquidationAbsentDays = 0;
        account.liquidationOpeningDone = true;
        PawnshopTradeData.get(player.server).markDirty();

        LOGGER.info("[pawnshop/liquidation] 第 {} 天第 {} 位清仓客人 身份={} 档位=T{} 种类={} 倾向={} 倍率={}% 报价={} 额度={}{}",
                account.businessDay, account.liquidationToday, identity.id(), tier, batch.size(),
                mood.id(), rate, quote, target, opening ? " 开局" : "");

        player.sendSystemMessage(Component.translatable("message.fast.pawnshop.liquidation.arrived",
                Component.translatable(identity.nameKey()),
                Component.translatable("message.fast.pawnshop.special.tail", rest)));
        player.sendSystemMessage(Component
                .translatable(PawnshopLiquidation.talkKey(identityIndex, moodIndex))
                .withStyle(net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.ITALIC));
        return true;
    }

    /** 调试强制类型：把一个名单位改成卖家或买家。 */
    private static int forced(ServerPlayer player, int type, int forcedKind) {
        if (forcedKind == PawnshopCustomer.SELLER && !PawnshopRoster.isSeller(type)) {
            return PawnshopRoster.sellerType(player, player.getRandom());
        }
        if (forcedKind == PawnshopCustomer.BUYER && PawnshopRoster.isSeller(type)) {
            return player.getRandom().nextBoolean()
                    ? PawnshopRoster.foodBuyer : PawnshopRoster.materialBuyer;
        }
        return type;
    }

    /** 这家以外还能顶上的卖家类型（食品 / 材料 / 矿物），按固定顺序试。 */
    private static int[] otherSellers(int type) {
        return java.util.Arrays.stream(new int[]{
                        PawnshopRoster.foodSeller, PawnshopRoster.materialSeller, PawnshopRoster.mineralSeller})
                .filter(candidate -> candidate != type)
                .toArray();
    }

    /** 顾客在界面上的职业后缀（翻译键）。 */
    public static String profession(int type) {
        return switch (type) {
            case PawnshopRoster.chefMeat -> "npc.fast.profession.chef_meat";
            case PawnshopRoster.chefPlant -> "npc.fast.profession.chef_plant";
            case PawnshopRoster.foodSeller -> "npc.fast.profession.food_seller";
            case PawnshopRoster.materialSeller -> "npc.fast.profession.material_seller";
            case PawnshopRoster.mineralSeller -> "npc.fast.profession.mineral_seller";
            case PawnshopRoster.lumberjack -> "npc.fast.profession.lumberjack";
            case PawnshopRoster.acquirer -> "npc.fast.profession.acquirer";
            case PawnshopRoster.landlord -> "npc.fast.profession.landlord";
            case PawnshopRoster.worksiteForeman -> "npc.fast.profession.foreman";
            case PawnshopRoster.fishingMerchant -> "npc.fast.fishing_merchant.title";
            case PawnshopRoster.weaponsmith -> "npc.fast.weaponsmith.title";
            case PawnshopRoster.liquidation -> "npc.fast.profession.liquidation";
            case PawnshopRoster.foodBuyer -> "npc.fast.profession.food_buyer";
            case PawnshopRoster.materialBuyer -> "npc.fast.profession.material_buyer";
            case PawnshopRoster.weaponBuyer -> "npc.fast.profession.weapon_buyer";
            default -> "npc.fast.visitor";
        };
    }

    /**
     * 配货。
     *
     * <p>目标总价由 {@code budget}（T 度额度）定，不再按件数硬凑：</p>
     * <ul>
     *   <li><b>厨师（畜牧/农夫）</b>：从「至少两种原料」的菜谱里挑，只带属于自己品类的那几样 ——
     *       玩家买到的一批货能直接对应某道菜（或几道菜），不会「有肉没菜、有菜没盐」；</li>
     *   <li><b>矿物商人</b>：只卖「矿物」品类（煤炭、未烧制的原矿、宝石、矿物块、金属锭）；</li>
     *   <li><b>材料商人</b>：卖「材料」里扣掉矿物的那部分，两家不重货；</li>
     *   <li><b>普通卖家</b>：在品类池里随机抽，凑到额度为止。</li>
     * </ul>
     *
     * <p>种类数由 {@link #rollKinds} 摇 2~5 种（卖家只有一页货，翻页是买家上架区专用的）。
     * 件数一律最后补到贴着额度 —— 普通卖家在 {@link #rollGroupStock} 里补，
     * 厨师按菜谱挑完原料后也走 {@link #topUpQuantities} 补一次，两边都能落到 T 档附近。</p>
     */
    private static List<ItemStack> rollStock(ServerLevel level, int type, int budget, RandomSource random) {
        if (type == PawnshopRoster.weaponsmith) {
            // 武器匠的货不是从价表池子里抓的，是按匠魂自己的 API 现组几件成品
            return com.main.fast.pawnshop.npc.WeaponsmithStock.roll(random);
        }
        int kinds = rollKinds(random);
        if (PawnshopRoster.isChef(type)) {
            List<ItemStack> stock = rollChefStock(level, type == PawnshopRoster.chefMeat, budget, random, kinds);
            // 菜谱只定「带哪几样」，件数还是按额度补，免得 T3 的厨师只拎两把菜上门
            topUpQuantities(stock, budget, random);
            return stock;
        }
        List<ItemStack> pool = switch (type) {
            case PawnshopRoster.mineralSeller -> PawnshopGoods.tinkerMaterialPool(level);
            case PawnshopRoster.materialSeller -> PawnshopGoods.materialPool(level);
            case PawnshopRoster.lumberjack -> PawnshopGoods.lumberPool(level);
            default -> PawnshopGoods.poolOfGroup(level, PawnshopRoster.group(type));
        };
        return rollGroupStock(budget, random, pool, kinds);
    }

    /** 一位客人带几种货：2~5 种，正好一页摆满还有富余。 */
    private static int rollKinds(RandomSource random) {
        return 2 + random.nextInt(4);
    }

    /** 厨师配货：按菜谱挑原料，凑齐自己品类的那部分。 */
    private static List<ItemStack> rollChefStock(ServerLevel level, boolean meat, int budget,
                                                 RandomSource random, int kinds) {
        List<List<ItemStack>> recipes = PawnshopGoods.recipes(level);
        if (recipes.isEmpty()) {
            // 菜谱索引空（配方还没加载完）就退回随机抽，总比空手强
            return rollGroupStock(budget, random, PawnshopGoods.chefPool(level, meat), kinds);
        }

        List<ItemStack> stock = new ArrayList<>();
        int total = 0;
        // 大多数菜谱跟这个厨师无关（纯肉菜 / 纯素菜），靠多次抽签捞到相关的
        for (int attempt = 0; attempt < 24 && total < budget && stock.size() < kinds; attempt++) {
            List<ItemStack> part = chefPart(level, recipes.get(random.nextInt(recipes.size())), meat);
            if (part.isEmpty()) {
                continue;
            }

            // 一道菜要就带齐，挤不进剩下的种类数就换一道（半道菜 = 玩家「总是缺某种原料」的来源）；
            // 架子还空的时候例外 —— 宁可这次多带一种，也别让客人空手回去
            if (!stock.isEmpty() && stock.size() + part.size() > kinds) {
                continue;
            }

            // 先算「这道菜里自己那部分每种各 1 个」要多少钱：买不起就换一道
            int floorCost = 0;
            for (ItemStack ingredient : part) {
                floorCost += PawnshopPrices.priceOf(ingredient);
            }
            if (!stock.isEmpty() && budget - total < floorCost) {
                continue;
            }

            for (ItemStack ingredient : part) {
                if (alreadyHave(stock, ingredient)) {
                    continue;
                }
                int unit = PawnshopPrices.priceOf(ingredient);
                if (unit <= 0) {
                    continue;
                }
                int count = 1 + random.nextInt(4);
                int remain = budget - total;
                if (remain < unit * count) {
                    count = Math.max(1, remain / unit);
                }
                count = Math.min(count, ingredient.getMaxStackSize());
                ItemStack goods = ingredient.copy();
                goods.setCount(count);
                stock.add(goods);
                total += unit * count;
            }
        }
        if (stock.isEmpty()) {
            // 一道相关的菜都没抽到（菜谱索引里全是纯素/纯肉），退回随机抽
            return rollGroupStock(budget, random, PawnshopGoods.chefPool(level, meat), kinds);
        }
        return stock;
    }

    /** 这道菜里属于这位厨师的那部分原料（畜牧只要肉、农夫只要植物）。 */
    private static List<ItemStack> chefPart(ServerLevel level, List<ItemStack> recipe, boolean meat) {
        List<ItemStack> part = new ArrayList<>();
        for (ItemStack ingredient : recipe) {
            boolean mine = meat
                    ? PawnshopGoods.isMeat(level, ingredient)
                    : PawnshopGoods.isPlantIngredient(level, ingredient);
            if (mine) {
                part.add(ingredient);
            }
        }
        return part;
    }

    /**
     * 普通卖家配货：先把额度花在「种类」上，再把额度补进「数量」。
     *
     * <ol>
     *   <li>额度 {@code budget} 是客人上门时按 T 档摇好的总价（{@link PawnshopGoods#tierBudget}）；</li>
     *   <li><b>抽种类</b>：从品类池随机抽，每种先按 1 件计价，抽中的种类单价总和<b>不超过</b>额度；</li>
     *   <li><b>补数量</b>：随机往已选的某一格上加件数（加到堆叠上限或额度用完为止），
     *       一直加到「再塞一件最便宜的就超额」，也就是<b>贴着额度</b>，不硬凑、也不会大幅低于额度。</li>
     * </ol>
     *
     * <p>旧写法是「2~5 种 × 每种 1~3 件」，便宜品类（材料那种 4~24 的货）永远凑不到 T3 的
     * 525~675，才会出现「T3 客人只带几十块货」；现在额度是真的会被花完。</p>
     */
    private static List<ItemStack> rollGroupStock(int budget, RandomSource random, List<ItemStack> pool, int kinds) {
        // 单件就超过额度的货先滤掉，否则「种类」那一步永远抽不进来
        List<ItemStack> affordable = new ArrayList<>();
        for (ItemStack candidate : pool) {
            int price = PawnshopPrices.priceOf(candidate);
            if (price > 0 && price <= budget) {
                affordable.add(candidate);
            }
        }
        if (affordable.isEmpty()) {
            return List.of();
        }

        // 1) 抽种类：每种先算 1 件，种类单价合计不超过额度
        List<ItemStack> stock = new ArrayList<>();
        int spentOnKinds = 0;
        for (int attempt = 0; attempt < 60 && stock.size() < kinds; attempt++) {
            ItemStack goods = affordable.get(random.nextInt(affordable.size())).copy();
            // 一格一种：同一种货重复抽到就换一样，否则「2~5 种」会被同一件货占掉两格
            if (alreadyHave(stock, goods)) {
                continue;
            }
            int unit = PawnshopPrices.priceOf(goods);
            if (unit <= 0 || spentOnKinds + unit > budget) {
                continue;
            }
            goods.setCount(1);
            stock.add(goods);
            spentOnKinds += unit;
        }
        if (stock.isEmpty()) {
            return List.of();
        }

        // 2) 补数量：贴着额度加。加满一叠还不够（便宜货常见：2 种 × 64 件也到不了 T3），
        //    再补一种继续加 —— 卖家只有一页 9 格，所以上限 9 种
        int maxKinds = PawnshopTradeLayout.slotsPerPage;
        while (true) {
            topUpQuantities(stock, budget, random);
            int spent = totalPrice(stock);
            int cheapest = cheapestOf(stock);
            if (budget - spent < cheapest || stock.size() >= maxKinds) {
                break;
            }
            // 每叠都满了还差额度：再加一种，直到一页摆满或额度花完
            boolean added = false;
            for (int attempt = 0; attempt < 40; attempt++) {
                ItemStack goods = affordable.get(random.nextInt(affordable.size())).copy();
                if (alreadyHave(stock, goods)) {
                    continue;
                }
                int unit = PawnshopPrices.priceOf(goods);
                if (unit <= 0 || spent + unit > budget) {
                    continue;
                }
                goods.setCount(1);
                stock.add(goods);
                added = true;
                break;
            }
            if (!added) {
                break;
            }
        }
        return stock;
    }

    /**
     * 把已有货的件数往上补，直到「再塞一件最便宜的就超额」为止。
     *
     * <p><b>只动数量、不加种类</b> —— 厨师和普通卖家共用这一段：
     * 普通卖家在 {@link #rollGroupStock} 里补完还会再加种类，
     * 厨师那条线只补数量，保证「带哪几样」仍由菜谱决定。</p>
     */
    private static void topUpQuantities(List<ItemStack> stock, int budget, RandomSource random) {
        if (stock.isEmpty()) {
            return;
        }
        int spent = totalPrice(stock);
        int cheapest = cheapestOf(stock);
        if (cheapest <= 0) {
            return;
        }
        int stuck = 0;
        for (int attempt = 0; attempt < 200 && budget - spent >= cheapest; attempt++) {
            ItemStack goods = stock.get(random.nextInt(stock.size()));
            int unit = PawnshopPrices.priceOf(goods);
            if (unit <= 0) {
                continue;
            }
            int room = Math.min(goods.getMaxStackSize() - goods.getCount(), (budget - spent) / unit);
            if (room <= 0) {
                // 这一格满了就换一格；连着几格都塞不下说明这批货已经贴到底了
                if (++stuck >= stock.size() * 2) {
                    break;
                }
                continue;
            }
            stuck = 0;
            int add = 1 + random.nextInt(room);
            goods.setCount(goods.getCount() + add);
            spent += unit * add;
        }
    }

    /** 这一批货的原价合计。 */
    private static int totalPrice(List<ItemStack> stock) {
        int total = 0;
        for (ItemStack goods : stock) {
            total += PawnshopPrices.priceOf(goods) * goods.getCount();
        }
        return total;
    }

    /** 这批货里最便宜的单件价（判断还能不能再塞一件）。 */
    private static int cheapestOf(List<ItemStack> stock) {
        int cheapest = Integer.MAX_VALUE;
        for (ItemStack goods : stock) {
            int unit = PawnshopPrices.priceOf(goods);
            if (unit > 0) {
                cheapest = Math.min(cheapest, unit);
            }
        }
        return cheapest == Integer.MAX_VALUE ? 0 : cheapest;
    }

    /** 已经带过同种货就不重复占格子。 */
    private static boolean alreadyHave(List<ItemStack> stock, ItemStack stack) {
        for (ItemStack existing : stock) {
            if (ItemStack.isSameItem(existing, stack)) {
                return true;
            }
        }
        return false;
    }

    /** 站位：店门前的街道上，正对建筑。 */
    private record Stand(double x, double y, double z, float yaw) {
    }

    /**
     * 顾客固定站在自家店铺门前的街道上，面朝建筑 —— 和玩家选完店被送到的位置同一套几何，
     * 只是往侧面偏两格，免得和玩家叠在一起。没有选店时退回铃的位置。
     */
    private static Stand standOnStreet(ServerPlayer player, BlockPos fallback) {
        int globalSlot = PawnshopManager.slotOf(player);
        if (globalSlot < 0) {
            return new Stand(fallback.getX() + 0.5, fallback.getY(), fallback.getZ() + 0.5,
                    player.getYRot() + 180.0F);
        }
        PawnshopLayout.Slot slot = PawnshopLayout.slot(PawnshopLayout.slotIndexOf(globalSlot));
        int streetStart = PawnshopLayout.streetStart(PawnshopLayout.streetOf(globalSlot));

        // 临街面按结构实际深度算：结构从 slot.minZ() 往 +Z 展开，现代店只有 15 深，
        // 门口会空出 2 格，用 maxZ 会把顾客摆远两格。
        ServerLevel level = player.serverLevel();
        String styleId = PawnshopSavedData.get(player.server).styleOf(globalSlot);
        int depth = styleId == null ? -1 : PawnshopStructure.depthOf(level, styleId);
        if (depth <= 0) {
            depth = slot.depth();
        }
        int frontZ = slot.highSide() ? slot.minZ() : slot.minZ() + depth - 1;

        // 站在店门正中、离临街墙面 2 格
        double x = streetStart + slot.centerX() + 0.5;
        double z = slot.highSide() ? frontZ - 2.0 : frontZ + 2.0;
        // highSide 的店在 z 大的一侧，面朝 +Z（yaw 0）；另一侧面朝 -Z（yaw 180）
        float yaw = slot.highSide() ? 0.0F : 180.0F;
        return new Stand(x, 84.0, z, yaw);
    }
}
