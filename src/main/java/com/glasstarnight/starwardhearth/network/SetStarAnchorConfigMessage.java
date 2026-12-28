package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarAnchorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：保存某台星锚自己的设置（启停 + 加载半径）。
 *
 * <p>服务端不信任客户端给的坐标与数值：先校验 8 格距离、再确认目标区块已加载且「这个位置
 * 还是星锚方块」，半径再由方块实体夹到 0~上限。顺序不能反：{@code level.getBlockState}
 * 会按需加载 / 生成未加载区块，必须等距离与已加载检查都过了才能读。写完后立刻重算 ticket，
 * 并回发一条 {@link OpenStarAnchorMessage} 刷新界面——界面上看到的是服务端实际采纳的值；
 * 请求被拒时静默丢弃，界面因不先本地改值而保持原样。</p>
 */
public class SetStarAnchorConfigMessage {

    /**
     * 允许的交互距离（格，平方后比较）。
     *
     * <p>方块 {@code use} 的距离约 4.5 格；网络包可以伪造，这里留 8 格容差，足够正常交互，
     * 又不允许隔着整个基地远程改别人的星锚。</p>
     */
    private static final double MAX_INTERACTION_DISTANCE_SQR = 8.0D * 8.0D;

    /** 星锚坐标。 */
    private final BlockPos pos;

    /** 这台星锚是否启用。 */
    private final boolean enabled;

    /** 这台星锚的加载半径（区块）。 */
    private final int radiusChunks;

    /**
     * 构造保存请求。
     *
     * @param pos          星锚坐标
     * @param enabled      是否启用
     * @param radiusChunks 加载半径（区块）
     */
    public SetStarAnchorConfigMessage(BlockPos pos, boolean enabled, int radiusChunks) {
        this.pos = pos.immutable();
        this.enabled = enabled;
        this.radiusChunks = radiusChunks;
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public SetStarAnchorConfigMessage(FriendlyByteBuf buffer) {
        this(buffer.readBlockPos(), buffer.readBoolean(), buffer.readVarInt());
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeBlockPos(pos);
        buffer.writeBoolean(enabled);
        buffer.writeVarInt(radiusChunks);
    }

    /**
     * 服务端主线程处理：校验并写入星锚方块实体。
     *
     * @param message         保存请求
     * @param contextSupplier 网络上下文
     */
    public static void handle(SetStarAnchorConfigMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            apply(player, message);
        }
        context.setPacketHandled(true);
    }

    /**
     * 校验并在服务端落地一次设置修改。
     *
     * @param player  操作玩家
     * @param message 请求
     */
    private static void apply(ServerPlayer player, SetStarAnchorConfigMessage message) {
        ServerLevel level = player.serverLevel();
        BlockPos pos = message.pos;
        // 距离校验必须在读方块之前：服务端不轻信客户端给的坐标，更要紧的是
        // level.getBlockState 会按需加载 / 生成未加载区块，伪造的远处坐标不能借它拖服务器读盘
        if (player.distanceToSqr(Vec3.atCenterOf(pos)) > MAX_INTERACTION_DISTANCE_SQR) {
            return;
        }
        // 只认已加载区块：正常开着界面的星锚一定在玩家加载范围内；
        // 用 getBlockState 探未加载区块同样会同步加载 / 生成它，等于给伪造包留了另一条路
        if (!level.hasChunkAt(pos)) {
            return;
        }
        // 方块还在吗：拆掉之后旧界面可能还开着，迟到的保存请求不能凭空造出一个星锚
        if (!level.getBlockState(pos).is(ModBlocks.STAR_ANCHOR.get())) {
            return;
        }
        if (!(level.getBlockEntity(pos) instanceof StarAnchorBlockEntity anchor)) {
            return;
        }
        anchor.applyConfig(message.enabled, message.radiusChunks);

        // 把新设置走原版方块实体通道同步给周围客户端（方块实体重写了 getUpdateTag，不是空标签）
        BlockState state = level.getBlockState(pos);
        level.sendBlockUpdated(pos, state, state, Block.UPDATE_ALL);

        // 回发权威值刷新界面：点击按钮时不本地先改，界面只认这里带回来的值
        ModNetwork.sendToPlayer(player, new OpenStarAnchorMessage(
                pos, anchor.isEnabled(), anchor.radiusChunks(), Config.anchorEnabled));
    }
}
