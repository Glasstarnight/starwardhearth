package com.glasstarnight.starwardhearth.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** 引导系统域的默认常量与配置项定义。
 *
 * <p>由 {@code Config} 用共享 Builder 按 {@link #define} 的顺序装配，
 * 默认常量随域一起放在这里；运行时读取仍走 {@code Config} 的静态字段与 setter。</p>
 */
public final class ConfigGuide
{
    private ConfigGuide() {}

    /*
     * ======================== 引导系统 ========================
     * 引导是「原版进度树 + 一次性动作栏提示」：每完成一个关键动作就授予一个隐藏的
     * advancement，玩家可以在原版「进度」界面里回看整条路线；提示只在该 advancement
     * 首次授予时发一条，不是每次操作都刷。
     */

    /** 默认开启引导（关闭后不再授予进度、也不再发提示；已有进度保持不动）。 */
    public static final boolean DEFAULT_GUIDE_ENABLED = true;

    /** 引导系统总开关（服务端读取）。 */
    public static ForgeConfigSpec.BooleanValue GUIDE_ENABLED;

    /** 默认自动补发星引手记（首次登录背包里没有书时给一本）。 */
    public static final boolean DEFAULT_GUIDE_AUTO_GIVE_BOOK = true;

    /**
     * 星引手记自动补发开关（服务端读取）。
     *
     * <p>只决定"首次登录时要不要悄悄塞一本"，与 {@code guide.enabled} 是两件事：
     * 前者是"发不发书"，后者是"记不记进度、提不提示"。关闭后仍可通过合成
     * （1 本书 + 1 落星尘）拿到书。</p>
     */
    public static ForgeConfigSpec.BooleanValue GUIDE_AUTO_GIVE_BOOK;

    /**
     * 用共享 Builder 定义引导系统域的全部配置项；调用顺序即 toml 里的输出顺序。
     *
     * @param builder Config 的共享 Builder
     */
    public static void define(ForgeConfigSpec.Builder builder)
    {
        GUIDE_ENABLED = builder
            .comment("引导系统总开关（服务端读取）：关闭后不再记录引导进度，也不会在关键节点发一次性提示。",
                    "已经拿到的进度不会被撤销；只想安静玩的老玩家可以关掉它。",
                    "它不控制星引手记（那本书是查资料的，丢了仍可合成或补发）")
            .define("guide.enabled", DEFAULT_GUIDE_ENABLED);

        GUIDE_AUTO_GIVE_BOOK = builder
            .comment("星引手记自动补发（服务端读取）：开启时，玩家首次登录若背包里没有手记会静默补发一本。",
                    "关闭后只能靠「1 本书 + 1 落星尘」的合成重做")
            .define("guide.autoGiveBook", DEFAULT_GUIDE_AUTO_GIVE_BOOK);
    }
}
