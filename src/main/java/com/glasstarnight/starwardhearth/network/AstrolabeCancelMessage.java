package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.search.AstrolabeSearchService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：终止当前正在跑的结构搜索。
 *
 * <p>搜索任务按玩家唯一（见 {@link AstrolabeSearchService}），所以这里不需要带“哪台占星仪”
 * 或“哪一类结构”——服务端直接丢掉该玩家的任务即可。任务真的被取消时，服务端会回一条
 * {@code STATUS_CANCELLED} 结果包，界面据此把右下角按钮从“终止搜索”切回“开始搜索”。</p>
 */
public class AstrolabeCancelMessage {

    /**
     * 构造空消息。
     */
    public AstrolabeCancelMessage() {
    }

    /**
     * 从网络缓冲区解码（本消息没有字段）。
     *
     * @param buffer 网络缓冲区
     */
    public AstrolabeCancelMessage(FriendlyByteBuf buffer) {
    }

    /**
     * 编码到网络缓冲区（本消息没有字段）。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
    }

    /**
     * 服务端主线程处理：取消该玩家的搜索任务。
     *
     * @param message         消息
     * @param contextSupplier 网络上下文
     */
    public static void handle(AstrolabeCancelMessage message,
                              Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            AstrolabeSearchService.requestCancel(player);
        }
        context.setPacketHandled(true);
    }
}
