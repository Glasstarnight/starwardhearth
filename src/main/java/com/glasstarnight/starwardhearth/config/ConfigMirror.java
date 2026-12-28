package com.glasstarnight.starwardhearth.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** 观星镜域的默认常量与配置项定义。
 *
 * <p>由 {@code Config} 用共享 Builder 按 {@link #define} 的顺序装配，
 * 默认常量随域一起放在这里；运行时读取仍走 {@code Config} 的静态字段与 setter。</p>
 */
public final class ConfigMirror
{
    private ConfigMirror() {}

    /*
     * ======================== 观星镜 ========================
     * 把一台星引「装进背包」的道具：蹲下 + 右键已激活星核绑定，之后右键即传送。
     * 传送走的是与观星长按同一个骨架（StarTeleportHandler#travel），区别只有两条：
     * 不要求站在星核上（所以出发端不参与失谐判定）、不叠加星核风味的传送费用
     * （它自己的充能就是费用）。下面这些项只管它自己的开关、充能与冷却，全部服务端读取。
     */

    /** 观星镜总开关。 */
    public static final boolean DEFAULT_MIRROR_ENABLED = true;

    /** 观星镜的充能上限（层）。 */
    public static final int DEFAULT_MIRROR_MAX_CHARGE = 20;

    /** 单次传送消耗的充能层数（0 = 不消耗，只受冷却约束）。 */
    public static final int DEFAULT_MIRROR_CHARGE_COST = 1;

    /** 充能耗尽后镜子是否销毁（默认否：留一面空镜，回炉即可继续用）。 */
    public static final boolean DEFAULT_MIRROR_BREAK_ON_EMPTY = false;

    /** 充能材料：默认落星尘。 */
    public static final String DEFAULT_MIRROR_CHARGE_ITEM = "starwardhearth:star_dust";

    /** 每补 1 层充能消耗几个材料。 */
    public static final int DEFAULT_MIRROR_CHARGE_ITEM_COUNT = 1;

    /** 传送成功后的冷却秒数。 */
    public static final int DEFAULT_MIRROR_COOLDOWN_SECONDS = 5;

    /** 蓄力秒数（0 = 点一下就传）。 */
    public static final double DEFAULT_MIRROR_USE_SECONDS = 1.0D;

    /** 用镜子传送时是否参与引星失谐判定（默认参与，与观星长按一致）。 */
    public static final boolean DEFAULT_MIRROR_DISSONANCE_ENABLED = true;

    /** 观星镜总开关。 */
    public static ForgeConfigSpec.BooleanValue MIRROR_ENABLED;

    /** 充能上限。 */
    public static ForgeConfigSpec.IntValue MIRROR_MAX_CHARGE;

    /** 单次传送消耗层数。 */
    public static ForgeConfigSpec.IntValue MIRROR_CHARGE_COST;

    /** 充能耗尽后是否销毁。 */
    public static ForgeConfigSpec.BooleanValue MIRROR_BREAK_ON_EMPTY;

    /** 充能材料。 */
    public static ForgeConfigSpec.ConfigValue<String> MIRROR_CHARGE_ITEM;

    /** 每层消耗材料个数。 */
    public static ForgeConfigSpec.IntValue MIRROR_CHARGE_ITEM_COUNT;

    /** 传送成功后的冷却秒数。 */
    public static ForgeConfigSpec.IntValue MIRROR_COOLDOWN_SECONDS;

    /**
     * 蓄力秒数（按住右键多久才传送）。
     *
     * <p>用来防误触：右键一下不再立刻传送。时长由**服务端**判定（服务端每 tick 自己数），
     * 客户端只负责按住与画冷却遮罩；两端都读本项，但以服务端那份为准。</p>
     */
    public static ForgeConfigSpec.DoubleValue MIRROR_USE_SECONDS;

    /** 用镜子传送时是否参与引星失谐判定。 */
    public static ForgeConfigSpec.BooleanValue MIRROR_DISSONANCE_ENABLED;

    /**
     * 用共享 Builder 定义观星镜域的全部配置项；调用顺序即 toml 里的输出顺序。
     *
     * @param builder Config 的共享 Builder
     */
    public static void define(ForgeConfigSpec.Builder builder)
    {
        MIRROR_ENABLED = builder
            .comment("观星镜总开关（服务端读取）：关闭后右键镜子不再传送，已绑定的镜子仍可查看",
                    "观星传送总开关关闭时，镜子同样失效（它是观星传送的入口之一，不是后门）")
            .define("mirror.enabled", DEFAULT_MIRROR_ENABLED);

        MIRROR_MAX_CHARGE = builder
            .comment("观星镜的最大充能层数（服务端读取）：决定耐久条样式的充能条满格是多少",
                    "充能靠工作台回炉：一面镜子 + 一叠星尘 → 同一面镜子，按星尘数量补层")
            .defineInRange("mirror.maxCharge", DEFAULT_MIRROR_MAX_CHARGE, 1, 64);

        MIRROR_CHARGE_COST = builder
            .comment("用观星镜传送一次消耗的充能层数（服务端读取，0 表示不消耗、只受冷却约束）")
            .defineInRange("mirror.chargeCostPerUse", DEFAULT_MIRROR_CHARGE_COST, 0, 8);

        MIRROR_BREAK_ON_EMPTY = builder
            .comment("观星镜的充能耗尽后是否销毁（服务端读取，默认 false：留一面空镜，回炉即可继续用）")
            .define("mirror.breakOnEmpty", DEFAULT_MIRROR_BREAK_ON_EMPTY);

        MIRROR_CHARGE_ITEM = builder
            .comment("观星镜的充能材料（服务端读取，写物品注册 ID）：默认落星尘",
                    "工作台回炉时只有这件物品算材料，混入其它物品则配方不成立")
            .define("mirror.chargeItem", DEFAULT_MIRROR_CHARGE_ITEM);

        MIRROR_CHARGE_ITEM_COUNT = builder
            .comment("每补 1 层充能消耗几个充能材料（服务端读取）；一格放一叠材料会按数量一次补多层")
            .defineInRange("mirror.chargeItemCount", DEFAULT_MIRROR_CHARGE_ITEM_COUNT, 1, 64);

        MIRROR_COOLDOWN_SECONDS = builder
            .comment("观星镜传送成功后的冷却秒数（服务端读取，默认 5；失败不进入冷却）")
            .defineInRange("mirror.cooldownSeconds", DEFAULT_MIRROR_COOLDOWN_SECONDS, 0, 60);

        MIRROR_USE_SECONDS = builder
            .comment("观星镜的蓄力秒数（服务端读取，默认 1）：按住右键蓄满才传送，用来防误触",
                    "设成 0 表示点一下就传（退回旧手感）；多人大服以服务器那份文件为准")
            .defineInRange("mirror.useSeconds", DEFAULT_MIRROR_USE_SECONDS, 0.0D, 5.0D);

        MIRROR_DISSONANCE_ENABLED = builder
            .comment("用观星镜传送时是否参与引星失谐判定（服务端读取，默认 true）",
                    "只有绑定的星核被判定为不规范（不露天 / 头顶三格被堵）时才触发；",
                    "玩家没有站在星核上，因此出发端不参与判定")
            .define("mirror.dissonanceEnabled", DEFAULT_MIRROR_DISSONANCE_ENABLED);
    }
}
