package com.glasstarnight.starwardhearth.search;

import java.util.List;

/**
 * 占星仪搜索的预算 / 自适应 / 熔断 / ETA 纯计算（从 {@link AstrolabeSearchService} 拆出）。
 *
 * <p>这里不读取配置、不碰世界与玩家：所有阈值、系数和状态都由调用方以参数传入。
 * 拆开的目的，是让「配置配反、样本不足、步长翻倍、冷却封顶、队列剩余为 0」这些
 * 边界能脱离服务端做纯逻辑断言；调用方只负责把配置快照传进来并执行结果。</p>
 */
public final class SearchBudget {

    /** 单次任务的圆心数量上限：超过先增大步长，仍超过就拒绝，避免任务无限大。 */
    public static final int MAX_CENTERS = 30_000;

    /** 全高度档的层数上限：自定义维度再高也不让一次搜索变成十几倍成本。 */
    public static final int MAX_LAYERS = 12;

    /** 工具类，禁止实例化。 */
    private SearchBudget() {
    }

    /**
     * 按服务器真实 tick 耗时收缩每 tick 圆心数。
     *
     * <p>用原版平均 tick 耗时（F3 的 MS）判断繁忙程度：旧实现用两次 tick 起点间隔，
     * 服务器落后时会连续补 tick，间隔反而变短，自适应永远不降速。</p>
     *
     * @param configuredMaxCalls 配置的每 tick 圆心数
     * @param adaptive           是否启用自适应
     * @param tickTimeMs         服务器平均 tick 耗时（毫秒）
     * @param fullThresholdMs    满速阈值（毫秒）
     * @param slowThresholdMs    降速阈值（毫秒）
     * @return 本 tick 可用的圆心数（0 = 暂停）
     */
    public static int adaptiveCallsPerTick(int configuredMaxCalls, boolean adaptive, float tickTimeMs,
                                           int fullThresholdMs, int slowThresholdMs) {
        if (!adaptive) {
            return configuredMaxCalls;
        }
        // 配置项可以配反（降速阈值小于满速阈值），这里兜一下
        float slowThreshold = Math.max(fullThresholdMs + 1, slowThresholdMs);
        if (tickTimeMs <= fullThresholdMs) {
            // 正常 / 轻微波动：按配置的每 tick 数量跑
            return configuredMaxCalls;
        }
        if (tickTimeMs <= slowThreshold) {
            // 服务器开始忙：降到每 tick 一个圆心
            return 1;
        }
        // 明显卡顿：暂停，靠防饿死保底推进
        return 0;
    }

    /**
     * 按结构间距给出每 tick 最多处理几个圆心。
     *
     * <p>原版定位成本与间距成反比：间距 32 的结构在半径 16 区块内只有 1~4 个候选，
     * 间距 1 的埋藏宝藏则有上千个。</p>
     *
     * @param spacing            结构间距（区块）
     * @param tightSpacing       高密度阈值（区块）
     * @param looseSpacing       低密度阈值（区块）
     * @param configuredMaxCalls 配置的每 tick 圆心数
     * @return 每 tick 圆心数上限
     */
    public static int densityCallsForSpacing(int spacing, int tightSpacing, int looseSpacing,
                                             int configuredMaxCalls) {
        if (spacing <= tightSpacing) {
            return 1;
        }
        // 配置项可以配反（中密度阈值小于高密度阈值），按两者较大值兜底
        if (spacing <= Math.max(tightSpacing, looseSpacing)) {
            return 2;
        }
        return configuredMaxCalls;
    }

    /**
     * 按群系采样步长给出每 tick 最多处理几个圆心。
     *
     * <p>单次采样的成本约与 {@code (半径 / 步长)²} 成正比：步长 4 格比默认的 16 格
     * 贵约 16 倍，所以按步长收紧而不是套用结构模式的间距规则。</p>
     *
     * @param samplingInterval   采样步长（格）
     * @param configuredMaxCalls 配置的每 tick 圆心数
     * @return 每 tick 圆心数上限
     */
    public static int densityCallsForBiome(int samplingInterval, int configuredMaxCalls) {
        int interval = Math.max(1, samplingInterval);
        if (interval <= 4) {
            return 1;
        }
        if (interval <= 8) {
            return 2;
        }
        return configuredMaxCalls;
    }

    /**
     * 用所有任务里最紧的成本上限再收紧本 tick 预算。
     *
     * @param maxCalls   当前预算（0 = 暂停，保持暂停）
     * @param minDensity 所有任务中最低的单任务圆心上限
     * @return 收紧后的预算
     */
    public static int capCallsByDensity(int maxCalls, int minDensity) {
        return maxCalls > 0 ? Math.min(maxCalls, minDensity) : maxCalls;
    }

    /**
     * 防饿死：服务器一直繁忙（预算为 0）时，每 N tick 也强行推进一步。
     *
     * @param gameTime            当前游戏时间
     * @param minProgressEveryTicks 配置的强制推进间隔（最少按 10 tick 算）
     * @param maxCalls            当前预算
     * @return 补足后的预算
     */
    public static int starvationCalls(long gameTime, int minProgressEveryTicks, int maxCalls) {
        if (maxCalls == 0 && gameTime % Math.max(10, minProgressEveryTicks) == 0L) {
            return 1;
        }
        return maxCalls;
    }

