package com.glasstarnight.starwardhearth.config;

import com.glasstarnight.starwardhearth.Config;
import java.util.List;
import net.minecraftforge.common.ForgeConfigSpec;

/** 流星坠落域的默认常量与配置项定义。
 *
 * <p>由 {@code Config} 用共享 Builder 按 {@link #define} 的顺序装配，
 * 默认常量随域一起放在这里；运行时读取仍走 {@code Config} 的静态字段与 setter。</p>
 */
public final class ConfigMeteor
{
    private ConfigMeteor() {}

    /*
     * ======================== 流星坠落 ========================
     * 夜间随机事件：满足「时间窗 + 维度群系清单 + 每分钟概率」时，在随机玩家头顶生成流星实体。
     * 时间 / 概率 / 地点 / 伤害都是服务端权威数值；尾迹与落地粒子是客户端视觉（各看各的）。
     * 触发判定每维度每游戏刻只掷一次随机数，地点清单在加载时解析成「维度 → 群系集合」缓存，
     * 运行期不做任何字符串解析，不会造成服务器卡顿。
     */

    /** 默认启用流星坠落。 */
    public static final boolean DEFAULT_METEOR_ENABLED = true;

    /** 默认触发时间窗起点（dayTime % 24000）：13000（原版夜晚开始）。 */
    public static final int DEFAULT_METEOR_WINDOW_START_TICKS = 13000;

    /** 默认触发时间窗终点（不含）：23000（原版黎明前）。 */
    public static final int DEFAULT_METEOR_WINDOW_END_TICKS = 23000;

    /** 默认每分钟判定次数：10（每 6 秒掷一次骰，最快一分钟十次判定）。 */
    public static final int DEFAULT_METEOR_ROLLS_PER_MINUTE = 10;

    /** 默认每次判定的触发概率（百分比）：75——配合 10 次/分钟，期望约 3 颗流星/分钟（再被冷却限流）。 */
    public static final double DEFAULT_METEOR_CHANCE_PER_ROLL = 75.0D;

    /** 默认全局最小间隔（秒）：5——密集判定下的主限流器；想玩「流星雨」就把它调到 0。 */
    public static final int DEFAULT_METEOR_COOLDOWN_SECONDS = 5;

    /** 默认流星对非玩家生物也造成伤害（伤害值同 {@link #DEFAULT_METEOR_DAMAGE}）。 */
    public static final boolean DEFAULT_METEOR_DAMAGE_MOBS = true;

    /** 默认落点水平散布半径（格）：60——流星落在随机玩家周围多大范围内。 */
    public static final int DEFAULT_METEOR_TARGET_RADIUS = 60;

    /**
     * 默认水平掠行距离（格）：48——起点在落点水平方向约 0.75~1.25 倍处（36~60 格），
     * 配合默认 96 格的生成高度，轨迹相对竖直偏角约 21°~32°，斜掠感明显。
     */
    public static final int DEFAULT_METEOR_GLIDE_DISTANCE = 48;

    /**
     * 默认流星生成高度（格）：96——流星在落点上方这么多格处生成。
     *
     * <p><b>这是"斜度"的另一半</b>：以前的起点贴在最高建筑上方（与地表落差近 290 格），
     * 再高的水平掠行也几乎看不出斜度；压到 96 格后，水平 : 垂直 ≈ 1 : 2，
     * 流星才会像一道斜线划入；再高（上限 160）会更像从高处直坠。</p>
     */
    public static final int DEFAULT_METEOR_FALL_HEIGHT = 96;

    /**
     * 默认下落角度（相对竖直的偏角，度）：0。
     *
     * <p>0 = **关闭「按角度生成」**，沿用「水平掠行距离」的 0.75~1.25 倍随机决定水平
     * 距离（旧行为，向后兼容）。第 7 次修改曾把默认改成 65° 的浅掠长弧（见 ProjectNote
     * 流星节），作者实机看过后**改回 0**——浅掠更像插画里的流星，但少了原版那种
     * 「从天上砸下来」的重量感。玩家仍可自行调到 0~75。</p>
     */
    public static final int DEFAULT_METEOR_APPROACH_ANGLE_DEG = 0;

