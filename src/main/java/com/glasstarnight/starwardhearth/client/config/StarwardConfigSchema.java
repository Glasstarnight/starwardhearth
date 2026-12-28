package com.glasstarnight.starwardhearth.client.config;

import com.glasstarnight.starwardhearth.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * 配置界面的内容清单（**唯一事实来源**）。
 *
 * <p>界面本身不认识任何具体配置项：标签页、栏目、顺序、取值范围、读写入口全部在这里声明。
 * 要在界面上加一个选项，只需在对应的 {@link ConfigGroup} 里加一行 {@link ConfigOption}，
 * 并在中英 lang 里补上 {@code config.starwardhearth.<路径>} 与同名 {@code .tooltip} 两条翻译。</p>
 *
 * <p><b>两层结构</b>：</p>
 * <ol>
 *     <li>最外层是两套完全独立的清单 {@link Side}：<b>服务端</b> 与 <b>客户端</b>。
 *         界面上是两个标签页，**同一屏永远只显示其中一侧**——这是“严格区分”的落点，
 *         玩家不可能把“只影响自己画面”的项误当成“服规”，也不会在服务端规则里翻到
 *         粒子数量。两侧各有一行说明，写明“改了到底谁生效”。</li>
 *     <li>每套清单里是一串 {@link ConfigGroup} 栏目：收起时只占一行标题，展开才显示内容；
 *         栏目可以再嵌子栏目（当前只有「占星仪 → 搜索性能参数」与
 *         「粒子效果 → 传送 / 流星粒子」两层）。</li>
 * </ol>
 *
 * <p><b>分组原则</b>：按**玩家在游戏里做的事**分，而不是按配置文件里的键前缀分——
 * 玩家想的是“我要改传送代价”“我要关掉流星粒子”，不会想“我要改 stargazing.teleport.*”。
 * 因此同一栏目里的配置项允许来自不同的键前缀（例如「星云滑行」里的两项都是
 * {@code guidingStar.*}，「引路星」里的也是），**归属只看“这属于哪个功能”**。</p>
 *
 * <p><b>谁读取**决定归属**</b>：服务端项（扣血、权限、搜索半径、流星规则）由服务端判定，
 * 多人游戏里以服务器那份文件为准；客户端项（长按时长、粒子、星视域、颜色）只影响本机，
 * 每人各配各的。**同一个数值若两端都会读**（如总开关 {@code stargazing.enabled}），
 * 放在服务端一侧并在说明里写明“客户端也会读它来停止长按”，避免两边出现两个入口。</p>
 *
 * <p><b>维度配色子屏</b>：维度数量随整合包变化，不能在主配置页平铺成几十行；这里只放一个
 * 「编辑」动作按钮，点开 {@link DimensionColorScreen} 再按模组分组查看 / 搜索 / 改色。</p>
 *
 * <p><b>星引激活维度子屏</b>：白名单 / 黑名单各占一行动作按钮，点开
 * {@link ActivationDimensionScreen} 按模组分组勾选；修改即时写进配置内存。</p>
 *
 * <p>取值范围必须与 {@code Config} 里 {@code defineInRange} 的上下限一致，否则滑条会把
 * 玩家送到非法值上（Forge 加载配置时会“correcting”回合法值，玩家会看到自己设的值被回滚）。</p>
 *
 * <p>单位翻译键统一用 {@code config.starwardhearth.unit.*}，文案形如 {@code %1$s 秒}，
 * 由 lang 文件决定“数字 + 单位”的排版，代码里不拼字符串。</p>
 */
public final class StarwardConfigSchema
{
    /** 单位：秒。 */
    private static final String UNIT_SECONDS = "config.starwardhearth.unit.seconds";

    /** 单位：像素。 */
    private static final String UNIT_PIXELS = "config.starwardhearth.unit.pixels";

    /** 单位：度。 */
    private static final String UNIT_DEGREES = "config.starwardhearth.unit.degrees";

    /** 单位：格（方块）。 */
    private static final String UNIT_BLOCKS = "config.starwardhearth.unit.blocks";

    /** 单位：层。 */
    private static final String UNIT_LAYERS = "config.starwardhearth.unit.layers";

    /** 单位：个（材料数量）。 */
    private static final String UNIT_ITEMS = "config.starwardhearth.unit.items";

    /** 单位：颗（粒子）。 */
    private static final String UNIT_PARTICLES = "config.starwardhearth.unit.particles";

    /** 单位：倍（亮度倍率）。 */
    private static final String UNIT_RATIO = "config.starwardhearth.unit.ratio";

    /** 单位：百分比。 */
    private static final String UNIT_PERCENT = "config.starwardhearth.unit.percent";

    /** 单位：tick（游戏刻）。 */
    private static final String UNIT_TICKS = "config.starwardhearth.unit.ticks";

    /** 单位：点生命（1 点 = 半颗心）。 */
    private static final String UNIT_HEALTH = "config.starwardhearth.unit.health";

    /** 单位：次（每分钟判定次数）。 */
    private static final String UNIT_TIMES = "config.starwardhearth.unit.times";

    /** 单位：格 / 刻（坠落速度这类“每游戏刻移动几格”的数值）。 */
    private static final String UNIT_BLOCKS_PER_TICK = "config.starwardhearth.unit.blocks_per_tick";

    /** 服务端一侧的标题颜色：偏冷的天青，和“规则 / 权威”的语义对上。 */
    private static final int SERVER_COLOR = 0x9FC7FF;

    /** 客户端一侧的标题颜色：暖黄，与模组的星光主题一致。 */
    private static final int CLIENT_COLOR = 0xFFE9A0;

    /**
     * 一套清单（服务端 / 客户端）：标签页标题 + 那一行说明 + 标题颜色 + 栏目列表。
     *
     * @param titleKey   标签页标题翻译键
     * @param hintKey    标题页下方那行灰色说明的翻译键（写清“改了谁生效”）
     * @param titleColor 栏目标题的颜色（ARGB 的 RGB 部分）
     * @param groups     栏目（按显示顺序）
     */
    public record Side(String titleKey, String hintKey, int titleColor, List<ConfigGroup> groups)
    {
    }

