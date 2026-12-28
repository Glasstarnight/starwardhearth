package com.glasstarnight.starwardhearth.star;

import java.util.Locale;

/**
 * 稳定度的纯逻辑算法（不碰世界、不读配置；参数由 {@link StabilitySettings} 传入）。
 *
 * <p>规则摘要：</p>
 * <ul>
 *     <li>受伤按原始伤害 × 倍率扣除并重置无损失计时；</li>
 *     <li>无损失计时到点后，正区间每个间隔向上演变、负区间每个间隔向下演变（雪崩），到上下限停止；</li>
 *     <li>每次变化的绝对值都向上取整（至少 1），包括伤害扣减、材料修复与自然演变；</li>
 *     <li>0 是平衡点，不自然变化；</li>
 *     <li>跌至下限立即关闭（{@code closed} 锁存），只有材料修到大于 0 才解除。</li>
 * </ul>
 *
 * <p><b>为什么自然变化要按经过的时间一次补齐</b>：稳定度按服务端游戏刻推进，与区块加载 /
 * 玩家在线无关；长时间离线后如果只做一次 +10，就与“每隔一段时间一次”的规则不符。因此
 * {@link #advance} 按经过的间隔数直接算出结果：固定值按线性一次补齐；百分比逐步推进以保留
 * 每一步的向上取整，但每步至少变化 1，最多走到上下限就停止，所以循环步数有界。</p>
 */
public final class StabilityMath {

    /** 判定“已到边界”的浮点容差，避免 0.1 + 0.2 这类累加误差把满值显示成 99.999999。 */
    private static final double EPSILON = 1e-9D;

    /** 工具类，禁止实例化。 */
    private StabilityMath() {
    }

    /**
     * 新建一颗星引的初始状态。
     *
     * @param settings 规则设置
     * @param now      当前服务端游戏刻
     * @param schedule 是否排定自然变化（机制关闭时不排，等开启时再重新排）
     * @return 初始状态（初始值已夹到上下限；等于下限时直接视为关闭）
     */
    public static StabilityState initial(StabilitySettings settings, long now, boolean schedule) {
        double value = clamp(settings.initial(), settings.min(), settings.max());
        boolean closed = value <= settings.min() + EPSILON;
        long next = schedule ? nextAfterReset(value, now, settings)
                : StabilityState.NO_SCHEDULE;
        return new StabilityState(value, next, closed);
    }

    /**
     * 一次“损失 / 修复”把无损失计时重置后，下一次自然变化应排在什么时候。
     *
     * <p>已平衡（0）、已到上限或已停在下限时没有自然变化可做，返回
     * {@link StabilityState#NO_SCHEDULE}；否则从 {@code now} 起再加初次等待。
     * <b>关闭锁存不是停表的理由</b>：稳定值为负时即使领域已关闭，只要材料把它修回到
     * 下限之上，它仍会按规则继续向下跌，直到再次停在下限；只有修到 0 以上才转为向上演变。</p>
     *
     * @param value  当前值
     * @param now    当前游戏刻
     * @param settings 规则设置
     * @return 下次变化刻或 {@link StabilityState#NO_SCHEDULE}
     */
    public static long nextAfterReset(double value, long now, StabilitySettings settings) {
        if (value <= settings.min() + EPSILON
                || value >= settings.max() - EPSILON || Math.abs(value) <= EPSILON) {
            return StabilityState.NO_SCHEDULE;
        }
        return now + settings.firstTicks();
    }

    /**
     * 把数值 / 关闭位与新配置对齐（上下限改变、旧存档缺状态等）。
     *
     * <p>只夹取和修正不变量，不重置计时：每次 tick 都会调用，不能把“无损失计时”天天清零。
     * 不变量：{@code closed == true} 时值必须不大于 0；值跌到下限后关闭；值大于 0 时清除关闭锁存。
     * 数值不是有限数（损坏的 NBT 带进 NaN / Infinity）时回退到配置初始值并清掉旧排程，
     * 避免一个坏值让显示和后续每一步计算都变成 NaN。</p>
     *
     * @param state    原状态
     * @param settings 规则设置
     * @return 对齐后的状态（没有变化时原位返回）
     */
    public static StabilityState reconcile(StabilityState state, StabilitySettings settings) {
        double raw = state.value();
        boolean invalid = !Double.isFinite(raw);
        double value = clamp(invalid ? settings.initial() : raw, settings.min(), settings.max());
        boolean closed = invalid ? value <= settings.min() + EPSILON : state.closed();
        if (value > EPSILON) {
            closed = false;
        }
        if (value <= settings.min() + EPSILON) {
            closed = true;
        }
        if (!invalid && value == raw && closed == state.closed()) {
            return state;
        }
        long next = state.nextChangeTick();
        if (invalid || atBoundary(value, settings)) {
            next = StabilityState.NO_SCHEDULE;
        }
        return new StabilityState(value, next, closed);
    }

