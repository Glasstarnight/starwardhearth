package com.glasstarnight.starwardhearth.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** 占星仪结构搜索域的默认常量与配置项定义。
 *
 * <p>由 {@code Config} 用共享 Builder 按 {@link #define} 的顺序装配，
 * 默认常量随域一起放在这里；运行时读取仍走 {@code Config} 的静态字段与 setter。</p>
 */
public final class ConfigSearch
{
    private ConfigSearch() {}

    /*
     * ======================== 占星仪结构搜索 ========================
     * 搜索本身不加载任何区块：小圆网格 + 原版结构定位算法，单次调用覆盖一个小圆，
     * 每 tick 只处理少量圆心，TPS 低时自动降速。所有数值由服务端读取。
     */

    /*
     * ======================== 占星仪结构搜索 ========================
     * 服务端权威：半径、任务节奏、记录范围、是否共享全部由服务端读取；
     * 客户端只负责界面与显示，不参与任何搜索计算。
     */

    /** 默认开启占星仪结构搜索。 */
    public static final boolean DEFAULT_SEARCH_ENABLED = true;

    /** 默认结构与群系搜索算法 ID：主模组内置的小圆网格算法。 */
    public static final String DEFAULT_SEARCH_ALGORITHM = "starwardhearth:grid";

    /** 默认可选算法列表：空 = 不下发额外选项，只下发服务端默认的那一个算法。 */
    public static final String DEFAULT_SEARCH_ALGORITHM_CHOICES = "";

    /**
     * 默认的占星仪搜索半径（格）：1/2/3 级星引分别对应 2000 / 5000 / 10000 格。
     *
     * <p>与探险家指南针 1.20.1 的默认半径（10000 格）对齐，但这里按星引等级分档，
     * 等级越高望得越远。半径单位是格，传给原版结构定位 API 时会换算成区块。</p>
     */
    public static final int DEFAULT_SEARCH_RADIUS_LEVEL1 = 2000;

    /** 2 级星引的默认搜索半径（格）。 */
    public static final int DEFAULT_SEARCH_RADIUS_LEVEL2 = 5000;

    /** 3 级星引的默认搜索半径（格）。 */
    public static final int DEFAULT_SEARCH_RADIUS_LEVEL3 = 10000;

    /**
     * 默认小圆半径（区块）：16。
     *
     * <p>把大范围拆成许多小圆逐个搜索，单次调用只覆盖 16 区块，开销恒定且可中断；
     * 小圆间距取同值，任意点距最近圆心不超过 {@code 16 / √2} 区块，覆盖无洞。
     * 16 区块（256 格）小于常见结构集合的 spacing（32 区块），一个圆内通常最多一个
     * 同结构实例，因此“命中已发现结构就跳过该圆”基本等价于“排除这个结构”。</p>
     */
    public static final int DEFAULT_SEARCH_SMALL_RADIUS_CHUNKS = 16;

    /** 默认每 tick 最多处理多少个圆心（4）：单个圆心约 0.2~1 ms，4 个约 1~4 ms。 */
    public static final int DEFAULT_SEARCH_MAX_CALLS_PER_TICK = 4;

    /** 默认每 tick 搜索时间预算（5 ms）：超预算立即让出主线程，下一 tick 继续。 */
    public static final int DEFAULT_SEARCH_TASK_BUDGET_MS = 5;

    /** 默认按服务器 tick 耗时自适应降速。 */
    public static final boolean DEFAULT_SEARCH_ADAPTIVE_TPS = true;

    /** 默认单次结构定位超过多少毫秒算“慢调用”：25。 */
    public static final int DEFAULT_SEARCH_SLOW_CALL_MS = 25;

    /** 默认慢调用冷却换算：耗时每多出 10 ms，就多跳过 1 tick。 */
    public static final int DEFAULT_SEARCH_COOLDOWN_PER_SLOW_MS = 10;

    /** 默认单次慢调用最多跳过的 tick 数：40（约 2 秒）。 */
    public static final int DEFAULT_SEARCH_MAX_COOLDOWN_TICKS = 40;

    /** 默认结构间距 ≤ 8 区块时，每 tick 只跑 1 个圆心（埋藏宝藏 spacing=1 是典型）。 */
    public static final int DEFAULT_SEARCH_DENSITY_SPACING_TIGHT = 8;

    /** 默认结构间距 ≤ 16 区块时，每 tick 最多跑 2 个圆心。 */
    public static final int DEFAULT_SEARCH_DENSITY_SPACING_LOOSE = 16;

    /** 默认平均 tick 耗时 ≤ 25 ms 时才满速搜索。 */
    public static final int DEFAULT_SEARCH_TICK_TIME_FULL_MS = 25;

    /** 默认平均 tick 耗时 ≤ 40 ms 时降到每 tick 1 个圆心，更高暂停。 */
    public static final int DEFAULT_SEARCH_TICK_TIME_SLOW_MS = 40;

    /** 默认防饿死：即使服务器一直繁忙，也每 20 tick（约 1 秒）强制推进一步。 */
    public static final int DEFAULT_SEARCH_MIN_PROGRESS_EVERY_TICKS = 20;

    /** 默认单次搜索任务的最长时限（秒）：3600（1 小时），超时取消，避免无限占用。 */
    public static final int DEFAULT_SEARCH_MAX_TASK_SECONDS = 3600;

    /** 默认冷却（秒）：0 = 关闭（用户明确要求关闭冷却）。 */
    public static final int DEFAULT_SEARCH_COOLDOWN_SECONDS = 0;

    /** 默认占星仪“借等级”的最大距离（格）：64。 */
    public static final int DEFAULT_SEARCH_ASTROLABE_RANGE = 64;

    /** 默认每名玩家最多保存多少条“已发现结构”记录：512。 */
    public static final int DEFAULT_SEARCH_DISCOVERY_LIMIT = 512;

    /** 默认“已发现”按玩家独立记录（false）；true = 全服共享，先到先得。 */
    public static final boolean DEFAULT_SEARCH_SHARED_DISCOVERIES = false;

    /** 默认显示预计剩余时间。 */
    public static final boolean DEFAULT_SEARCH_SHOW_ETA = true;

    /** 默认 ETA 安全系数（百分比）：120，显示“约”时宁可说长一点。 */
    public static final int DEFAULT_SEARCH_ETA_SAFETY_PERCENT = 120;

    /** 默认 ETA 刷新间隔（tick）：20。 */
    public static final int DEFAULT_SEARCH_ETA_UPDATE_TICKS = 20;

    /**
     * 默认群系采样步长（格）：16。
     *
     * <p>小圆 16 区块（256 格）时约 800 个采样点、单次 1~3 ms；调到 4 格会涨到十几毫秒。</p>
     */
    public static final int DEFAULT_SEARCH_BIOME_SAMPLING_INTERVAL = 16;

    /**
     * 默认“同一片群系”的最小间距（格）：256。
     *
     * <p>群系通常成片数百格，256 格以内视为同一片，这样连续搜索才会被带到真正分离的另一片。</p>
     */
    public static final int DEFAULT_SEARCH_BIOME_MIN_SEPARATION = 256;

    /**
     * 默认「全高度」档的采样步长（格）：64。
     *
     * <p>主世界可建筑高度 384 格，按 64 格铺开约 7 层；更小的步长覆盖更密，但层数与成本同比上升。</p>
     */
    public static final int DEFAULT_SEARCH_BIOME_VERTICAL_STEP = 64;

    /** 占星仪搜索总开关。 */
    public static ForgeConfigSpec.BooleanValue SEARCH_ENABLED;

    /** 结构搜索使用的算法 ID（服务端选择，附属算法需已注册）。 */
    public static ForgeConfigSpec.ConfigValue<String> SEARCH_ALGORITHM_STRUCTURE;

    /** 群系搜索使用的算法 ID（服务端选择，附属算法需已注册）。 */
    public static ForgeConfigSpec.ConfigValue<String> SEARCH_ALGORITHM_BIOME;

    /** 下发给占星仪界面的结构搜索可选算法 ID 列表（逗号分隔）。 */
    public static ForgeConfigSpec.ConfigValue<String> SEARCH_ALGORITHM_STRUCTURE_CHOICES;

    /** 下发给占星仪界面的群系搜索可选算法 ID 列表（逗号分隔）。 */
    public static ForgeConfigSpec.ConfigValue<String> SEARCH_ALGORITHM_BIOME_CHOICES;

    /** 1 级星引借给占星仪的搜索半径。 */
    public static ForgeConfigSpec.IntValue SEARCH_RADIUS_LEVEL1;

    /** 2 级星引借给占星仪的搜索半径。 */
    public static ForgeConfigSpec.IntValue SEARCH_RADIUS_LEVEL2;

    /** 3 级星引借给占星仪的搜索半径。 */
    public static ForgeConfigSpec.IntValue SEARCH_RADIUS_LEVEL3;

    /** 小圆半径（区块）。 */
    public static ForgeConfigSpec.IntValue SEARCH_SMALL_RADIUS_CHUNKS;

    /** 每 tick 最多处理的圆心数。 */
    public static ForgeConfigSpec.IntValue SEARCH_MAX_CALLS_PER_TICK;

    /** 每 tick 搜索时间预算。 */
    public static ForgeConfigSpec.IntValue SEARCH_TASK_BUDGET_MS;

    /** 是否按 TPS 自适应降速。 */
    public static ForgeConfigSpec.BooleanValue SEARCH_ADAPTIVE_TPS;

    /** 单次调用慢到多少毫秒算慢调用。 */
    public static ForgeConfigSpec.IntValue SEARCH_SLOW_CALL_MS;

    /** 慢调用冷却换算。 */
    public static ForgeConfigSpec.IntValue SEARCH_COOLDOWN_PER_SLOW_MS;

    /** 单次熔断最多跳过的 tick 数。 */
    public static ForgeConfigSpec.IntValue SEARCH_MAX_COOLDOWN_TICKS;

    /** 间距上限：每 tick 只跑 1 个圆心。 */
    public static ForgeConfigSpec.IntValue SEARCH_DENSITY_SPACING_TIGHT;

    /** 间距上限：每 tick 最多 2 个圆心。 */
    public static ForgeConfigSpec.IntValue SEARCH_DENSITY_SPACING_LOOSE;

    /** 平均 tick 耗时满速阈值。 */
    public static ForgeConfigSpec.IntValue SEARCH_TICK_TIME_FULL_MS;

    /** 平均 tick 耗时降速阈值。 */
    public static ForgeConfigSpec.IntValue SEARCH_TICK_TIME_SLOW_MS;

    /** 防饿死的强制推进间隔。 */
    public static ForgeConfigSpec.IntValue SEARCH_MIN_PROGRESS_EVERY_TICKS;

    /** 单次搜索任务的最长时限。 */
    public static ForgeConfigSpec.IntValue SEARCH_MAX_TASK_SECONDS;

    /** 搜索冷却。 */
    public static ForgeConfigSpec.IntValue SEARCH_COOLDOWN_SECONDS;

    /** 占星仪借等级的最大距离。 */
    public static ForgeConfigSpec.IntValue SEARCH_ASTROLABE_RANGE;

    /** 每名玩家的已发现记录上限。 */
    public static ForgeConfigSpec.IntValue SEARCH_DISCOVERY_LIMIT;

    /** 已发现记录是否全服共享。 */
    public static ForgeConfigSpec.BooleanValue SEARCH_SHARED_DISCOVERIES;

    /** 是否显示 ETA。 */
    public static ForgeConfigSpec.BooleanValue SEARCH_SHOW_ETA;

    /** ETA 安全系数。 */
    public static ForgeConfigSpec.IntValue SEARCH_ETA_SAFETY_PERCENT;

    /** ETA 刷新间隔。 */
    public static ForgeConfigSpec.IntValue SEARCH_ETA_UPDATE_TICKS;

    /** 群系采样步长（格）。 */
    public static ForgeConfigSpec.IntValue SEARCH_BIOME_SAMPLING_INTERVAL;

    /** 同一片群系的最小间距（格）。 */
    public static ForgeConfigSpec.IntValue SEARCH_BIOME_MIN_SEPARATION;

    /** 「全高度」档的采样步长（格）。 */
    public static ForgeConfigSpec.IntValue SEARCH_BIOME_VERTICAL_STEP;

    /**
     * 用共享 Builder 定义占星仪结构搜索域的全部配置项；调用顺序即 toml 里的输出顺序。
     *
     * @param builder Config 的共享 Builder
     */
    public static void define(ForgeConfigSpec.Builder builder)
    {
        SEARCH_ENABLED = builder
            .comment("占星仪结构搜索总开关：关闭后右键占星仪不会打开搜索界面（服务端读取）")
            .define("search.enabled", DEFAULT_SEARCH_ENABLED);

        SEARCH_ALGORITHM_STRUCTURE = builder
            .comment("结构搜索使用的算法 ID（服务端读取，写 modid:path）：默认 starwardhearth:grid（内置网格算法）",
                    "改这里需要安装提供该算法的附属模组；注册表里查不到或该算法不支持结构时回退内置算法。只能在配置文件里改")
            .define("search.algorithm.structure", DEFAULT_SEARCH_ALGORITHM);

        SEARCH_ALGORITHM_BIOME = builder
            .comment("群系搜索使用的算法 ID（服务端读取，写 modid:path）：默认 starwardhearth:grid（内置网格算法）",
                    "改这里需要安装提供该算法的附属模组；注册表里查不到或该算法不支持群系时回退内置算法。只能在配置文件里改")
            .define("search.algorithm.biome", DEFAULT_SEARCH_ALGORITHM);

        SEARCH_ALGORITHM_STRUCTURE_CHOICES = builder
            .comment("下发给占星仪界面供玩家选择的结构算法 ID 列表（服务端读取，逗号分隔）",
                    "留空（默认）= 下发全部已注册且支持结构的算法（默认算法排第一）；非空时按列表顺序下发",
                    "未注册或不支持结构的项会被忽略；列表非空但全无效时退回默认算法",
                    "默认算法在列表里时排在第一位，不在列表里时客户端初始选列表第一项。只能在配置文件里改")
            .define("search.algorithm.structureChoices", DEFAULT_SEARCH_ALGORITHM_CHOICES);

        SEARCH_ALGORITHM_BIOME_CHOICES = builder
            .comment("下发给占星仪界面供玩家选择的群系算法 ID 列表（服务端读取，逗号分隔）",
                    "留空（默认）= 下发全部已注册且支持群系的算法（默认算法排第一）；非空时按列表顺序下发",
                    "未注册或不支持群系的项会被忽略；列表非空但全无效时退回默认算法",
                    "默认算法在列表里时排在第一位，不在列表里时客户端初始选列表第一项。只能在配置文件里改")
            .define("search.algorithm.biomeChoices", DEFAULT_SEARCH_ALGORITHM_CHOICES);

        SEARCH_RADIUS_LEVEL1 = builder
            .comment("1 级星引借给占星仪的搜索半径（格，服务端读取）；单位是格，不是区块")
            .defineInRange("search.radiusLevel1", DEFAULT_SEARCH_RADIUS_LEVEL1, 100, 1_000_000);

        SEARCH_RADIUS_LEVEL2 = builder
            .comment("2 级星引借给占星仪的搜索半径（格，服务端读取）")
            .defineInRange("search.radiusLevel2", DEFAULT_SEARCH_RADIUS_LEVEL2, 100, 1_000_000);

        SEARCH_RADIUS_LEVEL3 = builder
            .comment("3 级星引借给占星仪的搜索半径（格，服务端读取）")
            .defineInRange("search.radiusLevel3", DEFAULT_SEARCH_RADIUS_LEVEL3, 100, 1_000_000);

        SEARCH_SMALL_RADIUS_CHUNKS = builder
            .comment("把大范围拆成小圆逐个搜索时，每个小圆的半径（区块，服务端读取）。",
                    "越小单次越轻、圆心越多、总耗时越长；16 区块已小于多数结构集合的 spacing",
                    "（32 区块），一个圆内通常只有一个同结构实例")
            .defineInRange("search.smallRadiusChunks", DEFAULT_SEARCH_SMALL_RADIUS_CHUNKS, 8, 128);

        SEARCH_MAX_CALLS_PER_TICK = builder
            .comment("内置网格算法每 tick 最多处理多少个圆心（服务端读取，1~8）；单个圆心约 0.2~1 ms",
                    "核心不再用这个值限制其他算法；其他算法自己决定每 tick 调用次数（callCapPerTick）")
            .defineInRange("search.maxCallsPerTick", DEFAULT_SEARCH_MAX_CALLS_PER_TICK, 1, 8);

        SEARCH_TASK_BUDGET_MS = builder
            .comment("内置网格算法每 tick 的时间预算（毫秒，服务端读取，1~10）；超预算让出主线程",
                    "核心只把它作为建议的返回时间传给各算法，不强制截断；其他算法可以用自己的节奏")
            .defineInRange("search.taskBudgetMs", DEFAULT_SEARCH_TASK_BUDGET_MS, 1, 10);

        SEARCH_ADAPTIVE_TPS = builder
            .comment("内置网格算法是否按服务器 tick 耗时自适应降速（服务端读取）：服务器忙时少搜、闲时多搜",
                    "核心不再替所有算法执行自适应；其他算法需要的话自己读取服务器 tick 耗时")
            .define("search.adaptiveTps", DEFAULT_SEARCH_ADAPTIVE_TPS);

        SEARCH_SLOW_CALL_MS = builder
            .comment("内置网格算法的慢调用阈值（服务端读取，5~500）：单次定位 / 采样超过多少毫秒算“慢调用”。",
                    "慢调用会触发冷却，避免一次昂贵调用把整秒 tick 吃掉；",
                    "其他算法通过 SearchSession#slowCallPolicy() 自己提供策略，默认不启用这项核心熔断")
            .defineInRange("search.slowCallMs", DEFAULT_SEARCH_SLOW_CALL_MS, 5, 500);

        SEARCH_COOLDOWN_PER_SLOW_MS = builder
            .comment("内置网格算法：慢调用每多出多少毫秒耗时，就多跳过 1 tick（服务端读取，1~100）。",
                    "例如默认 10：单次 120 ms 的调用会跳过 12 tick，把慢调用摊开")
            .defineInRange("search.cooldownPerSlowMs", DEFAULT_SEARCH_COOLDOWN_PER_SLOW_MS, 1, 100);

        SEARCH_MAX_COOLDOWN_TICKS = builder
            .comment("内置网格算法：单次慢调用冷却最多跳过多少 tick（服务端读取，1~200）；避免一次超长调用把搜索按停太久")
            .defineInRange("search.maxCooldownTicks", DEFAULT_SEARCH_MAX_COOLDOWN_TICKS, 1, 200);

        SEARCH_DENSITY_SPACING_TIGHT = builder
            .comment("内置网格算法：结构间距不超过该值（区块）时，每 tick 只处理 1 个圆心（服务端读取，1~64）。",
                    "间距 1 的埋藏宝藏单次调用要查上千个候选区块，这是最重要的保护")
            .defineInRange("search.densitySpacingTight", DEFAULT_SEARCH_DENSITY_SPACING_TIGHT, 1, 64);

        SEARCH_DENSITY_SPACING_LOOSE = builder
            .comment("内置网格算法：结构间距不超过该值（区块）时，每 tick 最多处理 2 个圆心（服务端读取，1~64）")
            .defineInRange("search.densitySpacingLoose", DEFAULT_SEARCH_DENSITY_SPACING_LOOSE, 1, 64);

        SEARCH_TICK_TIME_FULL_MS = builder
            .comment("内置网格算法：服务器平均 tick 耗时（F3 的 MS）不高于该值（毫秒）时才满速搜索（服务端读取，1~100）")
            .defineInRange("search.tickTimeFullMs", DEFAULT_SEARCH_TICK_TIME_FULL_MS, 1, 100);

        SEARCH_TICK_TIME_SLOW_MS = builder
            .comment("内置网格算法：平均 tick 耗时不高于该值（毫秒）时降到每 tick 1 个圆心，更高则暂停（服务端读取，1~200）；",
                    "应当大于 tickTimeFullMs，配反了会自动按“满速阈值 + 1”处理")
            .defineInRange("search.tickTimeSlowMs", DEFAULT_SEARCH_TICK_TIME_SLOW_MS, 1, 200);

        SEARCH_MIN_PROGRESS_EVERY_TICKS = builder
            .comment("内置网格算法：服务器长期繁忙时，至少每隔多少 tick 强制推进一个圆心（服务端读取）",
                    "核心不再替所有算法做防饿死；其他算法自己决定进度保底")
            .defineInRange("search.minProgressEveryTicks", DEFAULT_SEARCH_MIN_PROGRESS_EVERY_TICKS, 10, 200);

        SEARCH_MAX_TASK_SECONDS = builder
            .comment("一次搜索任务最长允许运行多少秒（服务端读取）；超时取消并提示，避免无限占用")
            .defineInRange("search.maxTaskSeconds", DEFAULT_SEARCH_MAX_TASK_SECONDS, 60, 7200);

        SEARCH_COOLDOWN_SECONDS = builder
            .comment("两次搜索之间的冷却（秒，服务端读取，0 = 关闭）；默认关闭，靠单任务顶替防刷")
            .defineInRange("search.cooldownSeconds", DEFAULT_SEARCH_COOLDOWN_SECONDS, 0, 3600);

        SEARCH_ASTROLABE_RANGE = builder
            .comment("占星仪在多远范围内找已激活星引借等级（格，服务端读取）")
            .defineInRange("search.astrolabeRange", DEFAULT_SEARCH_ASTROLABE_RANGE, 4, 128);

        SEARCH_DISCOVERY_LIMIT = builder
            .comment("每名玩家最多保存多少条已发现结构记录（服务端读取）；超出后淘汰最旧的")
            .defineInRange("search.discoveryLimitPerPlayer", DEFAULT_SEARCH_DISCOVERY_LIMIT, 64, 4096);

        SEARCH_SHARED_DISCOVERIES = builder
            .comment("已发现结构记录是否全服共享（服务端读取）。",
                    "关闭（默认）= 每个人搜自己的；开启 = 先到先得，别人搜过的结构你也会跳过")
            .define("search.sharedDiscoveries", DEFAULT_SEARCH_SHARED_DISCOVERIES);

        SEARCH_SHOW_ETA = builder
            .comment("界面是否显示预计剩余时间（服务端计算后下发）")
            .define("search.showEta", DEFAULT_SEARCH_SHOW_ETA);

        SEARCH_ETA_SAFETY_PERCENT = builder
            .comment("ETA 安全系数（百分比，服务端读取）：把估算值乘上这个比例，宁可说长一点")
            .defineInRange("search.etaSafetyPercent", DEFAULT_SEARCH_ETA_SAFETY_PERCENT, 100, 200);

        SEARCH_ETA_UPDATE_TICKS = builder
            .comment("每隔多少 tick 下发一次进度 / ETA（服务端读取），避免逐 tick 发包")
            .defineInRange("search.etaUpdateTicks", DEFAULT_SEARCH_ETA_UPDATE_TICKS, 5, 100);

        SEARCH_BIOME_SAMPLING_INTERVAL = builder
            .comment("群系模式的采样步长（格，服务端读取，1~32）。",
                    "越小越精确、单次调用越贵：小圆 16 区块时，步长 16 格约 800 个采样点（1~3 ms），",
                    "步长 4 格会涨到十几毫秒。群系模式的“最近”指最近的采样点，误差即步长")
            .defineInRange("search.biomeSamplingInterval", DEFAULT_SEARCH_BIOME_SAMPLING_INTERVAL, 1, 32);

        SEARCH_BIOME_MIN_SEPARATION = builder
            .comment("“同一片群系”的最小间距（格，服务端读取，16~1024）。",
                    "群系是连续成片的：命中点与已记录的同一群系距离小于该值时视为同一片，",
                    "跳过这个圆心继续找新的。调大可避免在同一片群系里反复打转，",
                    "调小则更容易搜到同一片群系的另一处边缘")
            .defineInRange("search.biomeMinSeparation", DEFAULT_SEARCH_BIOME_MIN_SEPARATION, 16, 1024);

        SEARCH_BIOME_VERTICAL_STEP = builder
            .comment("群系「全高度」档的垂直采样步长（格，服务端读取，16~256）。",
                    "以海平面为锚点向上、向下按该步长铺满整个可建筑高度：",
                    "主世界 384 格高、步长 64 时约 7 层；步长越小覆盖越密、层数与耗时同比上升。",
                    "层数超过 12 时会自动加倍步长，成本有硬上限")
            .defineInRange("search.biomeVerticalStep", DEFAULT_SEARCH_BIOME_VERTICAL_STEP, 16, 256);
    }
}
