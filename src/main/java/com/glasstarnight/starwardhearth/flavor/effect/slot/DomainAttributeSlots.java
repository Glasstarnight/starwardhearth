package com.glasstarnight.starwardhearth.flavor.effect.slot;

/**
 * 玩家属性加成：移动速度相乘，护甲与幸运相加。
 *
 * <p>速度是**双面原语**（{@code <1} 迟缓、{@code >1} 健步），所以极性必须由数据包显式写；
 * 护甲与幸运可负（破甲 / 厄运），用饱和加法防止两个极大值相加溢出成相反符号。</p>
 */
public interface DomainAttributeSlots {

    /**
     * 乘入移动速度倍率（调用方已按等级乘方）。
     *
     * @param multiplier 速度倍率（1.0 = 不变）
     */
    default void multiplySpeed(double multiplier) {
    }

    /**
     * 追加附赠护甲（负数 = 破甲）。
     *
     * @param armor 护甲点数
     */
    default void addArmor(int armor) {
    }

    /**
     * 追加幸运（负数 = 厄运）。
     *
     * @param luck 幸运点数
     */
    default void addLuck(int luck) {
    }
}
