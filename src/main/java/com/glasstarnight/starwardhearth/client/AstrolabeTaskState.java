package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.network.AstrolabeSearchResultMessage;
import com.glasstarnight.starwardhearth.api.SearchKind;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

/**
 * 占星仪界面的搜索任务 / 进度 / 最近结果状态（纯数据，从 {@link AstrolabeScreen} 拆出）。
 *
 * <p>只记录服务端告诉界面什么，以及界面在发包前先做的本地预测；不发包、不画界面。
 * 状态迁移集中在这里，避免为了让按钮变亮 / 变暗而在界面里四处改布尔值——那些字段
 * 漏改一个不会编译报错，只会让按钮停在错误文案上。纯逻辑自测直接覆盖迁移边界。</p>
 */
public final class AstrolabeTaskState {

    /** 是否正在搜索（右下角按钮据此显示“终止搜索”）。 */
    private boolean searching;

    /** 正在跑的任务的目标类型（可能与当前界面模式不同）。 */
    private SearchKind taskKind = SearchKind.STRUCTURE;

    /** 任务进度百分比。 */
    private int taskPercent;

    /** 任务预计剩余秒数（0 表示不显示）。 */
    private int taskEta;

    /** 进度条当前百分比（搜索结束后保留 100）。 */
    private int progressPercent;

    /** 当前任务的目标 ID；没有任务时为 {@code null}。 */
    @Nullable
    private ResourceLocation taskTarget;

    /** 任务是否属于另一台占星仪（界面只做提示）。 */
    private boolean taskElsewhere;

    /** 最近一次结果的目标类型。 */
    private SearchKind resultKind = SearchKind.STRUCTURE;

    /** 最近一次结果的目标 ID。 */
    @Nullable
    private ResourceLocation resultTarget;

    /** 最近一次结果状态（-1 = 还没搜过）。 */
    private int resultStatus = -1;

    /** 命中坐标。 */
    @Nullable
    private BlockPos resultPos;

    /** 命中距离（格）。 */
    private int resultDistance;

    /**
     * 打开界面时恢复进行中的任务摘要。
     *
     * @param kind      任务目标类型
     * @param target    任务目标 ID
     * @param percent   任务百分比
     * @param etaSeconds 预计剩余秒数
     * @param elsewhere 任务是否属于另一台占星仪
     */
    public void restoreTask(SearchKind kind, ResourceLocation target, int percent, int etaSeconds,
                            boolean elsewhere) {
        this.searching = true;
        this.taskKind = kind;
        this.taskTarget = target;
        this.taskPercent = percent;
        this.progressPercent = percent;
        this.taskEta = etaSeconds;
        this.taskElsewhere = elsewhere;
    }

    /**
     * 打开界面时恢复“最近一次结果”缓存（界面关掉再打开时底栏仍显示上次结果）。
     *
     * @param lastResult 最近结果包；{@code null} 表示没有缓存
     */
    public void restoreResult(@Nullable AstrolabeSearchResultMessage lastResult) {
        if (lastResult == null) {
            return;
        }
        this.resultStatus = lastResult.status() & 0xFF;
        this.resultKind = lastResult.kind();
        this.resultTarget = lastResult.targetId();
        this.resultPos = lastResult.pos();
        this.resultDistance = lastResult.distanceBlocks();
        // 与 acceptResult 同一口径：只有找到 / 未找到才把进度补满，拒绝 / 取消保留原进度
        if (this.resultStatus == AstrolabeSearchResultMessage.STATUS_FOUND
                || this.resultStatus == AstrolabeSearchResultMessage.STATUS_NOT_FOUND) {
            this.progressPercent = 100;
        }
    }

    /**
     * 收到进度包后的状态：继续搜索、刷新任务进度并清掉“另一台占星仪”的旧标记。
     *
     * @param kind       任务目标类型
     * @param target     任务目标 ID
     * @param percent    任务百分比
     * @param etaSeconds 预计剩余秒数
     */
    public void acceptProgress(SearchKind kind, ResourceLocation target, int percent, int etaSeconds) {
        this.searching = true;
        this.taskKind = kind;
        this.taskTarget = target;
        this.taskPercent = percent;
        this.progressPercent = percent;
        this.taskEta = etaSeconds;
        this.taskElsewhere = false;
    }

