package com.glasstarnight.starwardhearth.client.config;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 配置界面里的一个「可展开 / 收起的栏目」。
 *
 * <p><b>为什么要有它</b>：配置项一多，平铺一长条列表根本没法看——玩家既分不清
 * “哪些是服务端规则、哪些只影响自己”，也找不到某个具体项。栏目把同类项收拢在一起，
 * 收起来只占一行标题，展开才显示内容；浏览器“折叠面板”的那套思路。</p>
 *
 * <p><b>三层结构</b>：最外层是「服务端 / 客户端」两个标签页（见
 * {@link StarwardConfigSchema.Side}），标签页里是一组栏目，栏目里还能再嵌子栏目
 * （例如「占星仪」里的「搜索性能参数」就是子栏目）。</p>
 *
 * <p><b>翻译键由路径自动拼</b>：路径 {@code server.teleport} 对应
 * <ul>
 *     <li>{@code screen.starwardhearth.config.group.server.teleport}——栏目标题；</li>
 *     <li>{@code ...server.teleport.hint}——鼠标悬停时显示的说明；</li>
 *     <li>{@code ...server.teleport.warning}——**仅** {@link #warningGroup} 生成的栏目需要，
 *         展开时在栏目顶部画一行醒目红字（用来告知“改了可能影响性能”）。</li>
 * </ul>
 * 路径同时也是本栏目**展开状态的唯一身份**（界面按路径记忆玩家收起了哪些栏目），
 * 因此路径一经发布就不要改，否则玩家的展开状态会“丢一次”。</p>
 */
public final class ConfigGroup implements ConfigNode
{
    /** 组标题 / 说明 / 警告三条翻译键共用的前缀。 */
    private static final String KEY_PREFIX = "screen.starwardhearth.config.group.";

    /** 栏目路径（身份键 + 翻译键后缀）。 */
    private final String path;

    /** 第一次打开界面时是否展开。 */
    private final boolean defaultExpanded;

    /** 是否为“带性能警告”的栏目（展开时顶部多画一行红字）。 */
    private final boolean warning;

    /** 子节点（子栏目与配置项，按显示顺序）。 */
    private final List<ConfigNode> children;

    /**
     * 构造栏目（一律通过三个静态工厂方法创建，不直接 new）。
     *
     * @param path            栏目路径
     * @param defaultExpanded 默认是否展开
     * @param warning         是否带性能警告行
     * @param children        子节点
     */
    private ConfigGroup(String path, boolean defaultExpanded, boolean warning, List<ConfigNode> children)
    {
        this.path = path;
        this.defaultExpanded = defaultExpanded;
        this.warning = warning;
        this.children = List.copyOf(children);
    }

    /**
     * 普通栏目：**默认展开**，悬停显示说明。
     *
     * @param path     栏目路径（如 {@code server.teleport}）
     * @param children 子节点
     * @return 栏目
     */
    public static ConfigGroup group(String path, ConfigNode... children)
    {
        return new ConfigGroup(path, true, false, List.of(children));
    }

    /**
     * 普通栏目，但指定默认展开状态。
     *
     * @param path            栏目路径
     * @param defaultExpanded 默认是否展开
     * @param children        子节点
     * @return 栏目
     */
    public static ConfigGroup group(String path, boolean defaultExpanded, ConfigNode... children)
    {
        return new ConfigGroup(path, defaultExpanded, false, List.of(children));
    }

    /**
     * **性能敏感**栏目：默认收起，展开时顶部画一行红字警告。
     *
     * <p>用于占星仪搜索算法的那堆调度参数——它们不是“玩法数值”，而是“服务器负载旋钮”，
     * 默认藏起来既避免误改，也保持界面清爽；真想调的玩家点开就能看到警告与说明。</p>
     *
     * @param path     栏目路径
     * @param children 子节点
     * @return 栏目
     */
    public static ConfigGroup warningGroup(String path, ConfigNode... children)
    {
        return new ConfigGroup(path, false, true, List.of(children));
    }

    /**
     * 栏目路径（展开状态身份键）。
     *
     * @return 形如 {@code client.particles.meteor} 的路径
     */
    public String path()
    {
        return this.path;
    }

    /**
     * 栏目标题的翻译键。
     *
     * @return 翻译键
     */
    public String titleKey()
    {
        return KEY_PREFIX + this.path;
    }

    /**
     * 栏目说明（悬停显示）的翻译键。
     *
     * @return 翻译键
     */
    public String hintKey()
    {
        return this.titleKey() + ".hint";
    }

    /**
     * 性能警告文案的翻译键；不是警告栏目时返回 {@code null}。
     *
     * @return 翻译键或 {@code null}
     */
    @Nullable
    public String warningKey()
    {
        return this.warning ? this.titleKey() + ".warning" : null;
    }

    /**
     * 第一次打开界面时是否展开。
     *
     * @return 默认展开返回 {@code true}
     */
    public boolean defaultExpanded()
    {
        return this.defaultExpanded;
    }

    /**
     * 子节点（子栏目与配置项混排，顺序即显示顺序）。
     *
     * @return 只读列表
     */
    public List<ConfigNode> children()
    {
        return this.children;
    }
}
