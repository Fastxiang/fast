package com.main.fast.combat;

import com.main.fast.Fast;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TridentItem;
import net.minecraftforge.event.ItemAttributeModifierEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

/**
 * 把原版剑/斧拉到「匠魂同阶段 1.25 倍」的水平。
 *
 * <p>原版武器不能锻，所以给 25% 的补偿。数值按匠魂的材质阶段换算：
 * 匠魂面板 = 材料 head 攻击 + 玩家基础 1，再 ×1.25。</p>
 *
 * <p>直接改物品属性（{@link ItemAttributeModifierEvent}），所以怪物手里的原版剑
 * 也是这个数值 —— 这是明确要的效果，不是副作用。</p>
 *
 * <p>覆盖范围：原版剑、斧、三叉戟。镐/铲/锄是工具不是武器，没动。</p>
 */
@Mod.EventBusSubscriber(modid = Fast.MODID)
public final class VanillaWeaponBoost {

    private static final UUID modifierId =
            UUID.nameUUIDFromBytes("fast:vanilla_weapon".getBytes(StandardCharsets.UTF_8));

    /**
     * 目标面板攻击力（已经含玩家基础 1，且已 ×1.25）。
     *
     * <p>木 → 下界合金 **严格递增**，在 29 ~ 58 之间按材质档次均分：
     * 29 / 35 / 41 / 46 / 52 / 58。之前木比石高，是因为匠魂的 tier 偏移
     * （tier1 +3、tier0 +0）把木抬到了石上面，跟原版直觉反了。</p>
     */
    private static final Map<Tier, Float> swordPanel = Map.of(
            Tiers.WOOD, 29.0F,
            Tiers.STONE, 35.0F,
            Tiers.IRON, 41.0F,
            Tiers.GOLD, 46.0F,
            Tiers.DIAMOND, 52.0F,
            Tiers.NETHERITE, 58.0F
    );

    /** 斧头保持「比剑高一点、但攻速慢」的老关系。 */
    private static final float axeBonus = 3.0F;

    /**
     * 三叉戟：不是 TieredItem，没有材质分档，攻击力写死在属性里。
     * 按一阶段的基准 29 算：29 × 1.25 = 36.25。
     */
    private static final float tridentPanel = 29.0F * 1.25F;

    private VanillaWeaponBoost() {
    }

    @SubscribeEvent
    public static void modify(ItemAttributeModifierEvent event) {
        if (event.getSlotType() != EquipmentSlot.MAINHAND) {
            return;
        }
        float panel = panelOf(event.getItemStack());
        if (panel < 0.0F) {
            return;
        }
        // 把原来那条攻击力拿掉，换成我们算的；攻速等其它属性原样保留
        event.removeAttribute(Attributes.ATTACK_DAMAGE);
        event.addModifier(Attributes.ATTACK_DAMAGE, new AttributeModifier(modifierId,
                "fast:vanilla_weapon", panel - 1.0D, AttributeModifier.Operation.ADDITION));
    }

    /**
     * 这件原版武器我们给的目标面板攻击力（含玩家基础 1）；不归我们管的返回 -1。
     *
     * <p>当铺的动态定价也用这个数（减掉基础 1 就是武器本身的攻击力），
     * 所以价格和实际打出来的伤害永远是同一套来源。</p>
     */
    public static float panelOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return -1.0F;
        }
        Item item = stack.getItem();
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        if (id == null || !"minecraft".equals(id.getNamespace())) {
            // 只碰原版那几把，模组自己的剑（哪怕继承 SwordItem）不掺和
            return -1.0F;
        }
        if (item instanceof TridentItem) {
            return tridentPanel;
        }
        if (!(item instanceof SwordItem) && !(item instanceof AxeItem)) {
            return -1.0F;
        }
        if (!(item instanceof TieredItem tiered)) {
            return -1.0F;
        }
        Float base = swordPanel.get(tiered.getTier());
        if (base == null) {
            return -1.0F;
        }
        return item instanceof AxeItem ? base + axeBonus : base;
    }
}