    /** 默认落地生成「落星簇」的概率（百分比）：90，其余概率直接掉落「落星尘」。 */
    /**
     *
     * <p>落星簇是落星尘的主要来源（破坏后 2~4 枚，另有小概率掉星引之钥），而落星尘是
     * 星核 / 占星仪的唯一合成材料。默认值从 35 提到 90，配合「引导系统」让新玩家
     * 在头几个夜晚就能攒够第一座星引的本钱；想还原早期手感就调回 35。</p>
     */
    public static final double DEFAULT_METEOR_CLUSTER_CHANCE = 90.0D;

    /**
     * 默认关闭：流星坠入流体时直接消失，不产生任何产物。
     *
     * <p>打开后改为掉落一枚星尘（仍不结落星簇——落星簇会把水格整格覆盖掉）。</p>
     */
    public static final boolean DEFAULT_METEOR_DROP_DUST_IN_FLUID = false;

    /**
     * 默认流星生成的落星簇存在时间（刻）：24000（一个游戏日 = 20 分钟）。
     *
     * <p>0 = 永不消失。只作用于流星新生成的簇，玩家放置 / 旧存档里已有的簇不受时限；
     * 到期照常弹出星尘与星引之钥（复用 {@code dropClusterLoot}），不是无声消失。</p>
     */
    public static final int DEFAULT_METEOR_CLUSTER_LIFETIME_TICKS = 24000;

    /** 默认一座落星簇被破坏时掉落的星尘数量区间（含两端）：2~6。 */
    public static final int DEFAULT_METEOR_CLUSTER_DUST_MIN = 2;

    public static final int DEFAULT_METEOR_CLUSTER_DUST_MAX = 6;

    /** 默认破坏落星簇时额外掉出「星引之钥」的概率（百分比）：20。 */
    public static final double DEFAULT_METEOR_KEY_FROM_CLUSTER_CHANCE = 20.0D;

    /** 默认流星击中玩家时额外掉出「星引之钥」的概率（百分比）：100。 */
    public static final double DEFAULT_METEOR_KEY_FROM_IMPACT_CHANCE = 100.0D;

    /** 默认流星击中玩家扣除的生命值（半颗心 = 1）：4，即两颗心。 */
    public static final double DEFAULT_METEOR_DAMAGE = 4.0D;

    /** 默认启用流星雨。 */
    public static final boolean DEFAULT_METEOR_SHOWER_ENABLED = true;

    /** 默认每夜出现流星雨的概率（百分比）：10，约每十个游戏日一场，值得抬头等。 */
    public static final double DEFAULT_METEOR_SHOWER_CHANCE_PER_DAY = 10.0D;

    /** 默认雨窗时长（秒）：120，两个游戏分钟，约占默认夜窗（13000~23000）的四分之一。 */
    public static final int DEFAULT_METEOR_SHOWER_DURATION_SECONDS = 120;

    /** 默认雨强（每个玩家簇每次判定生成的流星数）：5。 */
    public static final int DEFAULT_METEOR_SHOWER_INTENSITY = 5;

    /** 默认辐射点收束半角（度）：5。 */
    public static final int DEFAULT_METEOR_SHOWER_RADIANT_SPREAD_DEG = 5;

    /** 默认雨窗内替换普通流星：开启，避免雨窗内两种节拍叠加成双倍密度。 */
    public static final boolean DEFAULT_METEOR_SHOWER_REPLACE_NORMAL = true;

    /** 默认聚簇半径（格）：0 表示自动取 2 × 落点散布半径。 */
    public static final int DEFAULT_METEOR_SHOWER_CLUSTER_RADIUS = 0;

    /** 默认尾迹粒子开启（客户端读取）。 */
    public static final boolean DEFAULT_METEOR_TRAIL_PARTICLES_ENABLED = true;

    /** 默认每刻尾迹粒子数量（客户端读取）：9。 */
    public static final int DEFAULT_METEOR_TRAIL_PARTICLE_COUNT = 9;

    /** 默认落地迸发粒子数量（客户端读取）：32。 */
    public static final int DEFAULT_METEOR_IMPACT_PARTICLE_COUNT = 32;

