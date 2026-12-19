package com.main.fast.maid.cook;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.inventory.container.task.TaskConfigContainer;
import com.main.fast.registry.FastMenus;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.items.SlotItemHandler;

/**
 * 厨师的工作页面：女仆那套任务配置界面（{@code TaskConfigContainer}）多加一格菜谱。
 *
 * <p>格子接的是女仆自己的任务背包第 0 格（{@code EntityMaid#getTaskInv}），
 * 所以菜谱跟着女仆存档走，不需要另开网络包；槽位内容由原版容器同步机制统一处理。</p>
 */
public class CookTaskMenu extends TaskConfigContainer {

    /** 菜谱格在界面里的位置（相对左上角）。 */
    public static final int SLOT_X = 90;
    public static final int SLOT_Y = 62;

    /** 客户端拿不到女仆实体时用的兜底格子，保证两边槽位数量一致。 */
    private final ItemStackHandler fallback = new ItemStackHandler(1);

    /**
     * 菜谱格在 {@code slots} 里的下标。
     *
     * <p>不能写死：玩家侧是 27 格背包 + 9 格快捷栏共 36 格，先由父类加完，菜谱格排在它们后面。
     * 之前按 27 算，正好读到玩家快捷栏第一格，界面上就显示成「玩家第一个格子里的菜谱」。</p>
     */
    private int recipeSlotIndex = -1;

    public static CookTaskMenu fromNetwork(int id, Inventory inventory, FriendlyByteBuf buffer) {
        return new CookTaskMenu(id, inventory, buffer.readInt());
    }

    public CookTaskMenu(int id, Inventory inventory, int entityId) {
        super(FastMenus.COOK_TASK.get(), id, inventory, entityId);
        EntityMaid maid = this.getMaid();
        this.recipeSlotIndex = this.slots.size();
        this.addSlot(new RecipeSlot(maid == null ? this.fallback : maid.getTaskInv(), SLOT_X, SLOT_Y));
    }

    public ItemStack recipeBook() {
        return this.recipeSlotIndex < 0 ? ItemStack.EMPTY : this.getSlot(this.recipeSlotIndex).getItem();
    }

    /** 只收「记录过、记的是炒锅」的菜谱。 */
    private static final class RecipeSlot extends SlotItemHandler {

        private RecipeSlot(IItemHandler handler, int x, int y) {
            super(handler, 0, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return CookRecipe.isPotBook(stack);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }
}
