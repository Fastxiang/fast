package com.main.fast.compat.jei.wishing;

import com.main.fast.shop.ShopManager;
import com.main.fast.shop.client.ClientShopCache;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * 一条「许愿」JEI 条目。
 *
 * <p>原料永远是通关凭证 {@code fast:instance_passN}；产出有两种：</p>
 * <ul>
 *   <li>{@link Kind#INFINITE}：许愿 100 次的奖励 {@code fast:no_shrink_keyN}；</li>
 *   <li>{@link Kind#PURCHASE}：许愿 1 次解锁商店购买权限，产出显示普通钥匙 {@code fast:keyN}。</li>
 * </ul>
 *
 * <p>普通钥匙和无限钥匙都会以隐藏原料的形式挂进条目，左右键都能翻到这里。</p>
 */
public final class WishingJeiRecipe {

    public enum Kind {
        INFINITE,
        PURCHASE
    }

    /** 通关凭证的编号上限（脚本按 1..49 注册） */
    private static final int KEY_COUNT = 49;

    private final Kind kind;
    private final ItemStack pass;
    private final ItemStack result;
    private final ItemStack key;
    private final Component hint;
    private final List<Component> description;

    private WishingJeiRecipe(Kind kind, ItemStack pass, ItemStack result, ItemStack key,
                             Component hint, List<Component> description) {
        this.kind = kind;
        this.pass = pass;
        this.result = result;
        this.key = key;
        this.hint = hint;
        this.description = description;
    }

    /** 把 1..49 号通关凭证全部转成条目（物品解不出来的直接跳过） */
    public static List<WishingJeiRecipe> buildAll() {
        List<WishingJeiRecipe> recipes = new ArrayList<>();

        for (int i = 1; i <= KEY_COUNT; i++) {
            ItemStack pass = stack("fast:instance_pass" + i);
            ItemStack key = stack("fast:key" + i);
            ItemStack infinite = stack("fast:no_shrink_key" + i);

            if (pass == null || key == null || infinite == null) {
                continue;
            }

            // 只有「商店里靠这把钥匙的阶段解锁」的钥匙才有购买权限这回事，
            // 其余钥匙（本来就能买、或者根本不上架）不该出现购买权限的文案
            boolean unlockable = needsWishToBuy(key, "key" + i);

            recipes.add(infinite(pass, key, infinite, unlockable));

            if (unlockable) {
                recipes.add(purchase(pass, key));
            }
        }

        return recipes;
    }

    private static WishingJeiRecipe infinite(ItemStack pass, ItemStack key, ItemStack infinite,
                                            boolean unlockable) {
        List<Component> description = new ArrayList<>();
        description.add(text("jei.fast.wishing.desc.consume",
                "把通关凭证丢进许愿池即可许愿，每次许愿消耗 1 个。"));
        description.add(text("jei.fast.wishing.desc.infinite",
                "许愿满 100 次后，神明会赐予该副本的无限钥匙，可无限使用。"));

        if (unlockable) {
            description.add(text("jei.fast.wishing.desc.first",
                    "第 1 次许愿还会解锁商店里该副本钥匙的购买权限。"));
        }

        return new WishingJeiRecipe(
                Kind.INFINITE,
                pass,
                infinite,
                key,
                Component.translatableWithFallback("jei.fast.wishing.hint.infinite", "许愿 100 次 → 无限钥匙"),
                description);
    }

    private static WishingJeiRecipe purchase(ItemStack pass, ItemStack key) {
        return new WishingJeiRecipe(
                Kind.PURCHASE,
                pass,
                key,
                key,
                Component.translatableWithFallback("jei.fast.wishing.hint.purchase", "许愿 1 次 → 购买权限"),
                List.of(
                        text("jei.fast.wishing.desc.consume",
                                "把通关凭证丢进许愿池即可许愿，每次许愿消耗 1 个。"),
                        text("jei.fast.wishing.desc.purchase",
                                "许愿 1 次即可解锁商店里该副本钥匙的购买权限。"),
                        text("jei.fast.wishing.desc.rebuy",
                                "解锁之后可以在商店用金币反复购买这把钥匙。")));
    }

    /**
     * 这把钥匙是不是「许愿 1 次才卖」。
     *
     * <p>商店条目的 {@code requiredStage} 正好等于钥匙自己的阶段名时，
     * 说明它靠许愿解锁（脚本里 {@code registerAStagesKey} 注册的那批）；</p>
     */
    private static boolean needsWishToBuy(ItemStack key, String stage) {
        for (ShopManager.ShopEntry entry : shopEntries()) {
            if (!entry.buy || entry.stack.getItem() != key.getItem()) {
                continue;
            }
            return stage.equals(entry.requiredStage);
        }
        return false;
    }

    private static List<ShopManager.ShopEntry> shopEntries() {
        List<ShopManager.ShopEntry> cached = ClientShopCache.get("main");
        if (!cached.isEmpty()) {
            return cached;
        }
        return ShopManager.getShop("main");
    }

    private static Component text(String key, String fallback) {
        return Component.translatableWithFallback(key, fallback);
    }

    private static ItemStack stack(String itemId) {
        ResourceLocation id = ResourceLocation.tryParse(itemId);
        if (id == null) {
            return null;
        }

        Item item = BuiltInRegistries.ITEM.get(id);
        if (item == Items.AIR) {
            return null;
        }

        return new ItemStack(item);
    }

    public ItemStack getPass() {
        return pass;
    }

    public ItemStack getResult() {
        return result;
    }

    public ItemStack getKey() {
        return key;
    }

    public Component getHint() {
        return hint;
    }

    public List<Component> getDescription() {
        return description;
    }

    /** 无限钥匙那条才需要把 100 次写进标题右侧，购买权那条靠 hint 区分 */
    public Kind getKind() {
        return kind;
    }
}