    /**
     * 收到结果包后的状态：结束任务展示并记录最近结果。
     *
     * <p>只有“找到 / 未找到”会把进度条补到 100；被拒绝 / 取消等失败结果保留最后进度，
     * 避免进度条在失败瞬间从半截跳满、看起来像已经搜完。</p>
     *
     * @param status   状态码（按低 8 位存）
     * @param kind     结果目标类型
     * @param target   结果目标 ID
     * @param pos      命中坐标，可为 {@code null}
     * @param distance 命中距离（格）
     * @return 状态码为“找到”时返回 {@code true}（调用方据此追加本地历史）
     */
    public boolean acceptResult(int status, SearchKind kind, ResourceLocation target,
                                @Nullable BlockPos pos, int distance) {
        this.searching = false;
        this.taskTarget = null;
        this.taskEta = 0;
        this.resultStatus = status & 0xFF;
        this.resultKind = kind;
        this.resultTarget = target;
        this.resultPos = pos;
        this.resultDistance = distance;
        if (this.resultStatus == AstrolabeSearchResultMessage.STATUS_FOUND
                || this.resultStatus == AstrolabeSearchResultMessage.STATUS_NOT_FOUND) {
            this.progressPercent = 100;
        }
        return this.resultStatus == AstrolabeSearchResultMessage.STATUS_FOUND;
    }

    /**
     * 发起搜索前的本地预测：立即显示“搜索中”与 0 进度（不等服务端首个进度包）。
     *
     * @param kind   目标类型
     * @param target 目标 ID
     */
    public void beginSearch(SearchKind kind, ResourceLocation target) {
        this.searching = true;
        this.taskKind = kind;
        this.taskTarget = target;
        this.taskPercent = 0;
        this.progressPercent = 0;
        this.taskEta = 0;
        this.taskElsewhere = false;
    }

    /**
     * 点“终止搜索”后先恢复空闲（不等服务端回包，网络抖动时按钮也不会卡住）。
     */
    public void cancelLocally() {
        this.searching = false;
        this.taskTarget = null;
        this.taskEta = 0;
    }

    /**
     * 是否正在搜索。
     *
     * @return 搜索中返回 {@code true}
     */
    public boolean searching() {
        return this.searching;
    }

    /**
     * 正在跑的任务的目标类型。
     *
     * @return 任务类型
     */
    public SearchKind taskKind() {
        return this.taskKind;
    }

    /**
     * 当前任务的目标 ID。
     *
     * @return 目标 ID；没有任务时为 {@code null}
     */
    @Nullable
    public ResourceLocation taskTarget() {
        return this.taskTarget;
    }

    /**
     * 任务进度百分比。
     *
     * @return 百分比
     */
    public int taskPercent() {
        return this.taskPercent;
    }

    /**
     * 任务预计剩余秒数。
     *
     * @return 秒数（0 = 不显示）
     */
    public int taskEta() {
        return this.taskEta;
    }

    /**
     * 进度条当前百分比（搜索结束后保留 100）。
     *
     * @return 百分比
     */
    public int progressPercent() {
        return this.progressPercent;
    }

    /**
     * 任务是否属于另一台占星仪。
     *
     * @return 另一台占星仪返回 {@code true}
     */
    public boolean taskElsewhere() {
        return this.taskElsewhere;
    }

    /**
     * 最近一次结果的目标类型。
     *
     * @return 目标类型
     */
    public SearchKind resultKind() {
        return this.resultKind;
    }

    /**
     * 最近一次结果的目标 ID。
     *
     * @return 目标 ID，可为 {@code null}
     */
    @Nullable
    public ResourceLocation resultTarget() {
        return this.resultTarget;
    }

    /**
     * 最近一次结果状态。
     *
     * @return 状态码（-1 = 还没搜过）
     */
    public int resultStatus() {
        return this.resultStatus;
    }

    /**
     * 最近一次命中坐标。
     *
     * @return 坐标，可为 {@code null}
     */
    @Nullable
    public BlockPos resultPos() {
        return this.resultPos;
    }

    /**
     * 最近一次命中距离（格）。
     *
     * @return 距离
     */
    public int resultDistance() {
        return this.resultDistance;
    }
}
