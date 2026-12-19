package com.main.fast.pawnshop.junk;

import com.simibubi.create.content.logistics.box.PackageEntity;
import com.simibubi.create.content.logistics.box.PackageItem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * 把旧货抽出来的产物装进 Create 包裹，并在玩家身前放下。
 *
 * <p>只有装了 Create 才会调用这里：本类直接引用 Create 的类，调用方必须先用
 * {@code ModList.get().isLoaded("create")} 判断，避免没有 Create 的整合包加载失败。</p>
 *
 * <p>包裹根标签带 {@link JunkItem#PACKAGE_TAG}，客户端 tooltip mixin 据此把内容物替换成问号。</p>
 */
public final class JunkPackages {

    private JunkPackages() {
    }

    /** 在玩家朝向的前方放一个装着 {@code drops} 的包裹。 */
    public static void place(ServerPlayer player, List<ItemStack> drops) {
        ServerLevel level = player.serverLevel();
        ItemStack box = PackageItem.containing(drops);
        box.getOrCreateTag().putBoolean(JunkItem.PACKAGE_TAG, true);

        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0D, look.z);
        if (flat.lengthSqr() < 1.0E-4D) {
            flat = new Vec3(0.0D, 0.0D, 1.0D);
        }
        Vec3 pos = player.position()
                .add(flat.normalize().scale(1.5D))
                .add(0.0D, 0.2D, 0.0D);
        level.addFreshEntity(PackageEntity.fromItemStack(level, pos, box));
    }
}
