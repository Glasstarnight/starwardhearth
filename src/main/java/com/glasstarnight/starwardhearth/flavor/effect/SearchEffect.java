package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorText;

/**
 * 占星仪搜索范围：借用这台星核的等级算半径时，把半径乘以这个倍率。
 *
 * <p>星核级属性——**1 级星引（没有领域）也照样生效**。最终倍率会被合并层夹到 0.25~4.0。</p>
 *
 * @param text             展示文本
 * @param positive         是否正面（倍率 ≥ 1 时默认正面）
 * @param radiusMultiplier 搜索半径倍率（1.0 = 不变）
 */
public record SearchEffect(FlavorText text, boolean positive, double radiusMultiplier)
        implements FlavorEffect {

    /** @return 固定类型标识 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.SEARCH;
    }

    /** @return 倍率型效果，追加等级符号 */
    @Override
    public boolean scalesWithLevel() {
        return radiusMultiplier != 1.0D;
    }

    /** 按等级乘方后写进星核面累加器（各风味之间再相乘）。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        merger.multiplySearch(Math.pow(radiusMultiplier, level));
    }
}