    /**
     * 慢调用熔断：按本次调用耗时算出要跳过的 tick 数（0 = 不熔断）。
     *
     * @param callMillis         本次调用耗时（毫秒）
     * @param slowCallMs         慢调用阈值（毫秒）
     * @param cooldownPerSlowMs  每多出多少毫秒多跳 1 tick
     * @param maxCooldownTicks   冷却上限（tick）
     * @return 要跳过的 tick 数；未达慢调用阈值返回 0
     */
    public static int cooldownTicks(long callMillis, int slowCallMs, int cooldownPerSlowMs,
                                    int maxCooldownTicks) {
        if (callMillis < slowCallMs) {
            return 0;
        }
        int unit = Math.max(1, cooldownPerSlowMs);
        return (int) Math.min(maxCooldownTicks,
                Math.max(1L, (callMillis + unit - 1L) / unit));
    }

    /**
     * 冷却还剩几秒（0 = 已可用）。
     *
     * @param gameTime       当前游戏时间
     * @param lastSearchTick 上次开始搜索的游戏时间
     * @param cooldownSeconds 配置的冷却秒数（0 = 关闭）
     * @return 剩余秒数（向上取整）
     */
    public static int cooldownRemainingSeconds(long gameTime, long lastSearchTick, int cooldownSeconds) {
        if (cooldownSeconds <= 0) {
            return 0;
        }
        long readyAt = lastSearchTick + cooldownSeconds * 20L;
        if (gameTime >= readyAt) {
            return 0;
        }
        return (int) Math.ceil((readyAt - gameTime) / 20.0D);
    }

    /**
     * 选出圆心网格步长：从配置的小半径起步，超过圆心上限就翻倍（最多到 128），
     * 仍超限则返回 {@code -1} 表示拒绝搜索。
     *
     * @param radiusChunks    目标半径（区块）
     * @param configuredSmall 配置的小圆半径（区块）
     * @param layerCount      采样高度层数
     * @param maxCenters      圆心数量上限
     * @return 网格步长（会夹到不超过半径）；{@code -1} = 超限
     */
    public static int chooseGridStep(int radiusChunks, int configuredSmall, int layerCount,
                                     int maxCenters) {
        int small = Math.max(8, configuredSmall);
        while (small < 128 && SearchGrid.centerCount(radiusChunks, small, layerCount) > maxCenters) {
            small *= 2;
        }
        if (SearchGrid.centerCount(radiusChunks, small, layerCount) > maxCenters) {
            return -1;
        }
        return Math.min(small, radiusChunks);
    }

    /**
     * 全高度档的采样层：以占星仪高度为锚点铺满维度高度，层数超上限就把步长翻倍
     * （最多加到 512）。
     *
     * @param minY           最低可建筑高度
     * @param maxY           最高可建筑高度（含）
     * @param anchor         锚点高度（占星仪高度，已夹取）
     * @param configuredStep 配置的层间距（格，最少按 16 算）
     * @param maxLayers      允许的最大层数
     * @return 从高到低的采样高度数组
     */
    public static int[] fullHeightLayers(int minY, int maxY, int anchor, int configuredStep,
                                         int maxLayers) {
        int step = Math.max(16, configuredStep);
        List<Integer> values = SearchGrid.fullHeightLayers(minY, maxY, anchor, step);
        while (values.size() > maxLayers && step < 512) {
            step *= 2;
            values = SearchGrid.fullHeightLayers(minY, maxY, anchor, step);
        }
        int[] result = new int[values.size()];
        for (int i = 0; i < values.size(); i++) {
            result[i] = values.get(i);
        }
        return result;
    }

    /**
     * 已扫描百分比。
     *
     * @param processed 已处理圆心数
     * @param total     圆心总数
     * @return 0~100；总数为 0 时返回 100
     */
    public static int percent(int processed, int total) {
        if (total <= 0) {
            return 100;
        }
        return (int) Math.min(100L, processed * 100L / total);
    }

    /**
     * 预计剩余秒数（按当前处理速率 + 安全系数）。
     *
     * <p>用墙钟秒数：搜索本身会拖慢 tick，gameTime 增长变慢会让 ETA 偏小。
     * 处理不足 20 个圆心时先用计划速率估算，避免开头几秒的抖动把 ETA 拉爆。</p>
     *
     * @param remaining          队列剩余圆心数
     * @param processed          已处理圆心数
     * @param elapsedSeconds     任务已运行秒数
     * @param configuredMaxCalls 配置的每 tick 圆心数
     * @param safetyPercent      安全系数（百分数）
     * @return 剩余秒数；队列已空时为 0
     */
    public static int etaSeconds(int remaining, int processed, double elapsedSeconds,
                                 int configuredMaxCalls, int safetyPercent) {
        if (remaining <= 0) {
            return 0;
        }
        double elapsed = Math.max(0.05D, elapsedSeconds);
        double rate;
        if (processed < 20) {
            rate = Math.max(0.5D, configuredMaxCalls) * 20.0D;
        } else {
            rate = Math.max(0.05D, processed / elapsed);
        }
        double seconds = (remaining / rate) * (safetyPercent / 100.0D);
        return (int) Math.max(1L, Math.round(seconds));
    }

    /**
     * 队列按距离排序时，当前圆心的「最近可能距离」已超过已有最优，可以剪枝收工。
     *
     * @param centerDistance 圆心到占星仪的距离（格）
     * @param radiusBlocks   小圆半径（格）
     * @param bestDistSq     当前最优命中的距离平方
     * @return 可以剪枝返回 {@code true}
     */
    public static boolean canPrune(double centerDistance, double radiusBlocks, double bestDistSq) {
        double minPossible = centerDistance - radiusBlocks;
        return minPossible > 0.0D && minPossible * minPossible > bestDistSq;
    }
}
