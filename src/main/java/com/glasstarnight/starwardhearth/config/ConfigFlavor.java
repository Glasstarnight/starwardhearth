package com.glasstarnight.starwardhearth.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** 风味星核域的默认常量与配置项定义。
 *
 * <p>由 {@code Config} 用共享 Builder 按 {@link #define} 的顺序装配，
 * 默认常量随域一起放在这里；运行时读取仍走 {@code Config} 的静态字段与 setter。</p>
 */
public final class ConfigFlavor
{
    private ConfigFlavor() {}

    /*
     * ======================== 风味星核 ========================
     * 风味是“贴在星核上的一组属性”，会让星引领域的效果 / 几何、传送判定、占星仪搜索半径
     * 或破坏掉落发生变化。风味本体由数据包 JSON 定义（flavors/*.json），这里只留开关与上限。
     */

    /** 风味系统总开关：关闭后把材料丢到星核上方不再附加风味，已有风味也不再产生任何效果。 */
    public static final boolean DEFAULT_FLAVOR_ENABLED = true;

    /** 单台星核能挂的**风味种类**上限（0 = 无上限）；单种风味的等级上限由各自的 JSON 定义。 */
    public static final int DEFAULT_FLAVOR_MAX_KINDS = 0;

    /** 星核悬停框总开关（客户端读取）。 */
    public static final boolean DEFAULT_FLAVOR_HUD_ENABLED = true;

    /** 风味操作是否仅限星核拥有者：默认关闭，保持“谁都能贴”的既有行为。 */
    public static final boolean DEFAULT_FLAVOR_OWNER_ONLY = false;

    /** 风味系统总开关。 */
    public static ForgeConfigSpec.BooleanValue FLAVOR_ENABLED;

    /** 单台星核的风味种类上限。 */
    public static ForgeConfigSpec.IntValue FLAVOR_MAX_KINDS;

    /** 星核悬停框开关。 */
    public static ForgeConfigSpec.BooleanValue FLAVOR_HUD_ENABLED;

    /** 风味操作是否仅限星核拥有者。 */
    public static ForgeConfigSpec.BooleanValue FLAVOR_OWNER_ONLY;

    /**
     * 用共享 Builder 定义风味星核域的全部配置项；调用顺序即 toml 里的输出顺序。
     *
     * @param builder Config 的共享 Builder
     */
    public static void define(ForgeConfigSpec.Builder builder)
    {
        FLAVOR_ENABLED = builder
            .comment("风味星核总开关（服务端读取）。关闭后把材料丢到星核上方不再附加风味；",
                    "已有风味保留在星核上，但不再产生任何效果（领域规则、玩家状态、传送、搜索、破坏掉落）")
            .define("flavor.enabled", DEFAULT_FLAVOR_ENABLED);

        FLAVOR_MAX_KINDS = builder
            .comment("单台星核能挂多少**种**风味（服务端读取，0 = 无上限）：",
                    "「复合风味化」就是这一项大于 1；单种风味能升到几级由各自 JSON 的 max_level 决定")
            .defineInRange("flavor.maxKindsPerCore", DEFAULT_FLAVOR_MAX_KINDS, 0, 32);

        FLAVOR_HUD_ENABLED = builder
            .comment("准星指向星核时是否显示悬浮信息框（客户端读取）：",
                    "框里是星核名字、激活状态与风味效果（正面绿色 / 负面红色，符号代表等级）。只影响你自己的画面")
            .define("flavor.hudEnabled", DEFAULT_FLAVOR_HUD_ENABLED);

        FLAVOR_OWNER_ONLY = builder
            .comment("风味操作是否只允许星核拥有者（服务端读取，默认关闭）：",
                    "开启后，往星核上丢材料 / 丢褪星露取下风味 / 丢风味结晶贴回，",
                    "都要求操作者是这台星核的拥有者；关闭时任何玩家都能做（默认，保持既有玩法）")
            .define("flavor.ownerOnly", DEFAULT_FLAVOR_OWNER_ONLY);
    }
}
