package com.glasstarnight.starwardhearth.config;

import com.glasstarnight.starwardhearth.Config;
import net.minecraftforge.common.ForgeConfigSpec;

/** 引路星域的默认常量与配置项定义。
 *
 * <p>由 {@code Config} 用共享 Builder 按 {@link #define} 的顺序装配，
 * 默认常量随域一起放在这里；运行时读取仍走 {@code Config} 的静态字段与 setter。</p>
 */
public final class ConfigGuidingStar
{
    private ConfigGuidingStar() {}

    /*
     * ======================== 引路星 ========================
     * 占星仪把一条“已发现坐标”直接变成观星里的一颗引路星（不是方块、不是星核）。
     * 落点方式记录在每一颗引路星自己的数据里（生成时在占星仪界面选择），下面这些是
     * 两种模式共用的权威数值；粒子与颜色是纯客户端视觉。
     */

    /** 默认开启引路星。 */
    public static final boolean DEFAULT_GUIDING_STAR_ENABLED = true;

    /**
     * 默认高空投放高度（格）：目标地表上方 160 格。
     *
     * <p>这是“从天上掉下来”的起点高度，不参与斜掠——引路星的高空模式刻意做成**竖直坠落**
     * （只随机 ±{@link #DEFAULT_GUIDING_HORIZONTAL_SPREAD} 格的水平落点），斜着飞会让人分不清
     * 自己到底落在哪。</p>
     */
    public static final int DEFAULT_GUIDING_SKY_HEIGHT = 160;

    /** 默认高空落点的水平散布半径（格）：±10。 */
    public static final int DEFAULT_GUIDING_HORIZONTAL_SPREAD = 10;

    /**
     * 默认流星形态的下坠速度上限（格/tick）：0.6，约 12 格/秒。
     *
     * <p>原版自由落体末速约 3.9 格/tick；0.6 让 160 格大约 13 秒落完，既有坠落感又看得清风景。</p>
     */
    public static final double DEFAULT_GUIDING_GLIDE_FALL_SPEED = 0.6D;

    /** 默认「星云滑行」持续时间（秒）：180——足够从高空缓降落地，超时自动失效。 */
    public static final int DEFAULT_GUIDING_GLIDE_SECONDS = 180;

    /** 默认触地模式的自上而下检测半径（格）：6。 */
    public static final int DEFAULT_GUIDING_GROUND_SCAN_RADIUS = 6;

    /** 默认开启流星形态的金色尾迹（客户端读取）。 */
    public static final boolean DEFAULT_GUIDING_TRAIL_PARTICLES_ENABLED = true;

    /** 默认流星形态每刻尾迹粒子数量（客户端读取）：3。 */
    public static final int DEFAULT_GUIDING_TRAIL_PARTICLE_COUNT = 3;

    /** 默认引路星颜色：预设“白”（FFFFFF）——白色星点在彩色星空里最醒目，也与“引路”的语义相配。 */
    public static final int DEFAULT_GUIDING_COLOR_RGB = Config.presetRgb("white");

    /** 引路星总开关。 */
    public static ForgeConfigSpec.BooleanValue GUIDING_STAR_ENABLED;

    /** 高空投放高度。 */
    public static ForgeConfigSpec.IntValue GUIDING_SKY_HEIGHT;

    /** 高空落点水平散布半径。 */
    public static ForgeConfigSpec.IntValue GUIDING_HORIZONTAL_SPREAD;

    /** 流星形态下坠速度上限。 */
    public static ForgeConfigSpec.DoubleValue GUIDING_GLIDE_FALL_SPEED;

    /** 星云滑行持续时间。 */
    public static ForgeConfigSpec.IntValue GUIDING_GLIDE_SECONDS;

    /** 触地模式自上而下的检测半径。 */
    public static ForgeConfigSpec.IntValue GUIDING_GROUND_SCAN_RADIUS;

