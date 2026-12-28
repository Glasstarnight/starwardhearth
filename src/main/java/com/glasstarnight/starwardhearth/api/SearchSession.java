package com.glasstarnight.starwardhearth.api;

import javax.annotation.Nullable;

/**
 * 一次搜索任务的算法会话：由 {@link SearchAlgorithm#create(SearchContext)} 创建，
 * 核心每 tick 调用 {@link #advance(long)} 推进，并在结束、取消或顶替时调用 {@link #close()}。
 *
 * <p>所有方法都在服务端主线程调用。核心每 tick 只负责按 {@link #callCapPerTick()} 调用
 * {@link #advance(long)}，不再叠加全局时间预算、TPS 自适应或防饿死；节奏、单次工作量与
 * 成本控制全部由算法自己实现。只有 {@code worked=true} 的调用计入日志与可选的慢调用策略；
 * {@link #percent()} 与 {@link #etaSeconds()} 会被核心填进现有的进度包，
 * 界面与协议不感知具体算法。</p>
 */
public interface SearchSession {

    /**
     * 推进一小步。
     *
     * @param deadlineNanos 核心给出的**建议返回时间**，以 {@code System.nanoTime()} 为基准、单位为纳秒；
     *                      核心不再据此截断其他任务或强制全局预算，算法可以忽略并使用自己的节奏。
     *                      单次调用无法被核心中断，重活请自行拆分
     * @return 本步结果；不得返回 {@code null}
     */
    SearchStep advance(long deadlineNanos);

    /**
     * 当前进度（0~100），核心会夹到范围内后发给客户端。
     *
     * @return 进度百分比
     */
    int percent();

    /**
     * 预计剩余秒数（0 = 未知 / 不显示），核心仅在 {@code search.showEta} 打开时下发。
     *
     * @return 预计秒数
     */
    int etaSeconds();

    /**
     * 当前最优候选；核心在完成或中途取消时用它决定结果（取消时已有候选会按“找到”保留记录）。
     * 候选在落盘前会经核心校验：必须在搜索半径内，且不能是已发现坐标（群系还要避开已记录的
     * “同一片群系”）；未通过时核心在完成那一刻调用 {@link #onCandidateRejected(SearchHit)}，
     * 任务不会结束，随后继续推进。
     *
     * @return 最优候选；尚未找到时返回 {@code null}
     */
    @Nullable
    SearchHit best();

    /**
     * 候选被核心拒绝时（半径外 / 已发现 / 同一片群系已记录）的通知。
     *
     * <p>默认实现忽略；调用后本会话应丢弃这个候选并继续推进，不要在下一次完成时再次把它交回
     * {@link #best()}。核心在回调后不结束任务、继续调度 {@link #advance(long)}，最终结果按后续
     * 候选决定。若同一个坐标被连续拒绝多次，核心会按异常终止任务，避免死循环。</p>
     *
     * <p>算法自己先用 {@link SearchContext#discovered()} 判断并跳过时，不会收到该通知。</p>
     *
     * @param hit 被拒绝的候选
     */
    default void onCandidateRejected(SearchHit hit) {
    }

    /**
     * 本会话希望每 tick 最多被核心调用几次。
     *
     * <p>这是算法自己声明的调用上限，核心**不再**用配置里的每 tick 上限、TPS 自适应或防饿死
     * 收紧它；返回值至少按 1 处理。这里的“一次调用”指核心调用一次 {@link #advance(long)}
     * （只有返回 {@code worked=true} 才计入日志给调用次数与可选的慢调用策略）；一次
     * {@code advance} 内部做多少事由算法自己决定，重的一步请自行拆分或在这个上限里体现。</p>
     *
     * @return 每 tick 调用上限
     */
    int callCapPerTick();

    /**
     * 本算法自己的慢调用熔断策略。
     *
     * <p>默认返回 {@code null}：核心不对本算法启用“单次调用超阈值就跳过若干 tick”的事后熔断，
     * 节奏完全由 {@link #callCapPerTick()} 与 {@link #advance(long)} 自行控制（核心仍按每 tick
     * 时间预算与调用上限调度，单次调用超时无法被中断）。内置网格算法返回配置里的慢调用参数。
     * 返回非空策略时，只有 {@code worked=true} 的 {@code advance} 调用会按该策略计时并施加冷却。</p>
     *
     * @return 慢调用策略；{@code null} = 不启用核心慢调用熔断
     */
    @Nullable
    default SlowCallPolicy slowCallPolicy() {
        return null;
    }

    /**
     * 释放会话资源；任务完成、取消、被新搜索顶替或被拒绝后由核心调用一次。
     *
     * <p>该方法不应再触碰世界或发送任何数据；重复调用应无副作用。</p>
     */
    void close();
}