    /**
     * 配置变化 / 开关重新打开时，按当前值从头排定下一次自然变化。
     *
     * <p>关闭期间计时不能算进“无损失时间”，否则重新打开的一瞬间就会把关闭期间的间隔全部
     * 补出来；这里把计时起点重置为现在。</p>
     *
     * @param state    原状态
     * @param settings 规则设置
     * @param now      当前游戏刻
     * @return 重排后的状态
     */
    public static StabilityState reschedule(StabilityState state, StabilitySettings settings, long now) {
        StabilityState aligned = reconcile(state, settings);
        long next = nextAfterReset(aligned.value(), now, settings);
        return new StabilityState(aligned.value(), next, aligned.closed());
    }

    /**
     * 受伤扣除：原始伤害 × 倍率后向上取整，夹到下限；重置无损失计时。
     *
     * <p>已关闭的星引不会再被领域覆盖，理论上不会走进这里；这里仍直接跳过，避免领域索引
     * 短暂滞后时把关闭状态又扣一下。倍率为 0 或伤害不为正时不改数值、也不重置计时。</p>
     *
     * @param state      原状态
     * @param rawDamage  护甲 / 附魔前的伤害
     * @param now        当前游戏刻
     * @param settings   规则设置
     * @return 新状态（无变化时原位返回）
     */
    public static StabilityState damage(StabilityState state, double rawDamage, long now,
                                        StabilitySettings settings) {
        if (state.closed()) {
            return state;
        }
        double amount = rawDamage * settings.damageMultiplier();
        if (!(amount > 0.0D) || Double.isNaN(amount)) {
            return state;
        }
        // 计数口径：每次变化的绝对值向上取整，0.1 点伤害也会扣 1
        double change = Math.ceil(amount);
        double value = clamp(state.value() - change, settings.min(), settings.max());
        boolean closed = value <= settings.min() + EPSILON;
        long next = nextAfterReset(value, now, settings);
        return new StabilityState(value, next, closed);
    }

    /**
     * 材料修复：固定修复量向上取整后加上（不超上限），重置无损失计时；只有修到大于 0 才清除关闭锁存。
     *
     * @param state    原状态
     * @param amount   单次修复量
     * @param now      当前游戏刻
     * @param settings 规则设置
     * @return 新状态（无变化时原位返回）
     */
    public static StabilityState repair(StabilityState state, double amount, long now,
                                        StabilitySettings settings) {
        if (!(amount > 0.0D) || Double.isNaN(amount)) {
            return state;
        }
        double value = clamp(state.value() + Math.ceil(amount), settings.min(), settings.max());
        boolean closed = value > EPSILON ? false : (state.closed() || value <= settings.min() + EPSILON);
        long next = nextAfterReset(value, now, settings);
        return new StabilityState(value, next, closed);
    }

