package com.glasstarnight.starwardhearth.flavor;

/**
 * 风味系统的公共上限与夹取规则。
 *
 * <p>抽出来单独成类的原因：这些常量被「位置面」（{@link DomainRules}）与「星核面」
 * （{@link StarStats}）两类规则共用，也被客户端悬停框读取（判断某一项是否已经到顶 / 到底）。
 * 放在任何一侧的 record 里都会让另一侧凭空多一条依赖。</p>
 *
 * <p><b>为什么倍率必须在这里夹</b>：领域 / 搜索 / 悬停框三个消费者都直接读合并结果——
 * 领域侧有 {@code 1~512} 兜底、搜索侧只有下限 {@code max(16)} 加「圆心数超限就拒绝」，
 * 并没有把倍率夹到安全值的逻辑；删掉这一层会让大倍率变成「搜索不可用」或 {@code (int)}
 * 截断成乱值，悬停框也会显示与落地不一致的数字。</p>
 */
public final class FlavorLimits {

    /** 倍率下限：再低会让领域缩到没有意义。 */
    public static final double MIN_MULTIPLIER = 0.25D;

    /** 倍率上限：再高会盖住半个世界。 */
    public static final double MAX_MULTIPLIER = 4.0D;

    /**
     * 玩家数值倍率（受伤 / 击退 / 挖掘 / 经验）的下限。
     *
     * <p>与领域几何 / 搜索的 {@link #MIN_MULTIPLIER} 分开：那两条是「大小」，缩到 0.25 已经
     * 接近没有；受伤降到 0.1 才叫「几乎免疫」，挖掘 / 经验降到 0.1 也仍然是可解释的惩罚。
     * 数据包作者写错量级时，这两条上下限负责兜底。</p>
     */
    public static final double MIN_RATE_MULTIPLIER = 0.1D;

    /** 玩家数值倍率的上限（与 {@link #MIN_RATE_MULTIPLIER} 对称，防止 16 级乘方后溢出）。 */
    public static final double MAX_RATE_MULTIPLIER = 10.0D;

    /**
     * 领域内移动速度倍率的下限。
     *
     * <p>单独一套、不复用 {@link #MIN_RATE_MULTIPLIER}：走路是「体感」而不是「结算」，
     * 夹到 0.1 会让玩家几乎原地踏步，那是惩罚而不是风味。</p>
     */
    public static final double MIN_SPEED_MULTIPLIER = 0.5D;

    /** 领域内移动速度倍率的上限：再高就变成瞬移了。 */
    public static final double MAX_SPEED_MULTIPLIER = 2.0D;

    // 注：护甲 / 幸运 / 生命 / 经验这类「数量型」原语**不再设玩法上限**。
    // 它们的合理尺度取决于整合包（万血、千甲都常见），构造器只保底非负 / 防溢出，
    // 真正的夹取交给消费点：heal 不超过最大生命、bleed 不超过当前生命、
    // repair / wear 不超过物品耐久、drain_xp 不超过现有经验。

    /** 单种风味的等级上限（JSON 的 {@code max_level} 与存档读取都夹到这里）。 */
    public static final int MAX_LEVEL = 16;

    /** 玩家状态的刷新间隔（tick）：{@code DomainEffectHandler} 每秒补一次短时长效果。 */
    public static final int STATUS_REFRESH_TICKS = 20;

    /**
     * 玩家状态的时长下限：至少两个刷新间隔。
     *
     * <p>取一个刷新间隔（20 tick）会让效果卡在「刚过期 / 正要重刷」的边界上，
     * 表现为右上角图标偶尔闪一下；两个间隔留出确定的重叠。</p>
     */
    public static final int MIN_STATUS_DURATION_TICKS = STATUS_REFRESH_TICKS * 2;

    /**
     * 一次性施加的效果时长下限（tick）：1 秒。
     *
     * <p>这类效果**不参与每秒刷新**（离开惩罚 / 进入代价 / 传送代价），下限只按
     * 「短到看不见就没有意义」定，与 {@link #MIN_STATUS_DURATION_TICKS} 无关。</p>
     */
    public static final int MIN_ONE_SHOT_EFFECT_TICKS = 20;

