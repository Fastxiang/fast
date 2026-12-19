package com.main.fast.pawnshop.network;

import com.main.fast.pawnshop.altar.AltarPlacement;
import com.main.fast.pawnshop.altar.AltarStructure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 客户端 -&gt; 服务端：祭坛放置器的两次右键。
 *
 * <ul>
 *   <li>{@code place = false}：第一次右键，服务端按锚点 + 朝向读 TLM 模板，回一张预览；</li>
 *   <li>{@code place = true}：第二次右键，服务端查背包、扣料、摆方块并建造。</li>
 * </ul>
 *
 * <p>结构数据只在服务端算（模板在 TLM 的 jar 里），客户端不另抄一份坐标。</p>
 */
public class PacketAltarAction {

    private final boolean place;
    private final BlockPos anchor;
    private final int direction;

    public PacketAltarAction(boolean place, BlockPos anchor, Direction direction) {
        this(place, anchor, (direction == null ? Direction.NORTH : direction).get3DDataValue());
    }

    private PacketAltarAction(boolean place, BlockPos anchor, int direction) {
        this.place = place;
        this.anchor = anchor;
        this.direction = direction;
    }

    public static void encode(PacketAltarAction msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.place);
        buf.writeBlockPos(msg.anchor);
        buf.writeVarInt(msg.direction);
    }

    public static PacketAltarAction decode(FriendlyByteBuf buf) {
        return new PacketAltarAction(buf.readBoolean(), buf.readBlockPos(), buf.readVarInt());
    }

    public static void handle(PacketAltarAction msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        ServerPlayer player = context.getSender();
        if (player == null) {
            context.setPacketHandled(true);
            return;
        }
        context.enqueueWork(() -> {
            Direction direction = Direction.from3DDataValue(msg.direction);
            if (direction.getAxis().isVertical()) {
                direction = Direction.NORTH;
            }
            if (msg.place) {
                if (AltarPlacement.place(player, msg.anchor, direction)) {
                    // 成功才让客户端把预览收掉；失败就留着，玩家补完材料再点一次
                    PawnshopNetwork.sendAltarPreview(player, true, List.of(), "");
                }
                return;
            }

            ServerLevel level = player.serverLevel();
            List<PacketAltarPreview.Group> groups = new ArrayList<>();
            for (Direction dir : new Direction[]{Direction.NORTH, Direction.SOUTH,
                    Direction.WEST, Direction.EAST}) {
                AltarStructure.Layout layout = AltarStructure.layout(level, msg.anchor, dir);
                if (layout == null) {
                    continue;
                }
                List<BlockPos> cells = new ArrayList<>(layout.cells().size());
                List<Integer> states = new ArrayList<>(layout.cells().size());
                for (AltarStructure.Cell cell : layout.cells()) {
                    BlockState state = cell.log()
                            ? net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState()
                            : net.minecraft.world.level.block.Blocks.RED_WOOL.defaultBlockState();
                    cells.add(cell.pos().subtract(msg.anchor));
                    states.add(Block.getId(state));
                }
                groups.add(new PacketAltarPreview.Group(dir.get3DDataValue(), cells, states));
            }
            if (groups.isEmpty()) {
                PawnshopNetwork.sendAltarPreview(player, true, List.of(),
                        "message.fast.altar.no_template");
                return;
            }
            PawnshopNetwork.sendAltarPreview(player, false, groups, "");
        });
        context.setPacketHandled(true);
    }
}
