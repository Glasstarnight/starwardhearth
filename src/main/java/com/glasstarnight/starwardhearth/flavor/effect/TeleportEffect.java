package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorText;

/**
 * 传送修正：这台星核是否被视为“露天”。
 *
 * <p>{@code true} 时只绕过引星失谐的**第一条**（星核正上方一路到世界顶部不能有遮光方块），
 * 头顶三格站人空间仍然要空——那是物理条件，不是判定口径。</p>
 *
 * @param text            展示文本
 * @param positive        是否正面（默认正面）
 * @param treatAsOutdoors 是否视为露天
 */
public record TeleportEffect(FlavorText text, boolean positive, boolean treatAsOutdoors)
        implements FlavorEffect {

    /** @return 固定类型标识 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.TELEPORT;
    }

    /** @return 布尔效果，不追加符号 */
    @Override
    public boolean scalesWithLevel() {
        return false;
    }

    /** 写进星核面累加器：只要有一个风味说“视为露天”就为真。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        if (treatAsOutdoors) {
            merger.treatAsOutdoors();
        }
    }
}
