package com.glasstarnight.starwardhearth.compat;

import com.glasstarnight.starwardhearth.Config;
import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

import java.lang.reflect.Method;

/**
 * Gnetum（HUD 分帧优化）软依赖桥接。
 *
 * <p><b>为什么要接它</b>：Gnetum 把每个模组的 HUD 输出当成可缓存的整块，分成多个 pass
 * 轮流重画（每帧只更新一个 pass）。星名标签画在 {@code RenderGuiEvent.Post} 上，
 * 会被归到本模组 modid 的 HUD 元素里；默认 3 个 pass、HUD 上限 60 时，
 * 星名大约每秒只刷新 20 次。星星本身画在世界渲染阶段、不受影响，所以看起来就是
 * 「星顺、星名一顿一顿」。本类在渲染本模组 HUD 时请求 Gnetum 不再缓存这个元素。</p>
 *
 * <p><b>为什么用反射</b>：Gnetum 是可选的客户端优化模组，本模组不依赖它；反射可以避免编译期
 * 依赖，也不会在没装它时抛类找不到。只调用它公开的静态方法
 * {@code disableCachingForCurrentElement(String)}，不碰任何内部类 / 配置结构——
 * 1.20.1 的 2.5.2 与后续 4.x 都保留了这个同名方法，其它内部结构改过多次。</p>
 *
 * <p><b>调用时机</b>：必须在 Gnetum 正在调用本模组的 HUD 回调时（即
 * {@code RenderGuiEvent.Post} 里）调用；此时 Gnetum 已把 {@code currentElement} 设成本模组。
 * 不能在初始化阶段调用。每次 HUD 回调都调一次：Gnetum 只在配置为 AUTO 时才会接受这个请求，
 * 而且玩家在游戏里打开 Gnetum 配置会重新读取配置，届时需要再请求一次。</p>
 *
 * <p><b>玩家开关</b>：{@code stargazing.allowGnetumHudCache} 默认 false（不允许 Gnetum 缓存，
 * 本类每帧请求退出缓存）；设为 true 时不再请求，并在从“不允许”切来的那次调用
 * {@code GnetumConfig#reload()}（尽力而为）让 Gnetum 重新读配置、恢复 AUTO 的默认缓存。
 * 找不到重载入口或重载失败时，要等 Gnetum 自己重载配置 / 重启游戏才恢复缓存。
 * Gnetum 里手动把元素设成 ON / OFF 时以 Gnetum 自己的设置为准。</p>
 */
public final class GnetumCompat {

    /** Gnetum 的模组 ID。 */
    private static final String GNETUM_MOD_ID = "gnetum";

    /** Gnetum 主类（反射入口）。 */
    private static final String GNETUM_CLASS = "me.decce.gnetum.Gnetum";

    /** Gnetum 的配置类；只为“把开关切回允许缓存”时重载配置（恢复 AUTO 默认缓存）。 */
    private static final String GNETUM_CONFIG_CLASS = "me.decce.gnetum.GnetumConfig";

    /** 请求 Gnetum 不再缓存“当前正在渲染的元素”的方法名。 */
    private static final String DISABLE_CACHING_METHOD = "disableCachingForCurrentElement";

    /** Gnetum 配置的重载方法名。 */
    private static final String RELOAD_METHOD = "reload";

    /** 传给 Gnetum 的原因，会进入它的日志。 */
    private static final String REASON = "StarwardHearth star names are per-frame HUD content";

    private static final Logger LOGGER = LogUtils.getLogger();

    /** 是否已经尝试过解析 Gnetum 入口；只解析一次，未安装 / 版本不兼容不再每帧重试。 */
    private static boolean resolved;

    /** Gnetum 的入口方法；为 null 表示未安装或版本不兼容。 */
    private static Method disableCaching;

    /** Gnetum 的配置重载方法；为 null 表示版本里没有这个入口（恢复缓存要等玩家重开配置或重启）。 */
    private static Method reloadConfig;

    /** 本会话是否成功发过“不要缓存”的请求（决定把开关切回“允许缓存”时是否要让 Gnetum 重载配置）。 */
    private static boolean askedToDisable;

    /** 工具类，禁止实例化。 */
    private GnetumCompat() {
    }

