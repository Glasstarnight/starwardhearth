package com.glasstarnight.starwardhearth.search;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 占星仪搜索的圆心网格与采样高度几何（纯计算）。
 *
 * <p>从 {@link AstrolabeSearchService} 拆出：这里不碰世界、注册表与配置，只做
 * “圆心怎么铺、高度层怎么摊”的算术，方便纯逻辑自测直接覆盖；推进骨架、预算与
 * 进度发包仍留在服务里。行为与原实现逐行一致。</p>
 */
public final class SearchGrid {

    /** 工具类，禁止实例化。 */
    private SearchGrid() {
    }

    /**
     * 一个圆心：位置 + 小圆半径（区块）。
     *
     * @param pos          圆心坐标
     * @param radiusChunks 小圆半径（区块）
     */
    public record Center(BlockPos pos, int radiusChunks) {
    }

    /**
     * 生成圆心：以占星仪为中心，方形网格铺满目标半径，并按采样高度档位展开成多层。
     *
     * <p>步长 = 小圆半径时，任意点到最近圆心的距离不超过 {@code 半径 / √2}，覆盖无洞。
     * 每个 (x, z) 位置会为每个 y 层各生成一个圆心——<b>这正是群系能搜到地下群系的全部机制</b>：
     * 推进骨架、预算、熔断、进度、ETA 都不需要改，只是队列里多了几行。</p>
     *
     * @param origin       占星仪坐标
     * @param radiusChunks 目标半径（区块）
     * @param step         网格步长 / 小圆半径（区块）
     * @param layers       采样高度列表（地表档 1 层，深层档按维度高度裁剪后的 4 层）
     * @return 按距占星仪（三维）由近到远排序的圆心列表
     */
    public static List<Center> buildCenters(BlockPos origin, int radiusChunks, int step, int[] layers) {
        List<Integer> xs = axis(radiusChunks, step);
        List<Integer> zs = axis(radiusChunks, step);
        int centerX = origin.getX() >> 4;
        int centerZ = origin.getZ() >> 4;
        List<Center> centers = new ArrayList<>(xs.size() * zs.size() * layers.length);
        for (int dx : xs) {
            for (int dz : zs) {
                int blockX = (centerX + dx) * 16 + 8;
                int blockZ = (centerZ + dz) * 16 + 8;
                for (int y : layers) {
                    centers.add(new Center(new BlockPos(blockX, y, blockZ), step));
                }
            }
        }
        // 按三维距离排序：同一水平位置里，离占星仪最近的高度层先被处理
        centers.sort(Comparator.comparingDouble(center -> center.pos().distSqr(origin)));
        return centers;
    }

    /**
     * 生成一个轴上的网格偏移（含两端，步长不整除时补上边界）。
     *
     * @param radius 半径（区块）
     * @param step   步长（区块）
     * @return 偏移列表
     */
    private static List<Integer> axis(int radius, int step) {
        int actual = Math.min(Math.max(1, step), radius);
        List<Integer> values = new ArrayList<>();
        for (int value = -radius; value <= radius; value += actual) {
            values.add(value);
        }
        if (values.isEmpty() || values.get(values.size() - 1) != radius) {
            values.add(radius);
        }
        return values;
    }

    /**
     * 估算圆心数量（含采样高度层数）。
     *
     * @param radius 目标半径（区块）
     * @param step   步长（区块）
     * @param layers 采样高度层数
     * @return 圆心数量
     */
    public static int centerCount(int radius, int step, int layers) {
        int size = axis(radius, step).size();
        return size * size * Math.max(1, layers);
    }

    /**
     * 以锚点为起点、按步长向上下铺满整个可建筑高度的采样层列表。
     *
     * @param minY   最低可建筑高度
     * @param maxY   最高可建筑高度（含）
     * @param anchor 锚点高度（一定在列表里）
     * @param step   层间距（格）
     * @return 从高到低排列的层列表（含两端边界）
     */
    public static List<Integer> fullHeightLayers(int minY, int maxY, int anchor, int step) {
        List<Integer> values = new ArrayList<>();
        values.add(anchor);
        for (int y = anchor + step; y <= maxY; y += step) {
            values.add(y);
        }
        if (values.get(values.size() - 1) != maxY) {
            values.add(maxY);
        }
        for (int y = anchor - step; y >= minY; y -= step) {
            values.add(y);
        }
        if (values.get(values.size() - 1) != minY) {
            values.add(minY);
        }
        // 边界补点可能与锚点重合（锚点恰好等于最低可建筑高度时）：先去重再排序，
        // 避免同一层圆心被搜两遍、进度分母虚高
        List<Integer> unique = new ArrayList<>(new LinkedHashSet<>(values));
        unique.sort(Comparator.reverseOrder());
        return unique;
    }

    /**
     * 把高度夹到维度的可建筑范围内（防止占星仪被命令 / 数据包摆到世界外）。
     *
     * @param y    原始高度
     * @param minY 最低可建筑高度
     * @param maxY 最高可建筑高度（含）
     * @return 夹取后的高度
     */
    public static int clampY(int y, int minY, int maxY) {
        return Math.max(minY, Math.min(maxY, y));
    }
}
