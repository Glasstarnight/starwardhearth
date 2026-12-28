package com.glasstarnight.starwardhearth.search;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.api.DiscoveryView;
import com.glasstarnight.starwardhearth.api.SearchAlgorithm;
import com.glasstarnight.starwardhearth.api.SearchAlgorithmRegistry;
import com.glasstarnight.starwardhearth.api.SearchContext;
import com.glasstarnight.starwardhearth.api.SearchDepth;
import com.glasstarnight.starwardhearth.api.SearchHit;
import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.api.SearchSession;
import com.glasstarnight.starwardhearth.api.SearchSettings;
import com.glasstarnight.starwardhearth.api.SearchStep;
import com.glasstarnight.starwardhearth.api.SlowCallPolicy;
import com.glasstarnight.starwardhearth.flavor.StarStats;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.guide.GuideService;
import com.glasstarnight.starwardhearth.guide.GuideStep;
import com.glasstarnight.starwardhearth.network.AstrolabeProgressMessage;
import com.glasstarnight.starwardhearth.network.AstrolabeHistoryPageMessage;
import com.glasstarnight.starwardhearth.network.AstrolabeSearchResultMessage;
import com.glasstarnight.starwardhearth.network.OpenAstrolabeMessage;
import com.glasstarnight.starwardhearth.star.DiscoveryEntry;
import com.glasstarnight.starwardhearth.star.GuidingStarData;
import com.glasstarnight.starwardhearth.star.GuidingStarEntry;
import com.glasstarnight.starwardhearth.star.StarDiscoveryData;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.glasstarnight.starwardhearth.stat.ModStats;
import com.glasstarnight.starwardhearth.teleport.LandingMode;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 占星仪搜索核心（算法无关：校验、任务生命周期、每 tick 调度、记录与结果下发）。
 *
 * <p><b>为什么不会有算法绕过玩法层</b>：搜索算法通过公开 API
 * {@link com.glasstarnight.starwardhearth.api.SearchAlgorithm} 注册并被 {@code search.algorithm.*}
 * 配置选择，但入口校验（{@link SearchGate}）、经验收费、任务按玩家唯一 / 新搜索顶替、
 * 占星仪与可见星引的周期校验、超时、取消、已发现记录写入、进度 / 结果包与引路星链路全部
 * 留在本类。算法只交出候选与进度，返回的坐标还要经过半径校验才会落盘。</p>
 *
 * <p><b>调度归算法</b>：核心每 tick 只按会话声明的 {@code callCapPerTick()} 调用
 * {@code advance(deadline)}，不再叠加全局时间预算、调用上限、TPS 自适应或防饿死；只有算法
 * 自己返回 {@code slowCallPolicy()} 时核心才会在调用后按该策略跳过若干 tick（默认 {@code null}）。
 * 防卡服的责任因此落回算法：内置网格算法的圆心网格、剪枝、按结构间距 / 群系采样步长收紧成本、
 * 时间预算、TPS 自适应、慢调用冷却、防饿死与 ETA 都在 {@link GridSearchAlgorithm} 里；其他
 * 算法自己控制节奏。</p>
 *
 * <p><b>上下文与已发现</b>：算法拿到的 {@link SearchContext} 带有已发现查询谓词
 * （{@link DiscoveryView}），是否跳过已发现、同片群系由算法自行决定；核心在落盘前仍校验
 * 结果坐标在目标半径内、未发现 / 不同片群系。内置算法的跳过语义见 {@link GridSearchAlgorithm}。</p>
 *
 * <p><b>任务生命周期</b>：按玩家唯一；开始新搜索会顶替旧任务；关界面 / 走动 / 战斗 / 死亡 /
 * 换维度都不影响；下线、占星仪被拆、星引失效、超时才取消。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AstrolabeSearchService {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** 占星仪右栏历史每页条数（首屏与“加载更早记录”共用）。 */
    private static final int HISTORY_PAGE_SIZE = 200;

    /** 同一个被拒候选最多连续被核心拒绝几次（防止算法不响应回调而死循环）。 */
    private static final int MAX_REPEATED_REJECTIONS = 3;

    /** 每名玩家最多一个任务。 */
    private static final Map<UUID, SearchTask> TASKS = new HashMap<>();

    /** 每名玩家上次开始搜索的游戏时间（冷却用；0 = 关闭）。 */
    private static final Map<UUID, Long> LAST_SEARCH_TICK = new HashMap<>();

    /** 最近 100 个 tick 的周期（毫秒），只在“开始搜索”日志里显示，便于对照当时的主循环节奏。 */
    private static final double[] TICK_SAMPLES = new double[100];

    /** 采样写入位置。 */
    private static int tickSampleIndex;

    /** 已采集样本数。 */
    private static int tickSampleCount;

    /** 上一次 tick 的时间戳（纳秒）。 */
    private static long lastTickNanos;

    /** 工具类，禁止实例化。 */
    private AstrolabeSearchService() {
    }

    /**
     * 打开占星仪界面：校验、借等级、取目录与历史，然后把数据一次性发给客户端。
     *
     * <p>结构目录与群系目录一次都发：左栏的模式切换是纯客户端行为，切模式不该再走一趟网络。</p>
     *
     * @param player       玩家
     * @param astrolabePos 占星仪坐标
     */
    public static void openFor(ServerPlayer player, BlockPos astrolabePos) {
        openFor(player, astrolabePos, SearchReplies.LIVE);
    }

    /**
     * 打开占星仪界面的带应答出口重载：生产入口走 {@link SearchReplies#LIVE}，
     * GameTest 注入记录型实现断言「实际回了什么」。
     *
     * @param player       玩家
     * @param astrolabePos 占星仪坐标
     * @param replies      应答出口
     */
    public static void openFor(ServerPlayer player, BlockPos astrolabePos, SearchReplies replies) {
        // 校验链在 SearchGate（开关 → 距离 → 占星仪 → 可见星引），这里只负责按原因回应
        GateProbe probe = GateProbe.forOpen(player, astrolabePos);
        SearchGate.Reason failure = SearchGate.firstFailure(SearchGate.OPEN_PATH, probe);
        if (failure != null) {
            replies.message(player, failure.messageKey());
            return;
        }
        ServerLevel level = probe.level();
        StarEntry star = probe.star();

        SearchTask task = TASKS.get(player.getUUID());
        OpenAstrolabeMessage.TaskSummary summary = null;
        if (task != null) {
            // 与进度包同一个开关口径：服务端关了 ETA 时，重新打开界面也不下发展示时间
            int eta = Config.searchShowEta ? task.etaSeconds() : 0;
            summary = new OpenAstrolabeMessage.TaskSummary(
                    task.astrolabePos, task.level.dimension().location(), task.kind, task.targetId,
                    task.percent(), eta);
        }

        List<ResourceLocation> structures = new ArrayList<>();
        for (StructureCatalog.Entry entry : StructureCatalog.entries(level)) {
            structures.add(entry.id());
        }
        List<ResourceLocation> biomes = BiomeCatalog.entries(level);
        List<DiscoveryEntry> history = StarDiscoveryData.get(level).entries(player.getUUID(), HISTORY_PAGE_SIZE);
        int radiusBlocks = searchRadiusFor(star);
        // 只下发服务端允许的算法候选（配置里的可选列表 + 默认算法），客户端不能自行选择未下发的算法
        List<OpenAstrolabeMessage.AlgorithmEntry> structureAlgorithms = algorithmEntries(SearchKind.STRUCTURE);
        List<OpenAstrolabeMessage.AlgorithmEntry> biomeAlgorithms = algorithmEntries(SearchKind.BIOME);
        replies.open(player, new OpenAstrolabeMessage(
                astrolabePos, star.level(), radiusBlocks, structures, biomes, history, summary,
                structureAlgorithms, biomeAlgorithms));
        // 引导：第一次真正打开占星仪界面（校验全部通过之后才算）
        GuideService.award(player, GuideStep.ASTROLABE);
        // 统计：每次校验通过的打开都记（与首次进度无关，guide 关闭也照常计数）
        ModStats.award(player, ModStats.ASTROLABE_OPENED);
    }

    /**
     * 开始一次搜索（会顶替该玩家之前的任务）。
     *
     * <p>两种目标共用同一条校验链（总开关 → 距离 → 占星仪仍在 → 附近有可见星引 → 冷却），
     * 之后按目标类型校验目标、由选中算法创建会话并解算半径 / 采样层；半径阶段失败不收费。</p>
     *
     * <p>{@code depth} 只在群系模式生效：核心按维度高度与 {@code search.biomeVerticalStep}
     * 解算成采样高度层列表放进 {@link SearchContext}；结构模式固定当前高度 1 层，
     * 忽略客户端传来的档位。</p>
     *
     * @param player       玩家
     * @param astrolabePos 占星仪坐标
     * @param kind         搜索目标类型（结构 / 群系）
     * @param targetId     搜索目标 ID（结构 / 群系）
     * @param depth        群系采样高度档位（结构模式忽略）
     */
    public static void requestSearch(ServerPlayer player, BlockPos astrolabePos, SearchKind kind,
                                     ResourceLocation targetId, SearchDepth depth) {
        requestSearch(player, astrolabePos, kind, targetId, depth, null, SearchReplies.LIVE);
    }

    /**
     * 不带算法选择、只替换应答出口的重载（GameTest 与旧调用方沿用）。
     *
     * @param player       玩家
     * @param astrolabePos 占星仪坐标
     * @param kind         搜索目标类型
     * @param targetId     搜索目标 ID
     * @param depth        群系采样高度档位（结构模式忽略）
     * @param replies      应答出口
     */
    public static void requestSearch(ServerPlayer player, BlockPos astrolabePos, SearchKind kind,
                                     ResourceLocation targetId, SearchDepth depth, SearchReplies replies) {
        requestSearch(player, astrolabePos, kind, targetId, depth, null, replies);
    }

    /**
     * 开始一次搜索的带应答出口重载：生产入口走 {@link SearchReplies#LIVE}，
     * GameTest 注入记录型实现断言拒绝消息、初始进度包与最终结果包。
     *
     * @param player       玩家
     * @param astrolabePos 占星仪坐标
     * @param kind         搜索目标类型（结构 / 群系）
     * @param targetId     搜索目标 ID
     * @param depth        群系采样高度档位（结构模式忽略）
     * @param algorithmId  玩家选择的算法 ID；{@code null} = 用服务端默认
     * @param replies      应答出口
     */
    public static void requestSearch(ServerPlayer player, BlockPos astrolabePos, SearchKind kind,
                                     ResourceLocation targetId, SearchDepth depth,
                                     @Nullable ResourceLocation algorithmId, SearchReplies replies) {
        SearchKind mode = SearchKind.orDefault(kind);
        // 校验链（公共前置 → 冷却 → 目标 → 半径 → 收费）在 SearchGate；事实由 GateProbe 按需读取
        GateProbe probe = GateProbe.forSearch(player, astrolabePos, mode, targetId, depth, algorithmId);
        SearchGate.Reason failure = SearchGate.firstFailure(SearchGate.searchPath(mode), probe);
        if (failure != null) {
            // 半径阶段可能已经为这次请求创建了算法会话，而后续的扣费阶段才失败；这里负责释放
            probe.closeSession();
            reject(player, mode, targetId, failure, probe, replies);
            return;
        }

        ServerLevel level = probe.level();
        long gameTime = probe.gameTime();
        int[] layers = probe.layers();
        int radiusChunks = probe.radiusChunks();
        SearchSession session = probe.session();
        SearchAlgorithm algorithm = probe.algorithm();
        if (session == null || algorithm == null) {
            // 校验链在半径阶段已经确认过会话存在；走到这里说明注册表被并发改动，按半径不可搜拒绝
            probe.closeSession();
            reject(player, mode, targetId, SearchGate.Reason.RADIUS_TOO_LARGE, probe, replies);
            return;
        }

        // 新搜索顶替旧任务（用户明确：用别的占星仪开始搜索会放弃先前的搜索）
        SearchTask replaced = TASKS.remove(player.getUUID());
        if (replaced != null) {
            if (!replaced.finished) {
                LOGGER.debug("[StarwardHearth] 占星仪搜索被新任务顶替：{}，{} {}，调用 {} 次，耗时 {} ms",
                        replaced.playerName, kindLabel(replaced.kind), replaced.targetId,
                        replaced.callCount, (System.nanoTime() - replaced.startNanos) / 1_000_000L);
            }
            replaced.closeSession();
        }
        SearchTask task = new SearchTask(player, level, astrolabePos, mode, targetId, radiusChunks,
                gameTime, session, algorithm);
        TASKS.put(player.getUUID(), task);
        LAST_SEARCH_TICK.put(player.getUUID(), gameTime);
        // 统计：校验链全部通过、任务已建好才算一次“执行搜索”；两种目标类型都计
        ModStats.award(player, ModStats.ASTROLABE_SEARCHED);

        int eta = Config.searchShowEta ? task.etaSeconds() : 0;
        replies.progress(player, new AstrolabeProgressMessage(mode, targetId, 0, eta));
        LOGGER.debug("[StarwardHearth] 占星仪开始搜索：{} @ {}，{} {}，算法 {}，半径 {} 区块，{} 层，"
                        + "tick 间隔 {} ms，tick 耗时 {} ms",
                player.getGameProfile().getName(), astrolabePos, kindLabel(mode), targetId, algorithm.id(),
                radiusChunks, layers.length, String.format("%.1f", averageTickMillis()),
                level.getServer().getAverageTickTime());
    }

    /**
     * 终止该玩家当前的搜索任务（界面右下角“终止搜索”按钮）。
     *
     * <p>任务按玩家唯一，因此不需要“哪台占星仪 / 哪一个目标”；没有任务时静默返回。取消成功后
     * 会回一条 {@code STATUS_CANCELLED} 结果包，界面据此把按钮切回“开始搜索”。</p>
     *
     * @param player 玩家
     */
    public static void requestCancel(ServerPlayer player) {
        requestCancel(player, SearchReplies.LIVE);
    }

    /**
     * 终止该玩家当前搜索任务的带应答出口重载。
     *
     * @param player  玩家
     * @param replies 应答出口
     */
    public static void requestCancel(ServerPlayer player, SearchReplies replies) {
        SearchTask task = TASKS.remove(player.getUUID());
        if (task == null) {
            return;
        }
        // 走统一的取消日志（扫描数 / 耗时 / 慢调用数），避免“终止搜索”这条路径没有诊断数据
        boolean preserved = cancel(task, player, AstrolabeSearchResultMessage.STATUS_CANCELLED, replies);
        if (!preserved) {
            // 保留了已找到的候选时结果包会直接显示在底栏，不再发笼统的“已终止”提示
            replies.message(player, "message.starwardhearth.astrolabe.cancelled");
        }
    }

    /**
     * 请求某个目标的下一条历史记录（界面右栏“加载更早记录”）。
     *
     * @param player       玩家
     * @param astrolabePos 占星仪坐标
     * @param kind         目标类型
     * @param targetId     目标 ID
     * @param offset       已加载该目标的记录条数
     */
    public static void requestHistory(ServerPlayer player, BlockPos astrolabePos, SearchKind kind,
                                      ResourceLocation targetId, int offset) {
        requestHistory(player, astrolabePos, kind, targetId, offset, SearchReplies.LIVE);
    }

    /**
     * 请求某个目标的下一条历史记录（带应答出口重载，供 GameTest 断言分包内容）。
     *
     * <p>与打开界面共用同一条校验链，避免界面打开后走远 / 占星仪被拆还能继续拉历史。
     * 校验失败时回一条动作栏提示 + 空页（hasMore=true）：客户端据此清掉“加载中”并保留
     * 按钮以便重试，不会把失败误当成“已经到底”。</p>
     *
     * @param player       玩家
     * @param astrolabePos 占星仪坐标
     * @param kind         目标类型
     * @param targetId     目标 ID
     * @param offset       已加载该目标的记录条数
     * @param replies      应答出口
     */
    public static void requestHistory(ServerPlayer player, BlockPos astrolabePos, SearchKind kind,
                                      ResourceLocation targetId, int offset, SearchReplies replies) {
        SearchKind mode = SearchKind.orDefault(kind);
        GateProbe probe = GateProbe.forOpen(player, astrolabePos);
        SearchGate.Reason failure = SearchGate.firstFailure(SearchGate.OPEN_PATH, probe);
        if (failure != null) {
            replies.message(player, failure.messageKey());
            // 空页 + hasMore=true：让客户端解除加载态并保留按钮可重试
            replies.history(player, new AstrolabeHistoryPageMessage(mode, targetId, List.of(), true));
            return;
        }
        ServerLevel level = probe.level();
        List<DiscoveryEntry> page = StarDiscoveryData.get(level).entriesForTarget(player.getUUID(),
                mode, targetId, Math.max(0, offset), HISTORY_PAGE_SIZE + 1);
        boolean hasMore = page.size() > HISTORY_PAGE_SIZE;
        if (hasMore) {
            page = page.subList(0, HISTORY_PAGE_SIZE);
        }
        replies.history(player, new AstrolabeHistoryPageMessage(mode, targetId, page, hasMore));
    }

    /**
     * 把一条“已发现目标”的坐标设为该玩家的**引路星**（每人一颗，新的顶替旧的）。
     *
     * <p>校验链与打开界面一致（总开关 → 距离 → 占星仪仍在 → 附近有可见星引），另加两条：
     * {@code guidingStar.enabled} 总开关，以及**记录校验**——该坐标必须真的在该玩家的
     * 已发现列表里（共享模式下也认别人发现的，但类型、目标与维度必须一致），避免客户端
     * 伪造坐标凭空在星空里刷出一颗引路星。</p>
     *
     * <p>写入成功后立刻回 {@link com.glasstarnight.starwardhearth.network.SyncGuidingStarMessage}：
     * 客户端缓存被整份覆盖，旧引路星在这一刻就从星空里消失（顶替不留窗口）。</p>
     *
     * @param player       玩家
     * @param astrolabePos 占星仪坐标
     * @param kind         目标类型（结构 / 群系）
     * @param targetId     搜索目标 ID
     * @param dimension    记录所在维度
     * @param pos          命中坐标
     * @param mode         落点方式（触地 / 高空）
     */
    public static void setGuidingStar(ServerPlayer player, BlockPos astrolabePos, SearchKind kind,
                                      ResourceLocation targetId, ResourceLocation dimension, BlockPos pos,
                                      LandingMode mode) {
        setGuidingStar(player, astrolabePos, kind, targetId, dimension, pos, mode, SearchReplies.LIVE);
    }

    /**
     * 设为引路星的带应答出口重载：生产入口走 {@link SearchReplies#LIVE}，
     * GameTest 注入记录型实现断言引路星同步包与拒绝消息。
     *
     * @param player       玩家
     * @param astrolabePos 占星仪坐标
     * @param kind         目标类型（结构 / 群系）
     * @param targetId     搜索目标 ID
     * @param dimension    记录所在维度
     * @param pos          命中坐标
     * @param mode         落点方式（触地 / 高空）
     * @param replies      应答出口
     */
    public static void setGuidingStar(ServerPlayer player, BlockPos astrolabePos, SearchKind kind,
                                      ResourceLocation targetId, ResourceLocation dimension, BlockPos pos,
                                      LandingMode mode, SearchReplies replies) {
        SearchKind targetKind = SearchKind.orDefault(kind);
        // 校验链（引路星开关 → 总开关 → 距离 → 占星仪 → 可见星引 → 记录）在 SearchGate
        GateProbe probe = GateProbe.forGuiding(player, astrolabePos, targetKind, targetId, dimension, pos);
        SearchGate.Reason failure = SearchGate.firstFailure(SearchGate.GUIDING_PATH, probe);
        if (failure != null) {
            replies.message(player, failure.messageKey());
            return;
        }
        ServerLevel level = probe.level();

        GuidingStarEntry entry = new GuidingStarEntry(UUID.randomUUID(), dimension, pos, targetKind,
                targetId, LandingMode.orDefault(mode), player.getGameProfile().getName(),
                level.getGameTime());
        boolean replaced = GuidingStarData.get(level).set(player.getUUID(), entry);
        // 立刻整份下发：客户端不自己猜结果，顶替时旧引路星也会同步消失
        // 动作栏不再播报“已设为引路星”：界面按钮会变暗并改文案，星空里那颗专用颜色的星就是结果
        replies.guidingStar(player);
        LOGGER.debug("[StarwardHearth] {} 设定引路星：{} {}，维度 {}，坐标 {}，落点 {}，{}",
                player.getGameProfile().getName(), kindLabel(targetKind), targetId, dimension, pos,
                entry.mode(), replaced ? "已顶替旧的引路星" : "新增");
        // 引导：第一次把一条已发现坐标设为引路星（顶替旧的也算）
        GuideService.award(player, GuideStep.GUIDING);
        // 统计：成功设定（含顶替旧的）每次计一次，与首次进度分开
        ModStats.award(player, ModStats.GUIDING_STAR_SET);
    }

    /**
     * 搜索目标显示名的翻译键。
     *
     * @param kind     目标类型
     * @param targetId 搜索目标 ID
     * @return 翻译键
     */
    public static String displayNameKey(SearchKind kind, ResourceLocation targetId) {
        if (kind == SearchKind.BIOME) {
            // 原版为每个群系都提供了 biome.<ns>.<path>（与 /locate biome 的补全同源）
            return "biome." + targetId.getNamespace() + "." + targetId.getPath();
        }
        return StructureCatalog.displayNameKey(targetId);
    }

    /**
     * 向玩家回一条“请求被拒绝”的结果包，让界面把右下角按钮从“终止搜索”切回“开始搜索”。
     *
     * <p>动作栏提示仍然单独发（含冷却秒数等细节），结果包只负责状态码与目标身份。</p>
     *
     * @param player   玩家
     * @param kind     目标类型
     * @param targetId 搜索目标 ID
     * @param reason   拒绝原因（消息键 + 结果状态码）
     * @param probe    校验时的事实缓存（冷却剩余秒数 / 所需经验等级）
     */
    private static void reject(ServerPlayer player, SearchKind kind, ResourceLocation targetId,
                               SearchGate.Reason reason, GateProbe probe, SearchReplies replies) {
        // 冷却与收费的提示带参数（剩余秒数 / 所需等级），其余原因无参数
        replies.message(player, reason.messageKey(), SearchGate.failureArgs(reason,
                probe::cooldownRemainingSeconds, probe::searchToll));
        replies.result(player,
                new AstrolabeSearchResultMessage(kind, targetId, reason.status(), null, 0, null, null));
    }

    /**
     * 服务器停止时清空任务与采样状态。
     *
     * <p>任务里持有 {@link ServerLevel} 与 {@link StarDiscoveryData} 引用；单人游戏退回标题界面再进
     * 另一个世界时，静态 Map 若不清理会把旧世界的对象留在内存里，下一次主世界 tick 还会去处理
     * 已卸载的维度。任务本身不持久化，清空即可。</p>
     *
     * @param event 服务器停止事件
     */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        // 给算法会话一个清理机会（例如附属算法自己持有的后台资源）；任务本身不持久化
        for (SearchTask task : TASKS.values()) {
            task.closeSession();
        }
        TASKS.clear();
        LAST_SEARCH_TICK.clear();
        lastTickNanos = 0L;
        tickSampleCount = 0;
        tickSampleIndex = 0;
    }

    /**
     * 服务端 tick：按预算推进所有搜索任务。
     *
     * <p>只在主世界的 {@link TickEvent.LevelTickEvent} 末调用一次，避免每个维度各跑一遍。</p>
     *
     * @param event 维度 tick 事件
     */
    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) {
            return;
        }
        tick(level, SearchReplies.LIVE);
    }

    /**
     * 推进主世界里的全部搜索任务（{@code onLevelTick} 过完事件阶段后转到这里）。
     *
     * <p>核心只负责“每 tick 叫一次算法”：全局时间预算、调用次数上限、TPS 自适应与防饿死
     * 全部交给各算法会话自己处理（内置网格算法在 {@code advance} 内部实现），核心不再
     * 跨任务统一截断或降速。只有算法自己通过 {@link SearchSession#slowCallPolicy()} 声明了
     * 慢调用策略时，核心才会在调用后按该策略跳过若干 tick。</p>
     *
     * <p>带应答出口：GameTest 不依赖真实世界刻，也能直接驱动一轮推进并断言进度包 / 结果包。
     * 非主世界维度一律忽略（与拆分前一致：避免每个维度各跑一遍）。</p>
     *
     * @param level   服务端维度（只有主世界维度生效）
     * @param replies 应答出口
     */
    public static void tick(ServerLevel level, SearchReplies replies) {
        MinecraftServer server = level.getServer();
        if (level != server.overworld()) {
            return;
        }
        sampleTick();
        if (TASKS.isEmpty()) {
            return;
        }

        // 先做离线 / 超时 / 占星仪失效检查（不参与预算）
        for (SearchTask task : new ArrayList<>(TASKS.values())) {
            ServerPlayer player = server.getPlayerList().getPlayer(task.playerId);
            if (player == null) {
                // 玩家下线：走统一取消日志，保留本次搜索的扫描数 / 耗时 / 慢调用数
                cancel(task, null, AstrolabeSearchResultMessage.STATUS_CANCELLED, replies);
                continue;
            }
            if (task.level.getGameTime() - task.startTick > Config.searchMaxTaskSeconds * 20L) {
                cancel(task, player, AstrolabeSearchResultMessage.STATUS_CANCELLED, replies);
                continue;
            }
            long taskTime = task.level.getGameTime();
            if (taskTime - task.lastValidateTick >= 20L) {
                task.lastValidateTick = taskTime;
                if (!validate(task, player)) {
                    cancel(task, player, AstrolabeSearchResultMessage.STATUS_CANCELLED, replies);
                }
            }
        }
        if (TASKS.isEmpty()) {
            return;
        }

        // 统一的冷却扣减只服务于算法自己声明的 SlowCallPolicy（默认没有）
        for (SearchTask task : new ArrayList<>(TASKS.values())) {
            if (task.cooldownTicks > 0) {
                task.cooldownTicks--;
            }
        }

        // 这个 deadline 只是给算法的建议返回时间（来自 search.taskBudgetMs），核心不再按它
        // 截断调度；算法可以忽略并使用自己的节奏
        long deadline = System.nanoTime() + Math.max(1, Config.searchTaskBudgetMs) * 1_000_000L;
        for (SearchTask task : new ArrayList<>(TASKS.values())) {
            if (!TASKS.containsKey(task.playerId)) {
                continue;
            }
            if (task.cooldownTicks > 0) {
                continue;
            }
            // 每 tick 最多调用算法自己声明的次数；核心不再叠加配置上限、TPS 自适应或防饿死
            int cap = Math.max(1, task.callCapPerTick);
            for (int i = 0; i < cap; i++) {
                if (!TASKS.containsKey(task.playerId)) {
                    break;
                }
                boolean worked = processOne(task, server, replies, deadline);
                if (!worked || task.cooldownTicks > 0) {
                    break;
                }
            }
        }
    }

    /**
     * 推进一个任务的一步：调用算法会话，并做核心统一的计时、熔断、进度与收尾。
     *
     * @param task   任务
     * @param server 服务器（取玩家发进度包）
     * @param replies 应答出口（发进度包 / 结果包）
     * @param deadline 传给算法的建议返回时间（{@code System.nanoTime()} 基准；核心不强制截断）
     * @return 本次调用确实完成了一份工作返回 {@code true}
     */
    private static boolean processOne(SearchTask task, MinecraftServer server, SearchReplies replies,
                                      long deadline) {
        long callStart = System.nanoTime();
        SearchStep step;
        try {
            step = task.session.advance(deadline);
        } catch (RuntimeException exception) {
            // 第三方算法抛异常时只终止这个任务并回错误状态，不能让一个附属算法打断服务端 tick
            LOGGER.warn("[StarwardHearth] 占星仪搜索算法出错（{}）：{} {}",
                    task.algorithmId, kindLabel(task.kind), task.targetId, exception);
            cancel(task, server.getPlayerList().getPlayer(task.playerId),
                    AstrolabeSearchResultMessage.STATUS_ERROR, replies);
            return true;
        }
        if (step == null) {
            LOGGER.warn("[StarwardHearth] 占星仪搜索算法返回了 null 的步进结果（{}）：{} {}",
                    task.algorithmId, kindLabel(task.kind), task.targetId);
            cancel(task, server.getPlayerList().getPlayer(task.playerId),
                    AstrolabeSearchResultMessage.STATUS_ERROR, replies);
            return true;
        }
        boolean worked = step.worked();
        if (worked) {
            task.callCount++;
            // 记录本次调用的真实耗时：慢调用熔断策略由算法自己提供（内置网格算法来自配置，
            // 其他算法默认关闭），核心只在调用返回后按其策略施加冷却
            long callMillis = (System.nanoTime() - callStart) / 1_000_000L;
            SlowCallPolicy policy = task.slowCallPolicy;
            if (policy != null) {
                int cooldown = SearchBudget.cooldownTicks(callMillis, policy.slowCallMillis(),
                        policy.cooldownPerSlowMillis(), policy.maxCooldownTicks());
                if (cooldown > 0) {
                    task.slowCallCount++;
                    task.cooldownTicks = cooldown;
                }
            }
        }

        long gameTime = task.level.getGameTime();
        if (worked && gameTime - task.lastProgressTick >= Math.max(5, Config.searchEtaUpdateTicks)) {
            task.lastProgressTick = gameTime;
            ServerPlayer player = server.getPlayerList().getPlayer(task.playerId);
            if (player != null) {
                int eta = Config.searchShowEta ? task.etaSeconds() : 0;
                replies.progress(player, new AstrolabeProgressMessage(
                        task.kind, task.targetId, task.percent(), eta));
            }
        }
        if (step.finished()) {
            SearchHit candidate = readBest(task);
            if (candidate != null && isRejectedCandidate(task, candidate)) {
                // 候选未通过核心校验（半径外 / 已发现 / 同一片群系）：不结束任务，通知算法继续
                handleRejectedCandidate(task, candidate, server, replies);
            } else {
                finish(task, server, replies);
            }
        }
        return worked;
    }

    /**
     * 校验任务仍然有效：占星仪还在（区块已加载时才查方块）、附近仍有可见的已激活星引。
     *
     * @param task   任务
     * @param player 玩家
     * @return 有效返回 {@code true}
     */
    private static boolean validate(SearchTask task, ServerPlayer player) {
        // 区块未加载时跳过方块校验，绝不为了“检查一下”去加载区块
        if (task.level.isLoaded(task.astrolabePos)
                && !task.level.getBlockState(task.astrolabePos).is(ModBlocks.ASTROLABE.get())) {
            return false;
        }
        return nearestVisibleStar(task.level, player, task.astrolabePos) != null;
    }

    /**
     * 完成任务：写记录、回结果、给提示。
     *
     * @param task   任务
     * @param server 服务器
     * @param replies 应答出口（发结果包 / 未找到提示）
     */
    private static void finish(SearchTask task, MinecraftServer server, SearchReplies replies) {
        TASKS.remove(task.playerId);
        if (task.finished) {
            return;
        }
        task.finished = true;
        ServerPlayer player = server.getPlayerList().getPlayer(task.playerId);
        long elapsedMillis = (System.nanoTime() - task.startNanos) / 1_000_000L;
        SearchHit best = validatedBestHit(task);
        if (best == null) {
            LOGGER.debug("[StarwardHearth] 占星仪搜索结束：{}，{} {}，算法 {}，未找到新目标，"
                            + "耗时 {} ms，调用 {} 次（慢调用 {} 次），tick 耗时 {} ms",
                    task.playerName, kindLabel(task.kind), task.targetId, task.algorithmId,
                    elapsedMillis, task.callCount, task.slowCallCount, server.getAverageTickTime());
            if (player != null) {
                replies.result(player, new AstrolabeSearchResultMessage(
                        task.kind, task.targetId, AstrolabeSearchResultMessage.STATUS_NOT_FOUND,
                        null, 0, null, task.level.dimension().location()));
                // “没找到”是失败反馈，照常播报（不再受“完成提示”开关控制——该开关已移除）
                replies.message(player, "message.starwardhearth.astrolabe.not_found");
            }
            task.closeSession();
            return;
        }

        ResourceLocation hit = best.hitId() == null ? task.targetId : best.hitId();
        task.data.record(new DiscoveryEntry(task.playerId, task.playerName,
                task.level.dimension().location(), task.targetId, hit,
                best.pos(), task.level.getGameTime(), task.kind));
        int distance = (int) Math.round(Math.sqrt(best.pos().distSqr(task.astrolabePos)));
        LOGGER.debug("[StarwardHearth] 占星仪搜索结束：{}，{} {}，算法 {}，找到 {} @ {}（{} 格），"
                        + "耗时 {} ms，调用 {} 次（慢调用 {} 次），tick 耗时 {} ms",
                task.playerName, kindLabel(task.kind), task.targetId, task.algorithmId, hit,
                best.pos(), distance, elapsedMillis, task.callCount, task.slowCallCount,
                server.getAverageTickTime());
        if (player != null) {
            replies.result(player, new AstrolabeSearchResultMessage(
                    task.kind, task.targetId, AstrolabeSearchResultMessage.STATUS_FOUND,
                    best.pos(), distance, hit, task.level.dimension().location()));
            // 找到结果不再发动作栏提示：结果已经通过结果包下发，界面底栏与右栏会显示
        }
        task.closeSession();
    }

    /**
     * 读取算法当前最优候选；读取抛异常时按没有候选处理并记日志。
     *
     * @param task 任务
     * @return 候选；没有或抛异常时返回 {@code null}
     */
    @Nullable
    private static SearchHit readBest(SearchTask task) {
        try {
            return task.session.best();
        } catch (RuntimeException exception) {
            LOGGER.warn("[StarwardHearth] 占星仪搜索算法读取候选失败（{}）：{} {}",
                    task.algorithmId, kindLabel(task.kind), task.targetId, exception);
            return null;
        }
    }

    /**
     * 核心对候选的校验：必须在搜索半径内，且不能是已发现坐标（群系还要避开已记录的
     * “同一片群系”）。这是玩法层的硬约束，第三方算法不能靠返回记录里的旧坐标绕过。
     *
     * @param task 任务
     * @param hit  候选
     * @return 应拒绝返回 {@code true}
     */
    private static boolean isRejectedCandidate(SearchTask task, SearchHit hit) {
        double maxDistance = task.radiusChunks * 16.0D;
        if (hit.pos().distSqr(task.astrolabePos) > maxDistance * maxDistance) {
            return true;
        }
        ResourceLocation dimension = task.level.dimension().location();
        if (task.data.isDiscovered(task.playerId, dimension, task.kind, task.targetId, hit.pos())) {
            return true;
        }
        return task.kind == SearchKind.BIOME
                && task.data.hasNearby(task.playerId, dimension, task.kind, task.targetId, hit.pos(),
                Math.max(1, Config.searchBiomeMinSeparation));
    }

    /**
     * 处理完成时被核心拒绝的候选：通知算法继续；同一坐标被反复交回时终止任务防止死循环。
     *
     * @param task     任务
     * @param rejected 被拒候选
     * @param server   服务器
     * @param replies  应答出口
     */
    private static void handleRejectedCandidate(SearchTask task, SearchHit rejected,
                                                MinecraftServer server, SearchReplies replies) {
        boolean samePosition = rejected.pos().equals(task.lastRejectedPos);
        task.repeatedRejections = samePosition ? task.repeatedRejections + 1 : 1;
        task.lastRejectedPos = rejected.pos();
        if (task.repeatedRejections > MAX_REPEATED_REJECTIONS) {
            LOGGER.warn("[StarwardHearth] 占星仪搜索算法反复交回同一个被拒候选，终止任务（{}）：{} {} @ {}",
                    task.algorithmId, kindLabel(task.kind), task.targetId, rejected.pos());
            cancel(task, server.getPlayerList().getPlayer(task.playerId),
                    AstrolabeSearchResultMessage.STATUS_ERROR, replies);
            return;
        }
        LOGGER.debug("[StarwardHearth] 候选被核心拒绝，通知算法继续（{}）：{} {} @ {}",
                task.algorithmId, kindLabel(task.kind), task.targetId, rejected.pos());
        try {
            task.session.onCandidateRejected(rejected);
        } catch (RuntimeException exception) {
            LOGGER.warn("[StarwardHearth] 占星仪搜索算法 onCandidateRejected 失败（{}）：{} {}",
                    task.algorithmId, kindLabel(task.kind), task.targetId, exception);
            cancel(task, server.getPlayerList().getPlayer(task.playerId),
                    AstrolabeSearchResultMessage.STATUS_ERROR, replies);
        }
    }

    /**
     * 读算法当前最优候选并校验它通过核心规则。
     *
     * <p>半径校验是核心对第三方算法的最后一道硬约束：算法若返回半径外坐标，不能写入发现
     * 记录（否则会变成免费远距离定位）；已发现 / 同一片群系的候选也不能重复写入记录。</p>
     *
     * @param task 任务
     * @return 通过校验的候选；没有或不合规时返回 {@code null}
     */
    @Nullable
    private static SearchHit validatedBestHit(SearchTask task) {
        SearchHit best = readBest(task);
        if (best == null) {
            return null;
        }
        double maxDistance = task.radiusChunks * 16.0D;
        if (best.pos().distSqr(task.astrolabePos) > maxDistance * maxDistance) {
            LOGGER.warn("[StarwardHearth] 占星仪搜索算法返回了半径外的坐标，已忽略：{}，{} {}，{}（半径 {} 区块）",
                    task.algorithmId, kindLabel(task.kind), task.targetId, best.pos(), task.radiusChunks);
            return null;
        }
        ResourceLocation dimension = task.level.dimension().location();
        if (task.data.isDiscovered(task.playerId, dimension, task.kind, task.targetId, best.pos())
                || (task.kind == SearchKind.BIOME && task.data.hasNearby(task.playerId, dimension,
                task.kind, task.targetId, best.pos(), Math.max(1, Config.searchBiomeMinSeparation)))) {
            LOGGER.debug("[StarwardHearth] 候选在记录中已存在，已忽略：{}，{} {}，{}",
                    task.algorithmId, kindLabel(task.kind), task.targetId, best.pos());
            return null;
        }
        return best;
    }

    /**
     * 取消任务并通知玩家；若已经找到候选，则先把候选写入记录并按「找到」回结果。
     *
     * <p>搜索可能在找到第一个候选后继续扫描（为了找更近的）。玩家中途终止、超时或
     * 占星仪失效时，已经扫到的候选仍是有效发现；旧实现会把它和任务一起丢掉，玩家
     * 白等一场。这里保留候选（记录 + 找到结果包），没有候选才回原来的取消状态码。</p>
     *
     * @param task    任务
     * @param player  玩家
     * @param status  取消状态码
     * @param replies 应答出口（发取消或保留候选的结果包）
     * @return 保留并下发了已找到的候选返回 {@code true}
     */
    private static boolean cancel(SearchTask task, ServerPlayer player, byte status, SearchReplies replies) {
        TASKS.remove(task.playerId);
        if (task.finished) {
            return false;
        }
        task.finished = true;
        long elapsedMillis = (System.nanoTime() - task.startNanos) / 1_000_000L;
        SearchHit best = validatedBestHit(task);
        if (best != null) {
            ResourceLocation hit = best.hitId() == null ? task.targetId : best.hitId();
            task.data.record(new DiscoveryEntry(task.playerId, task.playerName,
                    task.level.dimension().location(), task.targetId, hit,
                    best.pos(), task.level.getGameTime(), task.kind));
            int distance = (int) Math.round(Math.sqrt(best.pos().distSqr(task.astrolabePos)));
            LOGGER.debug("[StarwardHearth] 占星仪搜索取消（保留已找到的候选）：{}，{} {}，原状态 {}，"
                            + "算法 {}，找到 {} @ {}（{} 格），耗时 {} ms，调用 {} 次（慢调用 {} 次）",
                    task.playerName, kindLabel(task.kind), task.targetId, status, task.algorithmId,
                    hit, best.pos(), distance, elapsedMillis, task.callCount, task.slowCallCount);
            if (player != null) {
                replies.result(player, new AstrolabeSearchResultMessage(
                        task.kind, task.targetId, AstrolabeSearchResultMessage.STATUS_FOUND,
                        best.pos(), distance, hit, task.level.dimension().location()));
            }
            task.closeSession();
            return true;
        }
        LOGGER.debug("[StarwardHearth] 占星仪搜索取消：{}，{} {}，算法 {}，状态 {}，耗时 {} ms，"
                        + "调用 {} 次（慢调用 {} 次）",
                task.playerName, kindLabel(task.kind), task.targetId, task.algorithmId, status,
                elapsedMillis, task.callCount, task.slowCallCount);
        if (player != null) {
            replies.result(player, new AstrolabeSearchResultMessage(
                    task.kind, task.targetId, status, null, 0, null,
                    task.level.dimension().location()));
        }
        task.closeSession();
        return false;
    }

    /**
     * 找占星仪附近最近的、对该玩家可见的已激活星引（借它的等级）。
     *
     * @param level        维度
     * @param player       玩家
     * @param astrolabePos 占星仪坐标
     * @return 最近的可见星引；没有时返回 {@code null}
     */
    @Nullable
    private static StarEntry nearestVisibleStar(ServerLevel level, ServerPlayer player, BlockPos astrolabePos) {
        StarRegistryData data = StarRegistryData.get(level);
        double rangeSq = astrolabeRangeSq();
        String playerUuid = player.getUUID().toString();
        String playerName = player.getGameProfile().getName();
        StarEntry best = null;
        double bestDist = Double.MAX_VALUE;
        for (StarEntry entry : data.starsIn(level.dimension().location())) {
            double dist = entry.pos().distSqr(astrolabePos);
            if (dist > rangeSq) {
                continue;
            }
            boolean discovered = data.hasDiscovered(player.getUUID(), entry.id());
            if (!entry.isVisibleTo(playerUuid, playerName, discovered)) {
                continue;
            }
            if (dist < bestDist) {
                bestDist = dist;
                best = entry;
            }
        }
        return best;
    }

    /**
     * 占星仪“借等级”的最大距离平方。
     *
     * @return 距离平方
     */
    private static double astrolabeRangeSq() {
        double range = Math.max(4, Config.searchAstrolabeRange);
        return range * range;
    }

    /**
     * 这台星引借给占星仪的搜索半径（格），含风味修正。
     *
     * <p>风味「搜索范围扩大 / 缩小」是星核级属性，不经过领域索引——即使星引是 1 级
     * （没有领域）也照样生效。倍率已在 {@code StarStats} 里夹到 0.25~4.0，
     * 这里再把结果兜到至少 16 格（一个区块），避免缩小风把搜索压成无意义的单点。</p>
     *
     * @param star 占星仪借用的星引档案
     * @return 搜索半径（格）
     */
    private static int searchRadiusFor(StarEntry star) {
        int base = Config.searchRadiusForLevel(star.level());
        double multiplier = StarStats.of(star).searchMultiplier();
        return Math.max(16, (int) Math.round(base * multiplier));
    }

    /**
     * 解算某个档位在当前维度的实际采样高度列表。
     *
     * <p>「当前高度」档直接取占星仪方块自己的 y：观测设备在哪一层，就看哪一层，零额外成本，
     * 也让“把占星仪搬进洞穴”自然成为找地下群系的方式。</p>
     *
     * <p>「全高度」档以**占星仪所在高度**为锚点（保证观测点那一层一定被采样），向上、向下按
     * {@code search.biomeVerticalStep} 铺满 {@code [minBuildHeight, maxBuildHeight - 1]}，
     * 因此**任何高度上的群系都在覆盖范围内**；层数超过 {@link #MAX_LAYERS} 时自动把步长加倍
     * （最多加到 512），保证成本有硬上限。</p>
     *
     * @param level  服务端维度
     * @param depth  采样高度档位
     * @param origin 占星仪坐标（当前高度档取它的 y）
     * @return 采样高度数组（至少 1 层，从高到低排列，无重复）
     */
    private static int[] layersFor(ServerLevel level, SearchDepth depth, BlockPos origin) {
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight() - 1;
        if (depth != SearchDepth.FULL) {
            return new int[]{SearchGrid.clampY(origin.getY(), minY, maxY)};
        }
        // 锚点用占星仪自己的高度：保证“观测点所在层”一定被采样，其余层向上下铺满整个高度范围
        int anchor = SearchGrid.clampY(origin.getY(), minY, maxY);
        return SearchBudget.fullHeightLayers(minY, maxY, anchor, Config.searchBiomeVerticalStep,
                SearchBudget.MAX_LAYERS);
    }

    /**
     * 目标类型的中文标签（只用于日志）。
     *
     * @param kind 目标类型
     * @return “结构” / “群系”
     */
    private static String kindLabel(SearchKind kind) {
        return kind == SearchKind.BIOME ? "群系" : "结构";
    }

    /** 记录一次 tick 周期（毫秒），维持最近 100 个样本的滑动窗口；只用于“开始搜索”日志展示。 */
    private static void sampleTick() {
        long now = System.nanoTime();
        if (lastTickNanos != 0L) {
            double millis = (now - lastTickNanos) / 1_000_000.0D;
            // 暂停菜单 / 最小化 / 断点会让间隔变成秒级；这不是“服务器卡顿”，
            // 若计入平均会让搜索在恢复后长时间误判为繁忙，直接丢弃这类样本。
            if (millis > 0.0D && millis < 500.0D) {
                TICK_SAMPLES[tickSampleIndex] = millis;
                tickSampleIndex = (tickSampleIndex + 1) % TICK_SAMPLES.length;
                if (tickSampleCount < TICK_SAMPLES.length) {
                    tickSampleCount++;
                }
            }
        }
        lastTickNanos = now;
    }

    /**
     * 最近 100 tick 的平均周期（毫秒，正常约 50 = 20 TPS）。
     *
     * <p>只用于“开始搜索”日志展示，不再作为自适应判据：服务器落后时主循环会连续补 tick，
     * 起点间隔反而变短（日志里出现过 29.9 / 40.9 ms），用它判断繁忙程度会被骗。</p>
     *
     * @return 平均 tick 周期
     */
    private static double averageTickMillis() {
        if (tickSampleCount == 0) {
            return 20.0D;
        }
        double sum = 0.0D;
        for (int i = 0; i < tickSampleCount; i++) {
            sum += TICK_SAMPLES[i];
        }
        return sum / tickSampleCount;
    }

    /**
     * 校验链的事实来源：只在阶段被询问时才读取世界 / 配置 / 目录，并缓存结果供后续建任务、发包复用。
     *
     * <p>惰性保证「距离不通过就不读方块」「冷却中不查目标」这类短路；缓存保证通过后建任务用的
     * 仍是校验时那一份结果（游戏刻、目标持有者、采样层与步长等）。扣费放在 TOLL 阶段通过时
     * 立即执行；TOLL 已排在半径校验之后，半径超限不会被扣费（搜索开始后的取消仍不退）。</p>
     */
    private static final class GateProbe implements SearchGate.Probe {

        /** 玩家。 */
        private final ServerPlayer player;

        /** 占星仪坐标。 */
        private final BlockPos astrolabePos;

        /** 搜索目标类型（打开界面用不到目标，按结构存）。 */
        private final SearchKind kind;

        /** 搜索目标 ID（设为引路星时用于记录校验；打开界面为 null）。 */
        @Nullable
        private final ResourceLocation targetId;

        /** 群系采样高度档位（开始搜索才有意义）。 */
        @Nullable
        private final SearchDepth depth;

        /** 设为引路星时要校验的记录维度（其他入口为 null）。 */
        @Nullable
        private final ResourceLocation recordDimension;

        /** 设为引路星时要校验的记录坐标（其他入口为 null）。 */
        @Nullable
        private final BlockPos recordPos;

        /** 开始搜索时玩家在界面上选择的算法 ID（其他入口与未选择时均为 null）。 */
        @Nullable
        private final ResourceLocation requestedAlgorithm;

        /** 维度：首次需要读世界时才取，避免总开关关闭时也碰世界。 */
        private ServerLevel level;

        /** 最近可见星引（读一次缓存，{@code null} = 找了但没有）。 */
        @Nullable
        private StarEntry star;

        /** 是否已查找过可见星引（区分「没找过」与「找了但没有」）。 */
        private boolean starResolved;

        /** 当前游戏时间（首次用到时取一次）。 */
        private long gameTime;

        /** 是否已取游戏时间。 */
        private boolean gameTimeResolved;

        /** 冷却剩余秒数。 */
        private int cooldownRemaining;

        /** 是否已计算冷却。 */
        private boolean cooldownResolved;

        /** 目标群系（群系模式查目录的结果，结构模式为 null）。 */
        @Nullable
        private Holder<Biome> biome;

        /** 结构模式下只含目标结构的持有者集合（群系模式为 null）。 */
        @Nullable
        private HolderSet<Structure> structures;

        /** 结构模式下目标结构所属的代表集合，仅用于成本估算（群系模式 / 无集合归属时为 null）。 */
        @Nullable
        private Holder<StructureSet> structureSet;

        /** 是否已查过目标目录。 */
        private boolean targetResolved;

        /** 本次搜索选中的算法；尚未走到半径阶段时为 null。 */
        @Nullable
        private SearchAlgorithm algorithm;

        /** 本次搜索的算法会话；在半径阶段创建。 */
        @Nullable
        private SearchSession session;

        /** 是否已经尝试过创建会话（区分「没试过」与「试过但失败」）。 */
        private boolean sessionResolved;

        /** {@code create} 正常返回 null 且算法声明是“搜索范围过大”时置真。 */
        private boolean createRejectedForRadius;

        /** 搜索收费所需经验等级。 */
        private int toll;

        /** 是否已读取收费。 */
        private boolean tollResolved;

        /** 实际采样高度档位（结构模式恒为当前高度）。 */
        private SearchDepth resolvedDepth = SearchDepth.CURRENT;

        /** 采样高度列表。 */
        private int[] layers = new int[0];

        /** 目标半径（区块）。 */
        private int radiusChunks;

        /** 目标半径（格）。 */
        private int radiusBlocks;

        /** 是否已解算半径 / 采样层。 */
        private boolean radiusResolved;

        /** 记录校验结果。 */
        private boolean recorded;

        /** 是否已查过记录。 */
        private boolean recordedResolved;

        /** 只保存入口上下文；需要读世界 / 目录时在对应阶段惰性解析，避免提前触碰世界。 */
        private GateProbe(ServerPlayer player, BlockPos astrolabePos, SearchKind kind,
                          @Nullable ResourceLocation targetId, @Nullable SearchDepth depth,
                          @Nullable ResourceLocation recordDimension, @Nullable BlockPos recordPos,
                          @Nullable ResourceLocation requestedAlgorithm) {
            this.player = player;
            this.astrolabePos = astrolabePos;
            this.kind = kind;
            this.targetId = targetId;
            this.depth = depth;
            this.recordDimension = recordDimension;
            this.recordPos = recordPos;
            this.requestedAlgorithm = requestedAlgorithm;
        }

        /**
         * 打开界面的校验事实来源（只用公共前置四个阶段）。
         *
         * @param player       玩家
         * @param astrolabePos 占星仪坐标
         * @return 事实来源
         */
        static GateProbe forOpen(ServerPlayer player, BlockPos astrolabePos) {
            return new GateProbe(player, astrolabePos, SearchKind.STRUCTURE, null, null, null, null, null);
        }

        /**
         * 开始搜索的校验事实来源。
         *
         * @param player       玩家
         * @param astrolabePos 占星仪坐标
         * @param kind         已归一化的目标类型
         * @param targetId     目标 ID
         * @param depth        群系采样高度档位（结构模式忽略）
         * @param algorithmId  玩家选择的算法 ID；{@code null} = 用服务端默认
         * @return 事实来源
         */
        static GateProbe forSearch(ServerPlayer player, BlockPos astrolabePos, SearchKind kind,
                                   ResourceLocation targetId, @Nullable SearchDepth depth,
                                   @Nullable ResourceLocation algorithmId) {
            return new GateProbe(player, astrolabePos, kind, targetId, depth, null, null, algorithmId);
        }

        /**
         * 设为引路星的校验事实来源。
         *
         * @param player       玩家
         * @param astrolabePos 占星仪坐标
         * @param kind         已归一化的目标类型
         * @param targetId     目标 ID
         * @param dimension    记录所在维度
         * @param pos          命中坐标
         * @return 事实来源
         */
        static GateProbe forGuiding(ServerPlayer player, BlockPos astrolabePos, SearchKind kind,
                                    ResourceLocation targetId, ResourceLocation dimension, BlockPos pos) {
            return new GateProbe(player, astrolabePos, kind, targetId, null, dimension, pos, null);
        }

        /**
         * 按阶段判定（只有路径走到该阶段才会被调用）；读取到的事实会缓存，供后续阶段与建任务复用。
         */
        @Override
        public boolean fails(SearchGate.Stage stage) {
            // 用 switch 表达式：新增阶段却没在这里实现时编译报错，不会静默放行
            return switch (stage) {
                case GUIDING_ENABLED -> !Config.guidingStarEnabled;
                case SEARCH_ENABLED -> !Config.searchEnabled;
                case RANGE -> this.player.blockPosition().distSqr(this.astrolabePos) > astrolabeRangeSq();
                case ASTROLABE -> !level().getBlockState(this.astrolabePos).is(ModBlocks.ASTROLABE.get());
                case VISIBLE_STAR -> star() == null;
                case COOLDOWN -> cooldownRemainingSeconds() > 0;
                case BIOME_TARGET -> {
                    resolveTarget();
                    yield this.biome == null;
                }
                case STRUCTURE_TARGET -> {
                    resolveTarget();
                    yield this.structures == null || this.structures.size() == 0;
                }
                case TOLL -> chargeToll();
                case RADIUS -> {
                    resolveRadius();
                    yield session() == null && this.createRejectedForRadius;
                }
                case ALGORITHM -> session() == null;
                case RECORDED -> !isRecorded();
            };
        }

        /**
         * 取（或首次读取）玩家所在维度。
         *
         * @return 服务端维度
         */
        ServerLevel level() {
            if (this.level == null) {
                this.level = this.player.serverLevel();
            }
            return this.level;
        }

        /**
         * 取（或首次查找）占星仪附近最近的可见星引。
         *
         * @return 星引档案；没有时返回 {@code null}
         */
        @Nullable
        StarEntry star() {
            if (!this.starResolved) {
                this.star = nearestVisibleStar(level(), this.player, this.astrolabePos);
                this.starResolved = true;
            }
            return this.star;
        }

        /**
         * 取（或首次读取）开始搜索时的游戏时间；建任务与记冷却时间戳都用这一份。
         *
         * @return 游戏刻
         */
        long gameTime() {
            if (!this.gameTimeResolved) {
                this.gameTime = level().getGameTime();
                this.gameTimeResolved = true;
            }
            return this.gameTime;
        }

        /**
         * 取（或首次计算）开始搜索的冷却剩余秒数。
         *
         * @return 剩余秒数（0 = 可用）
         */
        int cooldownRemainingSeconds() {
            if (!this.cooldownResolved) {
                Long last = LAST_SEARCH_TICK.get(this.player.getUUID());
                this.cooldownRemaining = last == null ? 0
                        : SearchBudget.cooldownRemainingSeconds(gameTime(), last, Config.searchCooldownSeconds);
                this.cooldownResolved = true;
            }
            return this.cooldownRemaining;
        }

        /**
         * 查一次当前维度的目标目录（结构查结构、群系查群系），结果缓存供后续复用。
         */
        private void resolveTarget() {
            if (this.targetResolved) {
                return;
            }
            this.targetResolved = true;
            if (this.kind == SearchKind.BIOME) {
                this.biome = BiomeCatalog.find(level(), this.targetId);
                return;
            }
            StructureCatalog.Entry entry = StructureCatalog.find(level(), this.targetId);
            if (entry == null) {
                return;
            }
            // 目标只含这一个结构：定位返回的只能是它，同集合的其它结构不会再被算进来
            this.structures = HolderSet.direct(List.of(entry.holder()));
            // 所属集合只用于成本估算；多集合时取间距最小的那个
            this.structureSet = StructureCatalog.tightestSet(entry);
        }

        /**
         * 取（或首次读取）搜索收费所需经验等级。
         *
         * @return 所需等级（0 = 不收费）
         */
        int searchToll() {
            if (!this.tollResolved) {
                StarEntry found = star();
                this.toll = found == null ? 0 : StarStats.of(found).searchToll();
                this.tollResolved = true;
            }
            return this.toll;
        }

        /**
         * 检查收费：经验不够返回 {@code true}；够就当场扣。
         *
         * <p>半径校验排在 TOLL 之前，超限不会走到这里；搜索开始后的取消 / 超时仍不退
         * （否则玩家可以先搜索、拿到候选后再取消来白嫖）。</p>
         *
         * @return 经验不足返回 {@code true}
         */
        private boolean chargeToll() {
            int cost = searchToll();
            if (cost <= 0) {
                return false;
            }
            if (this.player.experienceLevel < cost) {
                return true;
            }
            this.player.giveExperienceLevels(-cost);
            return false;
        }

        /**
         * 解算半径 / 采样层（结果缓存供后续建任务复用）。
         *
         * <p>网格步长等具体算法才能决定的事不在核心做：算法在 {@link #session()} 里通过
         * {@link SearchAlgorithm#create(SearchContext)} 自行判断能否接受本次半径。</p>
         */
        private void resolveRadius() {
            if (this.radiusResolved) {
                return;
            }
            this.radiusResolved = true;
            // 采样高度档位：结构模式强制当前高度 1 层；群系按玩家选的档位解算成实际 y 列表
            this.resolvedDepth = this.kind == SearchKind.BIOME ? SearchDepth.orDefault(this.depth) : SearchDepth.CURRENT;
            this.layers = layersFor(level(), this.resolvedDepth, this.astrolabePos);
            this.radiusBlocks = searchRadiusFor(star());
            this.radiusChunks = Math.max(1, (this.radiusBlocks + 15) / 16);
        }

        /**
         * 解算并缓存本次搜索的算法会话（在半径阶段调用）。
         *
         * @return 会话；没有可用算法、目标非法或算法返回 null 时返回 null
         */
        @Nullable
        SearchSession session() {
            if (this.sessionResolved) {
                return this.session;
            }
            this.sessionResolved = true;
            resolveRadius();
            if (this.targetId == null) {
                return null;
            }
            SearchAlgorithm chosen = selectAlgorithm(this.kind, this.requestedAlgorithm);
            if (chosen == null) {
                LOGGER.warn("[StarwardHearth] 没有可用的占星仪搜索算法（{} {}）",
                        kindLabel(this.kind), this.targetId);
                return null;
            }
            this.algorithm = chosen;
            SearchContext context = new SearchContext(level(), this.player, this.astrolabePos, this.kind, this.targetId,
                    this.structureSet, this.structures, this.biome,
                    this.radiusBlocks, this.radiusChunks, this.resolvedDepth, this.layers,
                    new TaskDiscoveryView(level(), this.player, this.kind, this.targetId),
                    snapshotSettings());
            try {
                this.session = chosen.create(context);
                if (this.session == null) {
                    this.createRejectedForRadius = chosen.createRejectedForRadius();
                }
            } catch (RuntimeException exception) {
                LOGGER.warn("[StarwardHearth] 占星仪搜索算法创建会话失败（{}）：{} {}",
                        chosen.id(), kindLabel(this.kind), this.targetId, exception);
                this.session = null;
            }
            return this.session;
        }

        /**
         * 本次搜索选中的算法（会话创建成功后非空）。
         *
         * @return 算法；尚未创建会话时可能为 {@code null}
         */
        @Nullable
        SearchAlgorithm algorithm() {
            return this.algorithm;
        }

        /**
         * 释放半径阶段已经创建、但最终没有交给任务的算法会话（拒绝 / 校验失败时用）。
         */
        void closeSession() {
            if (this.session == null) {
                return;
            }
            SearchSession closed = this.session;
            this.session = null;
            try {
                closed.close();
            } catch (RuntimeException exception) {
                LOGGER.warn("[StarwardHearth] 占星仪搜索算法关闭会话失败", exception);
            }
        }

        /**
         * 查（或复用）该坐标是否真的在这名玩家的已发现记录里。
         *
         * @return 已记录返回 {@code true}
         */
        boolean isRecorded() {
            if (!this.recordedResolved) {
                this.recorded = StarDiscoveryData.get(level()).isDiscovered(this.player.getUUID(),
                        Objects.requireNonNull(this.recordDimension), this.kind,
                        Objects.requireNonNull(this.targetId), Objects.requireNonNull(this.recordPos));
                this.recordedResolved = true;
            }
            return this.recorded;
        }

        /**
         * 目标结构（群系模式为 {@code null}）。
         *
         * @return 只含目标结构的持有者集合
         */
        @Nullable
        HolderSet<Structure> structures() {
            return this.structures;
        }

        /**
         * 目标群系（结构模式为 {@code null}）。
         *
         * @return 群系持有者
         */
        @Nullable
        Holder<Biome> biome() {
            return this.biome;
        }

        /**
         * 结构模式下目标结构的代表集合（群系模式为 {@code null}）。
         *
         * <p>只用于网格步长 / 每 tick 上限的成本估算；一个结构属于多个集合时取间距最小的那个。</p>
         *
         * @return 结构集合持有者
         */
        @Nullable
        Holder<StructureSet> structureSet() {
            return this.structureSet;
        }

        /**
         * 实际采样高度档位（结构模式恒为当前高度）。
         *
         * @return 档位
         */
        SearchDepth resolvedDepth() {
            return this.resolvedDepth;
        }

        /**
         * 采样高度列表。
         *
         * @return 从高到低的 y 列表
         */
        int[] layers() {
            return this.layers;
        }

        /**
         * 目标半径（区块）。
         *
         * @return 区块数
         */
        int radiusChunks() {
            return this.radiusChunks;
        }

        /**
         * 目标半径（格）。
         *
         * @return 格数
         */
        int radiusBlocks() {
            return this.radiusBlocks;
        }
    }

    /**
     * 某个目标类型允许使用的算法候选（配置里的可选列表 + 默认算法，已过滤无效项）。
     *
     * @param kind 目标类型
     * @return 不可变候选列表；没有可用算法时为空
     */
    private static List<SearchAlgorithm> offeredAlgorithms(SearchKind kind) {
        SearchAlgorithm builtin = SearchAlgorithmRegistry.get(GridSearchAlgorithm.ID);
        boolean biome = kind == SearchKind.BIOME;
        return SearchAlgorithmSelection.offered(kind,
                biome ? Config.searchAlgorithmBiome : Config.searchAlgorithmStructure,
                biome ? Config.searchAlgorithmBiomeChoices : Config.searchAlgorithmStructureChoices,
                builtin, SearchAlgorithmRegistry::get, SearchAlgorithmRegistry.all());
    }

    /**
     * 把候选算法转成下发客户端的条目（ID + 展示名）。
     *
     * @param kind 目标类型
     * @return 候选条目列表（第一项即服务端默认）
     */
    private static List<OpenAstrolabeMessage.AlgorithmEntry> algorithmEntries(SearchKind kind) {
        List<OpenAstrolabeMessage.AlgorithmEntry> entries = new ArrayList<>();
        for (SearchAlgorithm algorithm : offeredAlgorithms(kind)) {
            Component displayName;
            try {
                displayName = algorithm.displayName();
            } catch (RuntimeException exception) {
                LOGGER.warn("[StarwardHearth] 占星仪搜索算法 displayName() 失败（{}）",
                        algorithm.id(), exception);
                displayName = null;
            }
            if (displayName == null) {
                displayName = Component.literal(algorithm.id().toString());
            }
            entries.add(new OpenAstrolabeMessage.AlgorithmEntry(algorithm.id(), displayName));
        }
        return entries;
    }

    /**
     * 按服务端候选选择本次搜索使用的算法；玩家请求的 ID 不在候选里时回退第一项。
     *
     * @param kind        目标类型
     * @param requestedId 玩家在界面上选择的算法 ID（可空）
     * @return 选中的算法；没有可用算法时返回 {@code null}
     */
    @Nullable
    private static SearchAlgorithm selectAlgorithm(SearchKind kind, @Nullable ResourceLocation requestedId) {
        List<SearchAlgorithm> offered = offeredAlgorithms(kind);
        SearchAlgorithm selected = SearchAlgorithmSelection.select(offered, requestedId);
        if (selected == null) {
            LOGGER.warn("[StarwardHearth] 没有可用的占星仪搜索算法：目标={}", kindLabel(kind));
        } else if (requestedId != null && !requestedId.equals(selected.id())) {
            LOGGER.debug("[StarwardHearth] 玩家选择的搜索算法不在服务端允许列表内，已回退默认：目标={}，请求={}，采用={}",
                    kindLabel(kind), requestedId, selected.id());
        }
        return selected;
    }

    /**
     * 任务开始时的搜索配置快照（算法可读的配置项）。
     *
     * @return 配置快照
     */
    private static SearchSettings snapshotSettings() {
        return new SearchSettings(Config.searchSmallRadiusChunks, Config.searchMaxCallsPerTick,
                Config.searchDensitySpacingTight, Config.searchDensitySpacingLoose,
                Config.searchBiomeSamplingInterval, Config.searchBiomeMinSeparation,
                Config.searchEtaSafetyPercent);
    }

    /**
     * 绑定本次任务玩家 / 维度 / 目标的已发现查询实现。
     */
    private static final class TaskDiscoveryView implements DiscoveryView {

        /** 已发现记录（任务内复用同一份 SavedData）。 */
        private final StarDiscoveryData data;

        /** 玩家 UUID。 */
        private final UUID playerId;

        /** 维度 ID。 */
        private final ResourceLocation dimension;

        /** 目标类型。 */
        private final SearchKind kind;

        /** 目标 ID。 */
        private final ResourceLocation targetId;

        TaskDiscoveryView(ServerLevel level, ServerPlayer player, SearchKind kind, ResourceLocation targetId) {
            this.data = StarDiscoveryData.get(level);
            this.playerId = player.getUUID();
            this.dimension = level.dimension().location();
            this.kind = kind;
            this.targetId = targetId;
        }

        /** 查该坐标是否已按本次任务的目标与玩家记录。 */
        @Override
        public boolean isDiscovered(BlockPos pos) {
            return this.data.isDiscovered(this.playerId, this.dimension, this.kind, this.targetId, pos);
        }

        /** 查该坐标附近是否已有同一目标的一片记录。 */
        @Override
        public boolean hasNearby(BlockPos pos, int separationBlocks) {
            return this.data.hasNearby(this.playerId, this.dimension, this.kind, this.targetId, pos,
                    Math.max(1, separationBlocks));
        }
    }

    /** 单次搜索任务。 */
    private static final class SearchTask {

        /** 玩家 UUID。 */
        private final UUID playerId;

        /** 玩家名字（记录共享模式显示用）。 */
        private final String playerName;

        /** 搜索所在维度。 */
        private final ServerLevel level;

        /** 占星仪坐标（观测原点）。 */
        private final BlockPos astrolabePos;

        /** 搜索目标类型（结构 / 群系）。 */
        private final SearchKind kind;

        /** 搜索目标 ID（结构 / 群系）。 */
        private final ResourceLocation targetId;

        /** 目标半径（区块），用于核心落盘前过滤半径外候选。 */
        private final int radiusChunks;

        /** 开始时的游戏时间。 */
        private final long startTick;

        /** 已发现记录（任务内复用同一份 SavedData，写入与查询都走它）。 */
        private final StarDiscoveryData data;

        /** 算法会话。 */
        private final SearchSession session;

        /** 本次选中的算法 ID（日志用）。 */
        private final String algorithmId;

        /** 本会话每 tick 调用上限（构造时从会话读出）。 */
        private final int callCapPerTick;

        /** 算法自己的慢调用熔断策略（构造时从会话读出；{@code null} = 不启用核心熔断）。 */
        @Nullable
        private final SlowCallPolicy slowCallPolicy;

        /** 上次发进度包的游戏时间。 */
        private long lastProgressTick;

        /** 上次校验的游戏时间。 */
        private long lastValidateTick;

        /** 任务开始的墙钟时间（纳秒）。用墙钟而不是 gameTime：卡顿时 gameTime 会变慢，算不出真实耗时。 */
        private final long startNanos = System.nanoTime();

        /** 实际发起算法调用的次数（只有 worked 的步计入）。 */
        private int callCount;

        /** 其中耗时超过 {@link Config#searchSlowCallMs} 的次数。 */
        private int slowCallCount;

        /** 慢调用熔断剩余 tick 数：> 0 时本任务跳过推进。 */
        private int cooldownTicks;

        /** 是否已经结束或取消（防止 finish / cancel 重复打日志）。 */
        private boolean finished;

        /** 上一次被核心拒绝的候选坐标（只在完成时拒绝时记录）。 */
        @Nullable
        private BlockPos lastRejectedPos;

        /** 同一个被拒坐标连续被拒绝的次数。 */
        private int repeatedRejections;

        /** 会话是否已关闭（完成 / 取消 / 顶替都会关闭，只关一次）。 */
        private boolean sessionClosed;

        SearchTask(ServerPlayer player, ServerLevel level, BlockPos astrolabePos, SearchKind kind,
                   ResourceLocation targetId, int radiusChunks, long startTick,
                   SearchSession session, SearchAlgorithm algorithm) {
            this.playerId = player.getUUID();
            this.playerName = player.getGameProfile().getName();
            this.level = level;
            this.astrolabePos = astrolabePos.immutable();
            this.kind = kind;
            this.targetId = targetId;
            this.radiusChunks = radiusChunks;
            this.startTick = startTick;
            this.data = StarDiscoveryData.get(level);
            this.session = session;
            this.algorithmId = algorithm.id().toString();
            this.lastProgressTick = startTick;
            this.lastValidateTick = startTick;
            int cap;
            try {
                cap = Math.max(1, session.callCapPerTick());
            } catch (RuntimeException exception) {
                // 第三方算法的上限方法抛异常也不能让扣费后的建任务阶段崩掉：回退配置上限
                LOGGER.warn("[StarwardHearth] 占星仪搜索算法 callCapPerTick() 失败（{}），回退配置值",
                        algorithm.id(), exception);
                cap = Math.max(1, Config.searchMaxCallsPerTick);
            }
            this.callCapPerTick = cap;
            SlowCallPolicy policy;
            try {
                policy = session.slowCallPolicy();
            } catch (RuntimeException exception) {
                LOGGER.warn("[StarwardHearth] 占星仪搜索算法 slowCallPolicy() 失败（{}），本任务不启用核心慢调用熔断",
                        algorithm.id(), exception);
                policy = null;
            }
            this.slowCallPolicy = policy;
        }

        /**
         * 已扫描百分比（算法抛异常时按 0 处理，不让进度读取打断服务端 tick）。
         *
         * @return 0~100
         */
        int percent() {
            try {
                return Math.max(0, Math.min(100, session.percent()));
            } catch (RuntimeException exception) {
                LOGGER.warn("[StarwardHearth] 占星仪搜索算法 percent() 失败（{}）", algorithmId, exception);
                return 0;
            }
        }

        /**
         * 预计剩余秒数（算法抛异常时按 0 = 不显示处理）。
         *
         * @return 秒数
         */
        int etaSeconds() {
            try {
                return Math.max(0, session.etaSeconds());
            } catch (RuntimeException exception) {
                LOGGER.warn("[StarwardHearth] 占星仪搜索算法 etaSeconds() 失败（{}）", algorithmId, exception);
                return 0;
            }
        }

        /**
         * 关闭算法会话；重复调用安全，异常只记日志。
         */
        void closeSession() {
            if (sessionClosed) {
                return;
            }
            sessionClosed = true;
            try {
                session.close();
            } catch (RuntimeException exception) {
                LOGGER.warn("[StarwardHearth] 占星仪搜索算法 close() 失败（{}）", algorithmId, exception);
            }
        }
    }
}
