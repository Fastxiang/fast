package com.main.fast.pawnshop.husbandry;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.gameevent.GameEvent;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.BabyEntitySpawnEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 当铺里的动物交配后不立刻生崽：取消原版当场刷崽，把幼崽的 NBT 记在母兽身上，
 * 等打烊结算（{@link Husbandry#settleDay}）再生出来 —— 也就是「怀一天」。
 */
public final class HusbandryEvents {

    private HusbandryEvents() {
    }

    public static void register() {
        MinecraftForge.EVENT_BUS.register(HusbandryEvents.class);
    }

    /**
     * 当铺里的羊改走这里剪毛：每天 3 次，前两次剪完仍是毛茸茸。
     *
     * <p>Forge 的剪刀右键在 {@code Player#interactOn} 里会先发
     * {@code PlayerInteractEvent.EntityInteract}（{@code ForgeHooks.onInteractEntity}），
     * 取消后就不会再走 {@code ShearsItem.interactLivingEntity} → {@code Sheep#onSheared}
     * 那条原版路径，次数由这里手动记。</p>
     */
    @SubscribeEvent
    public static void onSheepInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getTarget() instanceof Sheep sheep)
                || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!Husbandry.isShopLevel(sheep.level())) {
            return;
        }
        ItemStack stack = event.getItemStack();
        if (!stack.is(Items.SHEARS) || !sheep.isAlive() || sheep.isBaby()) {
            return;
        }

        event.setCanceled(true);
        int uses = sheep.getPersistentData().getInt(Husbandry.SHEAR_USES);
        if (uses >= Husbandry.SHEARS_PER_DAY) {
            event.setCancellationResult(InteractionResult.FAIL);
            return;
        }
        event.setCancellationResult(InteractionResult.SUCCESS);

        int next = uses + 1;
        sheep.getPersistentData().putInt(Husbandry.SHEAR_USES, next);

        // 原版剪毛：音效、掉 1~3 份羊毛、sheared=true
        sheep.shear(SoundSource.PLAYERS);
        sheep.gameEvent(GameEvent.SHEAR, player);
        stack.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(event.getHand()));

        // 没剪满 3 次，毛还在
        if (next < Husbandry.SHEARS_PER_DAY) {
            sheep.setSheared(false);
        }
    }

    @SubscribeEvent
    public static void onBabySpawn(BabyEntitySpawnEvent event) {
        if (!(event.getParentA() instanceof Animal parentA)) {
            return;
        }
        AgeableMob child = event.getChild();
        if (child == null || !Husbandry.isShopLevel(parentA.level())) {
            return;
        }

        // 原版会当场刷崽；取消后 Forge 自己会把双方冷却设为 6000 并 resetLove
        // （见 Animal#spawnChildFromBreeding 的 cancelled 分支），这里只把幼崽留到打烊。
        event.setCanceled(true);

        if (Husbandry.isPregnant(parentA)) {
            return;
        }
        CompoundTag childTag = new CompoundTag();
        child.saveWithoutId(childTag);
        childTag.putString("id", EntityType.getKey(child.getType()).toString());
        parentA.getPersistentData().put(Husbandry.PREGNANT, childTag);
    }
}
