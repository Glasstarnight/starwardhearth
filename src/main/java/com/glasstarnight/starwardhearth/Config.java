package com.glasstarnight.starwardhearth;

import com.glasstarnight.starwardhearth.config.ConfigIO;
import com.glasstarnight.starwardhearth.config.ConfigQueries;
import com.glasstarnight.starwardhearth.config.ConfigActivation;
import com.glasstarnight.starwardhearth.config.ConfigAnchor;
import com.glasstarnight.starwardhearth.config.ConfigDomain;
import com.glasstarnight.starwardhearth.config.ConfigFlavor;
import com.glasstarnight.starwardhearth.config.ConfigGuide;
import com.glasstarnight.starwardhearth.config.ConfigGuidingStar;
import com.glasstarnight.starwardhearth.config.ConfigMeteor;
import com.glasstarnight.starwardhearth.config.ConfigMirror;
import com.glasstarnight.starwardhearth.config.ConfigOwnership;
import com.glasstarnight.starwardhearth.config.ConfigSearch;
import com.glasstarnight.starwardhearth.config.ConfigStability;
import com.glasstarnight.starwardhearth.config.ConfigStarColor;
import com.glasstarnight.starwardhearth.config.ConfigStarfield;
import com.glasstarnight.starwardhearth.config.ConfigStargazing;
import com.glasstarnight.starwardhearth.meteor.MeteorRule;
import com.glasstarnight.starwardhearth.star.StabilityRepairRules;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import static com.glasstarnight.starwardhearth.config.ConfigStargazing.*;
import static com.glasstarnight.starwardhearth.config.ConfigActivation.*;
import static com.glasstarnight.starwardhearth.config.ConfigMirror.*;
import static com.glasstarnight.starwardhearth.config.ConfigOwnership.*;
import static com.glasstarnight.starwardhearth.config.ConfigDomain.*;
import static com.glasstarnight.starwardhearth.config.ConfigFlavor.*;
import static com.glasstarnight.starwardhearth.config.ConfigStarfield.*;
import static com.glasstarnight.starwardhearth.config.ConfigStarColor.*;
import static com.glasstarnight.starwardhearth.config.ConfigMeteor.*;
import static com.glasstarnight.starwardhearth.config.ConfigSearch.*;
import static com.glasstarnight.starwardhearth.config.ConfigStability.*;
import static com.glasstarnight.starwardhearth.config.ConfigGuidingStar.*;
import static com.glasstarnight.starwardhearth.config.ConfigGuide.*;
import static com.glasstarnight.starwardhearth.config.ConfigAnchor.*;

