package com.glasstarnight.starwardhearth.meteor;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 流星坠落触发器（服务端）。
 *
 * <p>每个维度的判定链（全部是轻量检查，不会卡服务器）：</p>
 * <ol>
 *     <li>总开关 {@code meteor.enabled}；</li>
 *     <li>该维度在「流星地点清单」里（不在清单的维度零开销——连时间都不查）；</li>
 *     <li>当前时刻落在该维度的「触发时间窗」内（规则里没写 {@code window=} 时用全局窗口，
 *         按 {@code dayTime % 24000}，支持跨午夜窗口与 {@code always} 全天）；</li>
 *     <li>掷骰节拍：每分钟 {@code rolls} 次（规则未覆盖时用全局 {@code meteor.rollsPerMinute}，
 *         最多 10 次，即最快每 6 秒一次判定）——用 {@code gameTime % 间隔 == 0} 对齐节拍，
 *         间隔 = {@code 1200 / 次数}；</li>
 *     <li>掷骰：每次判定按该维度的概率命中（规则未覆盖时用全局 {@code meteor.chancePerRoll}）；</li>
 *     <li>该维度的冷却：两次流星之间至少隔 {@code cooldown} 秒，**按维度独立计时**——
 *         主世界的流星不会占掉下界的冷却名额。概率拉高时靠它限流：想玩「流星雨」
 *         把某个维度的 cooldown 调到 0、概率拉满即可。</li>
 * </ol>
 *
 * <p><b>时间来源</b>：窗口读的是 {@code level.getDayTime()}。原版 1.20.1 里所有维度共享
 * 同一份世界时间数据（非主世界维度的 LevelData 把 dayTime 委托给主世界），所以
 * 时间窗实际按**主世界的昼夜**计算；下界 / 末地这类没有昼夜的维度若想全天可触发，
 * 在地点条目里写 {@code window=always}。</p>
 *
 * <p>触发后：随机挑一名该维度的玩家，在其周围（可配置半径）圆盘均匀采样落点，
 * 检查落点群系是否在清单里（最多重试 4 次，全失败则放弃本次——本次已进冷却，
 * 相当于「这颗星没被看到」，下一颗照常来）。流星从**落点上方 {@code fallHeight} 格**
 * （默认 96）的高度斜掠而来，水平距离有两种取法：默认用 **0.75~1.25 倍 {@code glideDistance}**
 * （默认 48，每颗略不同），开启「按角度生成」（{@code meteor.approachAngleDeg > 0}）后
 * 改用 **高度 × tan(角度)**（角度是相对竖直的偏角，0° 垂直、90° 水平，所有流星同一斜率）。
 * 速度约 0.9 格/tick——默认水平 : 垂直约 1 : 2，轨迹是明显的斜线，
 * 而不是从世界之巅垂直砸下（旧实现落差近 290 格，到地面附近看不出斜率）。</p>
 *
 * <p><b>流星雨</b>：在以上判定链之前额外插入一层天象——按夜序号推导今夜是否在雨窗内
 * （{@link MeteorShower}，无状态、不存档）。雨窗内每个掷骰节拍改为「按玩家簇成批生成」：
 * 同维度玩家按簇半径分组，每簇在代表玩家周围沿用同一套落点采样与群系校验，按雨强生成
 * 多颗流星；雨窗内不掷 {@code chancePerRoll}、不占用普通流星的冷却（{@code replaceNormal}
 * 默认打开时雨窗内只下雨，关闭时与普通流星叠加）。落点层的圆心从「随机挑一名玩家」变为
 * 「每个玩家簇各一个」，其余几何 / 产物 / 伤害全部沿用普通流星配置。</p>
 *
 * <p>手动召唤后门：{@code /meteor summon} 命令（见 {@link MeteorCommand}）直接调
 * {@link #spawnMeteorAt}，跳过时间窗 / 概率 / 冷却 / 群系校验。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID)
public final class MeteorSpawner {

    /** 日志：触发流星时记录维度与落点，便于测试与排查“为什么没流星”。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 落点群系不匹配时的重试次数：群系随距离渐变，采样 4 个点足够碰到允许的群系。 */
    private static final int LOCATION_RETRIES = 4;

    /**
     * 各维度上一次生成流星的游戏刻（冷却起点）。跨维度互不影响。
     *
     * <p>存「上次生成的时刻」而不是「冷却截止时刻」：用「当前刻 - 上次刻 &lt; 间隔」判断，
     * 读档后全局 gameTime 回退时自然视为冷却已过，不会因为旧存档留下的大数字
     * 把新世界的流星冻住。</p>
     */
    private static final Map<ResourceLocation, Long> lastSpawnGameTime = new HashMap<>();

    /** 调试命令强制开启的流星雨：维度 → 结束游戏刻（只在内存，重启即清空）。 */
    private static final Map<ResourceLocation, Long> forcedShowerEnd = new HashMap<>();

    /** 工具类，禁止实例化。 */
    private MeteorSpawner() {
    }

    /**
     * 服务端每个维度的 tick 末尾做一次触发判定。
     *
     * @param event 维度 tick 事件（1.20.1 为单事件带 phase / side 字段）
     */
    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        // 只处理服务端逻辑阶段的末尾；客户端 tick 直接跳过
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER) {
            return;
        }
        if (!(event.level instanceof ServerLevel level)) {
            return;
        }
        // 轻量判定链：任何一个条件不满足都立即返回
        if (!Config.meteorEnabled || level.players().isEmpty()) {
            return;
        }
        ResourceLocation dimensionId = level.dimension().location();
        // 维度只在清单里才算“启用”，否则零开销地退出（不查时间、不掷骰）
        MeteorRule rule = Config.meteorRule(dimensionId);
        if (rule == null) {
            return;
        }
        long gameTime = level.getGameTime();
        // 调试强制雨窗可以越过时间窗；自然雨仍必须落在该维度的触发时间窗内
        boolean forcedShower = isForcedShower(dimensionId, gameTime);
        if (!forcedShower && !isInWindow(level, rule)) {
            return;
        }
        // 掷骰节拍：每分钟最多 rolls 次（10 次 = 每 120 tick / 6 秒一次判定）
        if (gameTime % rollIntervalTicks(rule) != 0L) {
            return;
        }
        // 雨窗内改走成批生成：不掷普通概率、不占用普通流星冷却；replaceNormal=false 时两者叠加
        MeteorShower.Shower shower = forcedShower
                ? new MeteorShower.Shower(0, 1, approachAzimuth(level))
                : activeShower(level, rule);
        if (shower != null) {
            spawnShowerWave(level, rule, shower);
            if (Config.meteorShowerReplaceNormal) {
                return;
            }
        }
        double chance = rule.chancePerRoll() != null ? rule.chancePerRoll() : Config.meteorChancePerRoll;
        if (level.random.nextDouble() >= chance / 100.0D) {
            return;
        }
        int cooldownSeconds = rule.cooldownSeconds() != null ? rule.cooldownSeconds() : Config.meteorCooldownSeconds;
        long cooldownTicks = cooldownSeconds * 20L;
        Long lastSpawn = lastSpawnGameTime.get(dimensionId);
        // gameTime < lastSpawn 说明读档后世界时间回退，按“冷却已过”处理
        if (lastSpawn != null && gameTime >= lastSpawn && gameTime - lastSpawn < cooldownTicks) {
            return;
        }
        // 无论本次是否成功选中落点都进入该维度的冷却，避免失败后每节拍重试
        lastSpawnGameTime.put(dimensionId, gameTime);
        trySpawnMeteor(level, rule);
    }

    /**
     * 服务器停止时清空按维度记的冷却与强制雨窗。
     *
     * <p>单人游戏“退回标题再进另一个存档”时进程不重启，静态表会带进下一个世界：
     * 强制雨窗存的是旧世界的结束刻，新世界 gameTime 更小，{@code gameTime < end}
     * 会一直成立到追上旧值，等于把新存档的该维度焊死在强制暴雨里。冷却表虽已有
     * “时间回退视为冷却已过”的兜底，也一并清掉，避免跨存档串账。</p>
     *
     * @param event 服务器停止事件
     */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        lastSpawnGameTime.clear();
        forcedShowerEnd.clear();
    }

    /**
     * 掷骰间隔（游戏刻）：{@code 1200 / 每分钟判定次数}，向下取整但至少 1 刻。
     *
     * @param rule 该维度的规则（取覆盖值，未覆盖时用全局）
     * @return 两次判定之间的 tick 数
     */
    private static long rollIntervalTicks(MeteorRule rule) {
        int rollsPerMinute = rule.rollsPerMinute() != null ? rule.rollsPerMinute() : Config.meteorRollsPerMinute;
        return Math.max(1L, 1200L / Math.max(1, rollsPerMinute));
    }

    /**
     * 当前时刻是否落在该维度的时间窗内。
     *
     * <p>规则里写了 {@code window=} 就用规则自己的窗口，否则用全局配置；
     * 两者共用 {@link Config#meteorWindowContains(int, int, long)} 的判定。</p>
     *
     * @param level 服务端维度
     * @param rule  该维度的规则
     * @return 在窗口内返回 {@code true}
     */
    private static boolean isInWindow(ServerLevel level, MeteorRule rule) {
        long timeOfDay = level.getDayTime() % 24000L;
        int start = rule.windowStartTicks() != null ? rule.windowStartTicks() : Config.meteorWindowStartTicks;
        int end = rule.windowEndTicks() != null ? rule.windowEndTicks() : Config.meteorWindowEndTicks;
        return Config.meteorWindowContains(start, end, timeOfDay);
    }

    /**
     * 尝试生成一颗流星：随机选玩家 → 采样落点 → 群系校验 → 从高空俯冲生成实体。
     *
     * @param level 服务端维度（已通过全部前置判定）
     * @param rule  该维度的规则（落点半径取覆盖值）
     */
    private static void trySpawnMeteor(ServerLevel level, MeteorRule rule) {
        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) {
            return;
        }
        ServerPlayer target = players.get(level.random.nextInt(players.size()));
        ResourceLocation dimensionId = level.dimension().location();
        Landing landing = sampleLanding(level, target.getX(), target.getZ(), targetRadius(rule), dimensionId);
        if (landing == null) {
            // 4 次都没采到允许的群系：放弃本次（已在冷却中）
            LOGGER.debug("[StarwardHearth] 流星触发被放弃：维度 {} 采样 {} 次均不在允许的群系内",
                    dimensionId, LOCATION_RETRIES);
            return;
        }
        spawnMeteorAt(level, landing.point(), landing.biomeId());
    }

    /**
     * 该维度的落点散布半径：规则里显式覆盖时用覆盖值，否则用全局默认。
     *
     * @param rule 该维度的流星规则
     * @return 半径（格）
     */
    private static int targetRadius(MeteorRule rule) {
        return rule.targetRadius() != null ? rule.targetRadius() : Config.meteorTargetRadius;
    }

    /**
     * 落点采样结果：落点坐标 + 所在群系（后者只用于日志）。
     *
     * @param point   落点（地表上方一格的中心）
     * @param biomeId 落点群系
     */
    private record Landing(Vec3 point, ResourceLocation biomeId) {
    }

    /**
     * 以某个水平点为圆心采样一个合法落点：圆盘均匀采样 → 地表 → 群系白名单，最多重试 4 次。
     *
     * <p>普通流星与流星雨共用这一份采样/校验，避免两边各自维护一套规则。</p>
     *
     * @param level        服务端维度
     * @param centerX      圆心 X
     * @param centerZ      圆心 Z
     * @param targetRadius 散布半径（格）
     * @param dimensionId  当前维度 ID（群系白名单查询用）
     * @return 采样结果；4 次都不在允许群系内时返回 {@code null}
     */
    @Nullable
    private static Landing sampleLanding(ServerLevel level, double centerX, double centerZ,
                                         int targetRadius, ResourceLocation dimensionId) {
        for (int attempt = 0; attempt < LOCATION_RETRIES; attempt++) {
            // 圆盘均匀采样：半径用 sqrt 保证边缘不会被挤成一圈
            double angle = level.random.nextDouble() * Math.PI * 2.0D;
            double dist = Math.sqrt(level.random.nextDouble()) * targetRadius;
            double x = centerX + Math.cos(angle) * dist;
            double z = centerZ + Math.sin(angle) * dist;

            // 该列的地表高度（忽略树叶，流星不该挂在树冠上）
            BlockPos surface = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    new BlockPos((int) Math.floor(x), 0, (int) Math.floor(z)));
            // 群系校验：配置清单里没有的群系换一个点重试
            Holder<Biome> biome = level.getBiome(surface);
            ResourceLocation biomeId = biome.unwrapKey().map(ResourceKey::location).orElse(null);
            if (biomeId == null || !Config.meteorVenueAllows(dimensionId, biomeId)) {
                continue;
            }
            return new Landing(Vec3.atCenterOf(surface.above()), biomeId);
        }
        return null;
    }

    /**
     * 当前时刻是否落在自然雨窗内；不在则返回 {@code null}。
     *
     * <p>流星雨受总开关、维度时间窗与每夜概率约束；雨窗的起止、辐射点都只由夜种子推导，
     * 不读写任何持久状态。</p>
     *
     * @param level 服务端维度
     * @param rule  该维度的流星规则
     * @return 此刻生效的雨；无雨返回 {@code null}
     */
    @Nullable
    private static MeteorShower.Shower activeShower(ServerLevel level, MeteorRule rule) {
        if (!Config.meteorShowerEnabled) {
            return null;
        }
        int start = rule.windowStartTicks() != null ? rule.windowStartTicks() : Config.meteorWindowStartTicks;
        int end = rule.windowEndTicks() != null ? rule.windowEndTicks() : Config.meteorWindowEndTicks;
        MeteorShower.NightClock clock = MeteorShower.nightClock(level.getDayTime(), start, end);
        if (clock == null) {
            return null;
        }
        MeteorShower.Shower shower = MeteorShower.showerFor(clock.nightIndex(), clock.windowLengthTicks(),
                Config.meteorShowerDurationSeconds * 20, Config.meteorShowerChancePerDay);
        if (shower == null || !shower.isActiveAt(clock.offsetTicks())) {
            return null;
        }
        return shower;
    }

    /**
     * 下「一波」流星雨：把同维度玩家按聚簇半径分组，每簇以其中一名真实玩家为圆心，
     * 按雨强各生成 N 颗流星（落点采样与群系校验沿用普通流星那一套）。
     *
     * <p>簇每波即时重算、不存档：玩家进出/走动/分开，下一波自然按当下的簇。同一簇只算
     * 一份雨，避免多人挤在一起时同一片地重复落流星。</p>
     *
     * @param level  服务端维度
     * @param rule   该维度的流星规则
     * @param shower 本波所属的雨（提供辐射点方向）
     */
    private static void spawnShowerWave(ServerLevel level, MeteorRule rule, MeteorShower.Shower shower) {
        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) {
            return;
        }
        int radius = targetRadius(rule);
        int clusterRadius = Config.meteorShowerClusterRadius > 0
                ? Config.meteorShowerClusterRadius : radius * 2;
        ResourceLocation dimensionId = level.dimension().location();
        boolean[] assigned = new boolean[players.size()];
        for (int i = 0; i < players.size(); i++) {
            if (assigned[i]) {
                continue;
            }
            ServerPlayer center = players.get(i);
            assigned[i] = true;
            // 以簇内第一个未归属玩家为中心，把水平距离在簇半径内的其他玩家并进来
            for (int j = i + 1; j < players.size(); j++) {
                if (assigned[j]) {
                    continue;
                }
                ServerPlayer other = players.get(j);
                double dx = other.getX() - center.getX();
                double dz = other.getZ() - center.getZ();
                if (dx * dx + dz * dz <= (double) clusterRadius * clusterRadius) {
                    assigned[j] = true;
                }
            }
            for (int n = 0; n < Config.meteorShowerIntensity; n++) {
                Landing landing = sampleLanding(level, center.getX(), center.getZ(), radius, dimensionId);
                if (landing == null) {
                    continue;
                }
                spawnMeteorAt(level, landing.point(), landing.biomeId(), shower);
            }
        }
    }

    /**
     * 调试强制雨窗是否仍在生效；过期即移除，避免强制状态残留成永久下雨。
     *
     * @param dimensionId 维度 ID
     * @param gameTime    当前游戏刻
     * @return 仍在强制雨窗内返回 {@code true}
     */
    private static boolean isForcedShower(ResourceLocation dimensionId, long gameTime) {
        Long end = forcedShowerEnd.get(dimensionId);
        if (end == null) {
            return false;
        }
        if (gameTime < end) {
            return true;
        }
        forcedShowerEnd.remove(dimensionId);
        return false;
    }

    /**
     * 调试用：在当前维度强制开启一段雨窗（供 {@code /meteor shower} 使用）。
     *
     * <p>强制雨窗跳过每夜概率与时间窗校验，但仍走 {@code venues}、节拍与雨强配置；
     * 只存在内存，重启服务器即消失，不会跨存档留下一个永远下雨的世界。</p>
     *
     * @param level   目标维度
     * @param seconds 持续秒数
     */
    public static void forceShower(ServerLevel level, int seconds) {
        forcedShowerEnd.put(level.dimension().location(), level.getGameTime() + seconds * 20L);
    }

    /**
     * 调试用：停止当前维度的强制雨窗（不影响自然雨窗）。
     *
     * @param level 目标维度
     */
    public static void stopForcedShower(ServerLevel level) {
        forcedShowerEnd.remove(level.dimension().location());
    }

    /**
     * 在指定落点生成一颗普通流星（不参与流星雨，沿用当天统一来向与随机掠行距离）。
     *
     * @param level        服务端维度
     * @param landingPoint 落点（世界坐标，通常是地表方块中心上方一格）
     * @param biomeId      落点群系（仅用于日志；手动召唤未校验群系时为 {@code null}）
     */
    public static void spawnMeteorAt(ServerLevel level, Vec3 landingPoint, @Nullable ResourceLocation biomeId) {
        spawnMeteorAt(level, landingPoint, biomeId, null);
    }

    /**
     * 在指定落点生成一颗流星：普通流星与流星雨共用本入口。
     *
     * <p>{@code shower} 为 {@code null} 时是普通流星的几何（起点在落点上方 {@code fallHeight} 格、
     * 水平距离由 {@link #approachDistance} 决定）；非 {@code null} 时改由辐射点方向决定起点，
     * 方向在 {@code meteor.shower.radiantSpreadDeg} 的锥角内微扰，这样整场雨的流星来自同一片天区。</p>
     *
     * <p>这是「生成一颗流星」的**唯一实现**——自然触发（{@link #trySpawnMeteor}）、流星雨
     * 与手动召唤命令（{@link MeteorCommand}）共用它；区别只在调用前的筛选与上面的方向取法。</p>
     *
     * @param level        服务端维度
     * @param landingPoint 落点（世界坐标，通常是地表方块中心上方一格）
     * @param biomeId      落点群系（仅用于日志；手动召唤未校验群系时为 {@code null}）
     * @param shower       所属的雨；{@code null} 表示普通流星
     */
    public static void spawnMeteorAt(ServerLevel level, Vec3 landingPoint, @Nullable ResourceLocation biomeId,
                                     @Nullable MeteorShower.Shower shower) {
        Vec3 startPoint;
        if (shower != null) {
            Vec3 direction = radiantDirection(level, shower);
            // 方向向量含竖直分量；沿它往上走 fallHeight / y，保证起点仍在落点上方 fallHeight 格
            double rise = Config.meteorFallHeight / direction.y;
            startPoint = landingPoint.add(direction.scale(rise));
        } else {
            // 起点：落点上方 fallHeight 格；水平方向沿「本日统一来向」、距离见 approachDistance。
            double approachAngle = approachAzimuth(level);
            double approachDist = approachDistance(level);
            startPoint = new Vec3(
                    landingPoint.x + Math.cos(approachAngle) * approachDist,
                    landingPoint.y + Config.meteorFallHeight,
                    landingPoint.z + Math.sin(approachAngle) * approachDist);
        }
        Vec3 velocity = landingPoint.subtract(startPoint).normalize().scale(MeteorFlight.FALL_SPEED);

        // 寿命按实际路径算：高生成高度 / 流星雨大偏角时路径可能超过旧固定 30 秒的 540 格，
        // 固定 600 tick 会让流星在落地前自毁（不结簇、不掉尘）
        int maxLifeTicks = MeteorFlight.lifeTicksFor(startPoint.distanceTo(landingPoint));
        MeteorEntity meteor = new MeteorEntity(level, startPoint, velocity, maxLifeTicks);
        level.addFreshEntity(meteor);
        LOGGER.debug("[StarwardHearth] 流星已生成：维度 {}，落点 ({}, {}, {})，群系 {}",
                level.dimension().location(),
                String.format("%.1f", landingPoint.x),
                String.format("%.1f", landingPoint.y),
                String.format("%.1f", landingPoint.z),
                biomeId == null ? "手动召唤" : biomeId);
    }

    /**
     * 采样雨里一颗流星来向的单位向量：中心方向由辐射点方位角与当天斜率决定，
     * 在该方向周围的圆锥内均匀取一个方向（半角 = radiantSpreadDeg）。
     *
     * <p>锥角被夹在离竖直 85° 以内，避免方向朝下或几乎水平（起点落到地下 / 飞行距离失控）。</p>
     *
     * @param level  服务端维度（只用来取随机数）
     * @param shower 所属的雨（提供辐射点方位角）
     * @return 从落点指向天空（起点）的单位向量，y 分量恒为正
     */
    private static Vec3 radiantDirection(ServerLevel level, MeteorShower.Shower shower) {
        double vertical = Config.meteorFallHeight;
        double horizontal = Config.meteorApproachAngleDeg > 0
                ? vertical * Math.tan(Math.toRadians(Config.meteorApproachAngleDeg))
                : Config.meteorGlideDistance;
        double basePolar = Math.atan2(horizontal, vertical);
        double maxPolar = Math.toRadians(85.0D);
        double spread = Math.min(Math.max(0.0D, Math.toRadians(Config.meteorShowerRadiantSpreadDeg)),
                Math.max(0.0D, maxPolar - basePolar));
        double azimuth = shower.radiantAzimuthRad();
        Vec3 center = new Vec3(Math.cos(azimuth) * Math.sin(basePolar),
                Math.cos(basePolar),
                Math.sin(azimuth) * Math.sin(basePolar));
        if (spread <= 0.0D) {
            return center;
        }
        // 在圆锥底面内均匀采样（cos 线性插值），再组合成最终方向
        double cosMax = Math.cos(spread);
        double cosPolar = 1.0D - level.random.nextDouble() * (1.0D - cosMax);
        double sinPolar = Math.sqrt(Math.max(0.0D, 1.0D - cosPolar * cosPolar));
        double phi = level.random.nextDouble() * Math.PI * 2.0D;
        // 选一条不与中心方向平行的轴来构造正交基
        Vec3 axis = Math.abs(center.y) > 0.9D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 tangent1 = center.cross(axis).normalize();
        Vec3 tangent2 = center.cross(tangent1);
        return center.scale(cosPolar)
                .add(tangent1.scale(Math.cos(phi) * sinPolar))
                .add(tangent2.scale(Math.sin(phi) * sinPolar));
    }

    /**
     * 求起点与落点的水平距离（格）。
     *
     * <p>两种来源，由 {@code meteor.approachAngleDeg} 决定：</p>
     * <ul>
     *     <li><b>角度模式</b>（角度 &gt; 0）：{@code 生成高度 × tan(相对竖直偏角)}——
     *         所有流星共用同一斜率，此时「水平掠行距离」不参与；角度越大越平、越小越陡；</li>
     *     <li><b>默认模式</b>（角度 = 0）：{@code glideDistance} 的 0.75~1.25 倍随机，
     *         保持旧行为，斜率每天随机、每颗略不同。</li>
     * </ul>
     *
     * @param level 服务端维度（仅默认模式取随机数用）
     * @return 水平距离（格）
     */
    private static double approachDistance(ServerLevel level)
    {
        int angleDeg = Config.meteorApproachAngleDeg;
        if (angleDeg > 0)
        {
            // 相对竖直偏角 θ：水平 = 高度 × tan(θ)；θ 趋近 90° 时水平距离发散，配置上限已夹到 75°
            return Config.meteorFallHeight * Math.tan(Math.toRadians(angleDeg));
        }
        return Config.meteorGlideDistance * (0.75D + level.random.nextDouble() * 0.5D);
    }

    /**
     * 求「来向方位角」（弧度，0~2π）：**同一游戏日内所有流星共享同一个来向**，
     * 换天自动重新随机。
     *
     * <p>以所在维度的游戏日（{@code dayTime / 24000}）为种子做确定性随机——
     * 同一天的每颗流星都从同一片天空方向斜掠而来（视觉上像流星雨共享一个辐射点），
     * 不需要任何持久化状态；到第二天种子变化，方向自然重随机。</p>
     *
     * <p><b>注意：这只是流星的几何来向，与风 / 流体无关</b>——流星是匀速直线实体，
     * 不受任何环境方向力影响；这里统一的是「起点相对落点的方位角」。
     * （时间数据本身在所有维度间共享，所以同一天各维度的来向也一致。）</p>
     *
     * @param level 服务端维度（取该维度的游戏日）
     * @return 来向方位角（弧度）
     */
    private static double approachAzimuth(ServerLevel level) {
        long day = level.getDayTime() / 24000L;
        return RandomSource.create(day).nextDouble() * Math.PI * 2.0D;
    }
}
