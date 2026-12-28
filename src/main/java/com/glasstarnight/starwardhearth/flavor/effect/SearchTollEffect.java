package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.flavor.FlavorLimits;
import com.glasstarnight.starwardhearth.api.FlavorText;

/**
 * 占星仪搜索时**支付的经验费用**（星核面）。
 *
 * <p>计算在 {@code AstrolabeSearchService} 开始一次搜索时扣：开始即扣、取消不退——
 * 一次搜索可能跑几分钟，退费语义没法做干净，而且「收费」本身就是这个风味的性格。</p>
 *
 * <p>属于<b>星核面</b>：与星核绑定、与玩家站在哪儿无关。1 级星引没有领域，这条照样生效。</p>
 *
 * <p>等级放大是线性：费用 × 等级。</p>
 *
 * @param text       展示文本
 * @param positive   是否正面（收费默认负面）
 * @param experience 每次搜索消耗的经验等级
 */
public record SearchTollEffect(FlavorText text, boolean positive, int experience) implements FlavorEffect {

    /** @return 数据包里的原语名 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.DISCOVERY_TOLL;
    }

    /** @return 有数值强度，追加等级符号 */
    @Override
    public boolean scalesWithLevel() {
        return experience > 0;
    }

    /** 按等级线性放大后写进星核面累加器。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        int safeLevel = Math.max(1, level);
        merger.addSearchToll(FlavorLimits.saturatedInt((double) experience * safeLevel));
    }
}