    /**
     * 默认开启流星身后的光带（客户端读取）。
     *
     * <p>光带是纯客户端视觉：它画在流星背后那条渐隐的痕上，和玩法无关，
     * 所以开关只挂在客户端，不进服务端规则。</p>
     *
     * <p><b>默认关闭</b>：没有光影时，那层柔光偏「现代」，和原版的方块质感不合；
     * 纯粒子版（本体 + 一串小火星）更像原版。**装了光影的玩家可以自己打开**——
     * 那层柔光在光影下才好看，所以开关留着，位置在配置界面
     * 「客户端 → 流星表现 → 流星光带」。</p>
     */
    public static final boolean DEFAULT_METEOR_TRAIL_RIBBON_ENABLED = false;

    /** 流星坠落总开关。 */
    public static ForgeConfigSpec.BooleanValue METEOR_ENABLED;

    /** 触发时间窗起点（全局默认，可被地点条目覆盖）。 */
    public static ForgeConfigSpec.IntValue METEOR_WINDOW_START_TICKS;

    /** 触发时间窗终点（全局默认，可被地点条目覆盖）。 */
    public static ForgeConfigSpec.IntValue METEOR_WINDOW_END_TICKS;

    /** 每分钟判定次数（全局默认，可被地点条目覆盖）。 */
    public static ForgeConfigSpec.IntValue METEOR_ROLLS_PER_MINUTE;

    /** 每次判定的触发概率（全局默认，可被地点条目覆盖）。 */
    public static ForgeConfigSpec.DoubleValue METEOR_CHANCE_PER_ROLL;

    /**
     * 同一维度两次流星之间的最小间隔（全局默认，可被地点条目覆盖）。
     *
     * <p>按维度各自计时——主世界的流星不会占掉下界的冷却名额；地点条目里写
     * {@code ;cooldown=秒数} 可以单独收紧或放宽某个维度。</p>
     */
    public static ForgeConfigSpec.IntValue METEOR_COOLDOWN_SECONDS;

    /** 落点水平散布半径（全局默认，可被地点条目覆盖）。 */
    public static ForgeConfigSpec.IntValue METEOR_TARGET_RADIUS;

    /** 水平掠行距离（决定下落斜度）。 */
    public static ForgeConfigSpec.IntValue METEOR_GLIDE_DISTANCE;

    /** 流星生成高度（决定下落斜度的另一半）。 */
    public static ForgeConfigSpec.IntValue METEOR_FALL_HEIGHT;

    /**
     * 下落角度（相对竖直的偏角，度）：0 = 关闭「按角度生成」。
     *
     * <p>开启后水平距离由「生成高度 × tan(角度)」算出，所有流星共用同一角度，
     * 此时「水平掠行距离」不参与；0° 在几何上等于垂直砸下，因此 0 被用作关闭标记。</p>
     */
    public static ForgeConfigSpec.IntValue METEOR_APPROACH_ANGLE_DEG;

    /** 落地生成落星簇的概率。 */
    public static ForgeConfigSpec.DoubleValue METEOR_CLUSTER_CHANCE;

    /** 流星坠入流体时是否掉落星尘（默认关：直接消失、不产生产物）。 */
    public static ForgeConfigSpec.BooleanValue METEOR_DROP_DUST_IN_FLUID;

    /** 流星生成的落星簇存在时间（刻，0 = 永不消失；服务端读取）。 */
    public static ForgeConfigSpec.IntValue METEOR_CLUSTER_LIFETIME_TICKS;

    /** 落星簇破坏时掉落的星尘数量下限。 */
    public static ForgeConfigSpec.IntValue METEOR_CLUSTER_DUST_MIN;

    /** 落星簇破坏时掉落的星尘数量上限。 */
    public static ForgeConfigSpec.IntValue METEOR_CLUSTER_DUST_MAX;

    /** 落星簇破坏时额外掉星引之钥的概率。 */
    public static ForgeConfigSpec.DoubleValue METEOR_KEY_FROM_CLUSTER_CHANCE;

    /** 流星击中玩家时额外掉星引之钥的概率。 */
    public static ForgeConfigSpec.DoubleValue METEOR_KEY_FROM_IMPACT_CHANCE;

