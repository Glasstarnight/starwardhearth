import com.glasstarnight.starwardhearth.search.SearchBudget;

import java.util.List;

/**
 * 占星仪搜索预算的纯逻辑断言：TPS 自适应、密度上限、慢调用熔断、防饿死、
 * 网格步长选择、全高度采样层、百分比、ETA 与剪枝判定。
 *
 * <p>这些值原先内联在 {@code AstrolabeSearchService} 里，配置项配反、阈值边界与
 * 样本不足时的分支都不报编译错。抽成 {@link SearchBudget} 后逐条锁住边界。</p>
 */
final class SearchBudgetCheck {

    private SearchBudgetCheck() {
    }

    static void run() {
        adaptiveCalls();
        densityCalls();
        starvationAndCooldown();
        gridStepAndLayers();
        percentAndEta();
        prune();
    }

    private static void adaptiveCalls() {
        Check.eq("adaptive 关闭时不受 tick 耗时影响",
                SearchBudget.adaptiveCallsPerTick(4, false, 200.0F, 50, 80), 4);
        Check.eq("adaptive 正常速度按配置跑",
                SearchBudget.adaptiveCallsPerTick(4, true, 50.0F, 50, 80), 4);
        Check.eq("adaptive 满速阈值边界仍按配置",
                SearchBudget.adaptiveCallsPerTick(4, true, 50.01F, 50, 80), 1);
        Check.eq("adaptive 开始变忙降到 1",
                SearchBudget.adaptiveCallsPerTick(4, true, 80.0F, 50, 80), 1);
        Check.eq("adaptive 明显卡顿暂停",
                SearchBudget.adaptiveCallsPerTick(4, true, 80.01F, 50, 80), 0);
        Check.eq("adaptive 配置配反时按满速阈值 + 1 兜底（边界）",
                SearchBudget.adaptiveCallsPerTick(4, true, 51.0F, 50, 30), 1);
        Check.eq("adaptive 配置配反时超过兜底阈值暂停",
                SearchBudget.adaptiveCallsPerTick(4, true, 51.01F, 50, 30), 0);
    }

    private static void densityCalls() {
        Check.eq("structure 间距小于等于高密度阈值 → 1",
                SearchBudget.densityCallsForSpacing(8, 8, 16, 4), 1);
        Check.eq("structure 间距落在中密度 → 2",
                SearchBudget.densityCallsForSpacing(16, 8, 16, 4), 2);
        Check.eq("structure 间距宽松 → 配置值",
                SearchBudget.densityCallsForSpacing(17, 8, 16, 4), 4);
        Check.eq("structure 阈值配反时按较大值兜底",
                SearchBudget.densityCallsForSpacing(9, 5, 10, 4), 2);
        Check.eq("structure 阈值配反且超过较大值 → 配置值",
                SearchBudget.densityCallsForSpacing(11, 5, 10, 4), 4);
        Check.eq("biome 步长 4 及以下 → 1",
                SearchBudget.densityCallsForBiome(4, 4), 1);
        Check.eq("biome 步长 0 夹到 1 → 1",
                SearchBudget.densityCallsForBiome(0, 4), 1);
        Check.eq("biome 步长 5~8 → 2",
                SearchBudget.densityCallsForBiome(8, 4), 2);
        Check.eq("biome 步长 9 → 配置值",
                SearchBudget.densityCallsForBiome(9, 4), 4);
        Check.eq("预算为正时按最低密度收紧",
                SearchBudget.capCallsByDensity(4, 1), 1);
        Check.eq("预算为正但低于密度时不放大",
                SearchBudget.capCallsByDensity(2, 10), 2);
        Check.eq("预算为 0 时保持暂停",
                SearchBudget.capCallsByDensity(0, 1), 0);
    }

    private static void starvationAndCooldown() {
        Check.eq("预算 0 且到强制推进刻 → 1",
                SearchBudget.starvationCalls(20L, 20, 0), 1);
        Check.eq("预算 0 且未到强制推进刻 → 0",
                SearchBudget.starvationCalls(19L, 20, 0), 0);
        Check.eq("预算非 0 时防饿死不介入",
                SearchBudget.starvationCalls(20L, 20, 2), 2);
        Check.eq("强制推进间隔最少按 10 tick 算（到 9 不算）",
                SearchBudget.starvationCalls(9L, 3, 0), 0);
        Check.eq("强制推进间隔最少按 10 tick 算（到 10 算）",
                SearchBudget.starvationCalls(10L, 3, 0), 1);

        Check.eq("慢调用阈值以下不熔断",
                SearchBudget.cooldownTicks(99L, 100, 50, 5), 0);
        Check.eq("慢调用阈值边界向上取整",
                SearchBudget.cooldownTicks(100L, 100, 50, 5), 2);
        Check.eq("慢调用冷却封顶",
                SearchBudget.cooldownTicks(5000L, 100, 50, 5), 5);
        Check.eq("cooldownPerSlowMs 为 0 时按 1 兜底",
                SearchBudget.cooldownTicks(5L, 1, 0, 100), 5);
        Check.eq("冷却关闭时为 0",
                SearchBudget.cooldownRemainingSeconds(100L, 100L, 0), 0);
        Check.eq("冷却内剩余秒数向上取整",
                SearchBudget.cooldownRemainingSeconds(100L, 100L, 5), 5);
        Check.eq("冷却剩 1 tick 也算 1 秒",
                SearchBudget.cooldownRemainingSeconds(199L, 100L, 5), 1);
        Check.eq("冷却到点后为 0",
                SearchBudget.cooldownRemainingSeconds(200L, 100L, 5), 0);
    }

