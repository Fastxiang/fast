package com.main.fast.tconstruct.forge;

import com.main.fast.tconstruct.api.FastBlank;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.library.materials.definition.MaterialId;

import java.util.Map;

/**
 * 锻造系统的对外接口：材料词条注册 + 概率查询 + 成型加成结算。
 *
 * <p>整合包脚本 / 别的模组只要 {@code FastForge.register(materialId, perk, value)} 就能给某条匠魂材料
 * 挂上锻造词条；同一材料同一词条多次注册会叠加。</p>
 */
public final class FastForge {

    private FastForge() {
    }

    /** 给一条匠魂材料挂词条。数值单位：百分比词条直接写 15 = +15%，次数词条写整数。 */
    public static void register(MaterialId material, ForgePerk perk, float value) {
        Forge.mark(material, perk, value);
    }

    /** 同上，材料用 {@code "tconstruct:iron"} 这种字符串写，省得脚本里 new。 */
    public static void register(String materialId, ForgePerk perk, float value) {
        ResourceLocation id = ResourceLocation.tryParse(materialId);
        if (id != null) {
            Forge.mark(new MaterialId(id), perk, value);
        }
    }

    /**
     * 给材料挂「副材料」词条：这条材料被用在手柄/绑定/握把这类位置时才生效。
     *
     * <p>同一条材料可以两套都有（例如木头），主件按 {@link #register} 那一套，
     * 副件按这一套 —— 副件通常弱得多，避免三四个部件叠出一个怪物。</p>
     */
    public static void registerSecondary(String materialId, ForgePerk perk, float value) {
        ResourceLocation id = ResourceLocation.tryParse(materialId);
        if (id != null) {
            Forge.markSecondary(new MaterialId(id), perk, value);
        }
    }

    public static void clear() {
        Forge.clearMarks();
    }

    public static Map<ForgePerk, Float> marksOf(ItemStack tool) {
        return Forge.marksOf(tool);
    }

    /** 一颗胚当前这一锤的五档概率。 */
    public static Forge.Chances chances(ItemStack blank, long now) {
        ItemStack tool = FastBlank.resultOf(blank);
        Map<ForgePerk, Float> perks = Forge.marksOf(tool);
        return Forge.chances(FastBlank.level(blank), perks, FastBlank.inInsight(blank, now));
    }
}
