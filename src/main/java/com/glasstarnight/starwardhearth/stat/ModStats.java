package com.glasstarnight.starwardhearth.stat;

import com.glasstarnight.starwardhearth.StarwardHearth;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/**
 * 本模组的原版统计项注册与计数入口。
 *
 * <p><b>为什么走原版 {@code Stats.CUSTOM}</b>：统计信息界面、按玩家存盘、JSON 结构与
 * 展示格式化全由原版 {@code StatisticsScreen} / {@code ServerStatsCounter} 负责，存档里
 * 落在 {@code <存档>/stats/<玩家UUID>.json} 的 {@code minecraft:custom} 段；这里只注册
 * custom 键并调 {@code awardStat}，不再自建一套统计文件。</p>
 *
 * <p><b>为什么必须是玩家动作</b>：原版统计按玩家各记一份，没有“全服合计”的口子。流星雨 /
 * 流星落地 / 落星簇形成这类自然事件没有归属玩家，不在此列；只有玩家亲身参与的行为
 * （包括“被流星击中”这种落在自己身上的事）才计入。</p>
 */
public final class ModStats {

    /** 自定义统计键的延迟注册器（原版 custom 统计按 ResourceLocation 注册）。 */
    private static final DeferredRegister<ResourceLocation> CUSTOM_STATS =
            DeferredRegister.create(Registries.CUSTOM_STAT, StarwardHearth.MOD_ID);

    /** 成功激活一座星引结构（由触发玩家计数）。 */
    public static final RegistryObject<ResourceLocation> STAR_CORE_ACTIVATED =
            register("star_core_activated");

    /** 解除一座已激活结构（钥匙或首次挖掘取消；确认口径见 {@code MultiblockStructure#deactivate}）。 */
    public static final RegistryObject<ResourceLocation> STAR_CORE_DEACTIVATED =
            register("star_core_deactivated");

    /** 服务端校验通过的一次进入观星（与首次观星进度无关，重复进入也计）。 */
    public static final RegistryObject<ResourceLocation> STARGAZING_ENTERED =
            register("stargazing_entered");

    /** 星核（观星长按）成功传送且**没有实际触发**失谐。 */
    public static final RegistryObject<ResourceLocation> TELEPORT_NORMAL =
            register("teleport_normal");

    /** 观星镜成功传送：单独一类，不重复计入普通 / 失谐两项（失谐惩罚本身照常结算）。 */
    public static final RegistryObject<ResourceLocation> TELEPORT_MIRROR =
            register("teleport_mirror");

    /** 成功传送到自己的引路星（不参与失谐判定）。 */
    public static final RegistryObject<ResourceLocation> TELEPORT_GUIDING =
            register("teleport_guiding");

    /** 星核（观星长按）成功传送且**实际触发**了失谐（与普通传送互斥）。 */
    public static final RegistryObject<ResourceLocation> TELEPORT_DISSONANCE =
            register("teleport_dissonance");

    /** 成功打开占星仪界面（校验全部通过）。 */
    public static final RegistryObject<ResourceLocation> ASTROLABE_OPENED =
            register("astrolabe_opened");

    /** 成功开始一次占星仪搜索（结构 / 群系都算，扣费并建好任务才算）。 */
    public static final RegistryObject<ResourceLocation> ASTROLABE_SEARCHED =
            register("astrolabe_searched");

    /** 成功记下一台别人的星核（新增记录，重复 / 恢复显示不算）。 */
    public static final RegistryObject<ResourceLocation> STAR_DISCOVERED =
            register("star_discovered");

    /** 成功设为自己的引路星（顶替旧的也算一次）。 */
    public static final RegistryObject<ResourceLocation> GUIDING_STAR_SET =
            register("guiding_star_set");

    /** 风味附加：一种原本没有的风味第一次贴上（多级一次贴上时只有第一级算附加）。 */
    public static final RegistryObject<ResourceLocation> FLAVOR_ATTACHED =
            register("flavor_attached");

    /** 风味升级：已有风味提升的等级数（附加时多出来的等级也计入）。 */
    public static final RegistryObject<ResourceLocation> FLAVOR_UPGRADED =
            register("flavor_upgraded");

    /** 风味剥离：被褪星露剥下的等级数。 */
    public static final RegistryObject<ResourceLocation> FLAVOR_STRIPPED =
            register("flavor_stripped");

    /** 被流星实体直接击中（玩家存活且非旁观，物理命中即算，与伤害配置无关）。 */
    public static final RegistryObject<ResourceLocation> METEOR_HIT =
            register("meteor_hit");

    /** 工具类，禁止实例化。 */
    private ModStats() {
    }

    /**
     * 预定一个 custom 统计键。
     *
     * <p>键的两个字符串必须一致：注册 id 决定存档里的 value key 与统计界面的翻译键
     * {@code stat.starwardhearth.<id>}。</p>
     *
     * @param name 键名（snake_case）
     * @return 延迟注册对象
     */
    private static RegistryObject<ResourceLocation> register(String name) {
        return CUSTOM_STATS.register(name, () -> new ResourceLocation(StarwardHearth.MOD_ID, name));
    }

    /**
     * 把统计注册挂到模组事件总线。
     *
     * @param modEventBus 模组事件总线（由主类传入）
     */
    public static void register(IEventBus modEventBus) {
        CUSTOM_STATS.register(modEventBus);
    }

    /**
     * 给玩家加 1 次统计。
     *
     * @param player 玩家（只认服务端玩家，客户端调用是空操作）
     * @param stat   统计键
     */
    public static void award(Player player, RegistryObject<ResourceLocation> stat) {
        award(player, stat, 1);
    }

    /**
     * 给玩家加若干次统计。
     *
     * <p>非正数直接跳过：调用方按差值累加时可能算出 0（例如仅新增一种风味、没有升级级数），
     * 不应往存档里写一条 0 值条目。只服务端计数：客户端 {@code Player#awardStat} 没有计数器，
     * 顺手拦下避免误用。</p>
     *
     * @param player 玩家
     * @param stat   统计键
     * @param amount 次数（≤0 忽略）
     */
    public static void award(Player player, RegistryObject<ResourceLocation> stat, int amount) {
        if (amount <= 0 || !(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        serverPlayer.awardStat(Stats.CUSTOM.get(stat.get()), amount);
    }
}