    /**
     * 把到期的自然变化一次补齐。
     *
     * <p>每一步的变化量都是 {@code ceil(固定值)} 或 {@code ceil(|当前值| × 百分比)}（至少 1，
     * 即“每次变化量的绝对值向上取整”）；固定值可合并成线性，百分比逐步推进以保留每一步
     * 的向上取整。到达上下限后停止排程；{@code 0} 直接停止排程。</p>
     *
     * @param state    原状态
     * @param now      当前游戏刻
     * @param settings 规则设置
     * @return 新状态（未到期 / 无排程 / 无变化时原位返回）
     */
    public static StabilityState advance(StabilityState state, long now, StabilitySettings settings) {
        if (state.nextChangeTick() < 0L || now < state.nextChangeTick()) {
            return state;
        }
        double value = state.value();
        if (Math.abs(value) <= EPSILON) {
            return new StabilityState(0.0D, StabilityState.NO_SCHEDULE, state.closed());
        }
        double step = settings.percentMode() ? settings.percentStep() : settings.fixedStep();
        if (!(step > 0.0D)) {
            return new StabilityState(value, StabilityState.NO_SCHEDULE, state.closed());
        }
        long elapsed = now - state.nextChangeTick();
        long repeat = settings.repeatTicks();
        long steps = elapsed / repeat + 1L;
        boolean hitBoundary = false;
        long applied = 0L;
        if (settings.percentMode()) {
            while (applied < steps) {
                double change = Math.max(1.0D,
                        Math.ceil(Math.abs(value) * settings.percentStep() / 100.0D));
                if (value > 0.0D) {
                    value = Math.min(value + change, settings.max());
                    applied++;
                    if (value >= settings.max() - EPSILON) {
                        value = settings.max();
                        hitBoundary = true;
                        break;
                    }
                } else {
                    value = Math.max(value - change, settings.min());
                    applied++;
                    if (value <= settings.min() + EPSILON) {
                        value = settings.min();
                        hitBoundary = true;
                        break;
                    }
                }
            }
        } else {
            double change = Math.max(1.0D, Math.ceil(settings.fixedStep()));
            double delta = change * (double) steps;
            value = value > 0.0D ? Math.min(value + delta, settings.max())
                    : Math.max(value - delta, settings.min());
            hitBoundary = value >= settings.max() - EPSILON || value <= settings.min() + EPSILON;
        }
        if (Double.isNaN(value)) {
            // 极端浮点（Infinity 已由 min / max 夹住；NaN 理论上只可能来自坏输入）时保守保留原值
            value = state.value();
        }
        boolean closed = state.closed();
        if (value > EPSILON) {
            closed = false;
        } else if (value <= settings.min() + EPSILON) {
            closed = true;
        }
        long next;
        if (hitBoundary || atBoundary(value, settings)) {
            next = StabilityState.NO_SCHEDULE;
        } else {
            try {
                next = Math.addExact(state.nextChangeTick(), Math.multiplyExact(steps, repeat));
            } catch (ArithmeticException overflow) {
                // 时间刻极大时退回“从现在起再等一个间隔”，不让溢出把状态变成负数（被当成无排程）
                next = now + repeat;
            }
        }
        return new StabilityState(value, next, closed);
    }

    /**
     * 判断数值是否停在边界或平衡点（这些位置没有自然变化可排）。
     *
     * @param value    当前值
     * @param settings 规则设置
     * @return 停在边界 / 0 返回 {@code true}
     */
    private static boolean atBoundary(double value, StabilitySettings settings) {
        return Math.abs(value) <= EPSILON
                || value <= settings.min() + EPSILON
                || value >= settings.max() - EPSILON;
    }

    /**
     * 稳定值的展示格式化：最多两位小数、去掉尾零，整数不显示小数点。
     *
     * <p>配置里允许小数倍率，悬浮文字直接打印 9.700000000000001 会很难看；四舍五入到
     * 两位小数后再去尾零，既保留精度又保持短小。</p>
     *
     * @param value 稳定值
     * @return 展示文本
     */
    public static String formatValue(double value) {
        double rounded = Math.rint(value * 100.0D) / 100.0D;
        if (Math.abs(rounded) < EPSILON) {
            rounded = 0.0D;
        }
        if (Math.abs(rounded - Math.rint(rounded)) < EPSILON) {
            return Long.toString((long) Math.rint(rounded));
        }
        String text = String.format(Locale.ROOT, "%.2f", rounded);
        while (text.endsWith("0")) {
            text = text.substring(0, text.length() - 1);
        }
        if (text.endsWith(".")) {
            text = text.substring(0, text.length() - 1);
        }
        return text;
    }

    /**
     * 数值夹取。
     *
     * @param value 待夹取的值
     * @param low   下界
     * @param high  上界
     * @return 夹取后的值
     */
    private static double clamp(double value, double low, double high) {
        return Math.max(low, Math.min(high, value));
    }
}
