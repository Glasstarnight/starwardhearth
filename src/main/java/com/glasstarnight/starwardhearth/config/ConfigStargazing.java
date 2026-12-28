package com.glasstarnight.starwardhearth.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** 观星与传送域的默认常量与配置项定义。
 *
 * <p>由 {@code Config} 用共享 Builder 按 {@link #define} 的顺序装配，
 * 默认常量随域一起放在这里；运行时读取仍走 {@code Config} 的静态字段与 setter。</p>
 */
public final class ConfigStargazing
{
    private ConfigStargazing() {}

    /*
     * ======================== 观星与传送 ========================
     * 这些配置全部放在 COMMON 配置里：
     *  - 视觉参数（长按时长判定基准、拾取像素半径、视角缩小、星星最暗亮度、传送粒子开关与数量）
     *    由客户端读取，只影响本机画面；
     *  - 代价参数（引星失谐开关、重力絮乱时长、扣血比例、虚弱时长、落点搜索半径、创造模式是否付费）
     *    由服务端读取，是权威数值。
     * 单人游戏里两端读同一份文件；多人游戏里各读各自那份——视觉项因而天然“各看各的”，
     * 同一个服务器上的玩家可以配不同的粒子数量，互不影响。
     */

    /** 默认长按秒数：2 秒。 */
    public static final double DEFAULT_HOLD_SECONDS = 2.0D;

    /** 默认准星拾取半径（物理像素）：32。 */
    public static final int DEFAULT_AIM_RADIUS_PIXELS = 32;

    /** 默认视角缩小幅度（度）：15。 */
    public static final double DEFAULT_FOV_SHRINK_DEGREES = 15.0D;

    /** 默认单星维度右键放大的视角缩小幅度（度）：35。 */
    public static final double DEFAULT_ZOOM_FOV_SHRINK_DEGREES = 35.0D;

    /** 默认被选中星星的最暗亮度：0.08（接近消失）。 */
    public static final double DEFAULT_STAR_MIN_BRIGHTNESS = 0.08D;

    /**
     * 默认不允许 Gnetum 缓存星引的 HUD。
     *
     * <p>Gnetum 会把模组的 HUD 分 pass 缓存，星名这类每帧变化的内容会被压到约 20Hz，
     * 观星按住 Ctrl 时显得卡顿。默认让本模组渲染 HUD 时请求 Gnetum 不缓存它；
     * 想用一点性能换缓存的人可以打开这个开关，让 Gnetum 接管。</p>
     */
    public static final boolean DEFAULT_ALLOW_GNETUM_HUD_CACHE = false;

    /**
     * 默认观星入口的抬头阈值（度）：-1。
     *
     * <p>俯仰角 0 为平视、负值抬头；取「视线略高于地平线」，玩家站在星核上不必把准星
     * 抬到天顶就能进入观星。默认 -1 而不是 0，是为了避开平视时 0 附近的浮点抖动
     * （否则「平视右键」会时灵时不灵）；想彻底放宽到地平线可调到 0。</p>
     */
    public static final double DEFAULT_STARGAZING_ENTRY_PITCH_DEGREES = -1.0D;

    /**
     * 默认失谐余温基础扣血比例（当前生命的百分比）：10（10%）。
     *
     * <p>实际扣血 = 当前生命 × 本比例 × 当前失谐余温等级；没有余温（等级 0）时不扣。
     * 默认 10 表示第一次失谐（升到 I 级）不扣血，第二次（当前 I 级）扣 10%、
     * 第三次（当前 II 级）扣 20%，依此类推；改成 0 则只累积等级、不扣血。</p>
     */
    public static final double DEFAULT_HEALTH_COST_PERCENT = 10.0D;

    /** 默认虚弱时长（秒）：0（引星失谐默认只给「失谐余温」与进度「与星同眠」）。 */
    public static final int DEFAULT_WEAKNESS_SECONDS = 0;

    /** 默认开启引星失谐：只有“不规范的传送”才会触发。 */
    public static final boolean DEFAULT_DISSONANCE_ENABLED = true;

    /**
     * 默认「失谐余温」持续秒数：300（5 分钟）。
     *
     * <p>每次不规范传送都会把等级 +1 并刷新到这个时长；0 表示不给余温、也不累计等级。</p>
     */
    public static final int DEFAULT_DISSONANCE_AFTERGLOW_SECONDS = 300;

    /**
     * 默认「重力絮乱」持续秒数：0（默认关闭）。
     *
     * <p>引星失谐默认给「失谐余温」与进度「与星同眠」；重力絮乱是需要服主在配置里把
     * 时长调到大于 0 才会出现的可选惩罚。</p>
     */
    public static final int DEFAULT_GRAVITY_DISORDER_SECONDS = 0;

    /**
     * 默认「重力絮乱」的重力随机幅度（百分比）：50。
     *
     * <p>每次获得该效果时在 {@code 1 - 50% ~ 1 + 50%}（即 0.5~1.5 倍）之间均匀随机，
     * 0 表示效果期间重力保持原版不变、只剩图标与计时。</p>
     */
    public static final int DEFAULT_GRAVITY_DISORDER_RANDOM_PERCENT = 50;

    /** 默认落点搜索半径（格）：3。 */
    public static final int DEFAULT_SEARCH_RADIUS = 3;

    /** 默认落点粒子数量（末影人瞬移的原版量级）：128。 */
    public static final int DEFAULT_ARRIVAL_PARTICLE_COUNT = 128;

    /** 默认起点粒子数量（传送者已经离开，只给旁观者一个“化光而去”的交代，故减半）：64。 */
    public static final int DEFAULT_DEPARTURE_PARTICLE_COUNT = 64;

    /** 粒子数量的上限：再高只会白烧带宽与帧率，不会更好看。 */
    public static final int MAX_PARTICLE_COUNT = 512;

    /** 默认开启观星传送（“恢复默认”与 define 共用同一个常量，避免两处默认值走偏）。 */
    public static final boolean DEFAULT_STARGAZING_ENABLED = true;

    /** 默认创造 / 旁观模式不支付代价。 */
    public static final boolean DEFAULT_COST_IN_CREATIVE = false;

    /** 默认要求玩家仍站在星核上才能传送。 */
    public static final boolean DEFAULT_REQUIRE_STANDING_ON_CORE = true;

    /** 默认**允许**跨维度传送：观星界面已可切换星维度，选中的星星属于哪个世界就送到哪个世界。 */
    public static final boolean DEFAULT_CROSS_DIMENSION_ENABLED = true;

    /** 传送时发现目标星核已不在：是否自动为这名玩家把该星标为忽略（默认开）。 */
    public static final boolean DEFAULT_AUTO_IGNORE_MISSING = true;

    /** 默认播放传送音效。 */
    public static final boolean DEFAULT_SOUND_ENABLED = true;

    /** 默认生成传送粒子。 */
    public static final boolean DEFAULT_PARTICLES_ENABLED = true;

    /** 默认显示建造预览的半透明 ghost 方块（客户端渲染，只影响自己的画面）。 */
    public static final boolean DEFAULT_PREVIEW_GHOST_ENABLED = true;

    /** 默认候选方块每秒轮换一次（1 秒 = 20 tick）。 */
    public static final double DEFAULT_PREVIEW_GHOST_CYCLE_SECONDS = 1.0D;

    /**
     * 默认 ghost 方块不透明度 0.6。
     *
     * <p>0.35 太透明、方块材质几乎看不清，玩家反馈“有点太透明了”后调高：0.6 能看清材质与轮廓，
     * 线框仍能从方块底下透出来；仍然保留 0~1 的滑条，嫌挡住线框可以往回调。</p>
     */
    public static final double DEFAULT_PREVIEW_GHOST_OPACITY = 0.6D;

    /**
     * 默认开启：建造预览的金色线框穿墙显示（客户端渲染，只影响自己的画面）。
     *
     * <p>线框关闭深度测试后绘制：埋在方块 / 地形里的缺失格也会透出来，玩家不用先挖开
     * 就能看清整份蓝图。关掉则恢复真实的遮挡关系（与旧版一致）。</p>
     */
    public static final boolean DEFAULT_PREVIEW_THROUGH_WALLS = true;

    /**
     * 默认显示建造预览的**材料 HUD**（客户端渲染，只影响自己的画面）。
     *
     * <p>线框只回答「还差哪些位置」，材料 HUD 回答「还差几格、每种要几个、背包里有多少」
     * ——标签件（例如 {@code #minecraft:slabs}）的候选只采样 8 个、每秒轮换一种，
     * 光看线框记不住总量。默认开，嫌挡视线可以在配置界面关掉。</p>
     */
    public static final boolean DEFAULT_PREVIEW_HUD_ENABLED = true;

    /** 材料清单默认最多 6 行（多出来的折叠成「…还有 N 种（M 格）」）。 */
    public static final int DEFAULT_PREVIEW_HUD_MAX_ROWS = 6;

    /**
     * 默认站立时只显示结论、蹲下才展开材料清单。
     *
     * <p>与星核悬停框（站立看净结果、蹲下看逐条明细）同一套交互语言：常驻的应该是
     * 「进度」，材料清单是采购时才要的信息。嫌蹲下麻烦的人可以在配置里打开这项。</p>
     */
    public static final boolean DEFAULT_PREVIEW_HUD_DETAIL_DEFAULT = false;

    /**
     * 默认预览会话存活 180 秒（3 分钟）。
     *
     * <p>原来是 60 秒，搭 3 级祭坛这种几十件的结构会中途过期、要重新蹲下右键。现在服务端
     * 每秒给还在 32 格内的会话重算一次，等于「人在旁边就一直续期」，只有走远 / 换维度才失效。</p>
     */
    public static final int DEFAULT_PREVIEW_DURATION_SECONDS = 180;

    /** 默认切换配方仍要求蹲下（与打开预览的手势一致）。 */
    public static final boolean DEFAULT_PREVIEW_CYCLE_NEEDS_SNEAK = true;

    /** 总开关：关闭后长按星星不再触发传送，但仍可正常观星。 */
    public static ForgeConfigSpec.BooleanValue STARGAZING_ENABLED;

    /**
     * 观星入口的抬头阈值（度）。
     *
     * <p>站在已激活星核上、`pitch <= 该值` 时右键即可进入观星（0 = 平视、负值抬头，
     * 所以 0 表示「不低于地平线」）。客户端用它判断入口，服务端用它校验「首次观星」
     * 进度——多人游戏里两端各读各自那份配置，即使不一致也只影响进度是否当场补上，
     * 不影响能否进入观星。</p>
     */
    public static ForgeConfigSpec.DoubleValue STARGAZING_ENTRY_PITCH_DEGREES;

    /** 长按触发传送所需秒数。 */
    public static ForgeConfigSpec.DoubleValue TELEPORT_HOLD_SECONDS;

    /** 准星到星点的屏幕像素容差。 */
    public static ForgeConfigSpec.IntValue TELEPORT_AIM_RADIUS_PIXELS;

    /** 长按期间视角缩小的幅度。 */
    public static ForgeConfigSpec.DoubleValue TELEPORT_FOV_SHRINK_DEGREES;

    /** 单星维度下按住右键放大时的视角缩小幅度。 */
    public static ForgeConfigSpec.DoubleValue ZOOM_FOV_SHRINK_DEGREES;

    /** 被选中星星在长按结束时的亮度。 */
    public static ForgeConfigSpec.DoubleValue TELEPORT_STAR_MIN_BRIGHTNESS;

    /**
     * 是否允许 Gnetum 缓存星引的 HUD（客户端读取）。
     *
     * <p>false（默认）：渲染星引 HUD 时请求 Gnetum 不缓存本模组，星名与游戏同帧刷新；
     * true：不请求，由 Gnetum 的 HUD 帧率 / 分帧规则决定刷新率（可能省一点性能，星名可能变卡）。</p>
     */
    public static ForgeConfigSpec.BooleanValue STARGAZING_ALLOW_GNETUM_HUD_CACHE;

    /** 建造预览的半透明 ghost 方块总开关（客户端读取）。 */
    public static ForgeConfigSpec.BooleanValue PREVIEW_GHOST_ENABLED;

    /** ghost 方块的候选轮换间隔（秒）。 */
    public static ForgeConfigSpec.DoubleValue PREVIEW_GHOST_CYCLE_SECONDS;

    /** ghost 方块的透明度。 */
    public static ForgeConfigSpec.DoubleValue PREVIEW_GHOST_OPACITY;

    /** 建造预览线框是否穿墙显示（客户端读取）。 */
    public static ForgeConfigSpec.BooleanValue PREVIEW_THROUGH_WALLS;

    /** 建造预览的材料 HUD 总开关（客户端读取）。 */
    public static ForgeConfigSpec.BooleanValue PREVIEW_HUD_ENABLED;

    /** 材料清单最多显示几行（客户端读取）。 */
    public static ForgeConfigSpec.IntValue PREVIEW_HUD_MAX_ROWS;

    /** 站立时是否也展开材料清单（客户端读取）。 */
    public static ForgeConfigSpec.BooleanValue PREVIEW_HUD_DETAIL_DEFAULT;

    /** 预览会话存活秒数（服务端读取）。 */
    public static ForgeConfigSpec.IntValue PREVIEW_DURATION_SECONDS;

    /** 滚轮切换配方是否要求蹲下（客户端读取）。 */
    public static ForgeConfigSpec.BooleanValue PREVIEW_CYCLE_NEEDS_SNEAK;

    /**
     * 引星失谐总开关。
     *
     * <p>引星失谐是**“不规范的传送”的惩罚**，不是传送的固定代价：只有出发点或目标的
     * 星核被判定为「不露天」或「头顶三格被堵」时才会触发；正常传送一分代价都不付。
     * 关闭后不规范传送也不再触发（不给失谐余温 / 重力絮乱 / 扣血 / 虚弱，也不给进度）。</p>
     */
    public static ForgeConfigSpec.BooleanValue TELEPORT_DISSONANCE_ENABLED;

    /** 「失谐余温」的持续秒数（每次失谐刷新；0 = 不给）。 */
    public static ForgeConfigSpec.IntValue TELEPORT_DISSONANCE_AFTERGLOW_SECONDS;

    /** 引星失谐时获得的「重力絮乱」持续秒数。 */
    public static ForgeConfigSpec.IntValue TELEPORT_GRAVITY_DISORDER_SECONDS;

    /**
     * 「重力絮乱」每次获得时随机到的重力倍率幅度（±X%）。
     *
     * <p>实际倍率在 {@code [1 - X%, 1 + X%]} 上均匀随机，例如默认 50 得到 0.5~1.5 倍。
     * 与持续时间一样由服务端决定、只下发倍率本身，客户端不需要读这项配置。</p>
     */
    public static ForgeConfigSpec.IntValue TELEPORT_GRAVITY_DISORDER_RANDOM_PERCENT;

    /** 失谐余温基础扣血比例（每次失谐按「当前生命 × 比例 × 余温等级」扣除）。 */
    public static ForgeConfigSpec.DoubleValue TELEPORT_HEALTH_COST_PERCENT;

    /** 引星失谐的可选虚弱时长。 */
    public static ForgeConfigSpec.IntValue TELEPORT_WEAKNESS_SECONDS;

    /** 星核被挡住时向四周搜索落点的半径。 */
    public static ForgeConfigSpec.IntValue TELEPORT_SEARCH_RADIUS;

    /** 创造 / 旁观模式是否也支付引星失谐的扣血与虚弱。 */
    public static ForgeConfigSpec.BooleanValue TELEPORT_COST_IN_CREATIVE;

    /** 是否要求玩家仍站在已激活星核上才允许传送。 */
    public static ForgeConfigSpec.BooleanValue TELEPORT_REQUIRE_STANDING_ON_CORE;

    /** 是否允许跨维度传送。 */
    public static ForgeConfigSpec.BooleanValue TELEPORT_CROSS_DIMENSION_ENABLED;

    /** 传送时目标星核已不在：是否自动为该玩家忽略那颗星。 */
    public static ForgeConfigSpec.BooleanValue TELEPORT_AUTO_IGNORE_MISSING;

    /** 是否播放传送音效。 */
    public static ForgeConfigSpec.BooleanValue TELEPORT_SOUND_ENABLED;

    /** 是否生成传送粒子（客户端读取：每个玩家自己决定看不看）。 */
    public static ForgeConfigSpec.BooleanValue TELEPORT_PARTICLES_ENABLED;

    /** 落点粒子数量（客户端读取）。 */
    public static ForgeConfigSpec.IntValue TELEPORT_ARRIVAL_PARTICLE_COUNT;

    /** 起点粒子数量（客户端读取）。 */
    public static ForgeConfigSpec.IntValue TELEPORT_DEPARTURE_PARTICLE_COUNT;

    /**
     * 用共享 Builder 定义观星与传送域的全部配置项；调用顺序即 toml 里的输出顺序。
     *
     * @param builder Config 的共享 Builder
     */
    public static void define(ForgeConfigSpec.Builder builder)
    {
        STARGAZING_ENABLED = builder
            .comment("观星传送总开关：关闭后无法长按选中星星传送，观星渲染不受影响")
            .define("stargazing.enabled", DEFAULT_STARGAZING_ENABLED);

        STARGAZING_ENTRY_PITCH_DEGREES = builder
            .comment("站在已激活星核上，抬头超过这个角度（度，0 = 平视、负值抬头）右键即进入观星；"
                    + "客户端读取，服务端用它校验「首次观星」进度（服务器用自己的值）")
            .defineInRange("stargazing.entryPitchDeg", DEFAULT_STARGAZING_ENTRY_PITCH_DEGREES,
                    -90.0D, 0.0D);

        TELEPORT_HOLD_SECONDS = builder
            .comment("长按左键选中星星直到触发传送所需的秒数（客户端读取）")
            .defineInRange("stargazing.teleport.holdSeconds", DEFAULT_HOLD_SECONDS, 0.5D, 10.0D);

        TELEPORT_AIM_RADIUS_PIXELS = builder
            .comment("准星与星点在屏幕上的最大像素距离，越大越容易选中（客户端读取，按物理像素计算）")
            .defineInRange("stargazing.teleport.aimRadiusPixels", DEFAULT_AIM_RADIUS_PIXELS, 4, 200);

        TELEPORT_FOV_SHRINK_DEGREES = builder
            .comment("长按选星期间视角（FOV）缩小的度数，0 表示关闭该效果"
                    + "（客户端读取，效果不满意可随时归零）")
            .defineInRange("stargazing.teleport.fovShrinkDegrees", DEFAULT_FOV_SHRINK_DEGREES, 0.0D, 45.0D);

        ZOOM_FOV_SHRINK_DEGREES = builder
            .comment("单星维度下按住右键放大时视角（FOV）缩小的度数，默认 35，0 表示关闭该效果；"
                    + "与长按选星的视角拉近距离叠加（客户端读取）")
            .defineInRange("stargazing.zoomFovShrinkDegrees", DEFAULT_ZOOM_FOV_SHRINK_DEGREES, 0.0D, 45.0D);

        TELEPORT_STAR_MIN_BRIGHTNESS = builder
            .comment("长按进度拉满时被选中星星的亮度倍率，0 表示完全消失，1 表示不变暗（客户端读取）")
            .defineInRange("stargazing.teleport.starMinBrightness", DEFAULT_STAR_MIN_BRIGHTNESS, 0.0D, 1.0D);

        STARGAZING_ALLOW_GNETUM_HUD_CACHE = builder
            .comment("是否允许 Gnetum（HUD 分帧优化模组）缓存星引的 HUD（客户端读取）。",
                    "默认 false：星引在渲染 HUD 时请求 Gnetum 不缓存本模组，星名与游戏同帧刷新。",
                    "打开后不再请求，由 Gnetum 的 HUD 帧率 / 分帧规则决定刷新率（可能省一点性能，但星名可能变卡）。",
                    "没装 Gnetum 时无效；Gnetum 里手动把元素设成 ON / OFF 时以 Gnetum 为准")
            .define("stargazing.allowGnetumHudCache", DEFAULT_ALLOW_GNETUM_HUD_CACHE);

        PREVIEW_GHOST_ENABLED = builder
            .comment("建造预览：准星对准缺失线框时，是否在该格内显示半透明 ghost 方块（不要求手持星引之钥；客户端读取）")
            .define("preview.ghostEnabled", DEFAULT_PREVIEW_GHOST_ENABLED);

        PREVIEW_GHOST_CYCLE_SECONDS = builder
            .comment("建造预览：一格有多个候选方块时，每隔多少秒轮换显示一种（客户端读取）")
            .defineInRange("preview.ghostCycleSeconds", DEFAULT_PREVIEW_GHOST_CYCLE_SECONDS, 0.25D, 5.0D);

        PREVIEW_GHOST_OPACITY = builder
            .comment("建造预览：半透明 ghost 方块的不透明度（0 = 完全透明看不见，1 = 不透明；客户端读取）")
            .defineInRange("preview.ghostOpacity", DEFAULT_PREVIEW_GHOST_OPACITY, 0.0D, 1.0D);

        PREVIEW_THROUGH_WALLS = builder
            .comment("建造预览：金色线框是否穿墙显示（开启后埋在方块 / 地形里的缺失格也能看到；客户端读取）")
            .define("preview.throughWalls", DEFAULT_PREVIEW_THROUGH_WALLS);

        PREVIEW_HUD_ENABLED = builder
            .comment("建造预览：预览打开时是否在屏幕右侧显示「进度 + 还差几格 + 材料清单」的小面板（客户端读取）")
            .define("preview.hudEnabled", DEFAULT_PREVIEW_HUD_ENABLED);

        PREVIEW_HUD_MAX_ROWS = builder
            .comment("建造预览：材料清单最多显示几行，多出来的折叠成「…还有 N 种（M 格）」（客户端读取）")
            .defineInRange("preview.hudMaxRows", DEFAULT_PREVIEW_HUD_MAX_ROWS, 2, 16);

        PREVIEW_HUD_DETAIL_DEFAULT = builder
            .comment("建造预览：站立时也展开材料清单（默认关闭 = 站立只看结论，蹲下才展开；客户端读取）")
            .define("preview.hudDetailDefault", DEFAULT_PREVIEW_HUD_DETAIL_DEFAULT);

        PREVIEW_DURATION_SECONDS = builder
            .comment("建造预览：一次预览的存活秒数（服务端读取；人在星核 32 格内时会被每秒重算自动续期）")
            .defineInRange("preview.durationSeconds", DEFAULT_PREVIEW_DURATION_SECONDS, 30, 3600);

        PREVIEW_CYCLE_NEEDS_SNEAK = builder
            .comment("建造预览：滚轮切换配方是否要求蹲下（关掉后，预览打开时手持星引之钥直接滚轮就能切；客户端读取）")
            .define("preview.cycleNeedsSneak", DEFAULT_PREVIEW_CYCLE_NEEDS_SNEAK);

        TELEPORT_DISSONANCE_ENABLED = builder
            .comment("引星失谐总开关（服务端读取）。引星失谐只由「不规范的传送」触发：",
                    "出发 / 目标星核不是露天状态（正上方一路到世界顶部不能有完整不透光方块，玻璃、树叶不算遮挡），",
                    "或者星核正上方三格内有任何方块（站人的空间被占）。",
                    "正常传送不扣血也不给任何效果；关闭本项后不规范传送同样不惩罚")
            .define("stargazing.teleport.dissonanceEnabled", DEFAULT_DISSONANCE_ENABLED);

        TELEPORT_DISSONANCE_AFTERGLOW_SECONDS = builder
            .comment("引星失谐后获得「失谐余温」的持续秒数（服务端读取，默认 300 = 5 分钟，0 = 不给）：",
                    "每次失谐都会把余温等级 +1 并刷新到这个时长；等级（不封顶）决定下一次失谐",
                    "按「基础扣血比例 × 等级」扣多少；到期后等级大于 I 时逐级退去并重新计时")
            .defineInRange("stargazing.teleport.dissonanceAfterglowSeconds",
                    DEFAULT_DISSONANCE_AFTERGLOW_SECONDS, 0, 3600);

        TELEPORT_GRAVITY_DISORDER_SECONDS = builder
            .comment("引星失谐时获得「重力絮乱」的持续秒数（服务端读取，0 表示不给，默认 0 = 关闭）")
            .defineInRange("stargazing.teleport.gravityDisorderSeconds",
                    DEFAULT_GRAVITY_DISORDER_SECONDS, 0, 300);

        TELEPORT_GRAVITY_DISORDER_RANDOM_PERCENT = builder
            .comment("「重力絮乱」每次获得时随机到的最终重力幅度（服务端读取，0~90，默认 50）：",
                    "实际倍率在 1 - X% 到 1 + X% 之间均匀随机，例如 50 表示 0.5~1.5 倍；",
                    "0 表示效果期间重力保持原版不变（只剩图标与计时）")
            .defineInRange("stargazing.teleport.gravityDisorderRandomPercent",
                    DEFAULT_GRAVITY_DISORDER_RANDOM_PERCENT, 0, 90);

        TELEPORT_HEALTH_COST_PERCENT = builder
            .comment("失谐余温**基础**扣血比例（服务端读取，默认 10 = 10%）：",
                    "每次不规范传送按「当前生命值 × 本比例 × 当前失谐余温等级」扣除；",
                    "没有余温（等级 0）时不扣；改成 0 则只累积等级、不扣血。",
                    "等级不封顶，等级 × 比例达到 100% 会扣光当前生命")
            .defineInRange("stargazing.teleport.healthCostPercent", DEFAULT_HEALTH_COST_PERCENT, 0.0D, 100.0D);

        TELEPORT_WEAKNESS_SECONDS = builder
            .comment("引星失谐**可选**的虚弱秒数（服务端读取，默认 0 = 不给）：",
                    "只有「不规范的传送」触发引星失谐时才会获得")
            .defineInRange("stargazing.teleport.weaknessSeconds", DEFAULT_WEAKNESS_SECONDS, 0, 120);

        TELEPORT_SEARCH_RADIUS = builder
            .comment("星核正上方被方块阻挡时，向四周搜索安全落点的最大半径（格，服务端读取）")
            .defineInRange("stargazing.teleport.searchRadius", DEFAULT_SEARCH_RADIUS, 1, 8);

        TELEPORT_COST_IN_CREATIVE = builder
            .comment("创造模式与旁观模式是否同样承受失谐余温的扣血与虚弱（默认 false，创造模式免费体验）。",
                    "「失谐余温」等级、「重力絮乱」与进度「与星同眠」不受本开关影响，创造模式也会获得")
            .define("stargazing.teleport.costInCreative", DEFAULT_COST_IN_CREATIVE);

        TELEPORT_REQUIRE_STANDING_ON_CORE = builder
            .comment("是否要求玩家仍站在已激活的星核上才允许传送（关闭后服务端只校验目标星引是否有效）")
            .define("stargazing.teleport.requireStandingOnCore", DEFAULT_REQUIRE_STANDING_ON_CORE);

        TELEPORT_CROSS_DIMENSION_ENABLED = builder
            .comment("是否允许传送到其它维度的星引（服务端读取）。默认开启：单星维度下会一并显示其它维度的星星，"
                    + "多星维度下观星时可以用右键切换星维度；选中的星星属于哪个世界就送到哪个世界。"
                    + "关闭后跨维度的目标一律被拒绝，单星维度也不再显示其它维度的星星")
            .define("stargazing.teleport.crossDimensionEnabled", DEFAULT_CROSS_DIMENSION_ENABLED);

        TELEPORT_AUTO_IGNORE_MISSING = builder
            .comment("传送时如果发现目标星核已经不在了，是否自动把这颗星在该玩家的星空里标为灰显"
                    + "（只影响这名玩家自己，不删除全局记录；恢复走 /starwardhearth ignore list）。默认开启")
            .define("stargazing.teleport.autoIgnoreMissing", DEFAULT_AUTO_IGNORE_MISSING);

        TELEPORT_SOUND_ENABLED = builder
            .comment("传送成功时是否播放传送音效")
            .define("stargazing.teleport.soundEnabled", DEFAULT_SOUND_ENABLED);

        TELEPORT_PARTICLES_ENABLED = builder
            .comment("传送时是否在起点与落点生成暖金色粒子（客户端读取：关掉只影响你自己看到的画面，别人照常）")
            .define("stargazing.teleport.particlesEnabled", DEFAULT_PARTICLES_ENABLED);

        TELEPORT_ARRIVAL_PARTICLE_COUNT = builder
            .comment("传送落点生成多少颗暖金色粒子（客户端读取，0 表示落点不生成；原版末影人瞬移约 128 颗）")
            .defineInRange("stargazing.teleport.arrivalParticleCount",
                    DEFAULT_ARRIVAL_PARTICLE_COUNT, 0, MAX_PARTICLE_COUNT);

        TELEPORT_DEPARTURE_PARTICLE_COUNT = builder
            .comment("传送起点生成多少颗暖金色粒子（客户端读取，0 表示起点不生成；只给留在原地的人看，默认是落点的一半）")
            .defineInRange("stargazing.teleport.departureParticleCount",
                    DEFAULT_DEPARTURE_PARTICLE_COUNT, 0, MAX_PARTICLE_COUNT);
    }
}
