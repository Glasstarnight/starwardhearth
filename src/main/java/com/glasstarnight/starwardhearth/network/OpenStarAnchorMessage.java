package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.client.StarAnchorScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * 服务端 → 客户端：打开某台星锚的设置界面。
 *
 * <p>打开时一次带齐界面需要的全部数据：这台星锚坐标、自己的启停、自己的加载半径、
 * 以及服主的全服总开关。客户端不读本地配置——多人服上本地 toml 代表不了服务器的值。</p>
 */
public class OpenStarAnchorMessage {

    /** 星锚坐标。 */
    private final BlockPos pos;

    /** 这台星锚自身是否启用。 */
    private final boolean enabled;

    /** 这台星锚的加载半径（区块）。 */
    private final int radiusChunks;

    /** 服主的星锚总开关（{@code starAnchor.enabled}）。 */
    private final boolean serverEnabled;

    /**
     * 构造打开星锚设置界面的消息。
     *
     * @param pos          星锚坐标
     * @param enabled      这台星锚是否启用
     * @param radiusChunks 这台星锚的加载半径（区块）
     * @param serverEnabled 服主总开关是否开启
     */
    public OpenStarAnchorMessage(BlockPos pos, boolean enabled, int radiusChunks, boolean serverEnabled) {
        this.pos = pos.immutable();
        this.enabled = enabled;
        this.radiusChunks = radiusChunks;
        this.serverEnabled = serverEnabled;
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public OpenStarAnchorMessage(FriendlyByteBuf buffer) {
        this(buffer.readBlockPos(), buffer.readBoolean(), buffer.readVarInt(), buffer.readBoolean());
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
        buffer.writeBoolean(serverEnabled);
    }

    /**
     * 客户端主线程处理：打开（或刷新）星锚设置界面。
     *
     * @param message 打开界面的消息
     */
    public static void handle(OpenStarAnchorMessage message) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> StarAnchorScreen.open(
                message.pos, message.enabled, message.radiusChunks, message.serverEnabled));
    }

    /** @return 星锚坐标 */
    public BlockPos pos() {
        return pos;
    }

    /** @return 这台星锚是否启用 */
    public boolean enabled() {
        return enabled;
    }

    /** @return 这台星锚的加载半径（区块） */
    public int radiusChunks() {
        return radiusChunks;
    }

    /** @return 服主总开关是否开启 */
    public boolean serverEnabled() {
        return serverEnabled;
    }
}
