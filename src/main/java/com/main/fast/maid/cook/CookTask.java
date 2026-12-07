package com.main.fast.maid.cook;

import com.github.tartaricacid.touhoulittlemaid.api.task.IMaidTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.inventory.container.AbstractMaidContainer;
import com.google.common.collect.Lists;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 女仆职业「厨师」：守着炒锅按菜谱做菜，没料了会自己开口要。
 *
 * <p>和其他职业一样是一个 {@link IMaidTask}，但走的是「工作」而不是「战斗」那条线：
 * 不加任何攻击行为，只挂 {@link CookBehavior}。菜谱放在工作页面（
 * {@link #getTaskConfigGuiProvider}）的那一格，存在女仆自己的任务背包里
 * （{@code EntityMaid#getTaskInv} 第 0 格，随女仆存档一起保存）。</p>
 */
public class CookTask implements IMaidTask {

    public static final ResourceLocation UID = new ResourceLocation("fast", "cook");

    /** 找锅的范围：厨房一般就在身边几步，小一点别把整片屋子扫一遍。 */
    private static final float SEARCH_RADIUS = 6.0F;

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public ItemStack getIcon() {
        Item pot = BuiltInRegistries.ITEM.get(new ResourceLocation(CookeryBridge.MODID, "pot"));
        return new ItemStack(pot == Items.AIR ? Items.CAMPFIRE : pot);
    }

    @Override
    @Nullable
    public SoundEvent getAmbientSound(EntityMaid maid) {
        return null;
    }

    @Override
    public List<Pair<Integer, BehaviorControl<? super EntityMaid>>> createBrainTasks(EntityMaid maid) {
        List<Pair<Integer, BehaviorControl<? super EntityMaid>>> tasks = Lists.newArrayList();
        tasks.add(Pair.of(5, new CookBehavior()));
        return tasks;
    }

    @Override
    public float searchRadius(EntityMaid maid) {
        return SEARCH_RADIUS;
    }

    /** 做菜时不用来回瞎晃，站着干活更像样 */
    @Override
    public boolean enableLookAndRandomWalk(EntityMaid maid) {
        return false;
    }

    @Override
    public MenuProvider getTaskConfigGuiProvider(EntityMaid maid) {
        final int entityId = maid.getId();
        return new MenuProvider() {

            @Override
            public Component getDisplayName() {
                return Component.translatable("gui.fast.cook.title");
            }

            @Override
            public AbstractMaidContainer createMenu(int index, Inventory playerInventory, Player player) {
                return new CookTaskMenu(index, playerInventory, entityId);
            }
        };
    }

    @Override
    public List<Pair<String, java.util.function.Predicate<EntityMaid>>> getConditionDescription(EntityMaid maid) {
        return Lists.newArrayList(Pair.of("has_recipe", entity -> CookRecipe.isPotBook(
                entity.getTaskInv().getStackInSlot(0))));
    }

    @Override
    public String getMaidActionSummary() {
        return "Cook dishes at a pot";
    }
}
