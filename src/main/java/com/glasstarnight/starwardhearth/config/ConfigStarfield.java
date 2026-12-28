package com.glasstarnight.starwardhearth.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** 星空表现域的默认常量与配置项定义。
 *
 * <p>由 {@code Config} 用共享 Builder 按 {@link #define} 的顺序装配，
 * 默认常量随域一起放在这里；运行时读取仍走 {@code Config} 的静态字段与 setter。</p>
 */
public final class ConfigStarfield
{
    private ConfigStarfield() {}

    /*
     * ======================== 星空表现 ========================
     * 全部是客户端视觉参数：不影响星空数据、不影响传送判定，可随时按喜好调整。
     */

    /** 默认虚拟天穹半径（格）：80。 */
    public static final double DEFAULT_STARFIELD_RADIUS = 80.0D;

    /** 默认星视域分层数：7。 */
    public static final int DEFAULT_STARFIELD_LAYERS = 7;

    /** 默认星视域最高仰角（度）：70。 */
    public static final double DEFAULT_STARFIELD_MAX_ELEVATION = 70.0D;

    /** 默认两颗星的最小方向夹角（度）：2.5。 */
    public static final double DEFAULT_STARFIELD_MIN_ANGLE = 2.5D;

    /** 默认星点核心大小（格）：0.7。 */
    public static final double DEFAULT_STARFIELD_CORE_SIZE = 0.7D;

    /** 默认星点版式：方块星星（上一版），不是精灵光斑。 */
    public static final boolean DEFAULT_STARFIELD_SPRITE = false;

    /** 默认星维度模式：单星维度（所有维度的星星合在同一片星空显示）。 */
    public static final boolean DEFAULT_STARFIELD_SINGLE_SKY = true;

    /** 默认开启观星过渡动画（进入 / 退出 / 切换星维度时的东升西落）。 */
    public static final boolean DEFAULT_STARFIELD_TRANSITION_ENABLED = true;

    /** 默认开启“演出式升落”（按纬度沿纬线东升西落）；关闭则用真实天球旋转。 */
    public static final boolean DEFAULT_STARFIELD_TRANSITION_CEREMONIAL = true;

    /** 默认进入观星时长（秒）：1.2。 */
    public static final double DEFAULT_STARFIELD_ENTER_SECONDS = 1.2D;

    /** 默认退出观星时长（秒）：0.6。 */
    public static final double DEFAULT_STARFIELD_EXIT_SECONDS = 0.6D;

    /** 默认切换星维度时长（秒）：0.9。 */
    public static final double DEFAULT_STARFIELD_SWITCH_SECONDS = 0.9D;

    /** 默认快速淡出时长（秒）：0.25（传送 / 死亡 / 换维度这类视角会跳的退出）。 */
    public static final double DEFAULT_STARFIELD_QUICK_EXIT_SECONDS = 0.25D;

    /** 默认升落相位摆幅（度）：25。 */
    public static final double DEFAULT_STARFIELD_SWEEP_DEGREES = 25.0D;

    /** 默认天极仰角（度）：35，决定星空绕哪个高度旋转。 */
    public static final double DEFAULT_STARFIELD_POLE_TILT_DEGREES = 35.0D;

    /** 默认地平线淡入带（度）：3。 */
    public static final double DEFAULT_STARFIELD_HORIZON_FADE_DEGREES = 3.0D;

    /** 虚拟天穹半径。 */
    public static ForgeConfigSpec.DoubleValue STARFIELD_RADIUS;

    /** 星视域分层数。 */
    public static ForgeConfigSpec.IntValue STARFIELD_LAYERS;

    /** 星视域最高仰角。 */
    public static ForgeConfigSpec.DoubleValue STARFIELD_MAX_ELEVATION;

    /** 两颗星的最小方向夹角。 */
    public static ForgeConfigSpec.DoubleValue STARFIELD_MIN_ANGLE;

    /** 星点核心大小。 */
    public static ForgeConfigSpec.DoubleValue STARFIELD_CORE_SIZE;

    /** 星点版式。 */
    public static ForgeConfigSpec.BooleanValue STARFIELD_SPRITE;

    /** 星维度模式：true = 单星维度（统一），false = 多星维度（按维度分开）。 */
    public static ForgeConfigSpec.BooleanValue STARFIELD_SINGLE_SKY;

    /** 观星过渡动画总开关。 */
    public static ForgeConfigSpec.BooleanValue STARFIELD_TRANSITION_ENABLED;

    /** 演出式升落。 */
    public static ForgeConfigSpec.BooleanValue STARFIELD_TRANSITION_CEREMONIAL;

    /** 进入观星时长。 */
    public static ForgeConfigSpec.DoubleValue STARFIELD_ENTER_SECONDS;

    /** 退出观星时长。 */
    public static ForgeConfigSpec.DoubleValue STARFIELD_EXIT_SECONDS;

    /** 切换星维度时长。 */
    public static ForgeConfigSpec.DoubleValue STARFIELD_SWITCH_SECONDS;

    /** 快速淡出时长。 */
    public static ForgeConfigSpec.DoubleValue STARFIELD_QUICK_EXIT_SECONDS;

    /** 升落相位摆幅。 */
    public static ForgeConfigSpec.DoubleValue STARFIELD_SWEEP_DEGREES;

    /** 天极仰角。 */
    public static ForgeConfigSpec.DoubleValue STARFIELD_POLE_TILT_DEGREES;

    /** 地平线淡入带。 */
    public static ForgeConfigSpec.DoubleValue STARFIELD_HORIZON_FADE_DEGREES;

    /**
     * 用共享 Builder 定义星空表现域的全部配置项；调用顺序即 toml 里的输出顺序。
     *
     * @param builder Config 的共享 Builder
     */
    public static void define(ForgeConfigSpec.Builder builder)
    {
        STARFIELD_RADIUS = builder
            .comment("星星被投影到的虚拟天穹半径（格），越大星点越小越远（客户端读取）")
            .defineInRange("starfield.radius", DEFAULT_STARFIELD_RADIUS, 20.0D, 512.0D);

        STARFIELD_LAYERS = builder
            .comment("星视域（视平线到最高仰角）均分成的层数，层数越多星星分布越细（客户端读取）")
            .defineInRange("starfield.layers", DEFAULT_STARFIELD_LAYERS, 2, 20);

        STARFIELD_MAX_ELEVATION = builder
            .comment("星视域的最高仰角（度），星星不会画得比它更高（客户端读取）")
            .defineInRange("starfield.maxElevationDeg", DEFAULT_STARFIELD_MAX_ELEVATION, 10.0D, 89.0D);

        STARFIELD_MIN_ANGLE = builder
            .comment("任意两颗星之间的最小方向夹角（度），用于去重叠；调小会让星星更挤（客户端读取）")
            .defineInRange("starfield.minAngleDeg", DEFAULT_STARFIELD_MIN_ANGLE, 0.5D, 20.0D);

        STARFIELD_CORE_SIZE = builder
            .comment("星星核心的绘制大小（格），光晕会按固定倍数放大（客户端读取）")
            .defineInRange("starfield.coreSize", DEFAULT_STARFIELD_CORE_SIZE, 0.1D, 4.0D);

        STARFIELD_SPRITE = builder
            .comment("星点版式。关闭 = 方块星星（上一版：两层硬边纯色方片）；开启 = 精灵星星"
                    + "（一张径向衰减的柔和光斑，混合模式换成加色，重叠处会变亮）。客户端读取")
            .define("starfield.sprite", DEFAULT_STARFIELD_SPRITE);

        STARFIELD_SINGLE_SKY = builder
            .comment("星维度模式。开启 = 单星维度（默认）：所有维度的星星合在同一片星空显示，右键不再切换星维度；"
                    + "关闭 = 多星维度：按维度分开显示，右键切换星维度。"
                    + "服务端关闭跨维度传送时，单星维度只显示当前维度的星星。客户端读取")
            .define("starfield.singleSky", DEFAULT_STARFIELD_SINGLE_SKY);

        STARFIELD_TRANSITION_ENABLED = builder
            .comment("观星时是否播放“东升西落”过渡动画；关闭后回到瞬间出现 / 消失（客户端读取）")
            .define("starfield.transition.enabled", DEFAULT_STARFIELD_TRANSITION_ENABLED);

        STARFIELD_TRANSITION_CEREMONIAL = builder
            .comment("默认开启。开启后以观察者正北—正南视线为天穹轴（赤道观测者模型：天极在地平线、"
                    + "天赤道经过正东—天顶—正西）：每颗星沿自己的纬线从东方地平线升起、"
                    + "退出时继续向西落到地平线；关闭则用真实天球（整片星空绕北天极的刚体旋转）（客户端读取）")
            .define("starfield.transition.ceremonial", DEFAULT_STARFIELD_TRANSITION_CEREMONIAL);

        STARFIELD_ENTER_SECONDS = builder
            .comment("进入观星时星空从东方升入的时长（秒），0 = 瞬间出现（客户端读取）")
            .defineInRange("starfield.transition.enterSeconds", DEFAULT_STARFIELD_ENTER_SECONDS,
                    0.0D, 5.0D);

        STARFIELD_EXIT_SECONDS = builder
            .comment("蹲键 / 离开星核 / 星核失效时星空向西落出的时长（秒）（客户端读取）")
            .defineInRange("starfield.transition.exitSeconds", DEFAULT_STARFIELD_EXIT_SECONDS,
                    0.0D, 5.0D);

        STARFIELD_SWITCH_SECONDS = builder
            .comment("右键切换星维度时“旧星空西落 + 新星空东升”的时长（秒）（客户端读取）")
            .defineInRange("starfield.transition.switchSeconds", DEFAULT_STARFIELD_SWITCH_SECONDS,
                    0.0D, 5.0D);

        STARFIELD_QUICK_EXIT_SECONDS = builder
            .comment("传送 / 死亡 / 换维度这类视角会跳的退出所用的快速淡出时长（秒），"
                    + "只淡出不西落（客户端读取）")
            .defineInRange("starfield.transition.quickExitSeconds", DEFAULT_STARFIELD_QUICK_EXIT_SECONDS,
                    0.0D, 2.0D);

        STARFIELD_SWEEP_DEGREES = builder
            .comment("入场 / 退场 / 切换时整片星空绕天极转过的角度（度），越大升落越明显（客户端读取）")
            .defineInRange("starfield.transition.sweepDegrees", DEFAULT_STARFIELD_SWEEP_DEGREES,
                    0.0D, 90.0D);

        STARFIELD_POLE_TILT_DEGREES = builder
            .comment("北天极在地平线以上的仰角（度）：0 = 正北地平线，90 = 天顶（客户端读取）")
            .defineInRange("starfield.transition.poleTiltDeg", DEFAULT_STARFIELD_POLE_TILT_DEGREES,
                    0.0D, 89.0D);

        STARFIELD_HORIZON_FADE_DEGREES = builder
            .comment("过渡动画中星星从地平线升起 / 落下时的淡入淡出带宽度（度）（客户端读取）")
            .defineInRange("starfield.transition.horizonFadeDeg", DEFAULT_STARFIELD_HORIZON_FADE_DEGREES,
                    0.5D, 15.0D);
    }
}