    /**
     * 全部清单。顺序即标签页顺序：**服务端在前、客户端在后**。
     *
     * <p>服务端一侧讲规则（传送 / 权限 / 流星 / 占星仪 / 引路星 / 星云滑行 / 星引领域），
     * 客户端一侧讲观感（观星手感 / 粒子 / 星视域 / 颜色）。</p>
     */
    private static final List<Side> SIDES = List.of(
            new Side("screen.starwardhearth.config.section.server",
                    "screen.starwardhearth.config.section.server.hint",
                    SERVER_COLOR,
                    buildServerGroups()),
            new Side("screen.starwardhearth.config.section.client",
                    "screen.starwardhearth.config.section.client.hint",
                    CLIENT_COLOR,
                    buildClientGroups()));

    /** 工具类，禁止实例化。 */
    private StarwardConfigSchema()
    {
    }

    /**
     * 取得全部清单（界面按此顺序画标签页）。
     *
     * @return 只读清单列表
     */
    public static List<Side> sides()
    {
        return SIDES;
    }

    /**
     * 构造「服务端」一侧的栏目。
     *
     * <p>顺序：星引激活 → 星引传送 → 引星失谐 → 观星镜 → 星引权限 → 流星 → 占星仪（含隐藏的性能子栏目）→ 引路星 → 星云滑行 → 星引领域。
     * 全部是服务端权威数值——多人游戏里服务器读它自己那份文件，客户端这份改了也不会改变规则。</p>
     *
     * @return 栏目列表
     */
    private static List<ConfigGroup> buildServerGroups()
    {
        return List.of(
                ConfigGroup.group("server.activation",
                        // 星引激活维度限制：只拦新的激活；维度名单收在子屏里，按模组分组勾选
                        ConfigOption.actionButton("activation.dimensionWhitelist",
                                () -> Component.translatable(
                                        "config.starwardhearth.activation.dimensionWhitelist.edit",
                                        Config.activationWhitelist().size()),
                                () -> Minecraft.getInstance().setScreen(new ActivationDimensionScreen(
                                        Minecraft.getInstance().screen,
                                        ActivationDimensionScreen.Mode.WHITELIST))),
                        ConfigOption.actionButton("activation.dimensionBlacklist",
                                () -> Component.translatable(
                                        "config.starwardhearth.activation.dimensionBlacklist.edit",
                                        Config.activationBlacklist().size()),
                                () -> Minecraft.getInstance().setScreen(new ActivationDimensionScreen(
                                        Minecraft.getInstance().screen,
                                        ActivationDimensionScreen.Mode.BLACKLIST)))),
                ConfigGroup.group("server.teleport",
                        // 总开关：服务端拒绝传送，客户端也会读它来停止推进长按
                        ConfigOption.toggle("stargazing.enabled",
                                () -> Config.stargazingEnabled, Config::setStargazingEnabled),
                        // 跨维度：服务端权威判定（传送链路已支持，默认开启）
                        ConfigOption.toggle("stargazing.teleport.crossDimensionEnabled",
                                () -> Config.teleportCrossDimensionEnabled,
                                Config::setTeleportCrossDimensionEnabled),
                        ConfigOption.toggle("stargazing.teleport.requireStandingOnCore",
                                () -> Config.teleportRequireStandingOnCore,
                                Config::setTeleportRequireStandingOnCore),
                        // 落点：星核正上方被挡住时向四周找安全落点的半径
                        ConfigOption.integer("stargazing.teleport.searchRadius", 1, 8, UNIT_BLOCKS,
                                () -> Config.teleportSearchRadius, Config::setTeleportSearchRadius),
                        // 音效：服务端播放，所以归在这一侧（客户端只能关自己的画面，关不了别人的耳朵）
                        ConfigOption.toggle("stargazing.teleport.soundEnabled",
                                () -> Config.teleportSoundEnabled, Config::setTeleportSoundEnabled)),
                ConfigGroup.group("server.dissonance",
                        // 引星失谐：只由“不规范的传送”（星核不露天 / 头顶三格被堵）触发
                        ConfigOption.toggle("stargazing.teleport.dissonanceEnabled",
                                () -> Config.teleportDissonanceEnabled,
                                Config::setTeleportDissonanceEnabled),
                        // 失谐余温：每次失谐等级 +1 并刷新时长；0 = 不给
                        ConfigOption.integer("stargazing.teleport.dissonanceAfterglowSeconds", 0, 3600,
                                UNIT_SECONDS,
                                () -> Config.teleportDissonanceAfterglowSeconds,
                                Config::setTeleportDissonanceAfterglowSeconds),
                        // 可选惩罚：重力絮乱，时长 0 = 不给；获得时随机一个最终重力倍率
                        ConfigOption.integer("stargazing.teleport.gravityDisorderSeconds", 0, 300, UNIT_SECONDS,
                                () -> Config.teleportGravityDisorderSeconds,
                                Config::setTeleportGravityDisorderSeconds),
                        // 随机幅度：每次获得时在 ±X% 之间均匀取一个倍率，0 = 恒定原版重力
                        ConfigOption.integer("stargazing.teleport.gravityDisorderRandomPercent", 0, 90,
                                UNIT_PERCENT,
                                () -> Config.teleportGravityDisorderRandomPercent,
                                Config::setTeleportGravityDisorderRandomPercent),
                        // 失谐余温基础扣血比例：实际按 当前生命 × 比例 × 余温等级 扣除（等级 0 不扣）
                        ConfigOption.decimal("stargazing.teleport.healthCostPercent", 0.0D, 100.0D, 1.0D,
                                UNIT_PERCENT,
                                () -> Config.teleportHealthCostPercent, Config::setTeleportHealthCostPercent),
                        ConfigOption.integer("stargazing.teleport.weaknessSeconds", 0, 120, UNIT_SECONDS,
                                () -> Config.teleportWeaknessSeconds, Config::setTeleportWeaknessSeconds),
                        ConfigOption.toggle("stargazing.teleport.costInCreative",
                                () -> Config.teleportCostInCreative, Config::setTeleportCostInCreative)),
                ConfigGroup.group("server.mirror",
                        // 观星镜：把一台星引装进背包的传送道具，与观星长按共用同一条传送骨架
                        ConfigOption.toggle("mirror.enabled",
                                () -> Config.mirrorEnabled, Config::setMirrorEnabled),
                        // 蓄力：按住右键多久才传送，0 = 点一下就传
                        ConfigOption.decimal("mirror.useSeconds", 0.0D, 5.0D, 0.1D, UNIT_SECONDS,
                                () -> Config.mirrorUseSeconds, Config::setMirrorUseSeconds),
                        ConfigOption.integer("mirror.maxCharge", 1, 64, UNIT_LAYERS,
                                () -> Config.mirrorMaxCharge, Config::setMirrorMaxCharge),
                        ConfigOption.integer("mirror.chargeCostPerUse", 0, 8, UNIT_LAYERS,
                                () -> Config.mirrorChargeCostPerUse, Config::setMirrorChargeCostPerUse),
                        // 充能材料本身（mirror.chargeItem）是字符串，只在配置文件里改；这里给每层的消耗个数
                        ConfigOption.integer("mirror.chargeItemCount", 1, 64, UNIT_ITEMS,
                                () -> Config.mirrorChargeItemCount, Config::setMirrorChargeItemCount),
                        ConfigOption.toggle("mirror.breakOnEmpty",
                                () -> Config.mirrorBreakOnEmpty, Config::setMirrorBreakOnEmpty),
                        ConfigOption.integer("mirror.cooldownSeconds", 0, 60, UNIT_SECONDS,
                                () -> Config.mirrorCooldownSeconds, Config::setMirrorCooldownSeconds),
                        ConfigOption.toggle("mirror.dissonanceEnabled",
                                () -> Config.mirrorDissonanceEnabled, Config::setMirrorDissonanceEnabled)),
                ConfigGroup.group("server.permission",
                        // 命名权：谁能改名、谁能切公有私有
                        ConfigOption.toggle("stargazing.renameOwnerOnly",
                                () -> Config.renameOwnerOnly, Config::setRenameOwnerOnly),
                        ConfigOption.toggle("stargazing.shareOwnerOnly",
                                () -> Config.shareOwnerOnly, Config::setShareOwnerOnly),
                        // 破坏权：生存模式下只有拥有者能拆（创造模式永远无视）
                        ConfigOption.toggle("stargazing.breakOwnerOnly",
                                () -> Config.breakOwnerOnly, Config::setBreakOwnerOnly)),
                ConfigGroup.group("server.meteor",
                        // 总开关与触发节奏
                        ConfigOption.toggle("meteor.enabled",
                                () -> Config.meteorEnabled, Config::setMeteorEnabled),
                        ConfigOption.integer("meteor.windowStartTicks", 0, 23999, UNIT_TICKS,
                                () -> Config.meteorWindowStartTicks, Config::setMeteorWindowStartTicks),
                        ConfigOption.integer("meteor.windowEndTicks", 1, 24000, UNIT_TICKS,
                                () -> Config.meteorWindowEndTicks, Config::setMeteorWindowEndTicks),
                        ConfigOption.integer("meteor.rollsPerMinute", 1, 10, UNIT_TIMES,
                                () -> Config.meteorRollsPerMinute, Config::setMeteorRollsPerMinute),
                        ConfigOption.decimal("meteor.chancePerRoll", 0.0D, 100.0D, 0.5D, UNIT_PERCENT,
                                () -> Config.meteorChancePerRoll, Config::setMeteorChancePerRoll),
                        // 全局最小间隔：0~120 秒（与 defineInRange 一致），滑条拖不准，改用输入框直接填写
                        ConfigOption.intField("meteor.cooldownSeconds", 0, 120,
                                () -> Config.meteorCooldownSeconds, Config::setMeteorCooldownSeconds),
                        // 落点与轨迹：散布半径 + 掠行距离 / 生成高度 / 下落角度
                        ConfigOption.integer("meteor.targetRadius", 8, 128, UNIT_BLOCKS,
                                () -> Config.meteorTargetRadius, Config::setMeteorTargetRadius),
                        ConfigOption.integer("meteor.glideDistance", 16, 128, UNIT_BLOCKS,
                                () -> Config.meteorGlideDistance, Config::setMeteorGlideDistance),
                        ConfigOption.integer("meteor.fallHeight", 24, 160, UNIT_BLOCKS,
                                () -> Config.meteorFallHeight, Config::setMeteorFallHeight),
                        ConfigOption.integer("meteor.approachAngleDeg", 0, 75, UNIT_DEGREES,
                                () -> Config.meteorApproachAngleDeg, Config::setMeteorApproachAngleDeg),
                        // 产物与伤害
                        ConfigOption.decimal("meteor.clusterChance", 0.0D, 100.0D, 1.0D, UNIT_PERCENT,
                                () -> Config.meteorClusterChance, Config::setMeteorClusterChance),
                        // 坠入流体时是否改掉星尘（默认关：直接消失，不结簇也不掉产物）
                        ConfigOption.toggle("meteor.dropDustInFluid",
                                () -> Config.meteorDropDustInFluid, Config::setMeteorDropDustInFluid),
                        // 落星簇时限：0 = 永不消失（默认 24000 刻 = 一个游戏日），只作用于流星新生成的簇
                        ConfigOption.intField("meteor.clusterLifetimeTicks", 0, 2_400_000,
                                () -> Config.meteorClusterLifetimeTicks,
                                Config::setMeteorClusterLifetimeTicks),
                        // 落星簇产物：星尘数量区间 + 星引之钥概率（钥匙只从流星这条链来）
                        ConfigOption.integer("meteor.clusterDustMin", 1, 64, UNIT_PARTICLES,
                                () -> Config.meteorClusterDustMin, Config::setMeteorClusterDustMin),
                        ConfigOption.integer("meteor.clusterDustMax", 1, 64, UNIT_PARTICLES,
                                () -> Config.meteorClusterDustMax, Config::setMeteorClusterDustMax),
                        ConfigOption.decimal("meteor.keyFromClusterChance", 0.0D, 100.0D, 1.0D,
                                UNIT_PERCENT,
                                () -> Config.meteorKeyFromClusterChance,
                                Config::setMeteorKeyFromClusterChance),
                        ConfigOption.decimal("meteor.keyFromImpactChance", 0.0D, 100.0D, 1.0D,
                                UNIT_PERCENT,
                                () -> Config.meteorKeyFromImpactChance,
                                Config::setMeteorKeyFromImpactChance),
                        ConfigOption.decimal("meteor.damage", 0.0D, 40.0D, 0.5D, UNIT_HEALTH,
                                () -> Config.meteorDamage, Config::setMeteorDamage),
                        ConfigOption.toggle("meteor.damageMobs",
                                () -> Config.meteorDamageMobs, Config::setMeteorDamageMobs),
                        // 地点清单：收拢在一个按钮里，点开子屏逐行编辑“维度=群系”
                        ConfigOption.actionButton("meteor.venues",
                                () -> Component.translatable("config.starwardhearth.meteor.venues.edit",
                                        Config.meteorVenueEntryList().size()),
                                () -> Minecraft.getInstance().setScreen(
                                        new MeteorVenuesScreen(Minecraft.getInstance().screen))),
                        // 流星雨：天象层的每夜概率、时长、雨强与落点聚簇
                        ConfigGroup.group("server.meteor.shower",
                                ConfigOption.toggle("meteor.shower.enabled",
                                        () -> Config.meteorShowerEnabled, Config::setMeteorShowerEnabled),
                                ConfigOption.decimal("meteor.shower.chancePerDay", 0.0D, 100.0D, 0.5D, UNIT_PERCENT,
                                        () -> Config.meteorShowerChancePerDay,
                                        Config::setMeteorShowerChancePerDay),
                                ConfigOption.integer("meteor.shower.durationSeconds", 10, 600, UNIT_SECONDS,
                                        () -> Config.meteorShowerDurationSeconds,
                                        Config::setMeteorShowerDurationSeconds),
                                ConfigOption.integer("meteor.shower.intensity", 1, 10, UNIT_PARTICLES,
                                        () -> Config.meteorShowerIntensity,
                                        Config::setMeteorShowerIntensity),
                                ConfigOption.integer("meteor.shower.radiantSpreadDeg", 0, 45, UNIT_DEGREES,
                                        () -> Config.meteorShowerRadiantSpreadDeg,
                                        Config::setMeteorShowerRadiantSpreadDeg),
                                ConfigOption.toggle("meteor.shower.replaceNormal",
                                        () -> Config.meteorShowerReplaceNormal,
                                        Config::setMeteorShowerReplaceNormal),
                                ConfigOption.integer("meteor.shower.clusterRadius", 0, 512, UNIT_BLOCKS,
                                        () -> Config.meteorShowerClusterRadius,
                                        Config::setMeteorShowerClusterRadius))),
                ConfigGroup.group("server.astrolabe",
                        // 总开关与三个等级各自的搜索半径
                        ConfigOption.toggle("search.enabled",
                                () -> Config.searchEnabled, Config::setSearchEnabled),
                        ConfigOption.intField("search.radiusLevel1", 100, 1_000_000,
                                () -> Config.searchRadiusLevel1, Config::setSearchRadiusLevel1),
                        ConfigOption.intField("search.radiusLevel2", 100, 1_000_000,
                                () -> Config.searchRadiusLevel2, Config::setSearchRadiusLevel2),
                        ConfigOption.intField("search.radiusLevel3", 100, 1_000_000,
                                () -> Config.searchRadiusLevel3, Config::setSearchRadiusLevel3),
                        // 使用门槛与记录：借等级距离、冷却、任务时限、每人记录条数、是否全服共享
                        ConfigOption.intField("search.astrolabeRange", 4, 128,
                                () -> Config.searchAstrolabeRange, Config::setSearchAstrolabeRange),
                        ConfigOption.intField("search.cooldownSeconds", 0, 3600,
                                () -> Config.searchCooldownSeconds, Config::setSearchCooldownSeconds),
                        ConfigOption.intField("search.maxTaskSeconds", 60, 7200,
                                () -> Config.searchMaxTaskSeconds, Config::setSearchMaxTaskSeconds),
                        ConfigOption.intField("search.discoveryLimitPerPlayer", 64, 4096,
                                () -> Config.searchDiscoveryLimitPerPlayer,
                                Config::setSearchDiscoveryLimitPerPlayer),
                        ConfigOption.toggle("search.sharedDiscoveries",
                                () -> Config.searchSharedDiscoveries, Config::setSearchSharedDiscoveries),
                        // 进度显示：预计时间与完成提示
                        ConfigOption.toggle("search.showEta",
                                () -> Config.searchShowEta, Config::setSearchShowEta),
                        ConfigOption.intField("search.etaSafetyPercent", 100, 200,
                                () -> Config.searchEtaSafetyPercent, Config::setSearchEtaSafetyPercent),
                        ConfigOption.intField("search.etaUpdateTicks", 5, 100,
                                () -> Config.searchEtaUpdateTicks, Config::setSearchEtaUpdateTicks),
                        // 性能子栏目：默认收起 + 展开即红字警告（改动直接影响服务器负载）
                        ConfigGroup.warningGroup("server.astrolabe.performance",
                                // 分组策略：小圆多大、群系怎么采样、去重粒度
                                ConfigOption.intField("search.smallRadiusChunks", 8, 128,
                                        () -> Config.searchSmallRadiusChunks,
                                        Config::setSearchSmallRadiusChunks),
                                ConfigOption.intField("search.biomeSamplingInterval", 1, 32,
                                        () -> Config.searchBiomeSamplingInterval,
                                        Config::setSearchBiomeSamplingInterval),
                                ConfigOption.intField("search.biomeMinSeparation", 16, 1024,
                                        () -> Config.searchBiomeMinSeparation,
                                        Config::setSearchBiomeMinSeparation),
                                ConfigOption.intField("search.biomeVerticalStep", 16, 256,
                                        () -> Config.searchBiomeVerticalStep,
                                        Config::setSearchBiomeVerticalStep),
                                // 每刻预算：跑多少、花多久
                                ConfigOption.intField("search.maxCallsPerTick", 1, 8,
                                        () -> Config.searchMaxCallsPerTick,
                                        Config::setSearchMaxCallsPerTick),
                                ConfigOption.intField("search.taskBudgetMs", 1, 10,
                                        () -> Config.searchTaskBudgetMs, Config::setSearchTaskBudgetMs),
                                ConfigOption.toggle("search.adaptiveTps",
                                        () -> Config.searchAdaptiveTps, Config::setSearchAdaptiveTps),
                                // 慢调用刹车与防饿死
                                ConfigOption.intField("search.slowCallMs", 5, 500,
                                        () -> Config.searchSlowCallMs, Config::setSearchSlowCallMs),
                                ConfigOption.intField("search.cooldownPerSlowMs", 1, 100,
                                        () -> Config.searchCooldownPerSlowMs,
                                        Config::setSearchCooldownPerSlowMs),
                                ConfigOption.intField("search.maxCooldownTicks", 1, 200,
                                        () -> Config.searchMaxCooldownTicks,
                                        Config::setSearchMaxCooldownTicks),
                                ConfigOption.intField("search.minProgressEveryTicks", 10, 200,
                                        () -> Config.searchMinProgressEveryTicks,
                                        Config::setSearchMinProgressEveryTicks),
                                // 高密度结构保护与 TPS 阈值
                                ConfigOption.intField("search.densitySpacingTight", 1, 64,
                                        () -> Config.searchDensitySpacingTight,
                                        Config::setSearchDensitySpacingTight),
                                ConfigOption.intField("search.densitySpacingLoose", 1, 64,
                                        () -> Config.searchDensitySpacingLoose,
                                        Config::setSearchDensitySpacingLoose),
                                ConfigOption.intField("search.tickTimeFullMs", 1, 100,
                                        () -> Config.searchTickTimeFullMs,
                                        Config::setSearchTickTimeFullMs),
                                ConfigOption.intField("search.tickTimeSlowMs", 1, 200,
                                        () -> Config.searchTickTimeSlowMs,
                                        Config::setSearchTickTimeSlowMs))),
                ConfigGroup.group("server.guiding",
                        // 引路星：占星仪把一条已发现坐标变成观星目标时的落点规则
                        ConfigOption.toggle("guidingStar.enabled",
                                () -> Config.guidingStarEnabled, Config::setGuidingStarEnabled),
                        ConfigOption.integer("guidingStar.skyHeight", 32, 320, UNIT_BLOCKS,
                                () -> Config.guidingSkyHeight, Config::setGuidingSkyHeight),
                        ConfigOption.integer("guidingStar.horizontalSpread", 0, 32, UNIT_BLOCKS,
                                () -> Config.guidingHorizontalSpread, Config::setGuidingHorizontalSpread),
                        ConfigOption.integer("guidingStar.groundScanRadius", 1, 16, UNIT_BLOCKS,
                                () -> Config.guidingGroundScanRadius,
                                Config::setGuidingGroundScanRadius)),
                ConfigGroup.group("server.nebula",
                        // 星云滑行：高空落点给的流星形态，时长与下坠速度都是服务端权威
                        ConfigOption.decimal("guidingStar.glideFallSpeed", 0.1D, 2.0D, 0.05D,
                                UNIT_BLOCKS_PER_TICK,
                                () -> Config.guidingGlideFallSpeed, Config::setGuidingGlideFallSpeed),
                        ConfigOption.integer("guidingStar.glideSeconds", 10, 600, UNIT_SECONDS,
                                () -> Config.guidingGlideSeconds, Config::setGuidingGlideSeconds)),
                ConfigGroup.group("server.domain",
                        // 星引领域：2 级及以上的星引撑起一块“温和区”，三条规则都是世界规则
                        ConfigOption.toggle("stargazing.domain.enabled",
                                () -> Config.domainEnabled, Config::setDomainEnabled),
                        // 门槛：等级由结构 JSON 定义，1 级默认没有领域
                        ConfigOption.intField("stargazing.domain.minLevel", 1, 3,
                                () -> Config.domainMinLevel, Config::setDomainMinLevel),
                        // 半径按等级取，0 = 该等级不产生领域；用输入框填数字（0~256 的滑条拖不准）
                        ConfigOption.intField("stargazing.domain.radiusLevel1", 0, 256,
                                () -> Config.domainRadiusLevel1, Config::setDomainRadiusLevel1),
                        ConfigOption.intField("stargazing.domain.radiusLevel2", 0, 256,
                                () -> Config.domainRadiusLevel2, Config::setDomainRadiusLevel2),
                        ConfigOption.intField("stargazing.domain.radiusLevel3", 0, 256,
                                () -> Config.domainRadiusLevel3, Config::setDomainRadiusLevel3),
                        // 垂直半高：领域是柱状，上下各覆盖这么多格；同样用输入框
                        ConfigOption.intField("stargazing.domain.verticalRadius", 1, 256,
                                () -> Config.domainVerticalRadius, Config::setDomainVerticalRadius),
                        // 三条规则各自独立开关
                        ConfigOption.toggle("stargazing.domain.fallDamageProtection",
                                () -> Config.domainFallDamageProtection,
                                Config::setDomainFallDamageProtection),
                        ConfigOption.toggle("stargazing.domain.spawnProtection",
                                () -> Config.domainSpawnProtection, Config::setDomainSpawnProtection),
                        ConfigOption.toggle("stargazing.domain.spawnMonstersOnly",
                                () -> Config.domainSpawnMonstersOnly,
                                Config::setDomainSpawnMonstersOnly),
                        ConfigOption.toggle("stargazing.domain.spawnBlockChunkGeneration",
                                () -> Config.domainSpawnBlockChunkGeneration,
                                Config::setDomainSpawnBlockChunkGeneration),
                        ConfigOption.toggle("stargazing.domain.spawnBlockSpawners",
                                () -> Config.domainSpawnBlockSpawners,
                                Config::setDomainSpawnBlockSpawners),
                        ConfigOption.toggle("stargazing.domain.explosionProtection",
                                () -> Config.domainExplosionProtection,
                                Config::setDomainExplosionProtection)),
                ConfigGroup.group("server.stability",
                        // 星引稳定度：领域内战斗会消耗，跌至下限关闭领域（默认关闭）
                        ConfigOption.toggle("stargazing.stability.enabled",
                                () -> Config.stabilityEnabled, Config::setStabilityEnabled),
                        ConfigOption.intField("stargazing.stability.initial", -10000, 10000,
                                () -> Config.stabilityInitial, Config::setStabilityInitial),
                        ConfigOption.intField("stargazing.stability.max", 0, 10000,
                                () -> Config.stabilityMax, Config::setStabilityMax),
                        ConfigOption.intField("stargazing.stability.min", -10000, 0,
                                () -> Config.stabilityMin, Config::setStabilityMin),
                        // 原始伤害 → 稳定值的换算倍率（每 1 点伤害扣多少稳定值）
                        // 倍率用输入框：跨度大，滑条拖不准
                        ConfigOption.decimalField("stargazing.stability.damageMultiplier", 0.0D, 100.0D,
                                () -> Config.stabilityDamageMultiplier,
                                Config::setStabilityDamageMultiplier),
                        // 演变方式：按钮直接写当前方式，不写抽象的开关
                        ConfigOption.toggle("stargazing.stability.usePercentRecovery",
                                () -> Config.stabilityUsePercentRecovery,
                                Config::setStabilityUsePercentRecovery,
                                "screen.starwardhearth.config.stability_percent",
                                "screen.starwardhearth.config.stability_fixed"),
                        ConfigOption.intField("stargazing.stability.fixedRecovery", 0, 10000,
                                () -> Config.stabilityFixedRecovery,
                                Config::setStabilityFixedRecovery),
                        ConfigOption.intField("stargazing.stability.percentRecovery", 1, 100,
                                () -> Config.stabilityPercentRecovery,
                                Config::setStabilityPercentRecovery),
                        ConfigOption.intField("stargazing.stability.firstRecoverySeconds", 0, 86400,
                                () -> Config.stabilityFirstRecoverySeconds,
                                Config::setStabilityFirstRecoverySeconds),
                        ConfigOption.intField("stargazing.stability.repeatRecoverySeconds", 1, 86400,
                                () -> Config.stabilityRepeatRecoverySeconds,
                                Config::setStabilityRepeatRecoverySeconds),
                        // 修复材料表：列表只在配置文件里存在，点按钮进子屏逐行编辑
                        ConfigOption.actionButton("stargazing.stability.repairMaterials",
                                () -> Component.translatable(
                                        "config.starwardhearth.stargazing.stability.repairMaterials.edit",
                                        Config.stabilityRepairMaterials.size()),
                                () -> Minecraft.getInstance().setScreen(
                                        new StabilityRepairMaterialsScreen(Minecraft.getInstance().screen)))),
                ConfigGroup.group("server.misc",
                        // 全局玩法：与星引领域、风味星核都无关
                        ConfigOption.toggle("stargazing.mineAirPenalty",
                                () -> Config.mineAirPenalty, Config::setMineAirPenalty)),
                // 星锚：常加载区块。默认收起 + 展开即红字警告——它是纯「服务器负载旋钮」
                // （每个强制加载区块都要完整 tick），不该被当成普通玩法开关随手调
                ConfigGroup.warningGroup("server.anchor",
                        // 这里只留服主总开关；每台星锚的加载范围 / 启停改为右键方块在游戏内设置
                        // （存在方块实体 NBT 里），不再走全局配置
                        ConfigOption.toggle("starAnchor.enabled",
                                () -> Config.anchorEnabled, Config::setAnchorEnabled)),
                ConfigGroup.group("server.flavor",
                        // 风味星核：风味本体由数据包 JSON 定义，这里只有总开关与种类上限
                        ConfigOption.toggle("flavor.enabled",
                                () -> Config.flavorEnabled, Config::setFlavorEnabled),
                        // 0 = 无上限；“复合风味化”就是这一项大于 1
                        ConfigOption.intField("flavor.maxKindsPerCore", 0, 32,
                                () -> Config.flavorMaxKindsPerCore,
                                Config::setFlavorMaxKindsPerCore),
                        // 默认关闭：保持“谁都能贴 / 取”的既有行为，想收紧时再打开
                        ConfigOption.toggle("flavor.ownerOnly",
                                () -> Config.flavorOwnerOnly, Config::setFlavorOwnerOnly)),
                ConfigGroup.group("server.guide",
                        // 引导：原版进度树 + 一次性提示，关掉后老玩家不会再看到任何引导消息
                        ConfigOption.toggle("guide.enabled",
                                () -> Config.guideEnabled, Config::setGuideEnabled),
                        // 手记：首次登录静默补发一本；关掉只是不自动发，合成与命令仍在
                        ConfigOption.toggle("guide.autoGiveBook",
                                () -> Config.guideAutoGiveBook, Config::setGuideAutoGiveBook)),
                ConfigGroup.group("server.preview",
                        // 建造预览：会话寿命。人在 32 格内时服务端每秒重算一次，等于自动续期；
                        // 走远 / 换维度才失效，所以这项不用配得太长
                        ConfigOption.integer("preview.durationSeconds", 30, 3600, UNIT_SECONDS,
                                () -> Config.previewDurationSeconds,
                                Config::setPreviewDurationSeconds)));
    }

