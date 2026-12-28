import com.glasstarnight.starwardhearth.search.SearchGrid;
import net.minecraft.core.BlockPos;

import java.util.List;

/**
 * 占星仪搜索几何的纯逻辑断言：圆心网格、采样高度层、高度夹取。
 *
 * <p>{@code SearchGrid} 是纯计算（不碰世界 / 配置），这些断言锁住原网格算法的边界：
 * 轴偏移含两端、按三维距离非降序、采样层铺满可建筑高度且不产生重复。</p>
 */
final class SearchCheck {

    private SearchCheck() {
    }

    static void run() {
        centerCounts();
        centers();
        layers();
        clamp();
    }

    private static void centerCounts() {
        Check.eq("centerCount(1,1,1)", SearchGrid.centerCount(1, 1, 1), 9);
        Check.eq("centerCount(2,1,1) 含两端", SearchGrid.centerCount(2, 1, 1), 25);
        Check.eq("centerCount(2,2,1) 步长整除", SearchGrid.centerCount(2, 2, 1), 9);
        Check.eq("centerCount(2,4,1) 步长过大按半径铺", SearchGrid.centerCount(2, 4, 1), 9);
        Check.eq("centerCount 层数相乘", SearchGrid.centerCount(1, 1, 2), 18);
        Check.eq("centerCount 层数 0 按 1 层", SearchGrid.centerCount(1, 1, 0), 9);
        Check.eq("centerCount 步长 0 按 1 处理", SearchGrid.centerCount(1, 0, 1), 9);
    }

    private static void centers() {
        BlockPos origin = new BlockPos(100, 64, 200);
        List<SearchGrid.Center> single = SearchGrid.buildCenters(origin, 1, 1, new int[]{64});
        Check.eq("buildCenters 单层圆心数", single.size(), 9);
        Check.eq("buildCenters 最近圆心（x 对齐区块中心）", single.get(0).pos(), new BlockPos(104, 64, 200));
        Check.eq("buildCenters 半径标记等于步长", single.get(0).radiusChunks(), 1);
        double previous = -1.0D;
        boolean sorted = true;
        for (SearchGrid.Center center : single) {
            double distance = center.pos().distSqr(origin);
            if (distance < previous) {
                sorted = false;
            }
            previous = distance;
        }
        Check.isTrue("buildCenters 按到原点距离非降序", sorted);

        List<SearchGrid.Center> layered = SearchGrid.buildCenters(origin, 1, 2, new int[]{64, 0});
        Check.eq("buildCenters 多层圆心数", layered.size(), 18);
        Check.eq("buildCenters 多层最近点优先占星仪所在层", layered.get(0).pos(), new BlockPos(104, 64, 200));
        boolean stepCarried = true;
        for (SearchGrid.Center center : layered) {
            if (center.radiusChunks() != 2 || (center.pos().getY() != 64 && center.pos().getY() != 0)) {
                stepCarried = false;
            }
        }
        Check.isTrue("buildCenters 多层保留步长与采样高度", stepCarried);
    }

    private static void layers() {
        Check.eq("fullHeightLayers 上限未对齐时补上边界",
                SearchGrid.fullHeightLayers(-64, 319, 64, 64),
                List.of(319, 256, 192, 128, 64, 0, -64));
        Check.eq("fullHeightLayers 上下对齐时不重复补边界",
                SearchGrid.fullHeightLayers(-64, 320, 64, 64),
                List.of(320, 256, 192, 128, 64, 0, -64));
        Check.eq("fullHeightLayers 锚点在顶部",
                SearchGrid.fullHeightLayers(0, 10, 10, 10),
                List.of(10, 0));
        Check.eq("fullHeightLayers 锚点在下限时不重复补下限",
                SearchGrid.fullHeightLayers(-64, 319, -64, 64),
                List.of(319, 256, 192, 128, 64, 0, -64));
        Check.eq("fullHeightLayers 非整除步长补两端",
                SearchGrid.fullHeightLayers(0, 10, 5, 4),
                List.of(10, 9, 5, 1, 0));
    }

    private static void clamp() {
        Check.eq("clampY 低于下限", SearchGrid.clampY(-100, -64, 319), -64);
        Check.eq("clampY 高于上限", SearchGrid.clampY(500, -64, 319), 319);
        Check.eq("clampY 范围内原样", SearchGrid.clampY(100, -64, 319), 100);
    }
}
