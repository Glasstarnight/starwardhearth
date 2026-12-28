package com.glasstarnight.starwardhearth.api;

/**
 * 一次 {@link SearchSession#advance(long)} 的结果。
 *
 * @param worked   本次调用是否完成了一份工作（计入每 tick 预算与慢调用统计）
 * @param finished 本会话是否已经结束（核心据此用 {@link SearchSession#best()} 收尾）
 */
public record SearchStep(boolean worked, boolean finished) {
}
