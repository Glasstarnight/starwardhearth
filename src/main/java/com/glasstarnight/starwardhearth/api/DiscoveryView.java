package com.glasstarnight.starwardhearth.api;

import net.minecraft.core.BlockPos;

/**
 * 本次任务视角下的只读已发现查询（固定的玩家、维度、目标类型与目标 ID）。
 *
 * <p>口径与占星仪历史一致：关闭共享时只看该玩家自己的记录，开启共享时按全服记录；
 * 是否跳过已发现、同一片群系由算法自行决定是否调用这些谓词。</p>
 */
public interface DiscoveryView {

    /**
     * 该坐标是否已经记录过（精确匹配维度、目标类型、目标与坐标）。
     *
     * @param pos 候选坐标
     * @return 已记录返回 {@code true}
     */
    boolean isDiscovered(BlockPos pos);

    /**
     * 该坐标附近是否已有同一目标的记录（按水平距离判定，群系的“同一片”语义）。
     *
     * @param pos              候选坐标
     * @param separationBlocks 视为同一片的最大水平距离（格），小于 1 时按 1 处理
     * @return 附近已有记录返回 {@code true}
     */
    boolean hasNearby(BlockPos pos, int separationBlocks);
}
