package com.glasstarnight.starwardhearth.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** 星引领域域的默认常量与配置项定义。
 *
 * <p>由 {@code Config} 用共享 Builder 按 {@link #define} 的顺序装配，
 * 默认常量随域一起放在这里；运行时读取仍走 {@code Config} 的静态字段与 setter。</p>
 */
public final class ConfigDomain
{
    private ConfigDomain() {}

    /*
     * ======================== 星引领域 ========================
     * 2 级及以上的星引会在星核周围撑起一块“温和区”：免坠落伤害、抑制自然刷怪、
     * 领域内的方块不被爆炸破坏。三条都是**世界规则**、对所有人一致（私有星引的领域
     * 一样会抑制刷怪）——服务端只有一个世界，刷不刷怪不可能按玩家分别生效。
     * 全部是服务端权威数值；半径按星引等级取，等级由结构 JSON 定义、激活时写入。
     */

    /** 默认开启星引领域（关闭后三条规则一起失效，星引照样能激活 / 传送）。 */
    public static final boolean DEFAULT_DOMAIN_ENABLED = true;

    /** 默认从 2 级星引开始产生领域：1 级是入门结构，面积小、撑不起“领域”。 */
    public static final int DEFAULT_DOMAIN_MIN_LEVEL = 2;

    /**
     * 默认 1 级星引的领域半径（格）：**0 = 不产生领域**。
     *
     * <p>留这个键是为了“想让 1 级也有领域”的整合包：把最低等级调到 1、再把这里改成正值
     * 即可，不需要改代码。默认 0 保证开箱即用时 1 级没有领域。</p>
     */
    public static final int DEFAULT_DOMAIN_RADIUS_LEVEL1 = 0;

    /** 默认 2 级星引的领域半径（格）：48。 */
    public static final int DEFAULT_DOMAIN_RADIUS_LEVEL2 = 48;

    /** 默认 3 级星引的领域半径（格）：96。 */
    public static final int DEFAULT_DOMAIN_RADIUS_LEVEL3 = 96;

    /** 默认领域垂直半高（格）：75，即覆盖星核上下各 75 格（一个基地的完整竖直高度尚有余量）。 */
    public static final int DEFAULT_DOMAIN_VERTICAL_RADIUS = 75;

    /** 默认玩家在领域内落地不摔伤。 */
    public static final boolean DEFAULT_DOMAIN_FALL_DAMAGE_PROTECTION = true;

    /** 默认抑制领域内的自然刷怪。 */
    public static final boolean DEFAULT_DOMAIN_SPAWN_PROTECTION = true;

    /** 默认只抑制敌对生物（MONSTER），和平生物照常。 */
    public static final boolean DEFAULT_DOMAIN_SPAWN_MONSTERS_ONLY = true;

    /** 默认连“区块生成时的刷怪”一起抑制：否则玩家离开再回来，领域里会冒出区块生成刷的怪。 */
    public static final boolean DEFAULT_DOMAIN_SPAWN_BLOCK_CHUNK_GENERATION = true;

    /** 默认**不**拦刷怪笼：领域里摆刷怪塔是玩家的自由，想连它一起拦再打开。 */
    public static final boolean DEFAULT_DOMAIN_SPAWN_BLOCK_SPAWNERS = false;

    /** 默认保护领域内的方块不被爆炸破坏（伤害、音效、粒子照旧）。 */
    public static final boolean DEFAULT_DOMAIN_EXPLOSION_PROTECTION = true;

    /** 默认开启“空中挖掘不受惩罚”（全局，与领域无关）。 */
    public static final boolean DEFAULT_MINE_AIR_PENALTY = true;

    /** 星引领域边界提示总开关（客户端读取）。 */
    public static final boolean DEFAULT_DOMAIN_HINT_ENABLED = true;

    /** 星引领域总开关。 */
    public static ForgeConfigSpec.BooleanValue DOMAIN_ENABLED;

    /** 产生领域的最低星引等级。 */
    public static ForgeConfigSpec.IntValue DOMAIN_MIN_LEVEL;

    /** 1 级星引的领域半径。 */
    public static ForgeConfigSpec.IntValue DOMAIN_RADIUS_LEVEL1;

    /** 2 级星引的领域半径。 */
    public static ForgeConfigSpec.IntValue DOMAIN_RADIUS_LEVEL2;

    /** 3 级星引的领域半径。 */
    public static ForgeConfigSpec.IntValue DOMAIN_RADIUS_LEVEL3;

    /** 领域垂直半高。 */
    public static ForgeConfigSpec.IntValue DOMAIN_VERTICAL_RADIUS;

    /** 领域边界星尘提示（客户端读取）。 */
    public static ForgeConfigSpec.BooleanValue DOMAIN_HINT_ENABLED;

    /** 领域内免坠落伤害。 */
    public static ForgeConfigSpec.BooleanValue DOMAIN_FALL_DAMAGE_PROTECTION;

    /** 领域内抑制刷怪。 */
    public static ForgeConfigSpec.BooleanValue DOMAIN_SPAWN_PROTECTION;

    /** 只抑制敌对生物。 */
    public static ForgeConfigSpec.BooleanValue DOMAIN_SPAWN_MONSTERS_ONLY;

    /** 连区块生成刷怪一起拦。 */
    public static ForgeConfigSpec.BooleanValue DOMAIN_SPAWN_BLOCK_CHUNK_GENERATION;

    /** 连刷怪笼一起拦。 */
    public static ForgeConfigSpec.BooleanValue DOMAIN_SPAWN_BLOCK_SPAWNERS;

    /** 领域内方块不被爆炸破坏。 */
    public static ForgeConfigSpec.BooleanValue DOMAIN_EXPLOSION_PROTECTION;

    /** 空中挖掘不受惩罚（全局，与领域无关）。 */
    public static ForgeConfigSpec.BooleanValue MINE_AIR_PENALTY;

    /**
     * 用共享 Builder 定义星引领域域的全部配置项；调用顺序即 toml 里的输出顺序。
     *
     * @param builder Config 的共享 Builder
     */
    public static void define(ForgeConfigSpec.Builder builder)
    {
        DOMAIN_ENABLED = builder
            .comment("星引领域总开关（服务端读取）。关闭后 2 级及以上的星引不再产生领域：",
                    "不免疫坠落伤害、不抑制刷怪、不保护方块；星引本身仍可正常激活与传送")
            .define("stargazing.domain.enabled", DEFAULT_DOMAIN_ENABLED);

        DOMAIN_MIN_LEVEL = builder
            .comment("产生星引领域的最低星引等级（服务端读取，默认 2）：",
                    "等级由结构 JSON 的 level 字段定义、激活时写入；1 级星引默认没有领域")
            .defineInRange("stargazing.domain.minLevel", DEFAULT_DOMAIN_MIN_LEVEL, 1, 3);

        DOMAIN_RADIUS_LEVEL1 = builder
            .comment("1 级星引的领域水平半径（格，服务端读取，0 = 不产生领域）。默认 0：",
                    "想让 1 级也有领域，就把「最低等级」调成 1 并把这里改成正值")
            .defineInRange("stargazing.domain.radiusLevel1", DEFAULT_DOMAIN_RADIUS_LEVEL1, 0, 256);

        DOMAIN_RADIUS_LEVEL2 = builder
            .comment("2 级星引的领域水平半径（格，服务端读取，0 = 不产生领域）")
            .defineInRange("stargazing.domain.radiusLevel2", DEFAULT_DOMAIN_RADIUS_LEVEL2, 0, 256);

        DOMAIN_RADIUS_LEVEL3 = builder
            .comment("3 级星引的领域水平半径（格，服务端读取，0 = 不产生领域）")
            .defineInRange("stargazing.domain.radiusLevel3", DEFAULT_DOMAIN_RADIUS_LEVEL3, 0, 256);

        DOMAIN_VERTICAL_RADIUS = builder
            .comment("领域的垂直半高（格，服务端读取）：以星核所在高度为中心，上下各覆盖这么多格。",
                    "领域是“柱状”而不是球形，星核埋在地下时领域顶上不会只剩一小块")
            .defineInRange("stargazing.domain.verticalRadius", DEFAULT_DOMAIN_VERTICAL_RADIUS, 1, 256);

        DOMAIN_HINT_ENABLED = builder
            .comment("星引领域边界提示（客户端读取）：靠近领域边缘时在本机生成金色星尘——",
                    "走路时是最近那段边界上的一条星尘弧线，创造飞行时是玩家周围的体积尘埃。",
                    "只对你能看见的星引提示（自己的 / 公有的 / 已记录），私有领域不会泄露坐标；",
                    "半径与垂直半高由服务端按等级与风味算好后随星空同步下发，整合包改风味也会跟着变")
            .define("stargazing.domain.hintEnabled", DEFAULT_DOMAIN_HINT_ENABLED);

        DOMAIN_FALL_DAMAGE_PROTECTION = builder
            .comment("领域内玩家落地是否不受伤（服务端读取）。只对玩家生效；",
                    "起跳点在领域外、落点在领域内同样免伤")
            .define("stargazing.domain.fallDamageProtection", DEFAULT_DOMAIN_FALL_DAMAGE_PROTECTION);

        DOMAIN_SPAWN_PROTECTION = builder
            .comment("是否抑制领域内的刷怪（服务端读取）。只拦自然刷怪与区块生成刷怪；",
                    "刷怪蛋、繁殖、命令召唤不受影响；已经存在的怪不会被清掉")
            .define("stargazing.domain.spawnProtection", DEFAULT_DOMAIN_SPAWN_PROTECTION);

        DOMAIN_SPAWN_MONSTERS_ONLY = builder
            .comment("是否只抑制敌对生物（服务端读取，默认开启）；关闭后连和平生物一起抑制")
            .define("stargazing.domain.spawnMonstersOnly", DEFAULT_DOMAIN_SPAWN_MONSTERS_ONLY);

        DOMAIN_SPAWN_BLOCK_CHUNK_GENERATION = builder
            .comment("是否连“区块生成时的刷怪”一起抑制（服务端读取，默认开启）：",
                    "关闭后玩家离开再回来、区块首次生成时，领域里可能冒出怪")
            .define("stargazing.domain.spawnBlockChunkGeneration",
                    DEFAULT_DOMAIN_SPAWN_BLOCK_CHUNK_GENERATION);

        DOMAIN_SPAWN_BLOCK_SPAWNERS = builder
            .comment("是否连刷怪笼一起抑制（服务端读取，默认关闭）：",
                    "领域里摆刷怪塔是玩家的自由，想彻底清静再打开")
            .define("stargazing.domain.spawnBlockSpawners", DEFAULT_DOMAIN_SPAWN_BLOCK_SPAWNERS);

        DOMAIN_EXPLOSION_PROTECTION = builder
            .comment("领域内的方块是否不被爆炸破坏（服务端读取，默认开启）：",
                    "只保方块——爆炸伤害、音效、粒子照旧；领域外的方块仍会被波及炸掉")
            .define("stargazing.domain.explosionProtection", DEFAULT_DOMAIN_EXPLOSION_PROTECTION);

        MINE_AIR_PENALTY = builder
            .comment("空中挖掘是否不受惩罚（全局，与星引领域无关）：",
                    "原版在“不在地面”时挖掘速度 ÷5（飞行、跳跃、下落）；开启后两端各乘 5 抵消，",
                    "只补空中那一层，水下无水下速掘的 ÷5 仍在。服务端读取；客户端用服务端下发的权威值")
            .define("stargazing.mineAirPenalty", DEFAULT_MINE_AIR_PENALTY);
    }
}
