package com.glasstarnight.starwardhearth.search;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.api.SearchAlgorithm;
import com.glasstarnight.starwardhearth.api.SearchContext;
import com.glasstarnight.starwardhearth.api.SearchHit;
import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.api.SearchSession;
import com.glasstarnight.starwardhearth.api.SearchStep;
import com.glasstarnight.starwardhearth.search.SearchGrid.Center;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Set;

/**
 * 占星仪内置搜索算法：小圆网格 + 分帧推进（与原 {@code AstrolabeSearchService} 的实现一致）。
 *
 * <p>把算法从服务里拆出后，它与其他附属算法走同一条 {@link SearchAlgorithm} 契约：
 * 圆心网格、剪枝、按间距 / 采样步长收紧成本、每 tick 时间预算、TPS 自适应、慢调用冷却、
 * 防饿死、进度与 ETA 都在这里；核心只负责每 tick 调用一次会话，入口校验、记录写入、
 * 结果包与引路星链路仍在服务端核心。</p>
 */
public final class GridSearchAlgorithm implements SearchAlgorithm {

    /** 算法 ID：主模组内置算法，也是配置缺省值。 */
    public static final ResourceLocation ID = new ResourceLocation(StarwardHearth.MOD_ID, "grid");

    /** 日志记录器。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * {@inheritDoc}
     */
    @Override
    public ResourceLocation id() {
        return ID;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Set<SearchKind> supportedKinds() {
        return Set.of(SearchKind.STRUCTURE, SearchKind.BIOME);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Component displayName() {
        return Component.translatable("screen.starwardhearth.astrolabe.algorithm.grid");
    }

    /**
     * {@inheritDoc}
     *
     * <p>内置算法 {@code create} 唯一返回 {@code null} 的情况是圆心数量超过上限（半径过大 /
     * 层数过多），因此仍按半径过大提示。</p>
     */
    @Override
    public boolean createRejectedForRadius() {
        return true;
    }

    /**
     * {@inheritDoc}
     *
     * <p>这里完成原实现中“入口校验阶段”的网格步长判断与圆心构建；返回 {@code null} 对应
     * 原实现的“圆心数量超过上限”拒绝。</p>
     */
    @Override
    @Nullable
    public SearchSession create(SearchContext context) {
        int[] layers = context.layers();
        int step = SearchBudget.chooseGridStep(context.radiusChunks(),
                context.settings().smallRadiusChunks(), layers.length, SearchBudget.MAX_CENTERS);
        if (step < 0) {
            return null;
        }
        List<Center> centers = SearchGrid.buildCenters(context.astrolabePos(), context.radiusChunks(),
                step, layers);
        int density;
        if (context.kind() == SearchKind.BIOME) {
            density = SearchBudget.densityCallsForBiome(context.settings().biomeSamplingInterval(),
                    context.settings().maxCallsPerTick());
        } else {
            density = SearchBudget.densityCallsForSpacing(spacingOf(context.structureSet()),
                    context.settings().densitySpacingTight(), context.settings().densitySpacingLoose(),
                    context.settings().maxCallsPerTick());
        }
        return new GridSession(context, new ArrayDeque<>(centers), density);
    }

    /**
     * 结构集合的间距（区块），用于估算一次定位要检查多少候选区块。
     *
     * @param holder 结构集合持有者（可空）
     * @return 间距（区块），至少 1
     */
    private static int spacingOf(@Nullable Holder<StructureSet> holder) {
        if (holder == null) {
            return 16;
        }
        StructurePlacement placement = holder.value().placement();
        return placement instanceof RandomSpreadStructurePlacement spread
                ? Math.max(1, spread.spacing()) : 16;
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

    /**
     * 内置网格算法的任务会话：一次 {@link #advance(long)} 做本 tick 的全部工作（内部自己
     * 按配置控制每 tick 多少个圆心、时间预算、TPS 自适应、慢调用冷却与防饿死）。
     */
    private static final class GridSession implements SearchSession {

        /** 本次搜索的只读上下文。 */
        private final SearchContext context;

        /** 待处理圆心（已按距离排序）。 */
        private final Deque<Center> centers;

        /** 圆心总数（进度分母）。 */
        private final int total;

        /** 结构看间距 / 群系看采样步长算出的每次 tick 工作上限。 */
        private final int densityCalls;

        /** 群系采样步长快照（格）。 */
        private final int biomeSamplingInterval;

        /** “同一片群系”最小间距快照（格）。 */
        private final int biomeMinSeparation;

        /** 已处理圆心数。 */
        private int processed;

        /** 当前最优命中坐标。 */
        @Nullable
        private BlockPos bestPos;

        /** 当前最优距离平方。 */
        private double bestDistSq = Double.MAX_VALUE;

        /** 当前最优命中的目标 ID（结构模式下是实际命中的结构，群系模式是群系本身）。 */
        @Nullable
        private ResourceLocation bestHitId;

        /** 会话创建时的墙钟时间（纳秒），供 ETA 估算使用。 */
        private final long startNanos = System.nanoTime();

        /** 内置算法自己的慢调用冷却剩余 tick 数（不经过核心的 SlowCallPolicy）。 */
        private int cooldownTicks;

        /**
         * 构造会话。
         *
         * @param context 搜索上下文
         * @param centers 圆心队列
         * @param density 本算法每 tick 调用上限
         */
        private GridSession(SearchContext context, Deque<Center> centers, int density) {
            this.context = context;
            this.centers = centers;
            this.total = centers.size();
            this.densityCalls = Math.max(1, density);
            this.biomeSamplingInterval = Math.max(1, context.settings().biomeSamplingInterval());
            this.biomeMinSeparation = Math.max(1, context.settings().biomeMinSeparation());
        }

        /**
         * 内部自己调度本 tick 的工作量：先处理自己的冷却 / TPS 自适应 / 防饿死，再在本地时间
         * 预算内处理若干圆心；单个圆心超过慢调用阈值时设置自己的冷却并结束本 tick。
         *
         * @param deadlineNanos 核心给出的建议返回时间（本实现只作参考，优先使用自己的预算）
         * @return 本步结果
         */
        @Override
        public SearchStep advance(long deadlineNanos) {
            if (centers.isEmpty()) {
                return new SearchStep(false, true);
            }
            if (cooldownTicks > 0) {
                cooldownTicks--;
                if (cooldownTicks > 0) {
                    return new SearchStep(false, false);
                }
            }
            MinecraftServer server = context.level().getServer();
            int maxCalls = SearchBudget.adaptiveCallsPerTick(Config.searchMaxCallsPerTick,
                    Config.searchAdaptiveTps, server.getAverageTickTime(),
                    Config.searchTickTimeFullMs, Config.searchTickTimeSlowMs);
            maxCalls = SearchBudget.capCallsByDensity(maxCalls, densityCalls);
            maxCalls = SearchBudget.starvationCalls(context.level().getGameTime(),
                    Config.searchMinProgressEveryTicks, maxCalls);
            if (maxCalls <= 0) {
                return new SearchStep(false, false);
            }
            long localDeadline = System.nanoTime()
                    + Math.max(1, Config.searchTaskBudgetMs) * 1_000_000L;
            int calls = 0;
            boolean workedAny = false;
            while (calls < maxCalls && System.nanoTime() < localDeadline) {
                Center center = centers.peek();
                if (center == null) {
                    return new SearchStep(workedAny, true);
                }
                // 剪枝：队列按距离排序，当前圆心“最近可能距离”都已超过已有最优，后面更远，直接结束
                if (bestPos != null) {
                    double centerDistance = Math.sqrt(center.pos().distSqr(context.astrolabePos()));
                    if (SearchBudget.canPrune(centerDistance, center.radiusChunks() * 16.0D, bestDistSq)) {
                        centers.clear();
                        return new SearchStep(true, true);
                    }
                }
                centers.poll();
                calls++;
                workedAny = true;
                processed++;
                long callStart = System.nanoTime();
                try {
                    if (context.kind() == SearchKind.BIOME) {
                        processBiomeCenter(center);
                    } else {
                        processStructureCenter(center);
                    }
                } catch (RuntimeException exception) {
                    // 第三方结构 / 群系源的实现可能抛异常：只跳过这个圆心，不影响其它任务
                    LOGGER.warn("[StarwardHearth] {}定位失败：dim={}，target={}，center={}",
                            kindLabel(context.kind()), context.level().dimension().location(),
                            context.targetId(), center.pos(), exception);
                }
                long callMillis = (System.nanoTime() - callStart) / 1_000_000L;
                int cooldown = SearchBudget.cooldownTicks(callMillis, Config.searchSlowCallMs,
                        Config.searchCooldownPerSlowMs, Config.searchMaxCooldownTicks);
                if (cooldown > 0) {
                    cooldownTicks = cooldown;
                    break;
                }
            }
            return new SearchStep(workedAny, centers.isEmpty());
        }

        /**
         * 结构模式的一个圆心：调一次原版结构定位，命中未记录结构就更新最优。
         *
         * @param center 圆心
         */
        private void processStructureCenter(Center center) {
            HolderSet<Structure> structures = context.structures();
            if (structures == null) {
                return;
            }
            Pair<BlockPos, Holder<Structure>> result = context.level().getChunkSource().getGenerator()
                    .findNearestMapStructure(context.level(), structures, center.pos(),
                            center.radiusChunks(), false);
            if (result == null) {
                return;
            }
            BlockPos found = result.getFirst();
            double distSq = found.distSqr(context.astrolabePos());
            double maxDistance = context.radiusChunks() * 16.0D;
            if (distSq > maxDistance * maxDistance) {
                return;
            }
            boolean discovered = context.discovered().isDiscovered(found);
            if (!discovered && distSq < bestDistSq) {
                bestPos = found.immutable();
                bestDistSq = distSq;
                bestHitId = result.getSecond().unwrapKey()
                        .map(ResourceKey::location)
                        .orElse(context.targetId());
            }
        }

        /**
         * 群系模式的一个圆心：调一次群系采样，命中未记录且与已记录片区分离的群系才更新最优。
         *
         * @param center 圆心
         */
        private void processBiomeCenter(Center center) {
            Holder<Biome> biome = context.biome();
            if (biome == null) {
                return;
            }
            BlockPos found = BiomeSearch.findNearest(context.level(), biome, center.pos(),
                    center.radiusChunks() * 16, biomeSamplingInterval);
            if (found == null) {
                return;
            }
            double distSq = found.distSqr(context.astrolabePos());
            double maxDistance = context.radiusChunks() * 16.0D;
            if (distSq > maxDistance * maxDistance) {
                return;
            }
            if (context.discovered().isDiscovered(found)) {
                return;
            }
            // 同一片群系：跳过这个圆心，继续找真正分离的另一片
            if (context.discovered().hasNearby(found, biomeMinSeparation)) {
                return;
            }
            if (distSq < bestDistSq) {
                bestPos = found;
                bestDistSq = distSq;
                // 群系没有“变体”概念，命中目标就是目标本身
                bestHitId = context.targetId();
            }
        }

        /**
         * 已扫描百分比。
         *
         * @return 0~100
         */
        @Override
        public int percent() {
            return SearchBudget.percent(processed, total);
        }

        /**
         * 预计剩余秒数（按当前处理速率 + 安全系数）。
         *
         * @return 秒数；队列已空时为 0
         */
        @Override
        public int etaSeconds() {
            double elapsedSeconds = Math.max(0.05D, (System.nanoTime() - startNanos) / 1_000_000_000.0D);
            return SearchBudget.etaSeconds(centers.size(), processed, elapsedSeconds,
                    context.settings().maxCallsPerTick(), context.settings().etaSafetyPercent());
        }

        /**
         * 当前最优候选。
         *
         * @return 候选；尚未找到时为 {@code null}
         */
        @Override
        @Nullable
        public SearchHit best() {
            return bestPos == null ? null : new SearchHit(bestPos, bestHitId);
        }

        /**
         * 内置算法已经把每 tick 的全部工作收进一次 {@link #advance(long)}，核心只需每 tick
         * 调用一次；返回 1 即可。核心不再用配置里的每 tick 上限收紧这个值。
         *
         * @return 1
         */
        @Override
        public int callCapPerTick() {
            return 1;
        }

        /**
         * 释放圆心队列。
         */
        @Override
        public void close() {
            centers.clear();
        }
    }
}
