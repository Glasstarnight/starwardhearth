package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorPrimitive;
import com.glasstarnight.starwardhearth.api.FlavorText;

/**
 * 「不随风味等级放大」的装饰效果：把被包的原语固定按 1 级结算。
 *
 * <p><b>为什么用装饰器，而不是给每个原语加一个 {@code perLevel} 组件</b>：等级放大发生在
 * 各 effect 自己的 {@link #merge(int, FlavorMerger)} 里，真正吃 level 的类有十几个；
 * 其中 {@code DomainPulseEffect}（6 个原语共用）、{@code DomainAttributeEffect}（3 个）、
 * {@code DomainDamageWindowEffect}（2 个）走命名工厂，加组件会牵动工厂签名与全部调用点。
 * 在解析出口（{@link FlavorEffects#fromJson}）包一层，则一种原语都不用改，
 * 以后新加的原语也自动继承「可关闭等级放大」这个能力。</p>
 *
 * <p><b>为什么强制传 1 就等于「不放大」</b>：1 级对所有原语都正好是基准值——
 * 乘方型 {@code pow(x, 1) = x}、数量型 {@code amount × 1 = amount}、
 * {@code player_status} 的 {@code amplifier_base + amplifier_per_level × 0 = amplifier_base}。
 * 所以这里不需要按原语分支，语义是干净的。</p>
 *
 * @param delegate 被包的原语
 */
public record FixedLevelEffect(FlavorEffect delegate) implements FlavorEffect {

    /** @return 与被包原语相同，类型名与归属面照旧由台账派生 */
    @Override
    public FlavorPrimitive kind() {
        return delegate.kind();
    }

    /** @return 原语文案——包装不改变玩家看到的那句话 */
    @Override
    public FlavorText text() {
        return delegate.text();
    }

    /** @return 与原语相同 */
    @Override
    public boolean positive() {
        return delegate.positive();
    }

    /**
     * 恒为 {@code false}：效果实际不随等级变化，悬停框就不该追加等级符号。
     *
     * <p>返回委托值会让「明明不放大」的效果在 5 级时仍显示一个 Lv5 印记，
     * 比不提供这个功能更误导，所以这里**不**委托。</p>
     *
     * @return 恒 {@code false}
     */
    @Override
    public boolean scalesWithLevel() {
        return false;
    }

    /** @return 与原语相同：纯表现仍是纯表现，物品 tooltip 照样跳过它 */
    @Override
    public boolean presentation() {
        return delegate.presentation();
    }

    /**
     * 忽略调用方给的等级，固定按 1 级合并。
     *
     * @param level   所属风味的等级（这里不再使用）
     * @param merger  所属面的合并槽位
     */
    @Override
    public void merge(int level, FlavorMerger merger) {
        delegate.merge(1, merger);
    }
}
