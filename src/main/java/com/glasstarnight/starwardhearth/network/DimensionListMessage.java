package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.client.ClientDimensionCache;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 服务端 → 客户端：**全部维度的 ID 清单**。
 *
 * <p><b>为什么需要单独一条包</b>：1.20.1 的注册表同步（{@code RegistrySynchronization}）并不包含
 * 维度定义（{@code Registries.LEVEL_STEM}），因此客户端**无法**从本地注册表里得知“服务端一共有
 * 哪些维度”。玩家只会在自己进过的世界里拿到 {@code ClientLevel}，所以“其它模组加入的维度”
 * 在客户端侧是天然缺失的。</p>
 *
 * <p>配置界面的“维度星星颜色”要列出**所有**维度（含以后其它模组新增的），唯一可靠的来源就是
 * 服务端自己的维度注册表。本包很轻（几十个 {@code ResourceLocation}，只在登录 / 换维度 /
 * 重生时随星空快照一起下发），不参与任何判定，只用于把界面列表补全。</p>
 *
 * <p>客户端收到后存进 {@link ClientDimensionCache}，配置界面的维度列表在下次打开时
 * 就能列出服务端的全部维度（清单随登录 / 换维度 / 重生 / 星空广播下发，通常早就到了）。</p>
 */
public class DimensionListMessage {

    /** 服务端的全部维度 ID（顺序由服务端注册表给出，客户端收到后自行排序）。 */
    private final List<ResourceLocation> dimensions;

    /**
     * 构造维度清单消息。
     *
     * @param dimensions 全部维度 ID
     */
    public DimensionListMessage(List<ResourceLocation> dimensions) {
        this.dimensions = List.copyOf(dimensions);
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public DimensionListMessage(FriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        List<ResourceLocation> decoded = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            decoded.add(buffer.readResourceLocation());
        }
        this.dimensions = Collections.unmodifiableList(decoded);
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(dimensions.size());
        for (ResourceLocation dimension : dimensions) {
            buffer.writeResourceLocation(dimension);
        }
    }

    /**
     * 在客户端主线程处理：写入本地维度清单缓存。
     *
     * <p>用 {@link DistExecutor} 隔离客户端类，专用服务器上不会加载 {@code ClientDimensionCache}。</p>
     *
     * @param message 维度清单消息
     */
    public static void handle(DimensionListMessage message) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientDimensionCache.replaceAll(message.dimensions));
    }

    /**
     * 获取维度清单（调试 / 日志用）。
     *
     * @return 不可变维度 ID 列表
     */
    public List<ResourceLocation> dimensions() {
        return dimensions;
    }
}
