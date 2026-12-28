package com.glasstarnight.starwardhearth.client;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import java.util.List;

/**
 * 客户端维度清单缓存：保存服务端最近一次下发的**全部维度 ID**。
 *
 * <p>1.20.1 不会把维度注册表（{@code Registries.LEVEL_STEM}）同步给客户端，客户端本地只知道
 * 自己进过的世界，因此“配置界面里列出所有维度（含以后其它模组新增的维度）”这件事
 * 必须由服务端告知。数据来自 {@code network/DimensionListMessage}，由
 * {@code StarSyncHandler} 在登录 / 换维度 / 重生时随星空快照一起下发。</p>
 *
 * <p>这里只存 ID 列表，不涉及任何颜色——颜色由 {@code Config} 那张表管，两张表在界面里合并。</p>
 */
public final class ClientDimensionCache {

    /** 日志记录器：维度清单没到时便于确认是“服务端没发”还是“客户端没收到”。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 服务端下发的全部维度 ID；未收到时为 {@code null}（区分“没收到”与“收到空表”）。 */
    private static List<ResourceLocation> dimensions;

    /** 工具类，禁止实例化。 */
    private ClientDimensionCache() {
    }

    /**
     * 接收服务端下发的维度清单（整份替换）。
     *
     * @param list 服务端的全部维度 ID
     */
    public static void replaceAll(List<ResourceLocation> list) {
        dimensions = List.copyOf(list);
        // 维度清单只在登录 / 换维度时来，频率低；但归到 debug，避免与星空快照一起刷屏
        LOGGER.debug("[StarwardHearth] 收到维度清单：{} 个维度", dimensions.size());
    }

    /**
     * 清空缓存（退出世界时调用，避免下一个服务器沿用上一份清单）。
     */
    public static void clear() {
        dimensions = null;
    }

    /**
     * 获取服务端下发过的维度清单。
     *
     * @return 维度 ID 列表；**尚未收到**时返回空列表（调用方应把它与本地已知维度合并，
     *         而不是只依赖这一份）
     */
    public static List<ResourceLocation> dimensions() {
        return dimensions == null ? List.of() : dimensions;
    }
}
