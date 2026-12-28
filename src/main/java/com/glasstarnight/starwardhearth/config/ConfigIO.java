package com.glasstarnight.starwardhearth.config;

import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.config.ModConfig;
import org.slf4j.Logger;

/**
 * 配置的**落盘入口**：缓存 Forge 给的 {@link ModConfig}，并在配置界面关闭 / 恢复默认后
 * 把内存里的值写回 {@code config/starwardhearth-common.toml}。
 *
 * <p><b>为什么单独一个类</b>：写盘只发生在配置界面关闭这一类低频时机，而拿得到
 * {@link ModConfig} 的唯一可靠时机是 {@code ModConfigEvent}。把它从 {@code Config}
 * 里拆出来之后，{@code Config} 的职责收敛成「定义 + 加载 + 写内存」，这里只管
 * 「什么时候写盘、写完通知谁」。</p>
 *
 * <p><b>顺序不能反</b>：界面上的每次修改已经由 {@code Config.setXxx} 写进 spec 内存与
 * 静态字段，这里只负责最后落盘；因此 {@link #saveToDisk()} 必须在修改之后调用，
 * 不能拿来当「提交修改」用。</p>
 *
 * <p><b>写完立刻重发规则快照</b>：手记 / 空中挖掘等客户端逻辑读的是服务端下发的
 * {@code GuideRulesPayload}，不重发会让客户端继续用旧值（例如挖掘进度两端不一致、
 * 出现预测回弹）。</p>
 */
public final class ConfigIO {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** 最近一次加载的配置对象；{@code null} = 配置还没加载（此时不落盘）。 */
    private static ModConfig loadedConfig;

    /** 工具类，禁止实例化。 */
    private ConfigIO() {
    }

    /**
     * 记录 Forge 刚加载 / 重载的配置对象（由 {@code Config.onLoad} 调用）。
     *
     * @param config 事件里给出的配置对象
     */
    public static void acceptConfig(ModConfig config) {
        loadedConfig = config;
    }

    /**
     * 把内存里的配置写回 {@code config/starwardhearth-common.toml}。
     *
     * <p>由配置界面在关闭时调用（以及“恢复默认”后调用）——拖动滑条的过程中不写盘，
     * 避免几十次无意义的磁盘写入。</p>
     */
    public static void saveToDisk() {
        if (loadedConfig == null) {
            return;
        }
        try {
            loadedConfig.save();
        } catch (RuntimeException exception) {
            LOGGER.warn("[StarwardHearth] 配置保存失败：{}", exception.getMessage());
        }
        // 配置改完立刻把最新规则快照发给在线玩家：手记 / 空中挖掘等客户端逻辑读的是快照，
        // 不重发会让客户端继续用旧值（单人 / 局域网主机由 ServerLifecycleHooks 拿到集成服务器）
        ModNetwork.resendGuideRulesToAll();
    }
}
