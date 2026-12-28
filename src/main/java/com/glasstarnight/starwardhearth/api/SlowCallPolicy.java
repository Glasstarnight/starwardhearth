package com.glasstarnight.starwardhearth.api;

/**
 * 算法自己的慢调用熔断策略：一次 {@link SearchSession#advance(long)} 耗时达到阈值后，核心按该策略
 * 给这个任务跳过若干 tick。
 *
 * <p>它描述的是“算法自己一次调用的成本模型”，不是服务器通用预算：算法可以按自己的步长 /
 * 采样成本提供阈值；也可以让 {@link SearchSession#slowCallPolicy()} 返回 {@code null}（默认）
 * 关闭核心的事后熔断，完全由算法在 {@link SearchSession#advance(long)} 内控制节奏。内置网格
 * 算法目前在自己的 {@code advance} 内直接使用配置里的慢调用参数，不使用这个核心回调。</p>
 *
 * @param slowCallMillis        单次 {@code advance} 耗时达到多少毫秒算慢调用
 * @param cooldownPerSlowMillis 慢调用每多出多少毫秒，多跳过 1 tick
 * @param maxCooldownTicks      单次慢调用最多跳过多少 tick；0 表示不熔断
 */
public record SlowCallPolicy(int slowCallMillis, int cooldownPerSlowMillis, int maxCooldownTicks) {

    /**
     * 规范化构造：参数必须为正数（上限可为 0 表示不熔断）。
     */
    public SlowCallPolicy {
        if (slowCallMillis < 1) {
            throw new IllegalArgumentException("slowCallMillis 必须至少为 1: " + slowCallMillis);
        }
        if (cooldownPerSlowMillis < 1) {
            throw new IllegalArgumentException("cooldownPerSlowMillis 必须至少为 1: " + cooldownPerSlowMillis);
        }
        if (maxCooldownTicks < 0) {
            throw new IllegalArgumentException("maxCooldownTicks 不能为负: " + maxCooldownTicks);
        }
    }
}
