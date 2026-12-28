package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.star.StarKey;
import com.glasstarnight.starwardhearth.teleport.StarTeleportHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：请求传送到指定星引。
 *
 * <p>客户端只提供“目标在哪个维度 + 目标星核坐标”，其余判断（星引是否有效、是否允许
 * 跨维度、落点是否安全、扣血与虚弱）全部在服务端 {@link StarTeleportHandler} 里完成。</p>
 *
 * <p>目标从“坐标”升级为 {@link StarKey} 是为跨维度做准备：坐标相同、维度不同的
 * 两台星引必须能区分开。老客户端发来的坐标无法携带维度，因此协议版本已提升，
 * 版本不一致会直接断开，不会出现“把下界的星当成主世界的星”这种错判。</p>
 */
public class StarTeleportMessage {

    /** 传送目标（目标维度 + 目标星核坐标）。 */
    private final StarKey target;

    /**
     * 构造传送请求。
     *
     * @param target 目标星星标识
     */
    public StarTeleportMessage(StarKey target) {
        // StarKey 的构造器已把坐标复制成不可变副本，这里直接持有即可
        this.target = target;
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public StarTeleportMessage(FriendlyByteBuf buffer) {
        // 顺序必须与 encode 严格一致：身份 → 维度 → 坐标
        this(new StarKey(java.util.UUID.fromString(buffer.readUtf(64)),
                buffer.readResourceLocation(), buffer.readBlockPos()));
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeUtf(target.id().toString(), 64);
        buffer.writeResourceLocation(target.dimension());
        buffer.writeBlockPos(target.pos());
    }

    /**
     * 获取传送目标。
     *
     * @return 目标星星标识（维度 + 坐标）
     */
    public StarKey target() {
        return target;
    }

    /**
     * 服务端主线程处理：交给传送逻辑。
     *
     * @param message         传送请求
     * @param contextSupplier 网络上下文
     */
    public static void handle(StarTeleportMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            StarTeleportHandler.attempt(player, message.target());
        }
        context.setPacketHandled(true);
    }
}
