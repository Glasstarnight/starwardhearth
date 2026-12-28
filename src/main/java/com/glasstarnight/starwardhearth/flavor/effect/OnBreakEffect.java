package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorText;

/**
 * 星核被破坏时的处理：直接粉碎成少量落星尘，而不是掉落星核。
 *
 * <p>掉落统一在 {@code StarCoreBlock#onRemove} 产出（玩家挖掘 / 爆炸 / 命令替换都走同一条路），
 * 因此不会同时掉星核与星尘。</p>
 *
 * @param text    展示文本
 * @param positive 是否正面（不粉碎默认正面）
 * @param shatter 是否粉碎
 * @param dust    粉碎时掉落的星尘数量
 */
public record OnBreakEffect(FlavorText text, boolean positive, boolean shatter, int dust)
        implements FlavorEffect {

    /** @return 固定类型标识 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.ON_BREAK;
    }

    /** @return 布尔效果，不追加符号 */
    @Override
    public boolean scalesWithLevel() {
        return false;
    }

    /** 写进星核面累加器：粉碎与星尘数量取最大。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        if (shatter) {
            merger.shatter(dust);
        }
    }
}
