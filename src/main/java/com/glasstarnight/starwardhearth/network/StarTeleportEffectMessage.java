package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.client.StarTeleportEffect;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;

/**
 * 服务端 → 客户端：传送视觉通知（起点 / 落点，两侧都可能为空）。
 *
 * <p>本包**只搬坐标，不带任何视觉参数**：服务端不再调用 {@code sendParticles} 生成粒子，
 * 也不再读“粒子数量 / 是否生成粒子”这些配置。收到包之后由 {@link StarTeleportEffect}
 * 按**本机客户端自己的配置**决定画不画、画多少颗。</p>
 *
 * <p><b>为什么每个坐标都可以为空</b>：跨维度传送时起点与落点分处两个世界，
 * 一个客户端不可能同时看见两边。因此服务端把“出发维度”的那份（只有起点）发给
 * 出发维度的玩家，“到达维度”的那份（只有落点）发给到达维度的玩家；同维度传送
 * 仍是一条包带两边，与原来完全一致。客户端据此只会在自己所在的世界里生成粒子，
 * 也就不会出现“往一个根本没加载的坐标撒粒子”这种无效操作。</p>
 *
 * <p>这样做的意义是多人游戏下的“各看各的”：同一个服务器里，A 想看满屏 128 颗、
 * B 只想看 16 颗、C 干脆关掉粒子，三个人都能按自己 {@code config/starwardhearth-common.toml}
 * 里的数值来，互不影响（COMMON 配置两端都会加载，客户端读的是自己那份文件）。</p>
 */
public class StarTeleportEffectMessage {

    /** 起点（出发维度里的玩家脚部坐标）；跨维度时收到落点那一份的客户端为 {@code null}。 */
    @Nullable
    private final Vec3 origin;

    /** 落点（到达维度里的玩家脚部坐标）；跨维度时收到起点那一份的客户端为 {@code null}。 */
    @Nullable
    private final Vec3 destination;

    /**
     * 构造传送视觉通知。
     *
     * @param origin      出发位置（玩家脚部坐标），没有这一半时传 {@code null}
     * @param destination 落点位置（玩家脚部坐标），没有这一半时传 {@code null}
     */
    public StarTeleportEffectMessage(@Nullable Vec3 origin, @Nullable Vec3 destination) {
        this.origin = origin;
        this.destination = destination;
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public StarTeleportEffectMessage(FriendlyByteBuf buffer) {
        // 顺序必须与 encode 一致：先起点标志 + 坐标，再落点标志 + 坐标
        this(readOptionalVec3(buffer), readOptionalVec3(buffer));
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        writeOptionalVec3(buffer, origin);
        writeOptionalVec3(buffer, destination);
    }

    /**
     * 写入一个可空坐标：先写一个布尔标志，有值时才写三个 double。
     *
     * <p>这样“跨维度只发一半”与“同维度发两半”共用同一条包，不需要再开新包型，
     * 也不会为了占位而传一串无意义的 0。</p>
     *
     * @param buffer 网络缓冲区
     * @param vec    坐标，可为 {@code null}
     */
    private static void writeOptionalVec3(FriendlyByteBuf buffer, @Nullable Vec3 vec) {
        buffer.writeBoolean(vec != null);
        if (vec != null) {
            buffer.writeDouble(vec.x);
            buffer.writeDouble(vec.y);
            buffer.writeDouble(vec.z);
        }
    }

    /**
     * 读取一个可空坐标（与 {@link #writeOptionalVec3} 对应）。
     *
     * @param buffer 网络缓冲区
     * @return 坐标；标志为 false 时返回 {@code null}
     */
    @Nullable
    private static Vec3 readOptionalVec3(FriendlyByteBuf buffer) {
        if (!buffer.readBoolean()) {
            return null;
        }
        return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
    }

    /**
     * 起点坐标。
     *
     * @return 起点；这一半不存在时为 {@code null}
     */
    @Nullable
    public Vec3 origin() {
        return origin;
    }

    /**
     * 落点坐标。
     *
     * @return 落点；这一半不存在时为 {@code null}
     */
    @Nullable
    public Vec3 destination() {
        return destination;
    }

    /**
     * 在客户端主线程处理：按本机配置在收到的那些位置生成暖金色粒子。
     *
     * <p>用 {@link DistExecutor} 隔离客户端类，专用服务器上不会加载粒子相关代码。</p>
     *
     * @param message 传送视觉通知
     */
    public static void handle(StarTeleportEffectMessage message) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> StarTeleportEffect.spawn(
                message.origin, message.destination));
    }
}
