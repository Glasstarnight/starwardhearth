package com.glasstarnight.starwardhearth.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** 星锚域的默认常量与配置项定义。
 *
 * <p>由 {@code Config} 用共享 Builder 按 {@link #define} 的顺序装配，
 * 默认常量随域一起放在这里；运行时读取仍走 {@code Config} 的静态字段与 setter。</p>
 */
public final class ConfigAnchor
{
    private ConfigAnchor() {}

    /*
     * ======================== 星锚（常加载区块） ========================
     * 每台星锚的启停与加载半径存在方块实体 NBT；ticket 的持久化由 Forge 按方块坐标负责
     * （见 chunk.StarAnchorTickets）。这里只放服主总开关。
     */

    /** 默认启用星锚。 */
    public static final boolean DEFAULT_ANCHOR_ENABLED = true;

    /**
     * 星锚总开关（服务端读取）。
     *
     * <p>关闭后新放的星锚不申请 ticket，已放置的星锚不会立刻停：已生效的 ticket 仍会让
     * 区块保持加载（玩家离开也不会卸载），要等服务器重启 / 维度重载时方块实体
     * {@code onLoad} 按总开关撤销，或在这一台的 GUI 里保存设置时立即重算。每台星锚
     * 自己的启停与加载半径在右键打开的界面里改，不再走全局配置。</p>
     */
    public static ForgeConfigSpec.BooleanValue ANCHOR_ENABLED;

    /**
     * 用共享 Builder 定义星锚域的全部配置项；调用顺序即 toml 里的输出顺序。
     *
     * @param builder Config 的共享 Builder
     */
    public static void define(ForgeConfigSpec.Builder builder)
    {
        ANCHOR_ENABLED = builder
            .comment("星锚总开关（服务端读取）：关闭后星锚不再强制加载区块。",
                    "已经强制加载中的区块不会立刻停下，下一次区块重载或服务器重启后才会撤销。")
            .define("starAnchor.enabled", DEFAULT_ANCHOR_ENABLED);
    }
}