    /** 击中玩家扣除的生命值。 */
    public static ForgeConfigSpec.DoubleValue METEOR_DAMAGE;

    /** 流星是否也对非玩家生物造成伤害。 */
    public static ForgeConfigSpec.BooleanValue METEOR_DAMAGE_MOBS;

    /**
     * 流星坠落地点清单（维度 = 群系集合 + 可选的节奏覆盖）。
     *
     * <p>每行基础格式仍是 {@code 维度ID=群系ID1,群系ID2}（群系写 {@code *} = 全群系）；
     * 行尾可以用分号追加参数，覆盖该维度的时间窗 / 概率 / 掷骰次数 / 冷却 / 落点半径：</p>
     * <pre>{@code
     * minecraft:overworld=minecraft:plains,minecraft:desert
     * minecraft:the_nether=*;window=always;chance=6;cooldown=120
     * minecraft:the_end=*;window=18000:23000;rolls=2
     * }</pre>
     * <p>支持的参数：{@code window=起:止}（或 {@code window=always} 表示全天）、
     * {@code chance=百分比}、{@code rolls=每分钟次数}、{@code cooldown=秒}、{@code radius=格}。
     * 未写的参数一律沿用本页的全局值；参数写错只跳过那一个参数并记日志。</p>
     */
    public static ForgeConfigSpec.ConfigValue<List<? extends String>> METEOR_VENUES;

    /** 流星雨总开关（服务端读取）。 */
    public static ForgeConfigSpec.BooleanValue METEOR_SHOWER_ENABLED;

    /** 每夜出现流星雨的概率（百分比）。 */
    public static ForgeConfigSpec.DoubleValue METEOR_SHOWER_CHANCE_PER_DAY;

    /** 雨窗时长（秒）。 */
    public static ForgeConfigSpec.IntValue METEOR_SHOWER_DURATION_SECONDS;

    /** 雨强：每个玩家簇每次判定生成的流星数。 */
    public static ForgeConfigSpec.IntValue METEOR_SHOWER_INTENSITY;

    /** 辐射点收束半角（度）。 */
    public static ForgeConfigSpec.IntValue METEOR_SHOWER_RADIANT_SPREAD_DEG;

    /** 雨窗内是否替换普通流星（服务端读取）。 */
    public static ForgeConfigSpec.BooleanValue METEOR_SHOWER_REPLACE_NORMAL;

    /** 流星雨玩家聚簇半径（格），0 = 自动（服务端读取）。 */
    public static ForgeConfigSpec.IntValue METEOR_SHOWER_CLUSTER_RADIUS;

    /** 尾迹粒子开关（客户端读取）。 */
    public static ForgeConfigSpec.BooleanValue METEOR_TRAIL_PARTICLES_ENABLED;

    /** 每刻尾迹粒子数量（客户端读取）。 */
    public static ForgeConfigSpec.IntValue METEOR_TRAIL_PARTICLE_COUNT;

    /** 落地迸发粒子数量（客户端读取）。 */
    public static ForgeConfigSpec.IntValue METEOR_IMPACT_PARTICLE_COUNT;

    /** 流星光带开关（客户端读取）。 */
    public static ForgeConfigSpec.BooleanValue METEOR_TRAIL_RIBBON_ENABLED;