    /**
     * 构造「客户端」一侧的栏目。
     *
     * <p>顺序：观星模式 → 粒子效果（传送 / 流星两个子栏目）→ 星视域 → 星星颜色。
     * 全部只影响本机画面与手感——多人游戏里每人各配各的，互不影响，也不改变任何规则。</p>
     *
     * @return 栏目列表
     */
    private static List<ConfigGroup> buildClientGroups()
    {
        return List.of(
                ConfigGroup.group("client.stargazing",
                        // 观星入口：抬头多少度（0 = 平视）右键就能进观星
                        ConfigOption.decimal("stargazing.entryPitchDeg", -90.0D, 0.0D, 1.0D,
                                UNIT_DEGREES,
                                () -> Config.stargazingEntryPitch,
                                Config::setStargazingEntryPitch),
                        // 长按与选星手感：按住多久、多大范围算命中、视角拉近（长按选星 / 单星维度右键放大）、选中后多暗
                        ConfigOption.decimal("stargazing.teleport.holdSeconds", 0.5D, 10.0D, 0.1D,
                                UNIT_SECONDS,
                                () -> Config.teleportHoldSeconds, Config::setTeleportHoldSeconds),
                        ConfigOption.integer("stargazing.teleport.aimRadiusPixels", 4, 200, UNIT_PIXELS,
                                () -> Config.teleportAimRadiusPixels,
                                Config::setTeleportAimRadiusPixels),
                        ConfigOption.decimal("stargazing.teleport.fovShrinkDegrees", 0.0D, 45.0D, 1.0D,
                                UNIT_DEGREES,
                                () -> Config.teleportFovShrinkDegrees,
                                Config::setTeleportFovShrinkDegrees),
                        // 单星维度右键放大：自己的幅度，和长按选星的视角拉近互不影响、可叠加
                        ConfigOption.decimal("stargazing.zoomFovShrinkDegrees", 0.0D, 45.0D, 1.0D,
                                UNIT_DEGREES,
                                () -> Config.zoomFovShrinkDegrees,
                                Config::setZoomFovShrinkDegrees),
                        ConfigOption.decimal("stargazing.teleport.starMinBrightness", 0.0D, 1.0D, 0.01D,
                                UNIT_RATIO,
                                () -> Config.teleportStarMinBrightness,
                                Config::setTeleportStarMinBrightness),
                        // Gnetum 兼容：默认请求它别缓存星引 HUD；玩家可允许缓存换取一点性能
                        ConfigOption.toggle("stargazing.allowGnetumHudCache",
                                () -> Config.allowGnetumHudCache, Config::setAllowGnetumHudCache)),
                ConfigGroup.group("client.preview",
                        // 建造预览：查看结构时的手感——线框是否穿墙、是否显示 ghost、多久换一种、多透明
                        ConfigOption.toggle("preview.ghostEnabled",
                                () -> Config.previewGhostEnabled, Config::setPreviewGhostEnabled),
                        ConfigOption.decimal("preview.ghostCycleSeconds", 0.25D, 5.0D, 0.25D,
                                UNIT_SECONDS,
                                () -> Config.previewGhostCycleSeconds,
                                Config::setPreviewGhostCycleSeconds),
                        ConfigOption.decimal("preview.ghostOpacity", 0.0D, 1.0D, 0.05D,
                                null,
                                () -> Config.previewGhostOpacity,
                                Config::setPreviewGhostOpacity),
                        // 线框穿墙：默认开启，埋在方块里的缺失格也会透出来
                        ConfigOption.toggle("preview.throughWalls",
                                () -> Config.previewThroughWalls, Config::setPreviewThroughWalls),
                        // 材料 HUD：线框给位置、HUD 给进度与材料清单
                        ConfigOption.toggle("preview.hudEnabled",
                                () -> Config.previewHudEnabled, Config::setPreviewHudEnabled),
                        // 材料太多时自己调：清单最多几行
                        ConfigOption.integer("preview.hudMaxRows", 2, 16, null,
                                () -> Config.previewHudMaxRows, Config::setPreviewHudMaxRows),
                        // 不想蹲下才看清单的人把它打开
                        ConfigOption.toggle("preview.hudDetailDefault",
                                () -> Config.previewHudDetailDefault, Config::setPreviewHudDetailDefault),
                        // 切换配方是否也要蹲下（看方块已经不要求钥匙了，切换仍要）
                        ConfigOption.toggle("preview.cycleNeedsSneak",
                                () -> Config.previewCycleNeedsSneak, Config::setPreviewCycleNeedsSneak)),
                ConfigGroup.group("client.flavor",
                        // 星核悬停框：只影响本机画面，与服务器的风味规则无关
                        ConfigOption.toggle("flavor.hudEnabled",
                                () -> Config.flavorHudEnabled, Config::setFlavorHudEnabled)),
                ConfigGroup.group("client.domain",
                        // 领域边界星尘：靠近星引领域边缘时的纯客户端视觉提示，
                        // 半径由服务端算好随星空同步下发（含风味倍率），这里只管开与关
                        ConfigOption.toggle("stargazing.domain.hintEnabled",
                                () -> Config.domainHintEnabled, Config::setDomainHintEnabled)),
                ConfigGroup.group("client.particles",
                        // 传送粒子：暖金色（沿用原版传送粒子动效），起点与落点分开计数
                        ConfigGroup.group("client.particles.teleport",
                                ConfigOption.toggle("stargazing.teleport.particlesEnabled",
                                        () -> Config.teleportParticlesEnabled,
                                        Config::setTeleportParticlesEnabled),
                                ConfigOption.integer("stargazing.teleport.departureParticleCount",
                                        0, 512, UNIT_PARTICLES,
                                        () -> Config.teleportDepartureParticleCount,
                                        Config::setTeleportDepartureParticleCount),
                                ConfigOption.integer("stargazing.teleport.arrivalParticleCount",
                                        0, 512, UNIT_PARTICLES,
                                        () -> Config.teleportArrivalParticleCount,
                                        Config::setTeleportArrivalParticleCount)),
                        // 流星粒子：飞行尾迹 + 落地迸发 + 流星形态（星云滑行）的金色尾迹
                        ConfigGroup.group("client.particles.meteor",
                                ConfigOption.toggle("meteor.trailParticlesEnabled",
                                        () -> Config.meteorTrailParticlesEnabled,
                                        Config::setMeteorTrailParticlesEnabled),
                                ConfigOption.integer("meteor.trailParticleCount", 0, 32, UNIT_PARTICLES,
                                        () -> Config.meteorTrailParticleCount,
                                        Config::setMeteorTrailParticleCount),
                                ConfigOption.integer("meteor.impactParticleCount", 0, 512, UNIT_PARTICLES,
                                        () -> Config.meteorImpactParticleCount,
                                        Config::setMeteorImpactParticleCount),
                                ConfigOption.toggle("guidingStar.trailParticlesEnabled",
                                        () -> Config.guidingTrailParticlesEnabled,
                                        Config::setGuidingTrailParticlesEnabled),
                                ConfigOption.integer("guidingStar.trailParticleCount", 0, 32,
                                        UNIT_PARTICLES,
                                        () -> Config.guidingTrailParticleCount,
                                        Config::setGuidingTrailParticleCount))),
                // 流星表现：拖在流星身后的那条渐隐光带（纯客户端视觉，与粒子无关）
                ConfigGroup.group("client.meteor",
                        ConfigOption.toggle("meteor.trailRibbonEnabled",
                                () -> Config.meteorTrailRibbonEnabled,
                                Config::setMeteorTrailRibbonEnabled)),
                ConfigGroup.group("client.viewfield",
                        // 星视域：天穹半径、分层、最高仰角、去重叠夹角、星点大小、星点版式
                        ConfigOption.decimal("starfield.radius", 20.0D, 512.0D, 1.0D, UNIT_BLOCKS,
                                () -> Config.starfieldRadius, Config::setStarfieldRadius),
                        ConfigOption.integer("starfield.layers", 2, 20, UNIT_LAYERS,
                                () -> Config.starfieldLayers, Config::setStarfieldLayers),
                        ConfigOption.decimal("starfield.maxElevationDeg", 10.0D, 89.0D, 1.0D,
                                UNIT_DEGREES,
                                () -> Config.starfieldMaxElevationDeg,
                                Config::setStarfieldMaxElevationDeg),
                        ConfigOption.decimal("starfield.minAngleDeg", 0.5D, 20.0D, 0.1D, UNIT_DEGREES,
                                () -> Config.starfieldMinAngleDeg, Config::setStarfieldMinAngleDeg),
                        ConfigOption.decimal("starfield.coreSize", 0.1D, 4.0D, 0.05D, UNIT_BLOCKS,
                                () -> Config.starfieldCoreSize, Config::setStarfieldCoreSize),
                        // 星点版式：方块星星（上一版）/ 精灵光斑。
                        // 按钮上直接写版式名而不是「开 / 关」——这两个状态对玩家是有名字的，
                        // 抽象的开 / 关得让人自己猜哪边是哪边。
                        ConfigOption.toggle("starfield.sprite",
                                () -> Config.starfieldSprite, Config::setStarfieldSprite,
                                "screen.starwardhearth.config.starfield_sprite",
                                "screen.starwardhearth.config.starfield_block"),
                        // 星维度模式：单星维度把所有维度合成一片星空，多星维度按维度分开、右键切换
                        ConfigOption.toggle("starfield.singleSky",
                                () -> Config.starfieldSingleSky, Config::setStarfieldSingleSky,
                                "screen.starwardhearth.config.starfield_single_sky",
                                "screen.starwardhearth.config.starfield_multi_sky")),
                ConfigGroup.group("client.transition",
                        // 观星过渡：进入 / 退出 / 切换星维度时的“东升西落”，全部客户端读取
                        ConfigOption.toggle("starfield.transition.enabled",
                                () -> Config.starfieldTransitionEnabled,
                                Config::setStarfieldTransitionEnabled),
                        ConfigOption.toggle("starfield.transition.ceremonial",
                                () -> Config.starfieldTransitionCeremonial,
                                Config::setStarfieldTransitionCeremonial),
                        ConfigOption.decimal("starfield.transition.enterSeconds", 0.0D, 5.0D, 0.1D,
                                UNIT_SECONDS,
                                () -> Config.starfieldEnterSeconds,
                                Config::setStarfieldEnterSeconds),
                        ConfigOption.decimal("starfield.transition.exitSeconds", 0.0D, 5.0D, 0.1D,
                                UNIT_SECONDS,
                                () -> Config.starfieldExitSeconds,
                                Config::setStarfieldExitSeconds),
                        ConfigOption.decimal("starfield.transition.switchSeconds", 0.0D, 5.0D, 0.1D,
                                UNIT_SECONDS,
                                () -> Config.starfieldSwitchSeconds,
                                Config::setStarfieldSwitchSeconds),
                        ConfigOption.decimal("starfield.transition.quickExitSeconds", 0.0D, 2.0D, 0.05D,
                                UNIT_SECONDS,
                                () -> Config.starfieldQuickExitSeconds,
                                Config::setStarfieldQuickExitSeconds),
                        ConfigOption.decimal("starfield.transition.sweepDegrees", 0.0D, 90.0D, 1.0D,
                                UNIT_DEGREES,
                                () -> Config.starfieldSweepDegrees,
                                Config::setStarfieldSweepDegrees),
                        ConfigOption.decimal("starfield.transition.poleTiltDeg", 0.0D, 89.0D, 1.0D,
                                UNIT_DEGREES,
                                () -> Config.starfieldPoleTiltDeg,
                                Config::setStarfieldPoleTiltDeg),
                        ConfigOption.decimal("starfield.transition.horizonFadeDeg", 0.5D, 15.0D, 0.5D,
                                UNIT_DEGREES,
                                () -> Config.starfieldHorizonFadeDeg,
                                Config::setStarfieldHorizonFadeDeg)),
                ConfigGroup.group("client.colors",
                        // 没单独配置的维度按模组自动取色（默认开）；关掉后全部用兜底色
                        ConfigOption.toggle("starfield.colors.autoByNamespace",
                                () -> Config.starColorAutoByNamespace,
                                Config::setStarColorAutoByNamespace,
                                "screen.starwardhearth.config.star_auto_by_mod",
                                "screen.starwardhearth.config.star_fallback_only"),
                        // 兜底色：只在自动取色关闭 / 算不出自动色时使用
                        ConfigOption.palette("starfield.colors.default",
                                () -> Config.starColorDefault, Config::setStarColorDefaultRgb),
                        // 维度配色：打开子屏逐个查看 / 修改 / 恢复自动（不再在主配置页平铺）
                        ConfigOption.actionButton("starfield.colors.dimensions",
                                () -> Component.translatable("screen.starwardhearth.config.dimensions_edit"),
                                () -> Minecraft.getInstance().setScreen(
                                        new DimensionColorScreen(Minecraft.getInstance().screen))),
                        // 引路星单独一色，与普通星星的维度配色区分开
                        ConfigOption.palette("guidingStar.color",
                                () -> Config.guidingColor, Config::setGuidingColorRgb)));
    }
}