    /** 流星形态尾迹开关（客户端读取）。 */
    public static ForgeConfigSpec.BooleanValue GUIDING_TRAIL_PARTICLES_ENABLED;

    /** 流星形态每刻尾迹粒子数量（客户端读取）。 */
    public static ForgeConfigSpec.IntValue GUIDING_TRAIL_PARTICLE_COUNT;

    /** 引路星颜色（客户端读取）。 */
    public static ForgeConfigSpec.ConfigValue<String> GUIDING_COLOR;

    /**
     * 用共享 Builder 定义引路星域的全部配置项；调用顺序即 toml 里的输出顺序。
     *
     * @param builder Config 的共享 Builder
     */
    public static void define(ForgeConfigSpec.Builder builder)
    {
        GUIDING_STAR_ENABLED = builder
            .comment("引路星总开关（服务端读取）：关闭后占星仪不能再把坐标设为引路星，已有的引路星也不能传送")
            .define("guidingStar.enabled", DEFAULT_GUIDING_STAR_ENABLED);

        GUIDING_SKY_HEIGHT = builder
            .comment("高空模式把玩家送到目标地表上方多少格（服务端读取，32~320）。",
                    "只决定起跳高度，水平方向只在目标周围随机散布，整体是竖直坠落")
            .defineInRange("guidingStar.skyHeight", DEFAULT_GUIDING_SKY_HEIGHT, 32, 320);

        GUIDING_HORIZONTAL_SPREAD = builder
            .comment("高空模式落点在目标周围多大的水平半径内随机（格，服务端读取，0~32）")
            .defineInRange("guidingStar.horizontalSpread", DEFAULT_GUIDING_HORIZONTAL_SPREAD, 0, 32);

        GUIDING_GLIDE_FALL_SPEED = builder
            .comment("「星云滑行」期间玩家每秒下落的最大速度（格/tick，服务端读取，0.1~2.0）。",
                    "越小飘得越久；原版自由落体末速约 3.9 格/tick")
            .defineInRange("guidingStar.glideFallSpeed", DEFAULT_GUIDING_GLIDE_FALL_SPEED, 0.1D, 2.0D);

        GUIDING_GLIDE_SECONDS = builder
            .comment("「星云滑行」效果最长持续多少秒（服务端读取，10~600）；落地或被蹲键解除时立即结束")
            .defineInRange("guidingStar.glideSeconds", DEFAULT_GUIDING_GLIDE_SECONDS, 10, 600);

        GUIDING_GROUND_SCAN_RADIUS = builder
            .comment("触地模式在目标坐标周围多大水平半径内自上而下找落点（格，服务端读取，1~16）。",
                    "逐列从地表高度往下检查，找到第一处站得住的位置就直接投放")
            .defineInRange("guidingStar.groundScanRadius", DEFAULT_GUIDING_GROUND_SCAN_RADIUS, 1, 16);

        GUIDING_TRAIL_PARTICLES_ENABLED = builder
            .comment("以流星形态坠落时是否生成金色尾迹（客户端读取，只影响你自己看到的画面）")
            .define("guidingStar.trailParticlesEnabled", DEFAULT_GUIDING_TRAIL_PARTICLES_ENABLED);

        GUIDING_TRAIL_PARTICLE_COUNT = builder
            .comment("以流星形态坠落时每刻生成多少颗金色尾迹粒子（客户端读取，0 表示没有尾迹）")
            .defineInRange("guidingStar.trailParticleCount", DEFAULT_GUIDING_TRAIL_PARTICLE_COUNT, 0, 32);

        GUIDING_COLOR = builder
            .comment("引路星在星空里的颜色（客户端读取），6 位十六进制（如 FFFFFF）。",
                    "默认白色，与普通星星的维度配色区分开；配置界面里是预设色板循环按钮")
            .define("guidingStar.color", ConfigQueries.hex(DEFAULT_GUIDING_COLOR_RGB), Config.COLOR_VALIDATOR);
    }
}
