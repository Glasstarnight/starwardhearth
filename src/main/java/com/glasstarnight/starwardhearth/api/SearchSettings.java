package com.glasstarnight.starwardhearth.api;

/**
 * 任务开始时拍下的搜索配置快照：搜索途中改配置不会让同一个任务的算法语义漂移。
 *
 * <p>这里只放算法会读取的配置；核心调度参数（每 tick 时间预算、TPS 自适应、慢调用阈值、
 * 冷却与防饿死等）由核心自己执行，不在这里。</p>
 *
 * @param smallRadiusChunks       小圆半径（区块）
 * @param maxCallsPerTick         每 tick 最多调用几次（核心预算与 ETA 估算的基准）
 * @param densitySpacingTight     高密度结构间距阈值（区块）
 * @param densitySpacingLoose     中密度结构间距阈值（区块）
 * @param biomeSamplingInterval   群系采样步长（格）
 * @param biomeMinSeparation      “同一片群系”最小间距（格）
 * @param etaSafetyPercent        ETA 安全系数（百分比）
 */
public record SearchSettings(int smallRadiusChunks, int maxCallsPerTick, int densitySpacingTight,
                             int densitySpacingLoose, int biomeSamplingInterval, int biomeMinSeparation,
                             int etaSafetyPercent) {
}