    /**
     * 请求 Gnetum 不再缓存本模组正在渲染的 HUD。
     *
     * <p>只能在本模组的 HUD 渲染回调里调用（见类注释）。没有装 Gnetum、
     * 或装了但版本里没有这个方法时是空操作，不会抛异常到调用方。</p>
     */
    public static void requestUncachedHud() {
        // 玩家允许 Gnetum 缓存：不再请求；若本会话之前请求过，尽量让 Gnetum 重新读一遍配置，
        // 把 starwardhearth 恢复成 AUTO 的默认缓存（没有稳定的“反向开启缓存”接口，重载它自己的配置最稳）
        if (Config.allowGnetumHudCache) {
            restoreCachingIfNeeded();
            return;
        }
        if (!resolved) {
            resolve();
        }
        Method method = disableCaching;
        if (method == null) {
            return;
        }
        try {
            method.invoke(null, REASON);
            askedToDisable = true;
        } catch (ReflectiveOperationException e) {
            // 反射调用失败（例如未来版本改了签名）：永久停用并只记一次，避免每帧刷日志
            disableCaching = null;
            LOGGER.warn("[StarwardHearth] 无法调用 Gnetum 的 {}，星引 HUD 将沿用 Gnetum 的缓存策略",
                    DISABLE_CACHING_METHOD, e);
        }
    }

    /**
     * 玩家把开关切回“允许 Gnetum 缓存”时，让它恢复对本模组 HUD 的默认缓存。
     *
     * <p>只有在本次会话里真的请求过 Gnetum 关闭缓存（{@link #askedToDisable}）时才需要做：
     * 每次成功请求都会把 Gnetum 内存里 starwardhearth 元素的默认缓存改掉，而这个改动不在它的
     * 配置文件里；切回允许时要调它自己的 {@code GnetumConfig.reload()} 重新读盘才会回到 AUTO。
     * 没有重载入口或重载失败时保持安静，玩家重启游戏 / 重开 Gnetum 配置即可生效。</p>
     */
    private static void restoreCachingIfNeeded() {
        if (!askedToDisable) {
            return;
        }
        askedToDisable = false;
        Method reload = reloadConfig;
        if (reload == null) {
            LOGGER.debug("[StarwardHearth] Gnetum 没有可用的配置重载入口；“允许 Gnetum 缓存星引 HUD”要在重启后生效");
            return;
        }
        try {
            reload.invoke(null);
            LOGGER.debug("[StarwardHearth] 玩家允许 Gnetum 缓存：已让 Gnetum 重新载入配置");
        } catch (ReflectiveOperationException e) {
            // 反射失败后永久停用重载，避免每次切开关都再抛异常刷日志
            reloadConfig = null;
            LOGGER.warn("[StarwardHearth] 无法让 Gnetum 重新载入配置；“允许 Gnetum 缓存星引 HUD”要在重启游戏或重开 Gnetum 配置后生效",
                    e);
        }
    }

    /**
     * 解析 Gnetum 的反射入口（只执行一次）。
     *
     * <p>先看 mod 是否加载，避免没装时还要 Class.forName；装了但找不到类 / 方法时记一次
     * 警告并放弃——这只影响星名是否被 Gnetum 分帧，不影响本模组其它功能。</p>
     */
    private static void resolve() {
        resolved = true;
        if (!ModList.get().isLoaded(GNETUM_MOD_ID)) {
            return;
        }
        try {
            Class<?> gnetum = Class.forName(GNETUM_CLASS);
            disableCaching = gnetum.getMethod(DISABLE_CACHING_METHOD, String.class);
            LOGGER.info("[StarwardHearth] 已接入 Gnetum 的 HUD 缓存接口，会在渲染星引 HUD 时请求它不缓存本模组");
        } catch (ClassNotFoundException | NoSuchMethodException e) {
            LOGGER.warn("[StarwardHearth] 检测到 Gnetum，但找不到 {}.{}(String)：星引 HUD 可能仍按 Gnetum 的分帧刷新；"
                            + "若星名卡顿，请在 Gnetum 配置中关闭 starwardhearth 的 HUD 缓存",
                    GNETUM_CLASS, DISABLE_CACHING_METHOD, e);
            return;
        }
        // 重载入口只服务于“把开关切回允许缓存”的即时恢复；没有它也不影响“请求不要缓存”这条主路
        try {
            reloadConfig = Class.forName(GNETUM_CONFIG_CLASS).getMethod(RELOAD_METHOD);
        } catch (ClassNotFoundException | NoSuchMethodException e) {
            reloadConfig = null;
        }
    }
}
