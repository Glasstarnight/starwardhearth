package com.glasstarnight.starwardhearth.flavor.effect.slot;

/**
 * 领域开关类规则：布尔值、**先到先得**。
 *
 * <p>这几条没有「强度」概念，两个风味对同一条规则意见相反时不该打架——
 * 谁先被读到就听谁的，所以合并策略是第一次写入生效，不是「后者覆盖」也不是「或」。</p>
 */
public interface DomainRuleSlots {

    /**
     * 设定领域免摔规则。
     *
     * <p>空实现：不是位置面的累加器会忽略它。</p>
     *
     * @param value {@code true} = 强制开启，{@code false} = 强制关闭
     */
    default void fallDamage(boolean value) {
    }

    /**
     * 设定领域抑制刷怪规则。
     *
     * @param value {@code true} = 强制开启，{@code false} = 强制关闭
     */
    default void spawn(boolean value) {
    }

    /**
     * 设定领域防爆规则。
     *
     * @param value {@code true} = 强制开启，{@code false} = 强制关闭
     */
    default void explosion(boolean value) {
    }

    /**
     * 设定「领域内随时可睡」这条规则。
     *
     * <p>与另外三条同一组语义：{@code true} = 允许在领域内任何时候上床（白天也算），
     * {@code false} = 禁止。</p>
     *
     * @param value {@code true} = 允许，{@code false} = 禁止
     */
    default void sleep(boolean value) {
    }
}
