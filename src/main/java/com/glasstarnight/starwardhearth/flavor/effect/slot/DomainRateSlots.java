package com.glasstarnight.starwardhearth.flavor.effect.slot;

/**
 * 玩家数值倍率：**各风味之间相乘**，最终由 {@code DomainRates} 夹到 0.1~10。
 *
 * <p>调用方传进来的倍率已经按等级乘方了，这里只负责「再乘一次」。</p>
 */
public interface DomainRateSlots {

    /**
     * 乘入「领域内玩家受伤倍率」。
     *
     * @param multiplier 受伤倍率（1.0 = 不变）
     */
    default void multiplyDamageTaken(double multiplier) {
    }

    /**
     * 乘入「领域内玩家被击退倍率」。
     *
     * @param multiplier 击退倍率（1.0 = 不变）
     */
    default void multiplyKnockback(double multiplier) {
    }

    /**
     * 乘入「领域内玩家挖掘速度倍率」。
     *
     * @param multiplier 挖掘速度倍率（1.0 = 不变）
     */
    default void multiplyMineSpeed(double multiplier) {
    }

    /**
     * 乘入「领域内玩家获得经验倍率」。
     *
     * @param multiplier 经验倍率（1.0 = 不变）
     */
    default void multiplyExpGain(double multiplier) {
    }
}
