package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.client.GravityDisorderClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * 服务端 → 客户端：**这一次「重力絮乱」随机到的最终重力倍率**。
 *
 * <p>为什么需要单独一条包：{@code MobEffectInstance} 的原版同步只带整数
 * {@code amplifier}（HUD 会把它显示成效果等级），塞不下 0.5~1.5 这种浮点倍率；
 * 而效果本身完全没有规则，重力物理在客户端本地（服务端玩家的 {@code travel} 不执行），
 * 客户端必须知道“这次掷了多少”。</p>
 *
 * <p>只在效果<b>从无到有</b>时发一次（刷新持续时间不重掷）；客户端缓存后每个 tick
 * 按它补速度，效果消失即作废（见 {@link GravityDisorderClient}）。</p>
 */
public class GravityDisorderMessage {

    /** 最终重力倍率（1.0 = 原版，0.5 = 一半，1.5 = 一倍半）。 */
    private final double multiplier;

    /**
     * 构造倍率消息（仅服务端调用）。
     *
     * @param multiplier 最终重力倍率
     */
    public GravityDisorderMessage(double multiplier) {
        this.multiplier = multiplier;
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public GravityDisorderMessage(FriendlyByteBuf buffer) {
        this.multiplier = buffer.readDouble();
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeDouble(this.multiplier);
    }

    /**
     * 在客户端主线程处理：把倍率交给客户端缓存。
     *
     * <p>用 {@link DistExecutor} 隔离客户端类，专用服务器上不会加载
     * {@link GravityDisorderClient}。</p>
     *
     * @param message 倍率消息
     */
    public static void handle(GravityDisorderMessage message) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> GravityDisorderClient.acceptMultiplier(message.multiplier));
    }

    /**
     * 读取倍率（调试 / 日志用）。
     *
     * @return 最终重力倍率
     */
    public double multiplier() {
        return multiplier;
    }
}