    /**
     * 一次性施加的效果时长上限（tick）：1 小时。
     *
     * <p><b>解析层与容器必须共用这一个数字</b>：上一次「不设玩法上限」的放宽
     * 只改了 {@code DomainGate}（600 → 72000），解析器里还留着旧的 {@code clamp(..., 20, 600)}，
     * 结果数据包写 7200 会被静默截成 600——构造器的放宽永远走不到。两处各写一份数字就会重演。</p>
     */
    public static final int MAX_ONE_SHOT_EFFECT_TICKS = 72000;

    /**
     * 离开领域惩罚的效果时长下限（tick）：与 {@link #MIN_ONE_SHOT_EFFECT_TICKS} 是同一个数字。
     *
     * <p>保留这个名字只为不打断既有引用与文档表述；新代码（进入代价 / 传送代价）请直接用
     * {@link #MIN_ONE_SHOT_EFFECT_TICKS}。</p>
     */
    public static final int MIN_LEAVE_EFFECT_TICKS = MIN_ONE_SHOT_EFFECT_TICKS;

    /**
     * 离开领域惩罚的效果时长上限（tick）：与 {@link #MAX_ONE_SHOT_EFFECT_TICKS} 是同一个数字。
     */
    public static final int MAX_LEAVE_EFFECT_TICKS = MAX_ONE_SHOT_EFFECT_TICKS;

    /** 工具类，禁止实例化。 */
    private FlavorLimits() {
    }

    /**
     * 把一次性效果的时长夹到合法区间。
     *
     * <p>下限用 {@link #MIN_ONE_SHOT_EFFECT_TICKS}（短到看不见等于没写），上限用
     * {@link #MAX_ONE_SHOT_EFFECT_TICKS}（再久就不叫「代价」了）。离开惩罚 / 进入代价 /
     * 传送代价三处共用这一个方法，**不要在解析器里各写一份数字**。</p>
     *
     * @param ticks 原时长
     * @return 夹取后的时长
     */
    public static int clampOneShotTicks(int ticks) {
        return Math.max(MIN_ONE_SHOT_EFFECT_TICKS, Math.min(MAX_ONE_SHOT_EFFECT_TICKS, ticks));
    }

    /**
     * 把倍率夹到合法区间。
     *
     * @param value 原倍率
     * @return 夹取后的倍率
     */
    public static double clampMultiplier(double value) {
        return Math.max(MIN_MULTIPLIER, Math.min(MAX_MULTIPLIER, value));
    }

    /**
     * 把玩家数值倍率夹到合法区间。
     *
     * <p>乘以等级乘方之后仍要再夹一次：{@code 1.5^16} 已经不是「数据包写错」而是
     * 「作者想堆满」，但 {@code 10.0} 以外的数字没有意义，只会让 NaN / 溢出更难查。</p>
     *
     * @param value 原倍率
     * @return 夹取后的倍率
     */
    public static double clampRateMultiplier(double value) {
        return Math.max(MIN_RATE_MULTIPLIER, Math.min(MAX_RATE_MULTIPLIER, value));
    }

    /**
     * 把可能溢出的 double 安全地压成**非负** int。
     *
     * <p><b>为什么需要它</b>：数量型原语不再设玩法上限，`amount × 等级` 可能远超
     * {@code int}。直接 {@code (int) Math.round(...)} 在 double 超出 long 范围时，
     * `Math.round` 先饱和到 `long`，再被强转截断成低 32 位——**可能变成负数**
     * （回血变成流血、修复变成磨损）。所有“数量型”原语的放大都要走这里。</p>
     *
     * @param value 原值
     * @return 0 ~ {@link Integer#MAX_VALUE}
     */
    public static int saturatedInt(double value) {
        if (value <= 0.0D) {
            return 0;
        }
        if (value >= Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        return (int) Math.round(value);
    }

    /**
     * 把可能溢出的 double 安全地压成 int（**允许负数**）。
     *
     * <p>护甲 / 幸运这类可负的数量用这个：负数代表破甲 / 厄运，不能被
     * {@link #saturatedInt(double)} 归零。</p>
     *
     * @param value 原值
     * @return {@link Integer#MIN_VALUE} ~ {@link Integer#MAX_VALUE}
     */
    public static int saturatedIntSigned(double value) {
        if (value >= Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        if (value <= Integer.MIN_VALUE) {
            return Integer.MIN_VALUE;
        }
        return (int) Math.round(value);
    }
}
