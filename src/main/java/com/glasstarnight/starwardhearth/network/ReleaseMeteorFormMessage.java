package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.event.MeteorFormHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：玩家按下蹲键，主动**解除流星形态**。
 *
 * <p>“按下蹲键解除流星形态并免疫下次坠落伤害”是客户端输入，服务端读不到物理按键，
 * 所以由客户端在检测到蹲键按下沿时发这一条。服务端只做权威结算：移除「星云滑行」效果、
 * 清坠落距离、记一次坠落免疫（下一次落地不扣血）。重复发送是安全的——没有效果时静默忽略。</p>
 */
public class ReleaseMeteorFormMessage {

    /** 空包，无需字段。 */
    public ReleaseMeteorFormMessage() {
    }

    /**
     * 从网络缓冲区解码（无字段，调用方仍需这个构造器签名）。
     *
     * @param buffer 网络缓冲区
     */
    @SuppressWarnings("unused")
    public ReleaseMeteorFormMessage(FriendlyByteBuf buffer) {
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
     * 服务端主线程处理：交给流星形态处理器结算。
     *
     * @param message         消息
     * @param contextSupplier 网络上下文
     */
    public static void handle(ReleaseMeteorFormMessage message,
                              Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            MeteorFormHandler.releaseForm(player);
        }
        context.setPacketHandled(true);
    }
}
