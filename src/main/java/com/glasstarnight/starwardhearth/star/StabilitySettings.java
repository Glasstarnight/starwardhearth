package com.glasstarnight.starwardhearth.star;

import com.glasstarnight.starwardhearth.Config;

/**
 * 稳定度规则的只读参数快照。
 *
 * <p><b>为什么单独抄一份而不是在算法里到处读 Config</b>：纯逻辑算法需要能用固定参数跑
 * 自测；服务端每次取一次快照后再比较“设置是否变了”，也避免一次 tick 里配置被改到一半时
 * 前后读到不同值。数值在构造时统一做合法性归一：下限不大于 0、上限不小于 0、初始值夹在
 * 上下限内，防止手工改配置写出 min &gt; max 的倒置范围。</p>
 *
 * @param min             下限（≤ 0）
 * @param max             上限（≥ 0 且大于下限）
 * @param initial         新星引的初始值（已夹到上下限之间）
 * @param damageMultiplier 每 1 点原始伤害扣除的稳定值
 * @param percentMode     演变方式：{@code true} = 百分比，{@code false} = 固定值
 * @param fixedStep       固定值方式的单次变化量（正值，负区间按减号使用）
 * @param percentStep     百分比方式的单次变化百分比（0~100）
 * @param firstTicks      最后一次损失 / 修复后到第一次自然变化的等待刻数
 * @param repeatTicks     第一次自然变化之后每次变化的间隔刻数
 */
public record StabilitySettings(double min, double max, double initial, double damageMultiplier,
                                boolean percentMode, double fixedStep, double percentStep,
                                long firstTicks, long repeatTicks) {

    /** 每秒对应的服务端游戏刻数（配置秒数换算成刻）。 */
    public static final int TICKS_PER_SECOND = 20;

    /**
     * 用原始配置值构造并归一化范围。
     *
     * <p>时间参数传秒，内部换算成刻：间隔最少 1 刻，避免除以 0。</p>
     *
     * @param min            配置下限
     * @param max            配置上限
     * @param initial        配置初始值
     * @param multiplier     伤害倍率
     * @param percentMode    是否百分比方式
     * @param fixedStep      固定值变化量
     * @param percentStep    百分比变化量
     * @param firstSeconds   初次等待秒数
     * @param repeatSeconds  每次间隔秒数
     * @return 归一化后的设置
     */
    public static StabilitySettings of(double min, double max, double initial, double multiplier,
                                       boolean percentMode, double fixedStep, double percentStep,
                                       long firstSeconds, long repeatSeconds) {
        double low = Math.min(0.0D, min);
        double high = Math.max(0.0D, max);
        // 上下限被写成相等（例如都 0）时留出 1 点跨度，避免初始值 / 关闭判定没有落点
        if (high <= low) {
            high = low + 1.0D;
        }
        double clampedInitial = clamp(initial, low, high);
        double clampedMultiplier = Math.max(0.0D, multiplier);
        double clampedFixed = Math.max(0.0D, fixedStep);
        double clampedPercent = Math.max(0.0D, Math.min(100.0D, percentStep));
        long firstTicks = Math.max(0L, firstSeconds) * TICKS_PER_SECOND;
        long repeatTicks = Math.max(1L, repeatSeconds) * TICKS_PER_SECOND;
        return new StabilitySettings(low, high, clampedInitial, clampedMultiplier, percentMode,
                clampedFixed, clampedPercent, firstTicks, repeatTicks);
    }

    /**
     * 从当前运行时配置读取一份快照。
     *
     * @return 设置快照
     */
    public static StabilitySettings fromConfig() {
        return of(Config.stabilityMin, Config.stabilityMax, Config.stabilityInitial,
                Config.stabilityDamageMultiplier, Config.stabilityUsePercentRecovery,
                Config.stabilityFixedRecovery, Config.stabilityPercentRecovery,
                Config.stabilityFirstRecoverySeconds, Config.stabilityRepeatRecoverySeconds);
    }

    /**
     * 把值夹到区间内（保留原项目里常用的纯函数写法，便于算法与自测共用）。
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
