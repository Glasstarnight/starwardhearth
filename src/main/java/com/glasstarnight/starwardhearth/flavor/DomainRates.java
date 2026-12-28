package com.glasstarnight.starwardhearth.flavor;

import javax.annotation.Nullable;

/**
 * 风味合并结果的**「位置面·玩家数值倍率」**：玩家站在领域里时，身上的四条数值倍率。
 *
 * <p>它只回答四件事——受伤、被击退、挖掘、获得经验各乘多少。与 {@link DomainRules} 里
 * 三条布尔规则的区别是：这些是**连续数值**，合并策略是「相乘」（与领域几何 / 搜索同一套
 * 「等级乘方 × 各风味相乘」），而不是布尔规则的「先到先得」。</p>
 *
 * <p><b>为什么单独成类而不是塞进 {@link DomainExtras}</b>：附加项的合并策略是「取大 / 并集 /
 * 取或」，适合「不饿」「允许飞行」这种单调设置；数值倍率必须相乘，塞进附加项会让
 * 「两个风味各给 ×1.5」变成 ×1.5 而不是 ×2.25，语义直接错。也因为它与
 * {@link DomainGeometryRules} 同构：那个是星核自己的几何倍率，这个是玩家身上的数值倍率，
 * 都走独立的合并入口。</p>
 *
 * <p><b>可空的意义</b>：{@code null} = 没有任何风味设定这一条（不等于 1.0），悬停框据此决定
 * 画不画这一行；{@code 1.0} 是「设定了但恰好抵消」，仍然要画出来并标「互相抵消」。</p>
 *
 * <p>倍率在构造器里夹到 {@link FlavorLimits#MIN_RATE_MULTIPLIER} ~
 * {@link FlavorLimits#MAX_RATE_MULTIPLIER}，与解析层各自夹一次，双重兜底。</p>
 *
 * @param damageTaken 受伤倍率（{@code null} = 不设定）
 * @param knockback   被击退倍率（{@code null} = 不设定）
 * @param mineSpeed   挖掘速度倍率（{@code null} = 不设定）
 * @param expGain     获得经验倍率（{@code null} = 不设定）
 */
public record DomainRates(@Nullable Double damageTaken,
                          @Nullable Double knockback,
                          @Nullable Double mineSpeed,
                          @Nullable Double expGain) {

    /** 没有任何倍率时的空值。 */
    public static final DomainRates NONE = new DomainRates(null, null, null, null);

    /**
     * 规范化构造：逐项夹到公共区间，空闲项保持 {@code null}。
     *
     * @param damageTaken 受伤倍率
     * @param knockback   被击退倍率
     * @param mineSpeed   挖掘速度倍率
     * @param expGain     获得经验倍率
     */
    public DomainRates {
        damageTaken = clampNullable(damageTaken);
        knockback = clampNullable(knockback);
        mineSpeed = clampNullable(mineSpeed);
        expGain = clampNullable(expGain);
    }

    /**
     * 判断这份倍率里是否真的设定了什么。
     *
     * @return 四条全是 {@code null} 时返回 {@code false}
     */
    public boolean hasAny() {
        return damageTaken != null || knockback != null || mineSpeed != null || expGain != null;
    }

    /**
     * 合并两份倍率（领域重叠时使用）：同一项有值就相乘，只有一边有值就取那一边。
     *
     * @param first  第一份
     * @param second 第二份
     * @return 合并结果（构造器已夹取）
     */
    public static DomainRates combine(DomainRates first, DomainRates second) {
        return new DomainRates(
                multiply(first.damageTaken, second.damageTaken),
                multiply(first.knockback, second.knockback),
                multiply(first.mineSpeed, second.mineSpeed),
                multiply(first.expGain, second.expGain));
    }

    /**
     * 可空倍率相乘：一边为空就取另一边，都为空仍为空。
     *
     * @param first  第一份
     * @param second 第二份
     * @return 乘积；都为空时返回 {@code null}
     */
    @Nullable
    private static Double multiply(@Nullable Double first, @Nullable Double second) {
        if (first == null) {
            return second;
        }
        if (second == null) {
            return first;
        }
        return first * second;
    }

    /**
     * 可空倍率的夹取。
     *
     * @param value 原倍率
     * @return 夹取后的倍率；{@code null} 原样返回
     */
    @Nullable
    private static Double clampNullable(@Nullable Double value) {
        return value == null ? null : FlavorLimits.clampRateMultiplier(value);
    }
}
