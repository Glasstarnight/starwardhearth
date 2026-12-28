package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.stargazing.StargazeEntryHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：玩家在星核上抬头右键，进入了观星模式。
 *
 * <p>观星本身是纯客户端状态（服务端不保存），发这条包的唯一目的是补授「首次观星」进度：
 * 「站星核上 + 抬头」是客户端输入，服务端读不到物理按键，只能由客户端告知。
 * 服务端收到后按 {@code StargazeEntryRules} 重新校验位置与姿态，通过才授予；重复发送是安全的
 * （{@code GuideService#award} 天然幂等）。</p>
 */
public class StargazeEnterMessage {

    /** 空包，无需字段——星核坐标由服务端从玩家脚下重新推，不信任客户端传的值。 */
    public StargazeEnterMessage() {
    }

    /**
     * 从网络缓冲区解码（无字段，调用方仍需这个构造器签名）。
     *
     * @param buffer 网络缓冲区
     */
    @SuppressWarnings("unused")
    public StargazeEnterMessage(FriendlyByteBuf buffer) {
    }

    /**
     * 编码到网络缓冲区（无字段）。
     *
     * @param buffer 网络缓冲区
     */
    @SuppressWarnings("unused")
    public void encode(FriendlyByteBuf buffer) {
    }

    /**
     * 服务端主线程处理：交给观星入口校验器。
     *
     * @param message         消息
     * @param contextSupplier 网络上下文
     */
    public static void handle(StargazeEnterMessage message,
                              Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            StargazeEntryHandler.handle(player);
        }
        context.setPacketHandled(true);
    }
}
