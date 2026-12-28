package com.glasstarnight.starwardhearth.config;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/** 星引激活维度域的默认常量与配置项定义。
 *
 * <p>由 {@code Config} 用共享 Builder 按 {@link #define} 的顺序装配，
 * 默认常量随域一起放在这里；运行时读取仍走 {@code Config} 的静态字段与 setter。</p>
 */
public final class ConfigActivation
{
    private ConfigActivation() {}

    /*
     * ======================== 星引激活的维度限制 ========================
     * 只有「拿着星引之钥右键未激活星核」这一条激活路径受限制；
     * 已激活的星引、结构预览都不受影响。
     *
     * 两条名单的语义：
     *  - 白名单留空 = 不限制；非空时只有名单里的维度可以激活；
     *  - 黑名单留空 = 不拦截；命中黑名单一律拒绝（黑名单优先于白名单）。
     *
     * 每行一个完整的维度 ID（如 minecraft:overworld）；解析失败的行在
     * ConfigQueries 的解析阶段跳过并记日志，不让整份配置失效。服务端读取。
     */

    /** 默认白名单为空：不限制任何维度（与未加此功能前一致）。 */
    public static final List<String> DEFAULT_ACTIVATION_DIMENSION_WHITELIST = List.of();

    /** 默认黑名单为空：不额外拦截。 */
    public static final List<String> DEFAULT_ACTIVATION_DIMENSION_BLACKLIST = List.of();

    /** 可激活星引的维度白名单（每行一个维度 ID）。 */
    public static ForgeConfigSpec.ConfigValue<List<? extends String>> ACTIVATION_DIMENSION_WHITELIST;

    /** 禁止激活星引的维度黑名单（每行一个维度 ID）。 */
    public static ForgeConfigSpec.ConfigValue<List<? extends String>> ACTIVATION_DIMENSION_BLACKLIST;

    /**
     * 用共享 Builder 定义星引激活维度域的全部配置项；调用顺序即 toml 里的输出顺序。
     *
     * @param builder Config 的共享 Builder
     */
    public static void define(ForgeConfigSpec.Builder builder)
    {
        ACTIVATION_DIMENSION_WHITELIST = builder
            .comment("可激活星引的维度白名单，每行一个完整的维度 ID（如 \"minecraft:overworld\"）。",
                    "留空 = 不限制；非空时只有名单里的维度可以激活新的星引。",
                    "黑名单优先于白名单；只拦新的激活，已经激活的星引不受影响。",
                    "配置界面有维度选择子屏；格式不对的维度 ID 会被跳过并记日志。服务端读取")
            .defineList("activation.dimensionWhitelist", DEFAULT_ACTIVATION_DIMENSION_WHITELIST,
                    element -> element instanceof String);

        ACTIVATION_DIMENSION_BLACKLIST = builder
            .comment("禁止激活星引的维度黑名单，每行一个完整的维度 ID（如 \"minecraft:overworld\"）。",
                    "留空 = 不拦截；与白名单冲突时以黑名单为准。",
                    "只拦新的激活，已经激活的星引照常工作。配置界面有维度选择子屏；",
                    "格式不对的维度 ID 会被跳过并记日志。服务端读取")
            .defineList("activation.dimensionBlacklist", DEFAULT_ACTIVATION_DIMENSION_BLACKLIST,
                    element -> element instanceof String);
    }
}
