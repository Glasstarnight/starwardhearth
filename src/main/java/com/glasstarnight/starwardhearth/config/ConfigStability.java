package com.glasstarnight.starwardhearth.config;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/** 星引稳定度域的默认常量与配置项定义。
 *
 * <p>由 {@code Config} 用共享 Builder 按 {@link #define} 的顺序装配，
 * 默认常量随域一起放在这里；运行时读取仍走 {@code Config} 的静态字段与 setter。
 * 机制默认关闭，避免开箱即用就改变既有玩法的手感。</p>
 */
public final class ConfigStability
{
    private ConfigStability() {}

    /*
     * ======================== 星引稳定度 ========================
     * 星引激活后带一份稳定值：领域内与敌对生物战斗会按原始伤害扣除；一段时间没有损失后
     * 正区间向上演变、负区间继续恶化；跌至下限时该星引的领域关闭，直到用材料使其演变到 0 以上。
     * 全部是服务端权威数值；显示用的数值由服务端随星核方块实体同步给客户端。
     */

    /** 默认关闭星引稳定度（开启前与既有玩法完全一致）。 */
    public static final boolean DEFAULT_STABILITY_ENABLED = false;

    /** 默认初始稳定值。 */
    public static final int DEFAULT_STABILITY_INITIAL = 10;

    /** 默认上限。 */
    public static final int DEFAULT_STABILITY_MAX = 100;

    /** 默认下限。 */
    public static final int DEFAULT_STABILITY_MIN = -200;

    /** 默认每 1 点原始伤害扣除 1 点稳定值。 */
    public static final double DEFAULT_STABILITY_DAMAGE_MULTIPLIER = 1.0D;

    /** 默认用固定值方式演变 / 恶化。 */
    public static final boolean DEFAULT_STABILITY_USE_PERCENT_RECOVERY = false;

    /** 默认固定演变量：正区间每次 +10、负区间每次 −10。 */
    public static final int DEFAULT_STABILITY_FIXED_RECOVERY = 10;

    /** 默认百分比方式：每次按当前值的 10% 变化。 */
    public static final int DEFAULT_STABILITY_PERCENT_RECOVERY = 10;

    /** 默认最后一次损失 / 修复后等待 30 秒才开始第一次自然变化。 */
    public static final int DEFAULT_STABILITY_FIRST_RECOVERY_SECONDS = 30;

    /** 默认第一次自然变化之后每 10 秒再变化一次。 */
    public static final int DEFAULT_STABILITY_REPEAT_RECOVERY_SECONDS = 10;

    /** 默认唯一修复材料：落星尘，每次修复 10 点稳定值。 */
    public static final List<String> DEFAULT_STABILITY_REPAIR_MATERIALS = List.of("starwardhearth:star_dust=10");

    /** 稳定度机制总开关。 */
    public static ForgeConfigSpec.BooleanValue STABILITY_ENABLED;

    /** 星引激活时的初始稳定值。 */
    public static ForgeConfigSpec.IntValue STABILITY_INITIAL;

    /** 稳定值上限。 */
    public static ForgeConfigSpec.IntValue STABILITY_MAX;

    /** 稳定值下限。 */
    public static ForgeConfigSpec.IntValue STABILITY_MIN;

    /** 每点原始伤害扣除稳定值的倍率。 */
    public static ForgeConfigSpec.DoubleValue STABILITY_DAMAGE_MULTIPLIER;

    /** 自然变化是否按当前值的百分比（否则按固定值）。 */
    public static ForgeConfigSpec.BooleanValue STABILITY_USE_PERCENT_RECOVERY;

    /** 固定值方式的单次变化量。 */
    public static ForgeConfigSpec.IntValue STABILITY_FIXED_RECOVERY;

    /** 百分比方式的单次变化百分比（1~100）。 */
    public static ForgeConfigSpec.IntValue STABILITY_PERCENT_RECOVERY;

    /** 初次自然变化前的等待秒数。 */
    public static ForgeConfigSpec.IntValue STABILITY_FIRST_RECOVERY_SECONDS;

    /** 第一次自然变化后的间隔秒数。 */
    public static ForgeConfigSpec.IntValue STABILITY_REPEAT_RECOVERY_SECONDS;

    /** 修复材料列表：物品 / 标签 ID = 单次修复量。 */
    public static ForgeConfigSpec.ConfigValue<List<? extends String>> STABILITY_REPAIR_MATERIALS;