    /**
     * 用共享 Builder 定义流星坠落域的全部配置项；调用顺序即 toml 里的输出顺序。
     *
     * @param builder Config 的共享 Builder
     */
    public static void define(ForgeConfigSpec.Builder builder)
    {
        METEOR_ENABLED = builder
            .comment("流星坠落总开关：关闭后夜晚不再生成流星（服务端读取）")
            .define("meteor.enabled", DEFAULT_METEOR_ENABLED);

        METEOR_WINDOW_START_TICKS = builder
            .comment("触发时间窗起点（当天的第几 tick，dayTime % 24000；原版夜晚约从 13000 开始，服务端读取）。",
                    "这是所有维度的默认值；地点条目里写 ;window=起:止 或 ;window=always 可以按维度覆盖")
            .defineInRange("meteor.windowStartTicks", DEFAULT_METEOR_WINDOW_START_TICKS, 0, 23999);

        METEOR_WINDOW_END_TICKS = builder
            .comment("触发时间窗终点（不含；起点大于终点时视为跨过午夜的窗口，服务端读取）。",
                    "同样可以作为默认值被地点条目里的 ;window= 覆盖")
            .defineInRange("meteor.windowEndTicks", DEFAULT_METEOR_WINDOW_END_TICKS, 1, 24000);

        METEOR_ROLLS_PER_MINUTE = builder
            .comment("时间窗内每分钟掷骰多少次（服务端读取，1~10）：次数越多流星节奏越细，",
                    "配合「最小间隔」即可把高概率限定成密集但有限的流星雨；",
                    "这是默认值，地点条目里写 ;rolls=次数 可以按维度覆盖")
            .defineInRange("meteor.rollsPerMinute", DEFAULT_METEOR_ROLLS_PER_MINUTE, 1, 10);

        METEOR_CHANCE_PER_ROLL = builder
            .comment("每次掷骰触发流星的概率（百分比，服务端读取）；0 = 永不触发。",
                    "每分钟期望流星数 ≈ 判定次数 × 概率（再被冷却限流）；",
                    "多人服务器上每个已加载的维度各自独立掷骰，概率别开太高；",
                    "这是默认值，地点条目里写 ;chance=百分比 可以按维度覆盖")
            .defineInRange("meteor.chancePerRoll", DEFAULT_METEOR_CHANCE_PER_ROLL, 0.0D, 100.0D);

        METEOR_COOLDOWN_SECONDS = builder
            .comment("同一维度两次流星之间至少间隔的秒数（服务端读取，0 表示不限制），防止概率太高时连续轰炸；",
                    "冷却按维度独立计时，各维度互不挤占；这是默认值，",
                    "地点条目里写 ;cooldown=秒数 可以按维度覆盖")
            .defineInRange("meteor.cooldownSeconds", DEFAULT_METEOR_COOLDOWN_SECONDS, 0, 120);

        METEOR_TARGET_RADIUS = builder
            .comment("流星落在随机玩家周围多大的水平半径内（格，服务端读取）；",
                    "这是默认值，地点条目里写 ;radius=格数 可以按维度覆盖")
            .defineInRange("meteor.targetRadius", DEFAULT_METEOR_TARGET_RADIUS, 8, 128);

        METEOR_GLIDE_DISTANCE = builder
            .comment("流星的水平掠行距离（格，服务端读取）：起点在落点水平方向约 0.75~1.25 倍该距离处，",
                    "距离越大轨迹越斜（越接近横向划入），越小越接近垂直坠落",
                    "（默认 48 → 约 36~60 格斜掠；调大时要配合调高「流星生成高度」才显得斜）")
            .defineInRange("meteor.glideDistance", DEFAULT_METEOR_GLIDE_DISTANCE, 16, 128);

        METEOR_FALL_HEIGHT = builder
            .comment("流星的生成高度（格，服务端读取）：流星在落点上方这么多格处生成。",
                    "越小流星离地面越近、轨迹越像一道贴着天空划过的斜线；越大越像从高空直坠；",
                    "旧实现贴着最高建筑的高度（与地表差近 290 格），到地面附近几乎看不出斜率")
            .defineInRange("meteor.fallHeight", DEFAULT_METEOR_FALL_HEIGHT, 24, 160);

        METEOR_APPROACH_ANGLE_DEG = builder
            .comment("流星的下落角度（相对竖直的偏角，度，服务端读取）：0 = 关闭（默认，用「水平掠行距离」），",
                    "大于 0 时水平距离 = 生成高度 × tan(角度)，「水平掠行距离」不参与；",
                    "角度越大轨迹越平（越像横着划入），越小越接近垂直砸下",
                    "（默认 0；示例 60° → 水平距离约为生成高度的 1.73 倍）")
            .defineInRange("meteor.approachAngleDeg", DEFAULT_METEOR_APPROACH_ANGLE_DEG, 0, 75);

        METEOR_CLUSTER_CHANCE = builder
            .comment("流星落地后生成「落星簇」方块的概率（百分比，服务端读取）；",
                    "剩余概率直接生成「落星尘」掉落物；落点不满足放置条件时也会直接掉落星尘；",
                    "落点为水 / 岩浆等流体时按「坠入流体掉落星尘」开关处理")
            .defineInRange("meteor.clusterChance", DEFAULT_METEOR_CLUSTER_CHANCE, 0.0D, 100.0D);

        METEOR_DROP_DUST_IN_FLUID = builder
            .comment("流星坠入水 / 岩浆等流体时是否掉落一枚「落星尘」（服务端读取）。",
                    "关闭（默认）：流星直接消失、不产生任何产物；",
                    "打开：仍不结落星簇（不覆盖流体），只掉一枚星尘")
            .define("meteor.dropDustInFluid", DEFAULT_METEOR_DROP_DUST_IN_FLUID);

        METEOR_CLUSTER_LIFETIME_TICKS = builder
            .comment("流星生成的「落星簇」存在多少游戏刻后消散（服务端读取；24000 刻 = 一个游戏日 / 20 分钟，0 = 永不消失）。",
                    "到期时照常弹出星尘与星引之钥（与打碎相同），不是无声消失；",
                    "只对流星新生成的落星簇排程：玩家放置的、旧存档里已有的落星簇不受时限；",
                    "范围 0~2400000（100 个游戏日）")
            .defineInRange("meteor.clusterLifetimeTicks", DEFAULT_METEOR_CLUSTER_LIFETIME_TICKS, 0, 2_400_000);

        METEOR_CLUSTER_DUST_MIN = builder
            .comment("破坏一座「落星簇」时掉落的星尘数量下限（服务端读取）；与上限相同即固定数量")
            .defineInRange("meteor.clusterDustMin", DEFAULT_METEOR_CLUSTER_DUST_MIN, 1, 64);

        METEOR_CLUSTER_DUST_MAX = builder
            .comment("破坏一座「落星簇」时掉落的星尘数量上限（服务端读取）；小于下限时按固定下限处理")
            .defineInRange("meteor.clusterDustMax", DEFAULT_METEOR_CLUSTER_DUST_MAX, 1, 64);

        METEOR_KEY_FROM_CLUSTER_CHANCE = builder
            .comment("破坏「落星簇」时额外掉出一枚「星引之钥」的概率（百分比，服务端读取，0 = 不掉）。",
                    "星引之钥是激活星引的唯一物品，也是流星这条获取链的入口")
            .defineInRange("meteor.keyFromClusterChance", DEFAULT_METEOR_KEY_FROM_CLUSTER_CHANCE, 0.0D, 100.0D);

        METEOR_KEY_FROM_IMPACT_CHANCE = builder
            .comment("流星击中玩家时额外掉出一枚「星引之钥」的概率（百分比，服务端读取，0 = 不掉）")
            .defineInRange("meteor.keyFromImpactChance", DEFAULT_METEOR_KEY_FROM_IMPACT_CHANCE, 0.0D, 100.0D);

        METEOR_DAMAGE = builder
            .comment("流星击中玩家扣除的生命值（1 = 半颗心，服务端读取），随后直接生成落星尘掉落物")
            .defineInRange("meteor.damage", DEFAULT_METEOR_DAMAGE, 0.0D, 40.0D);

        METEOR_DAMAGE_MOBS = builder
            .comment("流星击中非玩家生物（怪物 / 动物）时是否也造成伤害（伤害值同 meteor.damage，服务端读取）。",
                    "关闭后流星穿过生物，不造成任何伤害也不消失")
            .define("meteor.damageMobs", DEFAULT_METEOR_DAMAGE_MOBS);

        METEOR_VENUES = builder
            .comment("流星坠落地点清单，每条形如 \"维度ID=群系ID1,群系ID2\"；群系写成 * 表示该维度全群系可触发。",
                    "例：\"minecraft:overworld=minecraft:plains,minecraft:desert\"、\"minecraft:overworld=*\"。",
                    "行尾可用分号追加参数，按维度覆盖节奏，例如：\"minecraft:the_nether=*;window=always;chance=6;cooldown=120\"。",
                    "支持的参数：window=起:止 或 always、chance=0~100、rolls=1~10、cooldown=0~120、radius=8~128；",
                    "未写的参数沿用本页的全局值。某维度不在这张表里时该维度永不触发流星。",
                    "配置界面里可以点「编辑地点」按钮逐行修改")
            .defineList("meteor.venues", Config.DEFAULT_METEOR_VENUES, element -> element instanceof String);

        METEOR_SHOWER_ENABLED = builder
            .comment("流星雨总开关（服务端读取）：关闭后只保留普通流星。")
            .define("meteor.shower.enabled", DEFAULT_METEOR_SHOWER_ENABLED);

        METEOR_SHOWER_CHANCE_PER_DAY = builder
            .comment("每夜出现流星雨的概率（百分比，服务端读取）；按游戏日种子掷骰，全服同一结果。")
            .defineInRange("meteor.shower.chancePerDay", DEFAULT_METEOR_SHOWER_CHANCE_PER_DAY, 0.0D, 100.0D);

        METEOR_SHOWER_DURATION_SECONDS = builder
            .comment("一次流星雨的雨窗时长（秒，服务端读取）；起点由夜种子在流星时间窗内随机决定。")
            .defineInRange("meteor.shower.durationSeconds", DEFAULT_METEOR_SHOWER_DURATION_SECONDS, 10, 600);

        METEOR_SHOWER_INTENSITY = builder
            .comment("雨强：雨窗内每个玩家簇、每次判定生成多少颗流星（服务端读取，1~10）。")
            .defineInRange("meteor.shower.intensity", DEFAULT_METEOR_SHOWER_INTENSITY, 1, 10);

        METEOR_SHOWER_RADIANT_SPREAD_DEG = builder
            .comment("辐射点收束角（度，服务端读取）：雨里每颗流星相对当天来向最多偏这么多度；0 表示完全平行。")
            .defineInRange("meteor.shower.radiantSpreadDeg", DEFAULT_METEOR_SHOWER_RADIANT_SPREAD_DEG, 0, 45);

        METEOR_SHOWER_REPLACE_NORMAL = builder
            .comment("雨窗内是否跳过普通流星掷骰（服务端读取）：开启时雨窗内只下流星雨，关闭时两者叠加。")
            .define("meteor.shower.replaceNormal", DEFAULT_METEOR_SHOWER_REPLACE_NORMAL);

        METEOR_SHOWER_CLUSTER_RADIUS = builder
            .comment("流星雨的玩家聚簇半径（格，服务端读取）：同维度玩家水平距离在此范围内算一簇、只算一场雨；",
                    "0 = 自动取 2 × 落点散布半径。")
            .defineInRange("meteor.shower.clusterRadius", DEFAULT_METEOR_SHOWER_CLUSTER_RADIUS, 0, 512);

        METEOR_TRAIL_PARTICLES_ENABLED = builder
            .comment("流星尾迹是否生成金色粒子（客户端读取：只影响你自己看到的画面）")
            .define("meteor.trailParticlesEnabled", DEFAULT_METEOR_TRAIL_PARTICLES_ENABLED);

        METEOR_TRAIL_PARTICLE_COUNT = builder
            .comment("流星每刻生成多少颗金色尾迹粒子（客户端读取，0 表示没有尾迹）")
            .defineInRange("meteor.trailParticleCount", DEFAULT_METEOR_TRAIL_PARTICLE_COUNT, 0, 32);

        METEOR_IMPACT_PARTICLE_COUNT = builder
            .comment("流星落地（或击中玩家）时迸发多少颗金色粒子（客户端读取，0 表示不生成）")
            .defineInRange("meteor.impactParticleCount", DEFAULT_METEOR_IMPACT_PARTICLE_COUNT, 0, 512);

        METEOR_TRAIL_RIBBON_ENABLED = builder
            .comment("流星身后是否拖一条渐隐的金色光带（客户端读取：只影响你自己看到的画面）；",
                    "默认关闭：没有光影时这层柔光偏现代，与原版的方块质感不合，纯粒子版更像原版；",
                    "装了光影的玩家可以自己打开，那层柔光在光影下才好看")
            .define("meteor.trailRibbonEnabled", DEFAULT_METEOR_TRAIL_RIBBON_ENABLED);
    }
}
