package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorText;

import javax.annotation.Nullable;

/**
 * 领域几何：水平半径与垂直半高的倍率（等级越高叠得越强）。
 *
 * <p>只对有领域的星引有意义（默认 2 级及以上）；1 级星引挂这种风味不会产生领域。</p>
 *
 * <p><b>可选上限</b>（{@code radius_cap} / {@code vertical_cap}）：限住**这一条**风味
 * 能贡献到多大，乘方之后夹一次——「每级 ×1.1、最多 ×1.5」这样叠到 5 级也不会失控。
 * 上限只作用在自己这一条上，不影响其它风味；各风味夹完仍然相乘。
 * 全局还有 {@code FlavorLimits.MAX_MULTIPLIER}（4.0）兜底。</p>
 *
 * @param text               展示文本
 * @param positive           是否正面（倍率同时 ≥ 1 时默认正面）
 * @param radiusMultiplier   水平半径倍率（1.0 = 不变）
 * @param verticalMultiplier 垂直半高倍率（1.0 = 不变）
 * @param radiusCap          水平半径的自身上限；{@code null} = 不设
 * @param verticalCap        垂直半高的自身上限；{@code null} = 不设
 */
public record DomainGeometryEffect(FlavorText text, boolean positive,
                                   double radiusMultiplier, double verticalMultiplier,
                                   @Nullable Double radiusCap, @Nullable Double verticalCap)
        implements FlavorEffect {

    /** @return 固定类型标识 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.DOMAIN_GEOMETRY;
    }

    /** @return 几何是数值型效果，悬停框追加等级符号 */
    @Override
    public boolean scalesWithLevel() {
        return radiusMultiplier != 1.0D || verticalMultiplier != 1.0D;
    }

    /** 按等级乘方、夹上自身上限后写进累加器（各风味之间再相乘）。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        merger.multiplyGeometry(cap(Math.pow(radiusMultiplier, level), radiusCap),
                cap(Math.pow(verticalMultiplier, level), verticalCap));
    }

    /**
     * 把乘方后的倍率夹到自身上限。
     *
     * <p>只夹「放大」那一侧：上限写成小于 1 会在解析层被拒绝，这里再保底一次——
     * 缩域倍率（&lt;1）永远不会被上限抬高。</p>
     *
     * @param value 乘方后的倍率
     * @param limit 自身上限；{@code null} = 不设
     * @return 夹取后的倍率
     */
    private static double cap(double value, @Nullable Double limit) {
        return limit == null ? value : Math.min(value, limit);
    }
}