/**
 * 模组配置（COMMON）。
 *
 * <p>spec 定义与默认常量已按域拆到 {@code config/Config*.java}（每个域一个类，
 * 用本类的共享 Builder 装配）；本类保留共享 Builder、{@link #onLoad} 加载同步、
 * 运行时静态字段与 setter 写入口。加配置项时改对应域类 + 本类的静态字段 / onLoad / setter，
 * {@code check_invariants} 的 1.10 自检会扫域类里的 spec 字段。</p>
 *
 * <p>MDK 模板自带的示例项（{@code logDirtBlock} / {@code magicNumber} / {@code magicNumberIntroduction}
 * / {@code items}）已全部移除：它们在游戏内的配置界面里会显示英文说明，且对模组毫无作用。</p>
 *
 * <p>每一项都带中文注释，会作为 {@code config/starwardhearth-common.toml} 里的说明文字
 * （手工改文件时看得懂）。游戏内界面走的是 lang 文件里的 {@code config.starwardhearth.*}
 * 键位，两边文案要保持一致：改注释时顺手改一遍中英 lang。</p>
 *
 * <p><b>星星颜色的配置</b>：{@code starfield.colors.default}、开关
 * {@code starfield.colors.autoByNamespace} 与列表项 {@code starfield.colors.dimensions}
 * （每条形如 {@code 维度ID=RRGGBB}）。没单独配置的维度默认按模组命名空间自动取色
 * （同一个模组同色，玩家不打开界面也有颜色）；关掉开关后这些维度统一用兜底色。
 * 界面会把自定义色显示成 {@code #RRGGBB}，两边操作的是同一份数据。</p>
 *
 * <p><b>维度颜色只有一张显式表</b>：以前的“下界 / 末地 / 其它”三个独立配置项已经合并进
 * {@code starfield.colors.dimensions}。显式表里没有的维度优先按模组命名空间自动取色，
 * 自动取色关闭时才走 {@code starfield.colors.default}。配置界面从「维度配色」子屏进入，
 * 可按模组查看 / 修改 / 恢复自动；想直接写配置也可以加一行 {@code 维度ID=RRGGBB}。</p>
 *
 * <p><b>写入入口</b>：本模组自带的配置界面（{@code client/config/StarwardConfigScreen}）不直接
 * 持有 spec，而是统一调用本类的 {@code setXxx(...)}：每个 setter 都会“写 spec（内存）+ 同步
 * 静态字段”，静态字段才是各系统实际读取的值。落盘由 {@link #saveToDisk()} 统一负责
 * （界面关闭时调用一次，避免拖动滑条时反复写盘）。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public class Config
{
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    /**
     * 一种可选的颜色预设。
     *
     * @param name 英文短名，用于拼翻译键 {@code config.starwardhearth.color.<name>}
     * @param rgb  0xRRGGBB
     */
    public record StarColorPreset(String name, int rgb)
    {
    }

    /**
     * 配置界面里可直接点选的颜色预设（红橙黄绿青蓝紫 + 白）。
     *
     * <p>顺序即按钮的循环顺序；各维度的默认颜色也从这份表里取，保证“界面显示的颜色名”
     * 与“实际画出来的颜色”永远是同一个值，不会出现默认值改了、按钮却显示自定义色
     * 的情况。</p>
     *
     * <p>白色放在最后：引路星的默认色就是它，点一下按钮会回到第一个预设（红）。</p>
     */
    public static final List<StarColorPreset> STAR_COLOR_PRESETS = List.of(
            new StarColorPreset("red", 0xFF4A4A),
            new StarColorPreset("orange", 0xFF9A3C),
            new StarColorPreset("yellow", 0xFFDB38),
            new StarColorPreset("green", 0x55FF8A),
            new StarColorPreset("cyan", 0x4CE0E0),
            new StarColorPreset("blue", 0x5A8CFF),
            new StarColorPreset("purple", 0xB77BFF),
            new StarColorPreset("white", 0xFFFFFF));

    /**
     * 按名字取预设颜色。
     *
     * @param name 预设短名（如 {@code red}）
     * @return 0xRRGGBB
     * @throws IllegalStateException 预设表里没有这个名字（改预设表时漏写会导致启动即报错，好过静默画错色）
     */
    public static int presetRgb(String name)
    {
        for (StarColorPreset preset : STAR_COLOR_PRESETS)
        {
            if (preset.name().equals(name))
            {
                return preset.rgb();
            }
        }
        throw new IllegalStateException("星星颜色预设缺失：" + name);
    }

    /**
     * 颜色配置的校验器：必须是可解析的 6 位十六进制。
     *
     * <p>写在 spec 里而不是只在读取时兜底，是为了让拼错的值在加载阶段就被
     * Forge 纠正回默认值并留下一条日志，而不是悄悄画出一片黑星星。</p>
     */
    public static final Predicate<Object> COLOR_VALIDATOR =
            value -> value instanceof String text && ConfigQueries.tryParseColor(text) != null;

    /**
     * 默认的「流星坠落地点」条目：主世界任意群系。
     *
     * <p>每条形如 {@code 维度ID=群系ID1,群系ID2}；群系写成 {@code *}（或留空）表示该维度
     * 全群系都可以。某维度不在这张表里时，该维度永远不触发流星。</p>
     *
     * <p>{@code config/ConfigQueries} 也用它做派生表的初始值。</p>
     */
    public static final List<String> DEFAULT_METEOR_VENUES = List.of("minecraft:overworld=*");

    /*
     * 各域的 spec 定义在 config/Config*.java；这里按固定顺序装配到共享 Builder，
     * 顺序即 toml 里的输出顺序。必须放在共享成员（STAR_COLOR_PRESETS / COLOR_VALIDATOR /
     * DEFAULT_METEOR_VENUES）之后、SPEC 构建之前——
     * 域的默认常量会引用本类的 STAR_COLOR_PRESETS / COLOR_VALIDATOR 等共享成员。
     */
    static
    {
        ConfigStargazing.define(BUILDER);
        ConfigActivation.define(BUILDER);
        ConfigMirror.define(BUILDER);
        ConfigOwnership.define(BUILDER);
        ConfigDomain.define(BUILDER);
        ConfigStability.define(BUILDER);
        ConfigFlavor.define(BUILDER);
        ConfigStarfield.define(BUILDER);
        ConfigStarColor.define(BUILDER);
        ConfigMeteor.define(BUILDER);
        ConfigSearch.define(BUILDER);
        ConfigGuidingStar.define(BUILDER);
        ConfigGuide.define(BUILDER);
        ConfigAnchor.define(BUILDER);
    }

    static final ForgeConfigSpec SPEC = BUILDER.build();

    /** 观星传送总开关（配置未加载时保持默认值）。 */
    public static boolean stargazingEnabled = true;

    /** 观星入口的抬头阈值（度）：`getXRot() <= 它` 即可进入观星（0 = 平视、负值抬头）。 */
    public static double stargazingEntryPitch = DEFAULT_STARGAZING_ENTRY_PITCH_DEGREES;

    /** 长按触发传送所需秒数。 */
    public static double teleportHoldSeconds = DEFAULT_HOLD_SECONDS;

    /** 准星拾取半径（物理像素）。 */
    public static int teleportAimRadiusPixels = DEFAULT_AIM_RADIUS_PIXELS;

    /** 长按期间 FOV 缩小幅度（度）。 */
    public static double teleportFovShrinkDegrees = DEFAULT_FOV_SHRINK_DEGREES;

    /** 单星维度下按住右键放大时的 FOV 缩小幅度（度）。 */
    public static double zoomFovShrinkDegrees = DEFAULT_ZOOM_FOV_SHRINK_DEGREES;

    /** 被选中星星的最暗亮度倍率。 */
    public static double teleportStarMinBrightness = DEFAULT_STAR_MIN_BRIGHTNESS;

    /** 是否允许 Gnetum 缓存星引 HUD（默认 false = 请求 Gnetum 不缓存本模组 HUD）。 */
    public static boolean allowGnetumHudCache = DEFAULT_ALLOW_GNETUM_HUD_CACHE;

    /** 建造预览的半透明 ghost 方块总开关（客户端读取）。 */
    public static boolean previewGhostEnabled = DEFAULT_PREVIEW_GHOST_ENABLED;

    /** ghost 方块候选的轮换间隔（秒）。 */
    public static double previewGhostCycleSeconds = DEFAULT_PREVIEW_GHOST_CYCLE_SECONDS;

    /** ghost 方块的透明度（0~1）。 */
    public static double previewGhostOpacity = DEFAULT_PREVIEW_GHOST_OPACITY;

    /** 建造预览的金色线框是否穿墙显示（客户端读取）。 */
    public static boolean previewThroughWalls = DEFAULT_PREVIEW_THROUGH_WALLS;

    /** 建造预览的材料 HUD 是否显示（客户端读取）。 */
    public static boolean previewHudEnabled = DEFAULT_PREVIEW_HUD_ENABLED;

    /** 材料清单最多显示几行（客户端读取）。 */
    public static int previewHudMaxRows = DEFAULT_PREVIEW_HUD_MAX_ROWS;

    /** 站立时是否也展开材料清单（客户端读取）。 */
    public static boolean previewHudDetailDefault = DEFAULT_PREVIEW_HUD_DETAIL_DEFAULT;

    /** 预览会话存活秒数（服务端读取）。 */
    public static int previewDurationSeconds = DEFAULT_PREVIEW_DURATION_SECONDS;

    /** 滚轮切换配方是否要求蹲下（客户端读取）。 */
    public static boolean previewCycleNeedsSneak = DEFAULT_PREVIEW_CYCLE_NEEDS_SNEAK;

    /** 引星失谐总开关（服务端读取）：只对“不规范的传送”生效。 */
    public static boolean teleportDissonanceEnabled = DEFAULT_DISSONANCE_ENABLED;

    /** 「失谐余温」的持续秒数（每次失谐刷新；0 = 不给）。 */
    public static int teleportDissonanceAfterglowSeconds = DEFAULT_DISSONANCE_AFTERGLOW_SECONDS;

    /** 引星失谐时「重力絮乱」的持续秒数（0 = 不给）。 */
    public static int teleportGravityDisorderSeconds = DEFAULT_GRAVITY_DISORDER_SECONDS;

    /** 「重力絮乱」每次获得时的重力随机幅度（百分比，0 = 恒定原版重力）。 */
    public static int teleportGravityDisorderRandomPercent = DEFAULT_GRAVITY_DISORDER_RANDOM_PERCENT;

    /** 失谐余温基础扣血比例（实际按 当前生命 × 比例 × 余温等级 扣除，默认 10 = 10%）。 */
    public static double teleportHealthCostPercent = DEFAULT_HEALTH_COST_PERCENT;

    /** 引星失谐的可选虚弱秒数（默认 0 = 不给）。 */
    public static int teleportWeaknessSeconds = DEFAULT_WEAKNESS_SECONDS;

    /** 落点搜索半径（格）。 */
    public static int teleportSearchRadius = DEFAULT_SEARCH_RADIUS;

    /** 创造 / 旁观模式是否也支付引星失谐的扣血与虚弱。 */
    public static boolean teleportCostInCreative;

    /** 是否要求仍站在已激活星核上。 */
    public static boolean teleportRequireStandingOnCore = true;

    /** 是否允许跨维度传送（默认开启；单星维度据此决定是否显示其它维度的星星）。 */
    public static boolean teleportCrossDimensionEnabled = DEFAULT_CROSS_DIMENSION_ENABLED;

    /** 传送时目标星核已不在：是否自动为这名玩家忽略那颗星（服务端读取）。 */
    public static boolean teleportAutoIgnoreMissing = DEFAULT_AUTO_IGNORE_MISSING;

    /** 是否播放传送音效。 */
    public static boolean teleportSoundEnabled = true;

    /** 是否在传送前后生成暖金色粒子（客户端读取）。 */
    public static boolean teleportParticlesEnabled = true;

    /** 落点粒子数量（客户端读取，0 表示落点不生成）。 */
    public static int teleportArrivalParticleCount = DEFAULT_ARRIVAL_PARTICLE_COUNT;

    /** 起点粒子数量（客户端读取，0 表示起点不生成）。 */
    public static int teleportDepartureParticleCount = DEFAULT_DEPARTURE_PARTICLE_COUNT;

    /** 观星镜总开关（服务端读取）。 */
    public static boolean mirrorEnabled = DEFAULT_MIRROR_ENABLED;

    /** 观星镜的充能上限（层）。 */
    public static int mirrorMaxCharge = DEFAULT_MIRROR_MAX_CHARGE;

    /** 用镜子传送一次消耗的充能层数（0 = 不消耗）。 */
    public static int mirrorChargeCostPerUse = DEFAULT_MIRROR_CHARGE_COST;

    /** 充能耗尽后是否销毁镜子。 */
    public static boolean mirrorBreakOnEmpty = DEFAULT_MIRROR_BREAK_ON_EMPTY;

    /** 充能材料的物品注册 ID（字符串，由配方在匹配时解析）。 */
    public static String mirrorChargeItem = DEFAULT_MIRROR_CHARGE_ITEM;

    /** 每补 1 层充能消耗几个材料。 */
    public static int mirrorChargeItemCount = DEFAULT_MIRROR_CHARGE_ITEM_COUNT;

    /** 镜子传送成功后的冷却秒数。 */
    public static int mirrorCooldownSeconds = DEFAULT_MIRROR_COOLDOWN_SECONDS;

    /** 蓄力秒数（0 = 点一下就传）。 */
    public static double mirrorUseSeconds = DEFAULT_MIRROR_USE_SECONDS;

    /** 用镜子传送时是否参与引星失谐判定。 */
    public static boolean mirrorDissonanceEnabled = DEFAULT_MIRROR_DISSONANCE_ENABLED;

    /** 是否仅所有者能给星引改名（服务端读取）。 */
    public static boolean renameOwnerOnly = DEFAULT_RENAME_OWNER_ONLY;

    /** 是否仅所有者能切换星引的公有 / 私有（服务端读取）。 */
    public static boolean shareOwnerOnly = DEFAULT_SHARE_OWNER_ONLY;

    /** 是否仅拥有者能在生存模式下破坏星核（服务端读取；创造模式无视）。默认关闭。 */
    public static boolean breakOwnerOnly;

    /** 星引领域总开关（服务端读取）。 */
    public static boolean domainEnabled = DEFAULT_DOMAIN_ENABLED;

    /** 产生星引领域的最低等级（服务端读取）。 */
    public static int domainMinLevel = DEFAULT_DOMAIN_MIN_LEVEL;

    /** 1 级星引的领域水平半径（格，0 = 不产生领域）。 */
    public static int domainRadiusLevel1 = DEFAULT_DOMAIN_RADIUS_LEVEL1;

    /** 2 级星引的领域水平半径（格，0 = 不产生领域）。 */
    public static int domainRadiusLevel2 = DEFAULT_DOMAIN_RADIUS_LEVEL2;

    /** 3 级星引的领域水平半径（格，0 = 不产生领域）。 */
    public static int domainRadiusLevel3 = DEFAULT_DOMAIN_RADIUS_LEVEL3;

    /** 领域垂直半高（格）。 */
    public static int domainVerticalRadius = DEFAULT_DOMAIN_VERTICAL_RADIUS;

    /** 星引领域边界提示总开关（客户端读取）。 */
    public static boolean domainHintEnabled = DEFAULT_DOMAIN_HINT_ENABLED;

    /** 领域内玩家是否免坠落伤害。 */
    public static boolean domainFallDamageProtection = DEFAULT_DOMAIN_FALL_DAMAGE_PROTECTION;

    /** 是否抑制领域内的刷怪。 */
    public static boolean domainSpawnProtection = DEFAULT_DOMAIN_SPAWN_PROTECTION;

    /** 是否只抑制敌对生物。 */
    public static boolean domainSpawnMonstersOnly = DEFAULT_DOMAIN_SPAWN_MONSTERS_ONLY;

    /** 是否连区块生成时的刷怪一起抑制。 */
    public static boolean domainSpawnBlockChunkGeneration = DEFAULT_DOMAIN_SPAWN_BLOCK_CHUNK_GENERATION;

    /** 是否连刷怪笼一起抑制。 */
    public static boolean domainSpawnBlockSpawners = DEFAULT_DOMAIN_SPAWN_BLOCK_SPAWNERS;

    /** 领域内方块是否不被爆炸破坏。 */
    public static boolean domainExplosionProtection = DEFAULT_DOMAIN_EXPLOSION_PROTECTION;

    /** 星引稳定度总开关（服务端读取，默认关闭）。 */
    public static boolean stabilityEnabled = DEFAULT_STABILITY_ENABLED;

    /** 星引激活时的初始稳定值。 */
    public static int stabilityInitial = DEFAULT_STABILITY_INITIAL;

    /** 稳定值上限。 */
    public static int stabilityMax = DEFAULT_STABILITY_MAX;

    /** 稳定值下限。 */
    public static int stabilityMin = DEFAULT_STABILITY_MIN;

    /** 每 1 点原始伤害扣除的稳定值。 */
    public static double stabilityDamageMultiplier = DEFAULT_STABILITY_DAMAGE_MULTIPLIER;

    /** 自然变化是否按当前值的百分比（否则按固定值）。 */
    public static boolean stabilityUsePercentRecovery = DEFAULT_STABILITY_USE_PERCENT_RECOVERY;

    /** 固定值方式的单次变化量。 */
    public static int stabilityFixedRecovery = DEFAULT_STABILITY_FIXED_RECOVERY;

    /** 百分比方式的单次变化百分比。 */
    public static int stabilityPercentRecovery = DEFAULT_STABILITY_PERCENT_RECOVERY;

    /** 初次自然变化前的等待秒数。 */
    public static int stabilityFirstRecoverySeconds = DEFAULT_STABILITY_FIRST_RECOVERY_SECONDS;

    /** 第一次自然变化后的间隔秒数。 */
    public static int stabilityRepeatRecoverySeconds = DEFAULT_STABILITY_REPEAT_RECOVERY_SECONDS;

    /** 修复材料列表（物品 / 标签 ID = 单次修复量）。 */
    public static List<String> stabilityRepairMaterials = DEFAULT_STABILITY_REPAIR_MATERIALS;

    /** 空中挖掘是否不受惩罚（全局，与领域无关）。 */
    public static boolean mineAirPenalty = DEFAULT_MINE_AIR_PENALTY;

    /** 风味系统总开关（服务端读取）。 */
    public static boolean flavorEnabled = DEFAULT_FLAVOR_ENABLED;

    /** 单台星核的风味种类上限（0 = 无上限）。 */
    public static int flavorMaxKindsPerCore = DEFAULT_FLAVOR_MAX_KINDS;

    /** 星核悬停框开关（客户端读取）。 */
    public static boolean flavorHudEnabled = DEFAULT_FLAVOR_HUD_ENABLED;

    /** 风味操作是否仅限星核拥有者（服务端读取）。 */
    public static boolean flavorOwnerOnly = DEFAULT_FLAVOR_OWNER_ONLY;

    /** 虚拟天穹半径（格）。 */
    public static double starfieldRadius = DEFAULT_STARFIELD_RADIUS;

    /** 星视域分层数。 */
    public static int starfieldLayers = DEFAULT_STARFIELD_LAYERS;

    /** 星视域最高仰角（度）。 */
    public static double starfieldMaxElevationDeg = DEFAULT_STARFIELD_MAX_ELEVATION;

    /** 两颗星的最小方向夹角（度）。 */
    public static double starfieldMinAngleDeg = DEFAULT_STARFIELD_MIN_ANGLE;

    /** 星点核心大小（格）。 */
    public static double starfieldCoreSize = DEFAULT_STARFIELD_CORE_SIZE;

    /** 星点版式：false = 方块星星（上一版），true = 精灵星星（柔和光斑）。 */
    public static boolean starfieldSprite = DEFAULT_STARFIELD_SPRITE;

    /** 星维度模式：true = 单星维度（所有维度合并显示，默认），false = 多星维度（按维度分开）。 */
    public static boolean starfieldSingleSky = DEFAULT_STARFIELD_SINGLE_SKY;

    /** 是否播放观星过渡动画（进入 / 退出 / 切换星维度的东升西落，客户端读取）。 */
    public static boolean starfieldTransitionEnabled = DEFAULT_STARFIELD_TRANSITION_ENABLED;

    /** 是否使用“演出式升落”（每颗星从东方地平线弧线飞入 / 落到西方地平线；客户端读取）。 */
    public static boolean starfieldTransitionCeremonial = DEFAULT_STARFIELD_TRANSITION_CEREMONIAL;

    /** 进入观星时长（秒）。 */
    public static double starfieldEnterSeconds = DEFAULT_STARFIELD_ENTER_SECONDS;

    /** 退出观星时长（秒）。 */
    public static double starfieldExitSeconds = DEFAULT_STARFIELD_EXIT_SECONDS;

    /** 切换星维度时长（秒）。 */
    public static double starfieldSwitchSeconds = DEFAULT_STARFIELD_SWITCH_SECONDS;

    /** 快速淡出时长（秒）：传送 / 死亡 / 换维度。 */
    public static double starfieldQuickExitSeconds = DEFAULT_STARFIELD_QUICK_EXIT_SECONDS;

    /** 升落相位摆幅（度）。 */
    public static double starfieldSweepDegrees = DEFAULT_STARFIELD_SWEEP_DEGREES;

    /** 天极仰角（度）。 */
    public static double starfieldPoleTiltDeg = DEFAULT_STARFIELD_POLE_TILT_DEGREES;

    /** 地平线淡入带（度）。 */
    public static double starfieldHorizonFadeDeg = DEFAULT_STARFIELD_HORIZON_FADE_DEGREES;

    /** 其它维度（兜底）星星颜色（0xRRGGBB）。 */
    public static int starColorDefault = DEFAULT_STAR_COLOR_DEFAULT_RGB;

    /** 没有单独配置的维度是否按模组命名空间自动取色（默认开）。 */
    public static boolean starColorAutoByNamespace = DEFAULT_STAR_COLOR_AUTO_BY_NAMESPACE;

    /** 流星坠落总开关。 */
    public static boolean meteorEnabled = DEFAULT_METEOR_ENABLED;

    /** 触发时间窗起点（dayTime % 24000）。 */
    public static int meteorWindowStartTicks = DEFAULT_METEOR_WINDOW_START_TICKS;

    /** 触发时间窗终点（不含）。 */
    public static int meteorWindowEndTicks = DEFAULT_METEOR_WINDOW_END_TICKS;

    /** 时间窗内每分钟判定次数。 */
    public static int meteorRollsPerMinute = DEFAULT_METEOR_ROLLS_PER_MINUTE;

    /** 每次判定触发概率（百分比）。 */
    public static double meteorChancePerRoll = DEFAULT_METEOR_CHANCE_PER_ROLL;

    /** 全局最小间隔（秒）。 */
    public static int meteorCooldownSeconds = DEFAULT_METEOR_COOLDOWN_SECONDS;

    /** 落点水平散布半径（格）。 */
    public static int meteorTargetRadius = DEFAULT_METEOR_TARGET_RADIUS;

    /** 水平掠行距离（格）：决定下落斜度。 */
    public static int meteorGlideDistance = DEFAULT_METEOR_GLIDE_DISTANCE;

    /** 流星生成高度（格）：流星在落点上方多少格处生成。 */
    public static int meteorFallHeight = DEFAULT_METEOR_FALL_HEIGHT;

    /** 下落角度（相对竖直的偏角，度）：0 = 关闭「按角度生成」，沿用掠行距离随机。 */
    public static int meteorApproachAngleDeg = DEFAULT_METEOR_APPROACH_ANGLE_DEG;

    /** 落地生成「落星簇」的概率（百分比）。 */
    public static double meteorClusterChance = DEFAULT_METEOR_CLUSTER_CHANCE;

    /** 流星坠入流体时是否掉落星尘（默认关：直接消失、不产生产物）。 */
    public static boolean meteorDropDustInFluid = DEFAULT_METEOR_DROP_DUST_IN_FLUID;

    /** 流星生成的落星簇存在时间（刻，0 = 永不消失）。 */
    public static int meteorClusterLifetimeTicks = DEFAULT_METEOR_CLUSTER_LIFETIME_TICKS;

    /** 落星簇破坏时掉落的星尘数量下限。 */
    public static int meteorClusterDustMin = DEFAULT_METEOR_CLUSTER_DUST_MIN;

    /** 落星簇破坏时掉落的星尘数量上限。 */
    public static int meteorClusterDustMax = DEFAULT_METEOR_CLUSTER_DUST_MAX;

    /** 落星簇破坏时额外掉星引之钥的概率（百分比）。 */
    public static double meteorKeyFromClusterChance = DEFAULT_METEOR_KEY_FROM_CLUSTER_CHANCE;

    /** 流星击中玩家时额外掉星引之钥的概率（百分比）。 */
    public static double meteorKeyFromImpactChance = DEFAULT_METEOR_KEY_FROM_IMPACT_CHANCE;

    /** 击中玩家扣除的生命值。 */
    public static double meteorDamage = DEFAULT_METEOR_DAMAGE;

    /** 流星是否也对非玩家生物造成伤害（伤害值同 {@link #meteorDamage}）。 */
    public static boolean meteorDamageMobs = DEFAULT_METEOR_DAMAGE_MOBS;

    /** 流星雨总开关（服务端读取）。 */
    public static boolean meteorShowerEnabled = DEFAULT_METEOR_SHOWER_ENABLED;

    /** 每夜出现流星雨的概率（百分比）。 */
    public static double meteorShowerChancePerDay = DEFAULT_METEOR_SHOWER_CHANCE_PER_DAY;

    /** 雨窗时长（秒）。 */
    public static int meteorShowerDurationSeconds = DEFAULT_METEOR_SHOWER_DURATION_SECONDS;

    /** 雨强：每个玩家簇每次判定生成的流星数。 */
    public static int meteorShowerIntensity = DEFAULT_METEOR_SHOWER_INTENSITY;

    /** 辐射点收束半角（度）。 */
    public static int meteorShowerRadiantSpreadDeg = DEFAULT_METEOR_SHOWER_RADIANT_SPREAD_DEG;

    /** 雨窗内是否替换普通流星（服务端读取）。 */
    public static boolean meteorShowerReplaceNormal = DEFAULT_METEOR_SHOWER_REPLACE_NORMAL;

    /** 流星雨玩家聚簇半径（格，0 = 自动）。 */
    public static int meteorShowerClusterRadius = DEFAULT_METEOR_SHOWER_CLUSTER_RADIUS;

    /** 尾迹粒子开关（客户端读取）。 */
    public static boolean meteorTrailParticlesEnabled = DEFAULT_METEOR_TRAIL_PARTICLES_ENABLED;

    /** 每刻尾迹粒子数量（客户端读取）。 */
    public static int meteorTrailParticleCount = DEFAULT_METEOR_TRAIL_PARTICLE_COUNT;

    /** 落地迸发粒子数量（客户端读取）。 */
    public static int meteorImpactParticleCount = DEFAULT_METEOR_IMPACT_PARTICLE_COUNT;

    /** 流星光带开关（客户端读取）。 */
    public static boolean meteorTrailRibbonEnabled = DEFAULT_METEOR_TRAIL_RIBBON_ENABLED;

    /** 占星仪结构搜索总开关（服务端读取）。 */
    public static boolean searchEnabled = DEFAULT_SEARCH_ENABLED;

    /** 结构搜索使用的算法 ID（服务端读取，附属算法需已注册）。 */
    public static String searchAlgorithmStructure = DEFAULT_SEARCH_ALGORITHM;

    /** 群系搜索使用的算法 ID（服务端读取，附属算法需已注册）。 */
    public static String searchAlgorithmBiome = DEFAULT_SEARCH_ALGORITHM;

    /** 下发给占星仪界面的结构搜索可选算法 ID 列表（逗号分隔，服务端读取）。 */
    public static String searchAlgorithmStructureChoices = DEFAULT_SEARCH_ALGORITHM_CHOICES;

    /** 下发给占星仪界面的群系搜索可选算法 ID 列表（逗号分隔，服务端读取）。 */
    public static String searchAlgorithmBiomeChoices = DEFAULT_SEARCH_ALGORITHM_CHOICES;

    /** 1 级星引的搜索半径（格）。 */
    public static int searchRadiusLevel1 = DEFAULT_SEARCH_RADIUS_LEVEL1;

    /** 2 级星引的搜索半径（格）。 */
    public static int searchRadiusLevel2 = DEFAULT_SEARCH_RADIUS_LEVEL2;

    /** 3 级星引的搜索半径（格）。 */
    public static int searchRadiusLevel3 = DEFAULT_SEARCH_RADIUS_LEVEL3;

    /** 小圆半径（区块）。 */
    public static int searchSmallRadiusChunks = DEFAULT_SEARCH_SMALL_RADIUS_CHUNKS;

    /** 每 tick 最多处理的圆心数。 */
    public static int searchMaxCallsPerTick = DEFAULT_SEARCH_MAX_CALLS_PER_TICK;

    /** 每 tick 搜索时间预算（毫秒）。 */
    public static int searchTaskBudgetMs = DEFAULT_SEARCH_TASK_BUDGET_MS;

    /** 是否按 TPS 自适应降速。 */
    public static boolean searchAdaptiveTps = DEFAULT_SEARCH_ADAPTIVE_TPS;

    /** 单次调用慢到多少毫秒算慢调用。 */
    public static int searchSlowCallMs = DEFAULT_SEARCH_SLOW_CALL_MS;

    /** 慢调用冷却换算（每多出多少毫秒跳 1 tick）。 */
    public static int searchCooldownPerSlowMs = DEFAULT_SEARCH_COOLDOWN_PER_SLOW_MS;

    /** 单次熔断最多跳过的 tick 数。 */
    public static int searchMaxCooldownTicks = DEFAULT_SEARCH_MAX_COOLDOWN_TICKS;

    /** 结构间距不超过该值（区块）时每 tick 只跑 1 个圆心。 */
    public static int searchDensitySpacingTight = DEFAULT_SEARCH_DENSITY_SPACING_TIGHT;

    /** 结构间距不超过该值（区块）时每 tick 最多 2 个圆心。 */
    public static int searchDensitySpacingLoose = DEFAULT_SEARCH_DENSITY_SPACING_LOOSE;

    /** 平均 tick 耗时 ≤ 该值（毫秒）时满速搜索。 */
    public static int searchTickTimeFullMs = DEFAULT_SEARCH_TICK_TIME_FULL_MS;

    /** 平均 tick 耗时 ≤ 该值（毫秒）时降到每 tick 1 个圆心，更高暂停。 */
    public static int searchTickTimeSlowMs = DEFAULT_SEARCH_TICK_TIME_SLOW_MS;

    /** 防饿死的强制推进间隔（tick）。 */
    public static int searchMinProgressEveryTicks = DEFAULT_SEARCH_MIN_PROGRESS_EVERY_TICKS;

    /** 单次搜索任务最长时限（秒）。 */
    public static int searchMaxTaskSeconds = DEFAULT_SEARCH_MAX_TASK_SECONDS;

    /** 搜索冷却（秒，0 = 关闭）。 */
    public static int searchCooldownSeconds = DEFAULT_SEARCH_COOLDOWN_SECONDS;

    /** 占星仪借等级的最大距离（格）。 */
    public static int searchAstrolabeRange = DEFAULT_SEARCH_ASTROLABE_RANGE;

    /** 每名玩家的已发现记录上限。 */
    public static int searchDiscoveryLimitPerPlayer = DEFAULT_SEARCH_DISCOVERY_LIMIT;

    /** 已发现记录是否全服共享。 */
    public static boolean searchSharedDiscoveries = DEFAULT_SEARCH_SHARED_DISCOVERIES;

    /** 是否显示 ETA。 */
    public static boolean searchShowEta = DEFAULT_SEARCH_SHOW_ETA;

    /** ETA 安全系数（百分比）。 */
    public static int searchEtaSafetyPercent = DEFAULT_SEARCH_ETA_SAFETY_PERCENT;

    /** ETA 刷新间隔（tick）。 */
    public static int searchEtaUpdateTicks = DEFAULT_SEARCH_ETA_UPDATE_TICKS;

    /** 群系模式的采样步长（格）。 */
    public static int searchBiomeSamplingInterval = DEFAULT_SEARCH_BIOME_SAMPLING_INTERVAL;

    /** “同一片群系”的最小间距（格）。 */
    public static int searchBiomeMinSeparation = DEFAULT_SEARCH_BIOME_MIN_SEPARATION;

    /** 「全高度」档的采样步长（格）。 */
    public static int searchBiomeVerticalStep = DEFAULT_SEARCH_BIOME_VERTICAL_STEP;

    /** 引路星总开关（服务端读取）。 */
    public static boolean guidingStarEnabled = DEFAULT_GUIDING_STAR_ENABLED;

    /** 高空投放高度（格，地表上方）。 */
    public static int guidingSkyHeight = DEFAULT_GUIDING_SKY_HEIGHT;

    /** 高空落点水平散布半径（格）。 */
    public static int guidingHorizontalSpread = DEFAULT_GUIDING_HORIZONTAL_SPREAD;

    /** 流星形态下坠速度上限（格/tick）。 */
    public static double guidingGlideFallSpeed = DEFAULT_GUIDING_GLIDE_FALL_SPEED;

    /** 「星云滑行」最长持续秒数。 */
    public static int guidingGlideSeconds = DEFAULT_GUIDING_GLIDE_SECONDS;

    /** 触地模式自上而下的检测半径（格）。 */
    public static int guidingGroundScanRadius = DEFAULT_GUIDING_GROUND_SCAN_RADIUS;

    /** 流星形态尾迹开关（客户端读取）。 */
    public static boolean guidingTrailParticlesEnabled = DEFAULT_GUIDING_TRAIL_PARTICLES_ENABLED;

    /** 流星形态每刻尾迹粒子数量（客户端读取）。 */
    public static int guidingTrailParticleCount = DEFAULT_GUIDING_TRAIL_PARTICLE_COUNT;

    /** 引路星颜色（客户端读取，0xRRGGBB）。 */
    public static int guidingColor = DEFAULT_GUIDING_COLOR_RGB;

    /** 引导系统总开关（服务端读取）。 */
    public static boolean guideEnabled = DEFAULT_GUIDE_ENABLED;

    /** 星引手记自动补发开关（服务端读取）。 */
    public static boolean guideAutoGiveBook = DEFAULT_GUIDE_AUTO_GIVE_BOOK;

    /** 星锚总开关（服务端读取）。 */
    public static boolean anchorEnabled = DEFAULT_ANCHOR_ENABLED;

    @SubscribeEvent
    static void onLoad(final ModConfigEvent event)
    {
        // ModConfigEvent 是所有模组共用的事件：只处理本模组自己的配置，
        // 否则别的模组先加载配置时会读取本模组尚未加载的值而抛异常
        if (event.getConfig().getSpec() != SPEC) {
            return;
        }

        // 缓存配置对象，供配置界面落盘（saveToDisk）
        ConfigIO.acceptConfig(event.getConfig());

        // 观星与传送参数：每次配置加载 / 重载时同步到静态字段，其它类只读这些字段
        stargazingEnabled = STARGAZING_ENABLED.get();
        stargazingEntryPitch = STARGAZING_ENTRY_PITCH_DEGREES.get();
        teleportHoldSeconds = TELEPORT_HOLD_SECONDS.get();
        teleportAimRadiusPixels = TELEPORT_AIM_RADIUS_PIXELS.get();
        teleportFovShrinkDegrees = TELEPORT_FOV_SHRINK_DEGREES.get();
        zoomFovShrinkDegrees = ZOOM_FOV_SHRINK_DEGREES.get();
        teleportStarMinBrightness = TELEPORT_STAR_MIN_BRIGHTNESS.get();
        allowGnetumHudCache = STARGAZING_ALLOW_GNETUM_HUD_CACHE.get();
        previewGhostEnabled = PREVIEW_GHOST_ENABLED.get();
        previewGhostCycleSeconds = PREVIEW_GHOST_CYCLE_SECONDS.get();
        previewGhostOpacity = PREVIEW_GHOST_OPACITY.get();
        previewThroughWalls = PREVIEW_THROUGH_WALLS.get();
        previewHudEnabled = PREVIEW_HUD_ENABLED.get();
        previewHudMaxRows = PREVIEW_HUD_MAX_ROWS.get();
        previewHudDetailDefault = PREVIEW_HUD_DETAIL_DEFAULT.get();
        previewDurationSeconds = PREVIEW_DURATION_SECONDS.get();
        previewCycleNeedsSneak = PREVIEW_CYCLE_NEEDS_SNEAK.get();
        teleportDissonanceEnabled = TELEPORT_DISSONANCE_ENABLED.get();
        teleportDissonanceAfterglowSeconds = TELEPORT_DISSONANCE_AFTERGLOW_SECONDS.get();
        teleportGravityDisorderSeconds = TELEPORT_GRAVITY_DISORDER_SECONDS.get();
        teleportGravityDisorderRandomPercent = TELEPORT_GRAVITY_DISORDER_RANDOM_PERCENT.get();
        teleportHealthCostPercent = TELEPORT_HEALTH_COST_PERCENT.get();
        teleportWeaknessSeconds = TELEPORT_WEAKNESS_SECONDS.get();
        teleportSearchRadius = TELEPORT_SEARCH_RADIUS.get();
        teleportCostInCreative = TELEPORT_COST_IN_CREATIVE.get();
        teleportRequireStandingOnCore = TELEPORT_REQUIRE_STANDING_ON_CORE.get();
        teleportCrossDimensionEnabled = TELEPORT_CROSS_DIMENSION_ENABLED.get();
        teleportAutoIgnoreMissing = TELEPORT_AUTO_IGNORE_MISSING.get();
        teleportSoundEnabled = TELEPORT_SOUND_ENABLED.get();
        teleportParticlesEnabled = TELEPORT_PARTICLES_ENABLED.get();
        teleportArrivalParticleCount = TELEPORT_ARRIVAL_PARTICLE_COUNT.get();
        teleportDepartureParticleCount = TELEPORT_DEPARTURE_PARTICLE_COUNT.get();
        mirrorEnabled = MIRROR_ENABLED.get();
        mirrorMaxCharge = MIRROR_MAX_CHARGE.get();
        mirrorChargeCostPerUse = MIRROR_CHARGE_COST.get();
        mirrorBreakOnEmpty = MIRROR_BREAK_ON_EMPTY.get();
        mirrorChargeItem = MIRROR_CHARGE_ITEM.get();
        mirrorChargeItemCount = MIRROR_CHARGE_ITEM_COUNT.get();
        mirrorCooldownSeconds = MIRROR_COOLDOWN_SECONDS.get();
        mirrorUseSeconds = MIRROR_USE_SECONDS.get();
        mirrorDissonanceEnabled = MIRROR_DISSONANCE_ENABLED.get();
        renameOwnerOnly = RENAME_OWNER_ONLY.get();
        shareOwnerOnly = SHARE_OWNER_ONLY.get();
        breakOwnerOnly = BREAK_OWNER_ONLY.get();

        // 星引领域：三条规则各自的开关 + 按等级取半径的数值
        domainEnabled = DOMAIN_ENABLED.get();
        domainMinLevel = DOMAIN_MIN_LEVEL.get();
        domainRadiusLevel1 = DOMAIN_RADIUS_LEVEL1.get();
        domainRadiusLevel2 = DOMAIN_RADIUS_LEVEL2.get();
        domainRadiusLevel3 = DOMAIN_RADIUS_LEVEL3.get();
        domainVerticalRadius = DOMAIN_VERTICAL_RADIUS.get();
        domainHintEnabled = DOMAIN_HINT_ENABLED.get();
        domainFallDamageProtection = DOMAIN_FALL_DAMAGE_PROTECTION.get();
        domainSpawnProtection = DOMAIN_SPAWN_PROTECTION.get();
        domainSpawnMonstersOnly = DOMAIN_SPAWN_MONSTERS_ONLY.get();
        domainSpawnBlockChunkGeneration = DOMAIN_SPAWN_BLOCK_CHUNK_GENERATION.get();
        domainSpawnBlockSpawners = DOMAIN_SPAWN_BLOCK_SPAWNERS.get();
        domainExplosionProtection = DOMAIN_EXPLOSION_PROTECTION.get();
        stabilityEnabled = STABILITY_ENABLED.get();
        stabilityInitial = STABILITY_INITIAL.get();
        stabilityMax = STABILITY_MAX.get();
        stabilityMin = STABILITY_MIN.get();
        stabilityDamageMultiplier = STABILITY_DAMAGE_MULTIPLIER.get();
        stabilityUsePercentRecovery = STABILITY_USE_PERCENT_RECOVERY.get();
        stabilityFixedRecovery = STABILITY_FIXED_RECOVERY.get();
        stabilityPercentRecovery = STABILITY_PERCENT_RECOVERY.get();
        stabilityFirstRecoverySeconds = STABILITY_FIRST_RECOVERY_SECONDS.get();
        stabilityRepeatRecoverySeconds = STABILITY_REPEAT_RECOVERY_SECONDS.get();
        stabilityRepairMaterials = List.copyOf(STABILITY_REPAIR_MATERIALS.get());
        StabilityRepairRules.replace(stabilityRepairMaterials);
        mineAirPenalty = MINE_AIR_PENALTY.get();
        flavorEnabled = FLAVOR_ENABLED.get();
        flavorMaxKindsPerCore = FLAVOR_MAX_KINDS.get();
        flavorHudEnabled = FLAVOR_HUD_ENABLED.get();
        flavorOwnerOnly = FLAVOR_OWNER_ONLY.get();

        // 星空表现参数（纯客户端视觉）
        starfieldRadius = STARFIELD_RADIUS.get();
        starfieldLayers = STARFIELD_LAYERS.get();
        starfieldMaxElevationDeg = STARFIELD_MAX_ELEVATION.get();
        starfieldMinAngleDeg = STARFIELD_MIN_ANGLE.get();
        starfieldCoreSize = STARFIELD_CORE_SIZE.get();
        starfieldSprite = STARFIELD_SPRITE.get();
        starfieldSingleSky = STARFIELD_SINGLE_SKY.get();
        starfieldTransitionEnabled = STARFIELD_TRANSITION_ENABLED.get();
        starfieldTransitionCeremonial = STARFIELD_TRANSITION_CEREMONIAL.get();
        starfieldEnterSeconds = STARFIELD_ENTER_SECONDS.get();
        starfieldExitSeconds = STARFIELD_EXIT_SECONDS.get();
        starfieldSwitchSeconds = STARFIELD_SWITCH_SECONDS.get();
        starfieldQuickExitSeconds = STARFIELD_QUICK_EXIT_SECONDS.get();
        starfieldSweepDegrees = STARFIELD_SWEEP_DEGREES.get();
        starfieldPoleTiltDeg = STARFIELD_POLE_TILT_DEGREES.get();
        starfieldHorizonFadeDeg = STARFIELD_HORIZON_FADE_DEGREES.get();

        // 星星颜色：兜底色是单个字符串，维度配色是一张“维度ID=RRGGBB”的列表
        starColorDefault = ConfigQueries.parseColor(STAR_COLOR_DEFAULT.get(), DEFAULT_STAR_COLOR_DEFAULT_RGB);
        starColorAutoByNamespace = STAR_COLOR_AUTO_BY_NAMESPACE.get();
        ConfigQueries.replaceColors(STAR_COLOR_DIMENSIONS.get());

        // 星引激活维度限制：白名单 / 黑名单解析成维度集合缓存（激活判定热路径只查表）
        ConfigQueries.replaceActivationDimensions(ACTIVATION_DIMENSION_WHITELIST.get(),
                ACTIVATION_DIMENSION_BLACKLIST.get());

        // 流星坠落：数值直接同步，地点清单解析成「维度 → 规则」缓存（运行期只查表）
        meteorEnabled = METEOR_ENABLED.get();
        meteorWindowStartTicks = METEOR_WINDOW_START_TICKS.get();
        meteorWindowEndTicks = METEOR_WINDOW_END_TICKS.get();
        meteorRollsPerMinute = METEOR_ROLLS_PER_MINUTE.get();
        meteorChancePerRoll = METEOR_CHANCE_PER_ROLL.get();
        meteorCooldownSeconds = METEOR_COOLDOWN_SECONDS.get();
        meteorTargetRadius = METEOR_TARGET_RADIUS.get();
        meteorGlideDistance = METEOR_GLIDE_DISTANCE.get();
        meteorFallHeight = METEOR_FALL_HEIGHT.get();
        meteorApproachAngleDeg = METEOR_APPROACH_ANGLE_DEG.get();
        meteorClusterChance = METEOR_CLUSTER_CHANCE.get();
        meteorDropDustInFluid = METEOR_DROP_DUST_IN_FLUID.get();
        meteorClusterLifetimeTicks = METEOR_CLUSTER_LIFETIME_TICKS.get();
        meteorClusterDustMin = METEOR_CLUSTER_DUST_MIN.get();
        meteorClusterDustMax = METEOR_CLUSTER_DUST_MAX.get();
        meteorKeyFromClusterChance = METEOR_KEY_FROM_CLUSTER_CHANCE.get();
        meteorKeyFromImpactChance = METEOR_KEY_FROM_IMPACT_CHANCE.get();
        meteorDamage = METEOR_DAMAGE.get();
        meteorDamageMobs = METEOR_DAMAGE_MOBS.get();
        // 流星雨：天象层数值（全部服务端读取）
        meteorShowerEnabled = METEOR_SHOWER_ENABLED.get();
        meteorShowerChancePerDay = METEOR_SHOWER_CHANCE_PER_DAY.get();
        meteorShowerDurationSeconds = METEOR_SHOWER_DURATION_SECONDS.get();
        meteorShowerIntensity = METEOR_SHOWER_INTENSITY.get();
        meteorShowerRadiantSpreadDeg = METEOR_SHOWER_RADIANT_SPREAD_DEG.get();
        meteorShowerReplaceNormal = METEOR_SHOWER_REPLACE_NORMAL.get();
        meteorShowerClusterRadius = METEOR_SHOWER_CLUSTER_RADIUS.get();
        meteorTrailParticlesEnabled = METEOR_TRAIL_PARTICLES_ENABLED.get();
        meteorTrailParticleCount = METEOR_TRAIL_PARTICLE_COUNT.get();
        meteorImpactParticleCount = METEOR_IMPACT_PARTICLE_COUNT.get();
        meteorTrailRibbonEnabled = METEOR_TRAIL_RIBBON_ENABLED.get();
        ConfigQueries.replaceVenues(METEOR_VENUES.get());

        // 占星仪结构搜索：全部是服务端权威数值，加载时同步到静态字段
        searchEnabled = SEARCH_ENABLED.get();
        searchAlgorithmStructure = SEARCH_ALGORITHM_STRUCTURE.get();
        searchAlgorithmBiome = SEARCH_ALGORITHM_BIOME.get();
        searchAlgorithmStructureChoices = SEARCH_ALGORITHM_STRUCTURE_CHOICES.get();
        searchAlgorithmBiomeChoices = SEARCH_ALGORITHM_BIOME_CHOICES.get();
        searchRadiusLevel1 = SEARCH_RADIUS_LEVEL1.get();
        searchRadiusLevel2 = SEARCH_RADIUS_LEVEL2.get();
        searchRadiusLevel3 = SEARCH_RADIUS_LEVEL3.get();
        searchSmallRadiusChunks = SEARCH_SMALL_RADIUS_CHUNKS.get();
        searchMaxCallsPerTick = SEARCH_MAX_CALLS_PER_TICK.get();
        searchTaskBudgetMs = SEARCH_TASK_BUDGET_MS.get();
        searchAdaptiveTps = SEARCH_ADAPTIVE_TPS.get();
        searchSlowCallMs = SEARCH_SLOW_CALL_MS.get();
        searchCooldownPerSlowMs = SEARCH_COOLDOWN_PER_SLOW_MS.get();
        searchMaxCooldownTicks = SEARCH_MAX_COOLDOWN_TICKS.get();
        searchDensitySpacingTight = SEARCH_DENSITY_SPACING_TIGHT.get();
        searchDensitySpacingLoose = SEARCH_DENSITY_SPACING_LOOSE.get();
        searchTickTimeFullMs = SEARCH_TICK_TIME_FULL_MS.get();
        searchTickTimeSlowMs = SEARCH_TICK_TIME_SLOW_MS.get();
        searchMinProgressEveryTicks = SEARCH_MIN_PROGRESS_EVERY_TICKS.get();
        searchMaxTaskSeconds = SEARCH_MAX_TASK_SECONDS.get();
        searchCooldownSeconds = SEARCH_COOLDOWN_SECONDS.get();
        searchAstrolabeRange = SEARCH_ASTROLABE_RANGE.get();
        searchDiscoveryLimitPerPlayer = SEARCH_DISCOVERY_LIMIT.get();
        searchSharedDiscoveries = SEARCH_SHARED_DISCOVERIES.get();
        searchShowEta = SEARCH_SHOW_ETA.get();
        searchEtaSafetyPercent = SEARCH_ETA_SAFETY_PERCENT.get();
        searchEtaUpdateTicks = SEARCH_ETA_UPDATE_TICKS.get();
        searchBiomeSamplingInterval = SEARCH_BIOME_SAMPLING_INTERVAL.get();
        searchBiomeMinSeparation = SEARCH_BIOME_MIN_SEPARATION.get();
        searchBiomeVerticalStep = SEARCH_BIOME_VERTICAL_STEP.get();

        // 引路星：落点方式记在每颗引路星自己的数据里，这里只同步两种模式共用的数值与视觉项
        guidingStarEnabled = GUIDING_STAR_ENABLED.get();
        guidingSkyHeight = GUIDING_SKY_HEIGHT.get();
        guidingHorizontalSpread = GUIDING_HORIZONTAL_SPREAD.get();
        guidingGlideFallSpeed = GUIDING_GLIDE_FALL_SPEED.get();
        guidingGlideSeconds = GUIDING_GLIDE_SECONDS.get();
        guidingGroundScanRadius = GUIDING_GROUND_SCAN_RADIUS.get();
        guidingTrailParticlesEnabled = GUIDING_TRAIL_PARTICLES_ENABLED.get();
        guidingTrailParticleCount = GUIDING_TRAIL_PARTICLE_COUNT.get();
        guidingColor = ConfigQueries.parseColor(GUIDING_COLOR.get(), DEFAULT_GUIDING_COLOR_RGB);

        // 引导系统：只同步总开关，进度本身存在玩家存档里（advancement），不在这里
        guideEnabled = GUIDE_ENABLED.get();
        // 星引手记的自动补发是独立开关：它不影响进度授予，只决定首次登录要不要塞一本
        guideAutoGiveBook = GUIDE_AUTO_GIVE_BOOK.get();

        // 星锚：ticket 的持久化由 Forge 负责，服主总开关在这里；每台的范围在右键 GUI 里设
        anchorEnabled = ANCHOR_ENABLED.get();
    }

    /*
     * ======================== 写入接口（配置界面专用） ========================
     * 约定：setXxx 只改“spec 内存值 + 静态字段”，不落盘；由界面在关闭时调一次 saveToDisk()。
     * 这样拖动滑条时不会每移动一格就写一次硬盘。
     * 取值范围由调用方负责（界面滑条已按 defineInRange 的上下限做好夹取）。
     */

    /**
     * 把新值写入 ForgeConfigSpec，并把新值原样返回。
     *
     * <p>写失败（配置尚未加载等极端情况）只记一条警告，不抛给界面——本次运行仍然使用新值，
     * 避免玩家在界面上拖了半天滑条结果崩游戏。</p>
     *
     * @param specValue spec 中对应的配置项
     * @param newValue  新值
     * @param <T>       配置值类型
     * @return 实际采用的值
     */
    private static <T> T store(ForgeConfigSpec.ConfigValue<T> specValue, T newValue)
    {
        // GameTest 服务端里的测试会在同一批并行改全局配置；Forge 的 ConfigValue.set 会立刻
        // 写盘并触发配置监听线程 Reloading → onLoad，把其它测试刚设的运行时静态值冲回文件值
        // （也会把测试用的越界值写进 toml 让监听线程纠正重载）。测试期间只保留静态字段这份
        // 运行时真相，不碰 spec / 磁盘；各测试在 finally 里自行恢复原静态值。生产路径不变。
        if (isGameTestServer()) {
            return newValue;
        }
        try {
            specValue.set(newValue);
        } catch (RuntimeException exception) {
            LOGGER.warn("[StarwardHearth] 配置项写入失败，本次运行内仍然生效：{}", exception.getMessage());
        }
        return newValue;
    }

    /**
     * 当前服务端是否是 GameTest 服务端。
     *
     * <p>按类名判断，不在主代码里直接链接 GameTest 类，避免物理客户端加载配置类时碰到
     * 仅测试运行才需要的类型。</p>
     *
     * @return 是 GameTest 服务端返回 {@code true}
     */
    private static boolean isGameTestServer() {
        net.minecraft.server.MinecraftServer server =
                net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        return server != null
                && "net.minecraft.gametest.framework.GameTestServer".equals(server.getClass().getName());
    }

    /** 设置观星传送总开关。 */
    public static void setStargazingEnabled(boolean value)
    {
        stargazingEnabled = store(STARGAZING_ENABLED, value);
    }

    /** 设置观星入口的抬头阈值（度）。 */
    public static void setStargazingEntryPitch(double value)
    {
        stargazingEntryPitch = store(STARGAZING_ENTRY_PITCH_DEGREES, value);
    }

    /** 设置长按触发传送所需秒数。 */
    public static void setTeleportHoldSeconds(double value)
    {
        teleportHoldSeconds = store(TELEPORT_HOLD_SECONDS, value);
    }

    /** 设置准星拾取半径（物理像素）。 */
    public static void setTeleportAimRadiusPixels(int value)
    {
        teleportAimRadiusPixels = store(TELEPORT_AIM_RADIUS_PIXELS, value);
    }

    /** 设置长按期间的视角缩小幅度（度）。 */
    public static void setTeleportFovShrinkDegrees(double value)
    {
        teleportFovShrinkDegrees = store(TELEPORT_FOV_SHRINK_DEGREES, value);
    }

    /** 设置单星维度右键放大的视角缩小幅度（度）。 */
    public static void setZoomFovShrinkDegrees(double value)
    {
        zoomFovShrinkDegrees = store(ZOOM_FOV_SHRINK_DEGREES, value);
    }

    /** 设置被选中星星的最暗亮度倍率。 */
    public static void setTeleportStarMinBrightness(double value)
    {
        teleportStarMinBrightness = store(TELEPORT_STAR_MIN_BRIGHTNESS, value);
    }

    /** 设置是否允许 Gnetum 缓存星引 HUD。 */
    public static void setAllowGnetumHudCache(boolean value)
    {
        allowGnetumHudCache = store(STARGAZING_ALLOW_GNETUM_HUD_CACHE, value);
    }

    /** 设置建造预览的半透明 ghost 方块总开关。 */
    public static void setPreviewGhostEnabled(boolean value)
    {
        previewGhostEnabled = store(PREVIEW_GHOST_ENABLED, value);
    }

    /** 设置 ghost 方块候选的轮换间隔（秒）。 */
    public static void setPreviewGhostCycleSeconds(double value)
    {
        previewGhostCycleSeconds = store(PREVIEW_GHOST_CYCLE_SECONDS, value);
    }

    /** 设置 ghost 方块的透明度（0~1）。 */
    public static void setPreviewGhostOpacity(double value)
    {
        previewGhostOpacity = store(PREVIEW_GHOST_OPACITY, value);
    }

    /** 设置建造预览的金色线框是否穿墙显示。 */
    public static void setPreviewThroughWalls(boolean value)
    {
        previewThroughWalls = store(PREVIEW_THROUGH_WALLS, value);
    }

    /** 设置建造预览的材料 HUD 是否显示。 */
    public static void setPreviewHudEnabled(boolean value)
    {
        previewHudEnabled = store(PREVIEW_HUD_ENABLED, value);
    }

    /** 设置材料清单最多显示几行。 */
    public static void setPreviewHudMaxRows(int value)
    {
        previewHudMaxRows = store(PREVIEW_HUD_MAX_ROWS, value);
    }

    /** 设置站立时是否也展开材料清单。 */
    public static void setPreviewHudDetailDefault(boolean value)
    {
        previewHudDetailDefault = store(PREVIEW_HUD_DETAIL_DEFAULT, value);
    }

    /** 设置预览会话存活秒数（服务端）。 */
    public static void setPreviewDurationSeconds(int value)
    {
        previewDurationSeconds = store(PREVIEW_DURATION_SECONDS, value);
    }

    /** 设置滚轮切换配方是否要求蹲下。 */
    public static void setPreviewCycleNeedsSneak(boolean value)
    {
        previewCycleNeedsSneak = store(PREVIEW_CYCLE_NEEDS_SNEAK, value);
    }

    /** 设置引星失谐总开关。 */
    public static void setTeleportDissonanceEnabled(boolean value)
    {
        teleportDissonanceEnabled = store(TELEPORT_DISSONANCE_ENABLED, value);
    }

    /** 设置「失谐余温」的持续秒数。 */
    public static void setTeleportDissonanceAfterglowSeconds(int value)
    {
        teleportDissonanceAfterglowSeconds = store(TELEPORT_DISSONANCE_AFTERGLOW_SECONDS, value);
    }

    /** 设置「重力絮乱」的持续秒数。 */
    public static void setTeleportGravityDisorderSeconds(int value)
    {
        teleportGravityDisorderSeconds = store(TELEPORT_GRAVITY_DISORDER_SECONDS, value);
    }

    /** 设置「重力絮乱」的重力随机幅度（百分比）。 */
    public static void setTeleportGravityDisorderRandomPercent(int value)
    {
        teleportGravityDisorderRandomPercent = store(TELEPORT_GRAVITY_DISORDER_RANDOM_PERCENT, value);
    }

    /** 设置失谐余温基础扣血比例。 */
    public static void setTeleportHealthCostPercent(double value)
    {
        teleportHealthCostPercent = store(TELEPORT_HEALTH_COST_PERCENT, value);
    }

    /** 设置引星失谐的可选虚弱秒数。 */
    public static void setTeleportWeaknessSeconds(int value)
    {
        teleportWeaknessSeconds = store(TELEPORT_WEAKNESS_SECONDS, value);
    }

    /** 设置落点搜索半径（格）。 */
    public static void setTeleportSearchRadius(int value)
    {
        teleportSearchRadius = store(TELEPORT_SEARCH_RADIUS, value);
    }

    /** 设置创造 / 旁观模式是否支付引星失谐的扣血与虚弱。 */
    public static void setTeleportCostInCreative(boolean value)
    {
        teleportCostInCreative = store(TELEPORT_COST_IN_CREATIVE, value);
    }

    /** 设置是否要求玩家仍站在已激活星核上。 */
    public static void setTeleportRequireStandingOnCore(boolean value)
    {
        teleportRequireStandingOnCore = store(TELEPORT_REQUIRE_STANDING_ON_CORE, value);
    }

    /** 设置是否允许跨维度传送。 */
    public static void setTeleportCrossDimensionEnabled(boolean value)
    {
        teleportCrossDimensionEnabled = store(TELEPORT_CROSS_DIMENSION_ENABLED, value);
    }

    /** 设置“传送时目标星核已不在是否自动忽略”。 */
    public static void setTeleportAutoIgnoreMissing(boolean value)
    {
        teleportAutoIgnoreMissing = store(TELEPORT_AUTO_IGNORE_MISSING, value);
    }

    /** 设置是否播放传送音效。 */
    public static void setTeleportSoundEnabled(boolean value)
    {
        teleportSoundEnabled = store(TELEPORT_SOUND_ENABLED, value);
    }

    /** 设置是否生成传送粒子（客户端读取）。 */
    public static void setTeleportParticlesEnabled(boolean value)
    {
        teleportParticlesEnabled = store(TELEPORT_PARTICLES_ENABLED, value);
    }

    /** 设置落点粒子数量（客户端读取）。 */
    public static void setTeleportArrivalParticleCount(int value)
    {
        teleportArrivalParticleCount = store(TELEPORT_ARRIVAL_PARTICLE_COUNT, value);
    }

    /** 设置起点粒子数量（客户端读取）。 */
    public static void setTeleportDepartureParticleCount(int value)
    {
        teleportDepartureParticleCount = store(TELEPORT_DEPARTURE_PARTICLE_COUNT, value);
    }

    /** 设置观星镜总开关。 */
    public static void setMirrorEnabled(boolean value)
    {
        mirrorEnabled = store(MIRROR_ENABLED, value);
    }

    /** 设置观星镜的充能上限。 */
    public static void setMirrorMaxCharge(int value)
    {
        mirrorMaxCharge = store(MIRROR_MAX_CHARGE, value);
    }

    /** 设置用镜子传送一次消耗的充能层数。 */
    public static void setMirrorChargeCostPerUse(int value)
    {
        mirrorChargeCostPerUse = store(MIRROR_CHARGE_COST, value);
    }

    /** 设置充能耗尽后是否销毁镜子。 */
    public static void setMirrorBreakOnEmpty(boolean value)
    {
        mirrorBreakOnEmpty = store(MIRROR_BREAK_ON_EMPTY, value);
    }

    /** 设置充能材料的物品注册 ID。 */
    public static void setMirrorChargeItem(String value)
    {
        mirrorChargeItem = store(MIRROR_CHARGE_ITEM, value);
    }

    /** 设置每补 1 层充能消耗几个材料。 */
    public static void setMirrorChargeItemCount(int value)
    {
        mirrorChargeItemCount = store(MIRROR_CHARGE_ITEM_COUNT, value);
    }

    /** 设置镜子传送成功后的冷却秒数。 */
    public static void setMirrorCooldownSeconds(int value)
    {
        mirrorCooldownSeconds = store(MIRROR_COOLDOWN_SECONDS, value);
    }

    /** 设置观星镜的蓄力秒数（0 = 点一下就传）。 */
    public static void setMirrorUseSeconds(double value)
    {
        mirrorUseSeconds = store(MIRROR_USE_SECONDS, value);
    }

    /** 设置用镜子传送时是否参与引星失谐判定。 */
    public static void setMirrorDissonanceEnabled(boolean value)
    {
        mirrorDissonanceEnabled = store(MIRROR_DISSONANCE_ENABLED, value);
    }

    /** 设置是否仅所有者能给星引改名。 */
    public static void setRenameOwnerOnly(boolean value)
    {
        renameOwnerOnly = store(RENAME_OWNER_ONLY, value);
    }

    /** 设置是否仅所有者能切换星引的公有 / 私有。 */
    public static void setShareOwnerOnly(boolean value)
    {
        shareOwnerOnly = store(SHARE_OWNER_ONLY, value);
    }

    /** 设置是否仅拥有者能在生存模式下破坏星核（创造模式无视）。 */
    public static void setBreakOwnerOnly(boolean value)
    {
        breakOwnerOnly = store(BREAK_OWNER_ONLY, value);
    }

    /** 设置星引领域总开关。 */
    public static void setDomainEnabled(boolean value)
    {
        domainEnabled = store(DOMAIN_ENABLED, value);
    }

    /** 设置产生星引领域的最低等级。 */
    public static void setDomainMinLevel(int value)
    {
        domainMinLevel = store(DOMAIN_MIN_LEVEL, value);
    }

    /** 设置 1 级星引的领域半径（0 = 不产生领域）。 */
    public static void setDomainRadiusLevel1(int value)
    {
        domainRadiusLevel1 = store(DOMAIN_RADIUS_LEVEL1, value);
    }

    /** 设置 2 级星引的领域半径（0 = 不产生领域）。 */
    public static void setDomainRadiusLevel2(int value)
    {
        domainRadiusLevel2 = store(DOMAIN_RADIUS_LEVEL2, value);
    }

    /** 设置 3 级星引的领域半径（0 = 不产生领域）。 */
    public static void setDomainRadiusLevel3(int value)
    {
        domainRadiusLevel3 = store(DOMAIN_RADIUS_LEVEL3, value);
    }

    /** 设置领域垂直半高（格）。 */
    public static void setDomainVerticalRadius(int value)
    {
        domainVerticalRadius = store(DOMAIN_VERTICAL_RADIUS, value);
    }

    /** 设置星引领域边界提示（客户端读取）。 */
    public static void setDomainHintEnabled(boolean value)
    {
        domainHintEnabled = store(DOMAIN_HINT_ENABLED, value);
    }

    /** 设置领域内玩家是否免坠落伤害。 */
    public static void setDomainFallDamageProtection(boolean value)
    {
        domainFallDamageProtection = store(DOMAIN_FALL_DAMAGE_PROTECTION, value);
    }

    /** 设置是否抑制领域内的刷怪。 */
    public static void setDomainSpawnProtection(boolean value)
    {
        domainSpawnProtection = store(DOMAIN_SPAWN_PROTECTION, value);
    }

    /** 设置是否只抑制敌对生物。 */
    public static void setDomainSpawnMonstersOnly(boolean value)
    {
        domainSpawnMonstersOnly = store(DOMAIN_SPAWN_MONSTERS_ONLY, value);
    }

    /** 设置是否连区块生成时的刷怪一起抑制。 */
    public static void setDomainSpawnBlockChunkGeneration(boolean value)
    {
        domainSpawnBlockChunkGeneration = store(DOMAIN_SPAWN_BLOCK_CHUNK_GENERATION, value);
    }

    /** 设置是否连刷怪笼一起抑制。 */
    public static void setDomainSpawnBlockSpawners(boolean value)
    {
        domainSpawnBlockSpawners = store(DOMAIN_SPAWN_BLOCK_SPAWNERS, value);
    }

    /** 设置领域内方块是否不被爆炸破坏。 */
    public static void setDomainExplosionProtection(boolean value)
    {
        domainExplosionProtection = store(DOMAIN_EXPLOSION_PROTECTION, value);
    }

    /** 设置星引稳定度总开关。 */
    public static void setStabilityEnabled(boolean value)
    {
        stabilityEnabled = store(STABILITY_ENABLED, value);
    }

    /** 设置星引激活时的初始稳定值。 */
    public static void setStabilityInitial(int value)
    {
        stabilityInitial = store(STABILITY_INITIAL, value);
    }

    /** 设置稳定值上限。 */
    public static void setStabilityMax(int value)
    {
        stabilityMax = store(STABILITY_MAX, value);
    }

    /** 设置稳定值下限。 */
    public static void setStabilityMin(int value)
    {
        stabilityMin = store(STABILITY_MIN, value);
    }

    /** 设置伤害换算稳定值的倍率。 */
    public static void setStabilityDamageMultiplier(double value)
    {
        stabilityDamageMultiplier = store(STABILITY_DAMAGE_MULTIPLIER, value);
    }

    /** 设置自然变化是否按百分比（false = 固定值）。 */
    public static void setStabilityUsePercentRecovery(boolean value)
    {
        stabilityUsePercentRecovery = store(STABILITY_USE_PERCENT_RECOVERY, value);
    }

    /** 设置固定值方式的单次变化量。 */
    public static void setStabilityFixedRecovery(int value)
    {
        stabilityFixedRecovery = store(STABILITY_FIXED_RECOVERY, value);
    }

    /** 设置百分比方式的单次变化百分比。 */
    public static void setStabilityPercentRecovery(int value)
    {
        stabilityPercentRecovery = store(STABILITY_PERCENT_RECOVERY, value);
    }

    /** 设置初次自然变化前的等待秒数。 */
    public static void setStabilityFirstRecoverySeconds(int value)
    {
        stabilityFirstRecoverySeconds = store(STABILITY_FIRST_RECOVERY_SECONDS, value);
    }

    /** 设置第一次自然变化后的间隔秒数。 */
    public static void setStabilityRepeatRecoverySeconds(int value)
    {
        stabilityRepeatRecoverySeconds = store(STABILITY_REPEAT_RECOVERY_SECONDS, value);
    }

    /** 设置修复材料列表（写入配置并同步解析表）。 */
    public static void setStabilityRepairMaterials(List<String> entries)
    {
        List<String> copy = List.copyOf(entries);
        store(STABILITY_REPAIR_MATERIALS, copy);
        stabilityRepairMaterials = copy;
        StabilityRepairRules.replace(stabilityRepairMaterials);
    }

    /** 设置空中挖掘是否不受惩罚（全局，与领域无关）。 */
    public static void setMineAirPenalty(boolean value)
    {
        mineAirPenalty = store(MINE_AIR_PENALTY, value);
    }

    /**
     * 设置风味系统总开关（只改内存，落盘见 {@link #saveToDisk()}）。
     *
     * @param value 是否启用
     */
    public static void setFlavorEnabled(boolean value)
    {
        flavorEnabled = store(FLAVOR_ENABLED, value);
    }

    /**
     * 设置单台星核的风味种类上限（只改内存）。
     *
     * @param value 上限（0 = 无上限）
     */
    public static void setFlavorMaxKindsPerCore(int value)
    {
        flavorMaxKindsPerCore = store(FLAVOR_MAX_KINDS, value);
    }

    /**
     * 设置星核悬停框开关（只改内存）。
     *
     * @param value 是否显示
     */
    public static void setFlavorHudEnabled(boolean value)
    {
        flavorHudEnabled = store(FLAVOR_HUD_ENABLED, value);
    }

    /**
     * 设置风味操作是否仅限星核拥有者（只改内存）。
     *
     * @param value 是否仅限拥有者
     */
    public static void setFlavorOwnerOnly(boolean value)
    {
        flavorOwnerOnly = store(FLAVOR_OWNER_ONLY, value);
    }

    /** 设置虚拟天穹半径（格）。 */
    public static void setStarfieldRadius(double value)
    {
        starfieldRadius = store(STARFIELD_RADIUS, value);
    }

    /** 设置星视域分层数。 */
    public static void setStarfieldLayers(int value)
    {
        starfieldLayers = store(STARFIELD_LAYERS, value);
    }

    /** 设置星视域最高仰角（度）。 */
    public static void setStarfieldMaxElevationDeg(double value)
    {
        starfieldMaxElevationDeg = store(STARFIELD_MAX_ELEVATION, value);
    }

    /** 设置两颗星的最小方向夹角（度）。 */
    public static void setStarfieldMinAngleDeg(double value)
    {
        starfieldMinAngleDeg = store(STARFIELD_MIN_ANGLE, value);
    }

    /** 设置星点核心大小（格）。 */
    public static void setStarfieldCoreSize(double value)
    {
        starfieldCoreSize = store(STARFIELD_CORE_SIZE, value);
    }

    /** 设置星点版式（true = 精灵光斑，false = 方块星星）。 */
    public static void setStarfieldSprite(boolean value)
    {
        starfieldSprite = store(STARFIELD_SPRITE, value);
    }

    /** 设置星维度模式（true = 单星维度，false = 多星维度）。 */
    public static void setStarfieldSingleSky(boolean value)
    {
        starfieldSingleSky = store(STARFIELD_SINGLE_SKY, value);
    }

    /** 设置是否播放观星过渡动画。 */
    public static void setStarfieldTransitionEnabled(boolean value)
    {
        starfieldTransitionEnabled = store(STARFIELD_TRANSITION_ENABLED, value);
    }

    /** 设置是否使用“演出式升落”。 */
    public static void setStarfieldTransitionCeremonial(boolean value)
    {
        starfieldTransitionCeremonial = store(STARFIELD_TRANSITION_CEREMONIAL, value);
    }

    /** 设置进入观星时长（秒）。 */
    public static void setStarfieldEnterSeconds(double value)
    {
        starfieldEnterSeconds = store(STARFIELD_ENTER_SECONDS, value);
    }

    /** 设置退出观星时长（秒）。 */
    public static void setStarfieldExitSeconds(double value)
    {
        starfieldExitSeconds = store(STARFIELD_EXIT_SECONDS, value);
    }

    /** 设置切换星维度时长（秒）。 */
    public static void setStarfieldSwitchSeconds(double value)
    {
        starfieldSwitchSeconds = store(STARFIELD_SWITCH_SECONDS, value);
    }

    /** 设置快速淡出时长（秒）。 */
    public static void setStarfieldQuickExitSeconds(double value)
    {
        starfieldQuickExitSeconds = store(STARFIELD_QUICK_EXIT_SECONDS, value);
    }

    /** 设置升落相位摆幅（度）。 */
    public static void setStarfieldSweepDegrees(double value)
    {
        starfieldSweepDegrees = store(STARFIELD_SWEEP_DEGREES, value);
    }

    /** 设置天极仰角（度）。 */
    public static void setStarfieldPoleTiltDeg(double value)
    {
        starfieldPoleTiltDeg = store(STARFIELD_POLE_TILT_DEGREES, value);
    }

    /** 设置地平线淡入带（度）。 */
    public static void setStarfieldHorizonFadeDeg(double value)
    {
        starfieldHorizonFadeDeg = store(STARFIELD_HORIZON_FADE_DEGREES, value);
    }

    /** 设置兜底星星颜色（6 位十六进制字符串）。 */
    public static void setStarColorDefault(String value)
    {
        starColorDefault = ConfigQueries.parseColor(store(STAR_COLOR_DEFAULT, value), DEFAULT_STAR_COLOR_DEFAULT_RGB);
    }

    /** 设置兜底星星颜色（0xRRGGBB；配置界面的预设色板走这个入口）。 */
    public static void setStarColorDefaultRgb(int rgb)
    {
        setStarColorDefault(ConfigQueries.hex(rgb));
    }

    /** 设置没有单独配置的维度是否按模组命名空间自动取色。 */
    public static void setStarColorAutoByNamespace(boolean value)
    {
        starColorAutoByNamespace = store(STAR_COLOR_AUTO_BY_NAMESPACE, value);
    }

    /**
     * 取某个维度在配色表里的颜色（表里没有时返回 {@code null}，由调用方决定兜底）。
     *
     * @param dimension 维度 ID
     * @return 0xRRGGBB；未单独配置时返回 {@code null}
     */
    @Nullable
    public static Integer starColorEntry(ResourceLocation dimension)
    {
        return ConfigQueries.colorEntry(dimension);
    }

    /**
     * 取得**全部**已知维度 → 星星颜色（配置界面据此为每个维度生成一行按钮）。
     *
     * <p>返回的是配色表本身的有序副本：原版三维 + 配置文件里额外写的维度。
     * 界面会把它与“服务端注册表里的全部维度”合并，因此**以后别的模组加入的维度
     * 也会自动出现在界面上**（哪怕配置文件里还没有这一行，按兜底色显示）。</p>
     *
     * @return 维度 ID → 0xRRGGBB 的不可变映射（顺序稳定）
     */
    public static Map<ResourceLocation, Integer> starColorEntries()
    {
        return ConfigQueries.colorEntries();
    }

    /**
     * 设置某个维度的星星颜色（**唯一的维度配色写入口**）。
     *
     * <p>内部做的事：改写内存表 → 由表重新拼出“维度ID=RRGGBB”的字符串列表 → 写回 spec。
     * 界面因此只要给“维度 + 颜色”，不必关心配置项是一个列表。写入失败只记警告。</p>
     *
     * @param dimension 维度 ID
     * @param rgb       0xRRGGBB
     */
    public static void setStarColorEntry(ResourceLocation dimension, int rgb)
    {
        // 配置列表必须按同一份表重写，否则下次加载配置时又会被文件里的旧值覆盖
        store(STAR_COLOR_DIMENSIONS, ConfigQueries.putColor(dimension, rgb));
    }

    /**
     * 清除某个维度的显式配色，让它回到自动取色（或自动关闭时的兜底色）。
     *
     * @param dimension 维度 ID
     */
    public static void clearStarColorEntry(ResourceLocation dimension)
    {
        store(STAR_COLOR_DIMENSIONS, ConfigQueries.removeColor(dimension));
    }

    /** 设置流星坠落总开关。 */
    public static void setMeteorEnabled(boolean value)
    {
        meteorEnabled = store(METEOR_ENABLED, value);
    }

    /** 设置触发时间窗起点。 */
    public static void setMeteorWindowStartTicks(int value)
    {
        meteorWindowStartTicks = store(METEOR_WINDOW_START_TICKS, value);
    }

    /** 设置触发时间窗终点。 */
    public static void setMeteorWindowEndTicks(int value)
    {
        meteorWindowEndTicks = store(METEOR_WINDOW_END_TICKS, value);
    }

    /** 设置时间窗内每分钟判定次数。 */
    public static void setMeteorRollsPerMinute(int value)
    {
        meteorRollsPerMinute = store(METEOR_ROLLS_PER_MINUTE, value);
    }

    /** 设置每次判定触发概率（百分比）。 */
    public static void setMeteorChancePerRoll(double value)
    {
        meteorChancePerRoll = store(METEOR_CHANCE_PER_ROLL, value);
    }

    /** 设置全局最小间隔（秒）。 */
    public static void setMeteorCooldownSeconds(int value)
    {
        meteorCooldownSeconds = store(METEOR_COOLDOWN_SECONDS, value);
    }

    /** 设置落点水平散布半径（格）。 */
    public static void setMeteorTargetRadius(int value)
    {
        meteorTargetRadius = store(METEOR_TARGET_RADIUS, value);
    }

    /** 设置水平掠行距离（格，决定下落斜度）。 */
    public static void setMeteorGlideDistance(int value)
    {
        meteorGlideDistance = store(METEOR_GLIDE_DISTANCE, value);
    }

    /** 设置流星生成高度（格，流星在落点上方多少格处生成）。 */
    public static void setMeteorFallHeight(int value)
    {
        meteorFallHeight = store(METEOR_FALL_HEIGHT, value);
    }

    /** 设置下落角度（相对竖直的偏角，度；0 = 关闭「按角度生成」）。 */
    public static void setMeteorApproachAngleDeg(int value)
    {
        meteorApproachAngleDeg = store(METEOR_APPROACH_ANGLE_DEG, value);
    }

    /** 设置落地生成「落星簇」的概率（百分比）。 */
    public static void setMeteorClusterChance(double value)
    {
        meteorClusterChance = store(METEOR_CLUSTER_CHANCE, value);
    }

    /** 设置流星坠入流体时是否掉落星尘（关闭 = 直接消失、不产生产物）。 */
    public static void setMeteorDropDustInFluid(boolean value)
    {
        meteorDropDustInFluid = store(METEOR_DROP_DUST_IN_FLUID, value);
    }

    /** 设置流星生成的落星簇存在时间（刻，0 = 永不消失）。 */
    public static void setMeteorClusterLifetimeTicks(int value)
    {
        meteorClusterLifetimeTicks = store(METEOR_CLUSTER_LIFETIME_TICKS, value);
    }

    /** 设置落星簇破坏时掉落的星尘数量下限。 */
    public static void setMeteorClusterDustMin(int value)
    {
        meteorClusterDustMin = store(METEOR_CLUSTER_DUST_MIN, value);
    }

    /** 设置落星簇破坏时掉落的星尘数量上限。 */
    public static void setMeteorClusterDustMax(int value)
    {
        meteorClusterDustMax = store(METEOR_CLUSTER_DUST_MAX, value);
    }

    /** 设置落星簇破坏时额外掉星引之钥的概率（百分比）。 */
    public static void setMeteorKeyFromClusterChance(double value)
    {
        meteorKeyFromClusterChance = store(METEOR_KEY_FROM_CLUSTER_CHANCE, value);
    }

    /** 设置流星击中玩家时额外掉星引之钥的概率（百分比）。 */
    public static void setMeteorKeyFromImpactChance(double value)
    {
        meteorKeyFromImpactChance = store(METEOR_KEY_FROM_IMPACT_CHANCE, value);
    }

    /** 设置流星击中玩家扣除的生命值。 */
    public static void setMeteorDamage(double value)
    {
        meteorDamage = store(METEOR_DAMAGE, value);
    }

    /** 设置流星是否也对非玩家生物造成伤害。 */
    public static void setMeteorDamageMobs(boolean value)
    {
        meteorDamageMobs = store(METEOR_DAMAGE_MOBS, value);
    }

    /** 设置流星雨总开关。 */
    public static void setMeteorShowerEnabled(boolean value)
    {
        meteorShowerEnabled = store(METEOR_SHOWER_ENABLED, value);
    }

    /** 设置每夜出现流星雨的概率（百分比）。 */
    public static void setMeteorShowerChancePerDay(double value)
    {
        meteorShowerChancePerDay = store(METEOR_SHOWER_CHANCE_PER_DAY, value);
    }

    /** 设置雨窗时长（秒）。 */
    public static void setMeteorShowerDurationSeconds(int value)
    {
        meteorShowerDurationSeconds = store(METEOR_SHOWER_DURATION_SECONDS, value);
    }

    /** 设置雨强（每个玩家簇每次判定生成的流星数）。 */
    public static void setMeteorShowerIntensity(int value)
    {
        meteorShowerIntensity = store(METEOR_SHOWER_INTENSITY, value);
    }

    /** 设置辐射点收束半角（度）。 */
    public static void setMeteorShowerRadiantSpreadDeg(int value)
    {
        meteorShowerRadiantSpreadDeg = store(METEOR_SHOWER_RADIANT_SPREAD_DEG, value);
    }

    /** 设置雨窗内是否替换普通流星。 */
    public static void setMeteorShowerReplaceNormal(boolean value)
    {
        meteorShowerReplaceNormal = store(METEOR_SHOWER_REPLACE_NORMAL, value);
    }

    /** 设置流星雨玩家聚簇半径（格，0 = 自动）。 */
    public static void setMeteorShowerClusterRadius(int value)
    {
        meteorShowerClusterRadius = store(METEOR_SHOWER_CLUSTER_RADIUS, value);
    }

    /** 设置尾迹粒子开关（客户端读取）。 */
    public static void setMeteorTrailParticlesEnabled(boolean value)
    {
        meteorTrailParticlesEnabled = store(METEOR_TRAIL_PARTICLES_ENABLED, value);
    }

    /** 设置每刻尾迹粒子数量（客户端读取）。 */
    public static void setMeteorTrailParticleCount(int value)
    {
        meteorTrailParticleCount = store(METEOR_TRAIL_PARTICLE_COUNT, value);
    }

    /** 设置落地迸发粒子数量（客户端读取）。 */
    public static void setMeteorImpactParticleCount(int value)
    {
        meteorImpactParticleCount = store(METEOR_IMPACT_PARTICLE_COUNT, value);
    }

    /** 设置流星光带开关（客户端读取）。 */
    public static void setMeteorTrailRibbonEnabled(boolean value)
    {
        meteorTrailRibbonEnabled = store(METEOR_TRAIL_RIBBON_ENABLED, value);
    }

    /** 设置占星仪结构搜索总开关。 */
    public static void setSearchEnabled(boolean value)
    {
        searchEnabled = store(SEARCH_ENABLED, value);
    }

    /** 设置结构搜索使用的算法 ID。 */
    public static void setSearchAlgorithmStructure(String value)
    {
        searchAlgorithmStructure = store(SEARCH_ALGORITHM_STRUCTURE, value);
    }

    /** 设置群系搜索使用的算法 ID。 */
    public static void setSearchAlgorithmBiome(String value)
    {
        searchAlgorithmBiome = store(SEARCH_ALGORITHM_BIOME, value);
    }

    /** 设置下发给占星仪界面的结构搜索可选算法列表。 */
    public static void setSearchAlgorithmStructureChoices(String value)
    {
        searchAlgorithmStructureChoices = store(SEARCH_ALGORITHM_STRUCTURE_CHOICES, value);
    }

    /** 设置下发给占星仪界面的群系搜索可选算法列表。 */
    public static void setSearchAlgorithmBiomeChoices(String value)
    {
        searchAlgorithmBiomeChoices = store(SEARCH_ALGORITHM_BIOME_CHOICES, value);
    }

    /** 设置 1 级星引的搜索半径（格）。 */
    public static void setSearchRadiusLevel1(int value)
    {
        searchRadiusLevel1 = store(SEARCH_RADIUS_LEVEL1, value);
    }

    /** 设置 2 级星引的搜索半径（格）。 */
    public static void setSearchRadiusLevel2(int value)
    {
        searchRadiusLevel2 = store(SEARCH_RADIUS_LEVEL2, value);
    }

    /** 设置 3 级星引的搜索半径（格）。 */
    public static void setSearchRadiusLevel3(int value)
    {
        searchRadiusLevel3 = store(SEARCH_RADIUS_LEVEL3, value);
    }

    /** 设置小圆半径（区块）。 */
    public static void setSearchSmallRadiusChunks(int value)
    {
        searchSmallRadiusChunks = store(SEARCH_SMALL_RADIUS_CHUNKS, value);
    }

    /** 设置每 tick 最多处理的圆心数。 */
    public static void setSearchMaxCallsPerTick(int value)
    {
        searchMaxCallsPerTick = store(SEARCH_MAX_CALLS_PER_TICK, value);
    }

    /** 设置每 tick 搜索时间预算（毫秒）。 */
    public static void setSearchTaskBudgetMs(int value)
    {
        searchTaskBudgetMs = store(SEARCH_TASK_BUDGET_MS, value);
    }

    /** 设置是否按 TPS 自适应降速。 */
    public static void setSearchAdaptiveTps(boolean value)
    {
        searchAdaptiveTps = store(SEARCH_ADAPTIVE_TPS, value);
    }

    /** 设置单次调用慢到多少毫秒算慢调用。 */
    public static void setSearchSlowCallMs(int value)
    {
        searchSlowCallMs = store(SEARCH_SLOW_CALL_MS, value);
    }

    /** 设置慢调用冷却换算（每多出多少毫秒跳 1 tick）。 */
    public static void setSearchCooldownPerSlowMs(int value)
    {
        searchCooldownPerSlowMs = store(SEARCH_COOLDOWN_PER_SLOW_MS, value);
    }

    /** 设置单次熔断最多跳过的 tick 数。 */
    public static void setSearchMaxCooldownTicks(int value)
    {
        searchMaxCooldownTicks = store(SEARCH_MAX_COOLDOWN_TICKS, value);
    }

    /** 设置“间距不超过该值时每 tick 只跑 1 个圆心”的间距阈值。 */
    public static void setSearchDensitySpacingTight(int value)
    {
        searchDensitySpacingTight = store(SEARCH_DENSITY_SPACING_TIGHT, value);
    }

    /** 设置“间距不超过该值时每 tick 最多 2 个圆心”的间距阈值。 */
    public static void setSearchDensitySpacingLoose(int value)
    {
        searchDensitySpacingLoose = store(SEARCH_DENSITY_SPACING_LOOSE, value);
    }

    /** 设置平均 tick 耗时满速阈值（毫秒）。 */
    public static void setSearchTickTimeFullMs(int value)
    {
        searchTickTimeFullMs = store(SEARCH_TICK_TIME_FULL_MS, value);
    }

    /** 设置平均 tick 耗时降速阈值（毫秒）。 */
    public static void setSearchTickTimeSlowMs(int value)
    {
        searchTickTimeSlowMs = store(SEARCH_TICK_TIME_SLOW_MS, value);
    }

    /** 设置防饿死的强制推进间隔（tick）。 */
    public static void setSearchMinProgressEveryTicks(int value)
    {
        searchMinProgressEveryTicks = store(SEARCH_MIN_PROGRESS_EVERY_TICKS, value);
    }

    /** 设置单次搜索任务最长时限（秒）。 */
    public static void setSearchMaxTaskSeconds(int value)
    {
        searchMaxTaskSeconds = store(SEARCH_MAX_TASK_SECONDS, value);
    }

    /** 设置搜索冷却（秒，0 = 关闭）。 */
    public static void setSearchCooldownSeconds(int value)
    {
        searchCooldownSeconds = store(SEARCH_COOLDOWN_SECONDS, value);
    }

    /** 设置占星仪借等级的最大距离（格）。 */
    public static void setSearchAstrolabeRange(int value)
    {
        searchAstrolabeRange = store(SEARCH_ASTROLABE_RANGE, value);
    }

    /** 设置每名玩家的已发现记录上限。 */
    public static void setSearchDiscoveryLimitPerPlayer(int value)
    {
        searchDiscoveryLimitPerPlayer = store(SEARCH_DISCOVERY_LIMIT, value);
    }

    /** 设置已发现记录是否全服共享。 */
    public static void setSearchSharedDiscoveries(boolean value)
    {
        searchSharedDiscoveries = store(SEARCH_SHARED_DISCOVERIES, value);
    }

    /** 设置是否显示 ETA。 */
    public static void setSearchShowEta(boolean value)
    {
        searchShowEta = store(SEARCH_SHOW_ETA, value);
    }

    /** 设置 ETA 安全系数（百分比）。 */
    public static void setSearchEtaSafetyPercent(int value)
    {
        searchEtaSafetyPercent = store(SEARCH_ETA_SAFETY_PERCENT, value);
    }

    /** 设置 ETA 刷新间隔（tick）。 */
    public static void setSearchEtaUpdateTicks(int value)
    {
        searchEtaUpdateTicks = store(SEARCH_ETA_UPDATE_TICKS, value);
    }

    /** 设置群系模式的采样步长（格）。 */
    public static void setSearchBiomeSamplingInterval(int value)
    {
        searchBiomeSamplingInterval = store(SEARCH_BIOME_SAMPLING_INTERVAL, value);
    }

    /** 设置“同一片群系”的最小间距（格）。 */
    public static void setSearchBiomeMinSeparation(int value)
    {
        searchBiomeMinSeparation = store(SEARCH_BIOME_MIN_SEPARATION, value);
    }

    /** 设置「全高度」档的采样步长（格）。 */
    public static void setSearchBiomeVerticalStep(int value)
    {
        searchBiomeVerticalStep = store(SEARCH_BIOME_VERTICAL_STEP, value);
    }

    /** 设置引路星总开关。 */
    public static void setGuidingStarEnabled(boolean value)
    {
        guidingStarEnabled = store(GUIDING_STAR_ENABLED, value);
    }

    /** 设置高空投放高度（格）。 */
    public static void setGuidingSkyHeight(int value)
    {
        guidingSkyHeight = store(GUIDING_SKY_HEIGHT, value);
    }

    /** 设置高空落点水平散布半径（格）。 */
    public static void setGuidingHorizontalSpread(int value)
    {
        guidingHorizontalSpread = store(GUIDING_HORIZONTAL_SPREAD, value);
    }

    /** 设置流星形态下坠速度上限（格/tick）。 */
    public static void setGuidingGlideFallSpeed(double value)
    {
        guidingGlideFallSpeed = store(GUIDING_GLIDE_FALL_SPEED, value);
    }

    /** 设置「星云滑行」最长持续秒数。 */
    public static void setGuidingGlideSeconds(int value)
    {
        guidingGlideSeconds = store(GUIDING_GLIDE_SECONDS, value);
    }

    /** 设置触地模式自上而下的检测半径（格）。 */
    public static void setGuidingGroundScanRadius(int value)
    {
        guidingGroundScanRadius = store(GUIDING_GROUND_SCAN_RADIUS, value);
    }

    /** 设置流星形态尾迹开关（客户端读取）。 */
    public static void setGuidingTrailParticlesEnabled(boolean value)
    {
        guidingTrailParticlesEnabled = store(GUIDING_TRAIL_PARTICLES_ENABLED, value);
    }

    /** 设置流星形态每刻尾迹粒子数量（客户端读取）。 */
    public static void setGuidingTrailParticleCount(int value)
    {
        guidingTrailParticleCount = store(GUIDING_TRAIL_PARTICLE_COUNT, value);
    }

    /** 设置引路星颜色（0xRRGGBB；配置界面的预设色板走这个入口）。 */
    public static void setGuidingColorRgb(int rgb)
    {
        guidingColor = ConfigQueries.parseColor(store(GUIDING_COLOR, ConfigQueries.hex(rgb)), DEFAULT_GUIDING_COLOR_RGB);
    }

    /**
     * 设置引导系统总开关（配置界面「引导」栏目走这个入口）。
     *
     * <p>关闭后 {@code GuideService#award} 直接返回，不再授予进度、也不再发提示；
     * 已经授予的 advancement 保持原样，不会被撤销。</p>
     *
     * @param value 是否开启
     */
    public static void setGuideEnabled(boolean value)
    {
        guideEnabled = store(GUIDE_ENABLED, value);
    }

    /**
     * 设置星引手记的自动补发开关（配置界面「引导」栏目走这个入口）。
     *
     * <p>关闭后，玩家首次登录不再收到静默补发的书；合成表与命令两条路不受影响。</p>
     *
     * @param value 是否自动补发
     */
    public static void setGuideAutoGiveBook(boolean value)
    {
        guideAutoGiveBook = store(GUIDE_AUTO_GIVE_BOOK, value);
    }

    /**
     * 设置星锚总开关（配置界面「星锚」栏目走这个入口）。
     *
     * @param value 是否启用
     */
    public static void setAnchorEnabled(boolean value)
    {
        anchorEnabled = store(ANCHOR_ENABLED, value);
    }

    /**
     * 判断某个维度是否允许激活新的星引（黑名单优先；白名单为空 = 不限制）。
     *
     * <p>只拦新的激活：已经激活的星引不经过这个判定，照常工作。</p>
     *
     * @param dimension 当前维度 ID
     * @return 允许激活返回 {@code true}
     */
    public static boolean activationAllowed(ResourceLocation dimension)
    {
        return ConfigQueries.activationAllowed(dimension);
    }

    /** 取白名单解析后的维度集合（配置界面显示当前是否在名单里用）。 */
    public static Set<ResourceLocation> activationWhitelist()
    {
        return ConfigQueries.activationWhitelist();
    }

    /** 取黑名单解析后的维度集合（配置界面显示当前是否在名单里用）。 */
    public static Set<ResourceLocation> activationBlacklist()
    {
        return ConfigQueries.activationBlacklist();
    }

    /**
     * 设置星引激活白名单（配置界面维度选择子屏走这个入口）。
     *
     * <p>写入时同时重建解析缓存，并保留当前黑名单不变；非法维度 ID 由解析阶段跳过并记日志。</p>
     *
     * @param entries 每行一个维度 ID
     */
    public static void setActivationDimensionWhitelist(List<String> entries)
    {
        List<String> copy = List.copyOf(entries);
        store(ACTIVATION_DIMENSION_WHITELIST, copy);
        ConfigQueries.replaceActivationDimensions(copy, ConfigQueries.activationBlacklistEntries());
    }

    /**
     * 设置星引激活黑名单（配置界面维度选择子屏走这个入口）。
     *
     * <p>写入时同时重建解析缓存，并保留当前白名单不变；非法维度 ID 由解析阶段跳过并记日志。</p>
     *
     * @param entries 每行一个维度 ID
     */
    public static void setActivationDimensionBlacklist(List<String> entries)
    {
        List<String> copy = List.copyOf(entries);
        store(ACTIVATION_DIMENSION_BLACKLIST, copy);
        ConfigQueries.replaceActivationDimensions(ConfigQueries.activationWhitelistEntries(), copy);
    }

    /**
     * 取流星坠落地点的**原始字符串条目**（编辑界面显示用）。
     *
     * @return 每条形如 {@code 维度ID=群系ID1,群系ID2} 的不可变列表
     */
    public static List<String> meteorVenueEntryList()
    {
        return ConfigQueries.venueEntries();
    }

    /**
     * 设置流星坠落地点清单（**唯一的地点表写入口**）。
     *
     * <p>内部做的事：解析成「维度 → 规则」缓存 + 把原始字符串写回 spec。
     * 编辑界面逐行给出文本即可，解析失败的行只记警告并被跳过（与文件加载同一条路径）。</p>
     *
     * @param entries 每条形如 {@code 维度ID=群系1,群系2}，行尾可追加
     *                {@code ;window=起:止;chance=百分比;rolls=次数;cooldown=秒;radius=格}
     */
    public static void setMeteorVenues(List<String> entries)
    {
        List<String> copy = List.copyOf(entries);
        ConfigQueries.replaceVenues(copy);
        store(METEOR_VENUES, copy);
    }

    /**
     * 判断某个维度是否被流星事件「启用」（即出现在地点清单里）。
     *
     * @param dimension 维度 ID
     * @return 在清单里返回 {@code true}
     */
    public static boolean meteorDimensionConfigured(ResourceLocation dimension)
    {
        return ConfigQueries.meteorDimensionConfigured(dimension);
    }

    /**
     * 判断某维度的某群系是否允许触发流星。
     *
     * <p>维度不在清单里一律不允许；群系集合为空表示该维度全群系（{@code *}）。</p>
     *
     * @param dimension 维度 ID
     * @param biome     群系 ID
     * @return 允许触发返回 {@code true}
     */
    public static boolean meteorVenueAllows(ResourceLocation dimension, ResourceLocation biome)
    {
        return ConfigQueries.meteorVenueAllows(dimension, biome);
    }

    /**
     * 取某个维度的流星规则（**触发判定的主入口**）。
     *
     * @param dimension 维度 ID
     * @return 该维度的规则；维度不在地点清单里时返回 {@code null}
     */
    @Nullable
    public static MeteorRule meteorRule(ResourceLocation dimension)
    {
        return ConfigQueries.meteorRule(dimension);
    }

    /**
     * 判断一天中的某个时刻是否落在时间窗内。
     *
     * <p>窗口按 {@code dayTime % 24000} 计算；起点 ≤ 终点时为普通区间（含头不含尾），
     * 起点 &gt; 终点时视为跨过午夜的窗口（例如 22000~1300 表示深夜段）。
     * 全局窗口与维度规则里的 {@code window=} 共用这一份判定，保证两边语义一致。</p>
     *
     * @param start     窗口起点（0~23999）
     * @param end       窗口终点（1~24000，不含）
     * @param timeOfDay 当天时刻（已取模 24000）
     * @return 在窗口内返回 {@code true}
     */
    public static boolean meteorWindowContains(int start, int end, long timeOfDay)
    {
        return ConfigQueries.meteorWindowContains(start, end, timeOfDay);
    }

    /**
     * 取某个维度的星星颜色。
     *
     * <p>优先级：{@code starfield.colors.dimensions} 里该维度自己的条目 →
     * {@code starfield.colors.autoByNamespace} 开启时按命名空间自动取色（同模组同色）→
     * 兜底色 {@code starfield.colors.default}。颜色属于“星星所在的世界”，与玩家现在站在
     * 哪个世界无关，因此观星时切到别的星维度，颜色会跟着那个世界的规则走。</p>
     *
     * @param dimension 星星所属的维度 ID
     * @return 0xRRGGBB 形式的颜色
     */
    public static int starColor(ResourceLocation dimension)
    {
        return ConfigQueries.colorFor(dimension, starColorDefault, starColorAutoByNamespace);
    }

    /**
     * 把所有配置项恢复为出厂默认值（只改内存，落盘见 {@link #saveToDisk()}）。
     *
     * <p>默认值全部取自本类顶部的 {@code DEFAULT_*} 常量，与 {@code define / defineInRange}
     * 使用的是同一份数据，改默认值时只需改常量。</p>
     */
    public static void resetToDefaults()
    {
        setStargazingEnabled(DEFAULT_STARGAZING_ENABLED);
        setStargazingEntryPitch(DEFAULT_STARGAZING_ENTRY_PITCH_DEGREES);
        setTeleportHoldSeconds(DEFAULT_HOLD_SECONDS);
        setTeleportAimRadiusPixels(DEFAULT_AIM_RADIUS_PIXELS);
        setTeleportFovShrinkDegrees(DEFAULT_FOV_SHRINK_DEGREES);
        setZoomFovShrinkDegrees(DEFAULT_ZOOM_FOV_SHRINK_DEGREES);
        setTeleportStarMinBrightness(DEFAULT_STAR_MIN_BRIGHTNESS);
        setAllowGnetumHudCache(DEFAULT_ALLOW_GNETUM_HUD_CACHE);
        setPreviewGhostEnabled(DEFAULT_PREVIEW_GHOST_ENABLED);
        setPreviewGhostCycleSeconds(DEFAULT_PREVIEW_GHOST_CYCLE_SECONDS);
        setPreviewGhostOpacity(DEFAULT_PREVIEW_GHOST_OPACITY);
        setPreviewThroughWalls(DEFAULT_PREVIEW_THROUGH_WALLS);
        setPreviewHudEnabled(DEFAULT_PREVIEW_HUD_ENABLED);
        setPreviewHudMaxRows(DEFAULT_PREVIEW_HUD_MAX_ROWS);
        setPreviewHudDetailDefault(DEFAULT_PREVIEW_HUD_DETAIL_DEFAULT);
        setPreviewDurationSeconds(DEFAULT_PREVIEW_DURATION_SECONDS);
        setPreviewCycleNeedsSneak(DEFAULT_PREVIEW_CYCLE_NEEDS_SNEAK);
        setTeleportDissonanceEnabled(DEFAULT_DISSONANCE_ENABLED);
        setTeleportDissonanceAfterglowSeconds(DEFAULT_DISSONANCE_AFTERGLOW_SECONDS);
        setTeleportGravityDisorderSeconds(DEFAULT_GRAVITY_DISORDER_SECONDS);
        setTeleportGravityDisorderRandomPercent(DEFAULT_GRAVITY_DISORDER_RANDOM_PERCENT);
        setTeleportHealthCostPercent(DEFAULT_HEALTH_COST_PERCENT);
        setTeleportWeaknessSeconds(DEFAULT_WEAKNESS_SECONDS);
        setTeleportSearchRadius(DEFAULT_SEARCH_RADIUS);
        setTeleportCostInCreative(DEFAULT_COST_IN_CREATIVE);
        setTeleportRequireStandingOnCore(DEFAULT_REQUIRE_STANDING_ON_CORE);
        setTeleportCrossDimensionEnabled(DEFAULT_CROSS_DIMENSION_ENABLED);
        setTeleportAutoIgnoreMissing(DEFAULT_AUTO_IGNORE_MISSING);
        setTeleportSoundEnabled(DEFAULT_SOUND_ENABLED);
        setTeleportParticlesEnabled(DEFAULT_PARTICLES_ENABLED);
        setTeleportArrivalParticleCount(DEFAULT_ARRIVAL_PARTICLE_COUNT);
        setTeleportDepartureParticleCount(DEFAULT_DEPARTURE_PARTICLE_COUNT);
        setMirrorEnabled(DEFAULT_MIRROR_ENABLED);
        setMirrorMaxCharge(DEFAULT_MIRROR_MAX_CHARGE);
        setMirrorChargeCostPerUse(DEFAULT_MIRROR_CHARGE_COST);
        setMirrorBreakOnEmpty(DEFAULT_MIRROR_BREAK_ON_EMPTY);
        setMirrorChargeItem(DEFAULT_MIRROR_CHARGE_ITEM);
        setMirrorChargeItemCount(DEFAULT_MIRROR_CHARGE_ITEM_COUNT);
        setMirrorCooldownSeconds(DEFAULT_MIRROR_COOLDOWN_SECONDS);
        setMirrorUseSeconds(DEFAULT_MIRROR_USE_SECONDS);
        setMirrorDissonanceEnabled(DEFAULT_MIRROR_DISSONANCE_ENABLED);
        setRenameOwnerOnly(DEFAULT_RENAME_OWNER_ONLY);
        setShareOwnerOnly(DEFAULT_SHARE_OWNER_ONLY);
        setBreakOwnerOnly(DEFAULT_BREAK_OWNER_ONLY);
        setDomainEnabled(DEFAULT_DOMAIN_ENABLED);
        setDomainMinLevel(DEFAULT_DOMAIN_MIN_LEVEL);
        setDomainRadiusLevel1(DEFAULT_DOMAIN_RADIUS_LEVEL1);
        setDomainRadiusLevel2(DEFAULT_DOMAIN_RADIUS_LEVEL2);
        setDomainRadiusLevel3(DEFAULT_DOMAIN_RADIUS_LEVEL3);
        setDomainVerticalRadius(DEFAULT_DOMAIN_VERTICAL_RADIUS);
        setDomainHintEnabled(DEFAULT_DOMAIN_HINT_ENABLED);
        setDomainFallDamageProtection(DEFAULT_DOMAIN_FALL_DAMAGE_PROTECTION);
        setDomainSpawnProtection(DEFAULT_DOMAIN_SPAWN_PROTECTION);
        setDomainSpawnMonstersOnly(DEFAULT_DOMAIN_SPAWN_MONSTERS_ONLY);
        setDomainSpawnBlockChunkGeneration(DEFAULT_DOMAIN_SPAWN_BLOCK_CHUNK_GENERATION);
        setDomainSpawnBlockSpawners(DEFAULT_DOMAIN_SPAWN_BLOCK_SPAWNERS);
        setDomainExplosionProtection(DEFAULT_DOMAIN_EXPLOSION_PROTECTION);
        setStabilityEnabled(DEFAULT_STABILITY_ENABLED);
        setStabilityInitial(DEFAULT_STABILITY_INITIAL);
        setStabilityMax(DEFAULT_STABILITY_MAX);
        setStabilityMin(DEFAULT_STABILITY_MIN);
        setStabilityDamageMultiplier(DEFAULT_STABILITY_DAMAGE_MULTIPLIER);
        setStabilityUsePercentRecovery(DEFAULT_STABILITY_USE_PERCENT_RECOVERY);
        setStabilityFixedRecovery(DEFAULT_STABILITY_FIXED_RECOVERY);
        setStabilityPercentRecovery(DEFAULT_STABILITY_PERCENT_RECOVERY);
        setStabilityFirstRecoverySeconds(DEFAULT_STABILITY_FIRST_RECOVERY_SECONDS);
        setStabilityRepeatRecoverySeconds(DEFAULT_STABILITY_REPEAT_RECOVERY_SECONDS);
        setStabilityRepairMaterials(DEFAULT_STABILITY_REPAIR_MATERIALS);
        setMineAirPenalty(DEFAULT_MINE_AIR_PENALTY);
        setFlavorEnabled(DEFAULT_FLAVOR_ENABLED);
        setFlavorMaxKindsPerCore(DEFAULT_FLAVOR_MAX_KINDS);
        setFlavorHudEnabled(DEFAULT_FLAVOR_HUD_ENABLED);
        setFlavorOwnerOnly(DEFAULT_FLAVOR_OWNER_ONLY);
        setStarfieldRadius(DEFAULT_STARFIELD_RADIUS);
        setStarfieldLayers(DEFAULT_STARFIELD_LAYERS);
        setStarfieldMaxElevationDeg(DEFAULT_STARFIELD_MAX_ELEVATION);
        setStarfieldMinAngleDeg(DEFAULT_STARFIELD_MIN_ANGLE);
        setStarfieldCoreSize(DEFAULT_STARFIELD_CORE_SIZE);
        setStarfieldSprite(DEFAULT_STARFIELD_SPRITE);
        setStarfieldSingleSky(DEFAULT_STARFIELD_SINGLE_SKY);
        setStarfieldTransitionEnabled(DEFAULT_STARFIELD_TRANSITION_ENABLED);
        setStarfieldTransitionCeremonial(DEFAULT_STARFIELD_TRANSITION_CEREMONIAL);
        setStarfieldEnterSeconds(DEFAULT_STARFIELD_ENTER_SECONDS);
        setStarfieldExitSeconds(DEFAULT_STARFIELD_EXIT_SECONDS);
        setStarfieldSwitchSeconds(DEFAULT_STARFIELD_SWITCH_SECONDS);
        setStarfieldQuickExitSeconds(DEFAULT_STARFIELD_QUICK_EXIT_SECONDS);
        setStarfieldSweepDegrees(DEFAULT_STARFIELD_SWEEP_DEGREES);
        setStarfieldPoleTiltDeg(DEFAULT_STARFIELD_POLE_TILT_DEGREES);
        setStarfieldHorizonFadeDeg(DEFAULT_STARFIELD_HORIZON_FADE_DEGREES);
        setStarColorDefault(DEFAULT_STAR_COLOR_DEFAULT);
        setStarColorAutoByNamespace(DEFAULT_STAR_COLOR_AUTO_BY_NAMESPACE);
        // 维度配色列表整体回退成“原版三维”的默认条目，手工追加的维度也一并清空
        store(STAR_COLOR_DIMENSIONS, DEFAULT_STAR_COLOR_ENTRIES);
        ConfigQueries.replaceColors(DEFAULT_STAR_COLOR_ENTRIES);
        // 星引激活维度限制：两条名单一起回退成空（与未加此功能前一致）
        setActivationDimensionWhitelist(DEFAULT_ACTIVATION_DIMENSION_WHITELIST);
        setActivationDimensionBlacklist(DEFAULT_ACTIVATION_DIMENSION_BLACKLIST);
        // 流星坠落：数值回退 + 地点清单回退成“主世界全群系”
        setMeteorEnabled(DEFAULT_METEOR_ENABLED);
        setMeteorWindowStartTicks(DEFAULT_METEOR_WINDOW_START_TICKS);
        setMeteorWindowEndTicks(DEFAULT_METEOR_WINDOW_END_TICKS);
        setMeteorRollsPerMinute(DEFAULT_METEOR_ROLLS_PER_MINUTE);
        setMeteorChancePerRoll(DEFAULT_METEOR_CHANCE_PER_ROLL);
        setMeteorCooldownSeconds(DEFAULT_METEOR_COOLDOWN_SECONDS);
        setMeteorTargetRadius(DEFAULT_METEOR_TARGET_RADIUS);
        setMeteorGlideDistance(DEFAULT_METEOR_GLIDE_DISTANCE);
        setMeteorFallHeight(DEFAULT_METEOR_FALL_HEIGHT);
        setMeteorApproachAngleDeg(DEFAULT_METEOR_APPROACH_ANGLE_DEG);
        setMeteorClusterChance(DEFAULT_METEOR_CLUSTER_CHANCE);
        setMeteorDropDustInFluid(DEFAULT_METEOR_DROP_DUST_IN_FLUID);
        setMeteorClusterLifetimeTicks(DEFAULT_METEOR_CLUSTER_LIFETIME_TICKS);
        setMeteorClusterDustMin(DEFAULT_METEOR_CLUSTER_DUST_MIN);
        setMeteorClusterDustMax(DEFAULT_METEOR_CLUSTER_DUST_MAX);
        setMeteorKeyFromClusterChance(DEFAULT_METEOR_KEY_FROM_CLUSTER_CHANCE);
        setMeteorKeyFromImpactChance(DEFAULT_METEOR_KEY_FROM_IMPACT_CHANCE);
        setMeteorDamage(DEFAULT_METEOR_DAMAGE);
        setMeteorDamageMobs(DEFAULT_METEOR_DAMAGE_MOBS);
        setMeteorShowerEnabled(DEFAULT_METEOR_SHOWER_ENABLED);
        setMeteorShowerChancePerDay(DEFAULT_METEOR_SHOWER_CHANCE_PER_DAY);
        setMeteorShowerDurationSeconds(DEFAULT_METEOR_SHOWER_DURATION_SECONDS);
        setMeteorShowerIntensity(DEFAULT_METEOR_SHOWER_INTENSITY);
        setMeteorShowerRadiantSpreadDeg(DEFAULT_METEOR_SHOWER_RADIANT_SPREAD_DEG);
        setMeteorShowerReplaceNormal(DEFAULT_METEOR_SHOWER_REPLACE_NORMAL);
        setMeteorShowerClusterRadius(DEFAULT_METEOR_SHOWER_CLUSTER_RADIUS);
        setMeteorTrailParticlesEnabled(DEFAULT_METEOR_TRAIL_PARTICLES_ENABLED);
        setMeteorTrailParticleCount(DEFAULT_METEOR_TRAIL_PARTICLE_COUNT);
        setMeteorImpactParticleCount(DEFAULT_METEOR_IMPACT_PARTICLE_COUNT);
        setMeteorTrailRibbonEnabled(DEFAULT_METEOR_TRAIL_RIBBON_ENABLED);
        setMeteorVenues(DEFAULT_METEOR_VENUES);
        // 占星仪结构搜索：全部回退到等级默认半径与默认节奏
        setSearchEnabled(DEFAULT_SEARCH_ENABLED);
        setSearchAlgorithmStructure(DEFAULT_SEARCH_ALGORITHM);
        setSearchAlgorithmBiome(DEFAULT_SEARCH_ALGORITHM);
        setSearchAlgorithmStructureChoices(DEFAULT_SEARCH_ALGORITHM_CHOICES);
        setSearchAlgorithmBiomeChoices(DEFAULT_SEARCH_ALGORITHM_CHOICES);
        setSearchRadiusLevel1(DEFAULT_SEARCH_RADIUS_LEVEL1);
        setSearchRadiusLevel2(DEFAULT_SEARCH_RADIUS_LEVEL2);
        setSearchRadiusLevel3(DEFAULT_SEARCH_RADIUS_LEVEL3);
        setSearchSmallRadiusChunks(DEFAULT_SEARCH_SMALL_RADIUS_CHUNKS);
        setSearchMaxCallsPerTick(DEFAULT_SEARCH_MAX_CALLS_PER_TICK);
        setSearchTaskBudgetMs(DEFAULT_SEARCH_TASK_BUDGET_MS);
        setSearchAdaptiveTps(DEFAULT_SEARCH_ADAPTIVE_TPS);
        setSearchSlowCallMs(DEFAULT_SEARCH_SLOW_CALL_MS);
        setSearchCooldownPerSlowMs(DEFAULT_SEARCH_COOLDOWN_PER_SLOW_MS);
        setSearchMaxCooldownTicks(DEFAULT_SEARCH_MAX_COOLDOWN_TICKS);
        setSearchDensitySpacingTight(DEFAULT_SEARCH_DENSITY_SPACING_TIGHT);
        setSearchDensitySpacingLoose(DEFAULT_SEARCH_DENSITY_SPACING_LOOSE);
        setSearchTickTimeFullMs(DEFAULT_SEARCH_TICK_TIME_FULL_MS);
        setSearchTickTimeSlowMs(DEFAULT_SEARCH_TICK_TIME_SLOW_MS);
        setSearchMinProgressEveryTicks(DEFAULT_SEARCH_MIN_PROGRESS_EVERY_TICKS);
        setSearchMaxTaskSeconds(DEFAULT_SEARCH_MAX_TASK_SECONDS);
        setSearchCooldownSeconds(DEFAULT_SEARCH_COOLDOWN_SECONDS);
        setSearchAstrolabeRange(DEFAULT_SEARCH_ASTROLABE_RANGE);
        setSearchDiscoveryLimitPerPlayer(DEFAULT_SEARCH_DISCOVERY_LIMIT);
        setSearchSharedDiscoveries(DEFAULT_SEARCH_SHARED_DISCOVERIES);
        setSearchShowEta(DEFAULT_SEARCH_SHOW_ETA);
        setSearchEtaSafetyPercent(DEFAULT_SEARCH_ETA_SAFETY_PERCENT);
        setSearchEtaUpdateTicks(DEFAULT_SEARCH_ETA_UPDATE_TICKS);
        setSearchBiomeSamplingInterval(DEFAULT_SEARCH_BIOME_SAMPLING_INTERVAL);
        setSearchBiomeMinSeparation(DEFAULT_SEARCH_BIOME_MIN_SEPARATION);
        setSearchBiomeVerticalStep(DEFAULT_SEARCH_BIOME_VERTICAL_STEP);
        // 引路星：两种落点模式共用的数值与视觉项回退到默认值
        setGuidingStarEnabled(DEFAULT_GUIDING_STAR_ENABLED);
        setGuidingSkyHeight(DEFAULT_GUIDING_SKY_HEIGHT);
        setGuidingHorizontalSpread(DEFAULT_GUIDING_HORIZONTAL_SPREAD);
        setGuidingGlideFallSpeed(DEFAULT_GUIDING_GLIDE_FALL_SPEED);
        setGuidingGlideSeconds(DEFAULT_GUIDING_GLIDE_SECONDS);
        setGuidingGroundScanRadius(DEFAULT_GUIDING_GROUND_SCAN_RADIUS);
        setGuidingTrailParticlesEnabled(DEFAULT_GUIDING_TRAIL_PARTICLES_ENABLED);
        setGuidingTrailParticleCount(DEFAULT_GUIDING_TRAIL_PARTICLE_COUNT);
        setGuidingColorRgb(DEFAULT_GUIDING_COLOR_RGB);
        setGuideEnabled(DEFAULT_GUIDE_ENABLED);
        setGuideAutoGiveBook(DEFAULT_GUIDE_AUTO_GIVE_BOOK);
        setAnchorEnabled(DEFAULT_ANCHOR_ENABLED);
    }

    /** 把内存里的配置写回 toml（实现在 {@link ConfigIO}，这里保留公开入口给界面与调用点）。 */
    public static void saveToDisk()
    {
        ConfigIO.saveToDisk();
    }

    /**
     * 按星引等级取对应的搜索半径（格）。
     *
     * <p>等级由结构 JSON 定义、激活时写进 {@code StarEntry#level()}；占星仪只是“借”它，
     * 所以半径永远由星引决定，占星仪本身不持有等级。3 级以上统一按 3 级处理。</p>
     *
     * @param level 星引等级（小于 1 时按 1 级）
     * @return 搜索半径（格）
     */
    public static int searchRadiusForLevel(int level)
    {
        return ConfigQueries.searchRadiusForLevel(level);
    }

    /**
     * 按星引等级取领域水平半径（格，0 = 该等级不产生领域）。
     *
     * <p>与 {@link #searchRadiusForLevel(int)} 同构：等级由结构 JSON 定义、激活时写进
     * {@code StarEntry#level()}，领域只是“读”它，星核自己并不持有半径。3 级以上统一按 3 级处理。</p>
     *
     * @param level 星引等级（小于 1 时按 1 级）
     * @return 领域水平半径（格）；{@code 0} 表示不产生领域
     */
    public static int domainRadiusForLevel(int level)
    {
        return ConfigQueries.domainRadiusForLevel(level);
    }
}