    /**
     * 用共享 Builder 定义星引稳定度域的全部配置项；调用顺序即 toml 里的输出顺序。
     *
     * @param builder Config 的共享 Builder
     */
    public static void define(ForgeConfigSpec.Builder builder)
    {
        STABILITY_ENABLED = builder
            .comment("星引稳定度总开关（服务端读取，默认关闭）。开启后：",
                    "星引激活时获得初始稳定值；玩家在领域内对敌对生物造成伤害、或被敌对生物",
                    "（含其弹射物）伤害时，按原始伤害 × 倍率扣除；一段时间没有损失后，",
                    "正区间向上演变、负区间继续向下恶化；跌至下限时该星引的领域关闭，",
                    "直到玩家用修复材料将其演变到 0 以上。关闭时数值不变化也不显示")
            .define("stargazing.stability.enabled", DEFAULT_STABILITY_ENABLED);

        STABILITY_INITIAL = builder
            .comment("星引激活时的初始稳定值（服务端读取，默认 10）。",
                    "会被夹到当前上下限之间；机制首次开启时，没有记录的已激活星引也按它初始化")
            .defineInRange("stargazing.stability.initial", DEFAULT_STABILITY_INITIAL, -10000, 10000);

        STABILITY_MAX = builder
            .comment("稳定值上限（服务端读取，默认 100）；自然演变到这里后停止")
            .defineInRange("stargazing.stability.max", DEFAULT_STABILITY_MAX, 0, 10000);

        STABILITY_MIN = builder
            .comment("稳定值下限（服务端读取，默认 -200）；跌到这里时该星引的领域关闭，",
                    "自然变化停止，直到材料修复到 0 以上才重新开启")
            .defineInRange("stargazing.stability.min", DEFAULT_STABILITY_MIN, -10000, 0);

        STABILITY_DAMAGE_MULTIPLIER = builder
            .comment("伤害换算稳定值的倍率（服务端读取，默认 1）：每 1 点原始伤害",
                    "（护甲 / 附魔减免前，读 LivingHurtEvent）扣除多少稳定值。",
                    "玩家同时被多个领域覆盖时，每个领域各扣一次")
            .defineInRange("stargazing.stability.damageMultiplier",
                    DEFAULT_STABILITY_DAMAGE_MULTIPLIER, 0.0D, 100.0D);

        STABILITY_USE_PERCENT_RECOVERY = builder
            .comment("自然变化方式（服务端读取，默认 false = 固定值）：",
                    "false = 每次 ±固定演变量；true = 每次按当前值的百分比变化",
                    "（负值会按绝对值继续恶化，也就是雪崩）")
            .define("stargazing.stability.usePercentRecovery", DEFAULT_STABILITY_USE_PERCENT_RECOVERY);

        STABILITY_FIXED_RECOVERY = builder
            .comment("固定值方式每次变化的点数（服务端读取，默认 10）：",
                    "稳定值大于 0 时向上演变、小于 0 时向下演变，0 时不变化")
            .defineInRange("stargazing.stability.fixedRecovery", DEFAULT_STABILITY_FIXED_RECOVERY, 0, 10000);

        STABILITY_PERCENT_RECOVERY = builder
            .comment("百分比方式每次变化的百分比（服务端读取，1~100，默认 10）：",
                    "正区间向上演变当前值的这个百分比；负区间按绝对值的这个百分比继续向下演变")
            .defineInRange("stargazing.stability.percentRecovery", DEFAULT_STABILITY_PERCENT_RECOVERY, 1, 100);

        STABILITY_FIRST_RECOVERY_SECONDS = builder
            .comment("最后一次伤害扣减 / 材料修复之后，等待多久开始第一次自然变化（秒，服务端读取，默认 30）。",
                    "0 = 立即开始；期间再次受伤或修复会重新计时")
            .defineInRange("stargazing.stability.firstRecoverySeconds",
                    DEFAULT_STABILITY_FIRST_RECOVERY_SECONDS, 0, 86400);

        STABILITY_REPEAT_RECOVERY_SECONDS = builder
            .comment("第一次自然变化之后，每隔多久再变化一次（秒，服务端读取，默认 10）")
            .defineInRange("stargazing.stability.repeatRecoverySeconds",
                    DEFAULT_STABILITY_REPEAT_RECOVERY_SECONDS, 1, 86400);

        STABILITY_REPAIR_MATERIALS = builder
            .comment("可修复星引稳定度的材料表（服务端读取；每行一条，格式「物品ID=单次修复量」或",
                    "「#物品标签ID=单次修复量」，没写 = 时默认 1）。按配置顺序取第一条匹配。",
                    "默认落星尘每次 +10；玩家不蹲下、主手持材料右键已激活的星核即消耗 1 个修复。",
                    "游戏内配置界面可点「编辑材料表」逐行编辑，也可以直接改配置文件")
            .defineList("stargazing.stability.repairMaterials", DEFAULT_STABILITY_REPAIR_MATERIALS,
                    element -> element instanceof String);
    }
}