    private static void gridStepAndLayers() {
        Check.eq("chooseGridStep 小半径取 min(配置, 半径)",
                SearchBudget.chooseGridStep(3, 8, 1, SearchBudget.MAX_CENTERS), 3);
        Check.eq("chooseGridStep 圆心超限时翻倍步长",
                SearchBudget.chooseGridStep(1000, 8, 1, SearchBudget.MAX_CENTERS), 16);
        Check.eq("chooseGridStep 翻到 128 仍超限则拒绝",
                SearchBudget.chooseGridStep(100000, 8, 1, 1), -1);
        Check.eq("chooseGridStep 配置值小于 8 按 8 起步",
                SearchBudget.chooseGridStep(10, 4, 1, 100000), 8);

        Check.eq("fullHeightLayers 默认步长正常展开",
                toList(SearchBudget.fullHeightLayers(-64, 319, 64, 64, 12)),
                List.of(319, 256, 192, 128, 64, 0, -64));
        Check.eq("fullHeightLayers 步长小于 16 时按 16 起步再翻倍到层数上限",
                toList(SearchBudget.fullHeightLayers(-64, 319, 64, 4, 12)),
                List.of(319, 256, 192, 128, 64, 0, -64));
        Check.eq("fullHeightLayers 小范围补两端",
                toList(SearchBudget.fullHeightLayers(0, 10, 5, 100, 12)),
                List.of(10, 5, 0));
    }

    private static void percentAndEta() {
        Check.eq("percent 总数为 0 → 100", SearchBudget.percent(0, 0), 100);
        Check.eq("percent 未开始 → 0", SearchBudget.percent(0, 10), 0);
        Check.eq("percent 一半 → 50", SearchBudget.percent(5, 10), 50);
        Check.eq("percent 完成 → 100", SearchBudget.percent(10, 10), 100);
        Check.eq("percent 超过总数仍夹在 100", SearchBudget.percent(15, 10), 100);

        Check.eq("eta 剩余为 0 → 0",
                SearchBudget.etaSeconds(0, 50, 10.0D, 4, 150), 0);
        Check.eq("eta 样本不足按计划速率（4/tick）",
                SearchBudget.etaSeconds(100, 10, 1.0D, 4, 100), 1);
        Check.eq("eta 样本不足按安全系数放大",
                SearchBudget.etaSeconds(100, 10, 1.0D, 4, 150), 2);
        Check.eq("eta 满 20 个后按实测速率",
                SearchBudget.etaSeconds(100, 20, 2.0D, 4, 100), 10);
        Check.eq("eta 实测秒数下限 0.05 防除零",
                SearchBudget.etaSeconds(400, 20, 0.0D, 4, 100), 1);
        Check.eq("eta 实测速率下限 0.05",
                SearchBudget.etaSeconds(1, 20, 1000.0D, 4, 100), 20);
        Check.eq("eta 最小返回 1 秒",
                SearchBudget.etaSeconds(1, 20, 1000.0D, 4, 1), 1);
        Check.eq("eta 配置每 tick 0 个时计划速率按 0.5 × 20",
                SearchBudget.etaSeconds(10, 0, 1.0D, 0, 100), 1);
    }

    private static void prune() {
        Check.isTrue("canPrune 最近可能距离已超过最优",
                SearchBudget.canPrune(1000.0D, 160.0D, 700000.0D));
        Check.isTrue("canPrune 相等时不剪枝",
                !SearchBudget.canPrune(1000.0D, 160.0D, 705600.0D));
        Check.isTrue("canPrune 小圆覆盖到占星仪时不剪枝",
                !SearchBudget.canPrune(100.0D, 160.0D, 0.0D));
        Check.isTrue("canPrune 最优为空（无穷大）时不剪枝",
                !SearchBudget.canPrune(1000.0D, 160.0D, Double.MAX_VALUE));
    }

    private static List<Integer> toList(int[] values) {
        Integer[] boxed = new Integer[values.length];
        for (int i = 0; i < values.length; i++) {
            boxed[i] = values[i];
        }
        return List.of(boxed);
    }
}
