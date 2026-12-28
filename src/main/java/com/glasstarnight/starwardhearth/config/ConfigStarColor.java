package com.glasstarnight.starwardhearth.config;

import com.glasstarnight.starwardhearth.Config;
import java.util.List;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.ForgeConfigSpec;

/** 星星颜色域的默认常量与配置项定义。
 *
 * <p>由 {@code Config} 用共享 Builder 按 {@link #define} 的顺序装配，
 * 默认常量随域一起放在这里；运行时读取仍走 {@code Config} 的静态字段与 setter。</p>
 */
public final class ConfigStarColor
{
    private ConfigStarColor() {}

    /*
     * ======================== 星星颜色（按维度区分） ========================
     * 颜色由星星**所属的维度**决定，与玩家站在哪个世界无关。
     *
     * 取色优先级：显式条目 > 按模组命名空间自动取色 > 兜底色。
     *  - starfield.colors.dimensions：维度 ID → 颜色（列表，每条形如 "minecraft:nether=FF4A4A"），
     *    有显式条目的维度永远优先用它；配置界面的「维度配色」子屏负责逐个改；
     *  - starfield.colors.autoByNamespace（默认开）：没有显式条目的维度按命名空间自动取色
     *    （同一个模组的维度同色），玩家不必开配置界面也能有颜色；
     *  - starfield.colors.default：自动取色关闭、或算不出自动色时统一用的兜底色。
     *
     * 写成 6 位十六进制字符串（"FF4A4A"，前面带 # 或 0x 也认），而不是拆成三个
     * 0~255 的整数：一个颜色占三行配置在 toml 里几乎没法维护，而十六进制与
     * 网页 / 图像软件里的写法完全一致，抄过来就能用。
     *
     * 全部由**客户端**读取：同一个服务器里两个人可以看不同颜色的星空。
     */

    /** 默认下界星星颜色：预设“红”（FF4A4A）。 */
    public static final int DEFAULT_STAR_COLOR_NETHER_RGB = Config.presetRgb("red");

    /** 默认末地星星颜色：预设“绿”（55FF8A）。 */
    public static final int DEFAULT_STAR_COLOR_END_RGB = Config.presetRgb("green");

    /** 默认主世界星星颜色：预设“黄”（FFDB38，与原有星空主题一致）。 */
    public static final int DEFAULT_STAR_COLOR_OVERWORLD_RGB = Config.presetRgb("yellow");

    /** 默认兜底星星颜色：预设“黄”（自动取色关闭、或算不出自动色时使用）。 */
    public static final int DEFAULT_STAR_COLOR_DEFAULT_RGB = Config.presetRgb("yellow");

    /** 默认开启按模组命名空间自动取色：玩家不打开配置界面，没单独配置的维度也有颜色。 */
    public static final boolean DEFAULT_STAR_COLOR_AUTO_BY_NAMESPACE = true;

    /** 其它维度默认颜色的字符串形态（与 {@link #DEFAULT_STAR_COLOR_DEFAULT_RGB} 同源，避免两处默认值走偏）。 */
    public static final String DEFAULT_STAR_COLOR_DEFAULT = ConfigQueries.hex(DEFAULT_STAR_COLOR_DEFAULT_RGB);

    /**
     * 默认的“维度 → 颜色”条目（原版三个维度各占一行，与旧的三项配置取值完全一致）。
     *
     * <p>顺序即写进 toml 的原始顺序：主世界 → 下界 → 末地。界面上还会按同样的规则排序
     * （见 {@code DimensionColors}），并把其它模组的维度接在后面。</p>
     */
    public static final List<String> DEFAULT_STAR_COLOR_ENTRIES = List.of(
            Level.OVERWORLD.location() + "=" + ConfigQueries.hex(DEFAULT_STAR_COLOR_OVERWORLD_RGB),
            Level.NETHER.location() + "=" + ConfigQueries.hex(DEFAULT_STAR_COLOR_NETHER_RGB),
            Level.END.location() + "=" + ConfigQueries.hex(DEFAULT_STAR_COLOR_END_RGB));

    /** 其它维度（含未单独配置的维度）星星颜色（默认暖黄）。 */
    public static ForgeConfigSpec.ConfigValue<String> STAR_COLOR_DEFAULT;

    /** 没有显式条目的维度是否按模组命名空间自动取色（默认开；关 = 用兜底色）。 */
    public static ForgeConfigSpec.BooleanValue STAR_COLOR_AUTO_BY_NAMESPACE;

    /**
     * 按维度指定星星颜色：每条形如 {@code 维度ID=RRGGBB}。
     *
     * <p>这是**唯一**的维度配色表（旧的 nether / end / default 三项已并入这里）。
     * 配置界面会把它与“当前全部已知维度”（客户端维度注册表 + 本表）对齐：注册表里有、
     * 本表里还没有的维度会**自动多出一行**，初始显示兜底色，第一次点击才写进这里；
     * 本表里有、当前存档里暂时不存在的维度也保留（换存档后仍能修正）。
     * 界面写入时由 {@link Config#setStarColorEntry(ResourceLocation, int)} 整表重写本项。客户端读取。</p>
     */
    public static ForgeConfigSpec.ConfigValue<List<? extends String>> STAR_COLOR_DIMENSIONS;

    /**
     * 用共享 Builder 定义星星颜色域的全部配置项；调用顺序即 toml 里的输出顺序。
     *
     * @param builder Config 的共享 Builder
     */
    public static void define(ForgeConfigSpec.Builder builder)
    {
        STAR_COLOR_DEFAULT = builder
            .comment("自动按模组取色关闭、或算不出自动色时使用的兜底星星颜色，6 位十六进制（如 FFDB38）。",
                    "配置界面里是预设色板循环按钮，点一下换一色；这里可以写任意色值。客户端读取")
            .define("starfield.colors.default", DEFAULT_STAR_COLOR_DEFAULT, Config.COLOR_VALIDATOR);

        STAR_COLOR_AUTO_BY_NAMESPACE = builder
            .comment("没有单独配置的维度是否按模组命名空间自动取色：开 = 同一模组的维度同色，不用逐个配置；",
                    "关 = 这些维度统一使用上面的兜底色。客户端读取")
            .define("starfield.colors.autoByNamespace", DEFAULT_STAR_COLOR_AUTO_BY_NAMESPACE);

        STAR_COLOR_DIMENSIONS = builder
            .comment("按维度指定星星颜色，每条形如 \"modid:dimension=RRGGBB\"（例如 \"twilightforest:twilight_forest=AA77FF\"）。",
                    "配置界面的「维度配色」子屏可以逐个查看 / 修改 / 恢复自动，也可以直接在这里手写；",
                    "格式不对的条目会被跳过并记一条日志。客户端读取")
            .defineList("starfield.colors.dimensions", DEFAULT_STAR_COLOR_ENTRIES, element -> element instanceof String);
    }
}
