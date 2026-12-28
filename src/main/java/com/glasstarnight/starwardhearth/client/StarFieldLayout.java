package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.star.StarKey;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 观星星空的**静态布局**：把“星星标识 + 观测原点”一次性算成天穹上的基准方向。
 *
 * <p>改造前这套算法（方位 → 对数距离 → 分层 → 去重叠）每帧都在
 * {@link StarRenderer} 里重算一遍，而结果其实是确定的——同样的星、同样的观测点，
 * 每帧算出来完全一样。现在只在**进入观星 / 切换星维度 / 星星数据变化**时构建一次，
 * 渲染时只读 {@link Point#baseDirection()}，于是每帧开销从
 * “O(n log n) 排序 + O(n²) 去重叠 + 每帧对象分配”降到“O(n) 投影”。
 * 构建时的去重叠已改为单位球空间分桶（格子边长取最小夹角的弦长），只查 3×3×3 邻格，
 * 复杂度从 O(N²) 降到近似 O(N)——判定语义不变（夹角不小于 {@code starfield.minAngleDeg}）。</p>
 *
 * <p><b>为什么可以只算一次</b>：入场 / 退场 / 切换时的“东升西落”是整片星空绕
 * 北天极的**刚体旋转**——刚体旋转保持任意两颗星之间的夹角，因此去重叠结果在旋转后
 * 依然成立，不会出现“转着转着两颗星叠到一起”。</p>
 *
 * <p><b>布局规则</b>（与改造前逐项一致，观感不变）：</p>
 * <ol>
 *     <li>水平方位 = 星星相对脚下星核的方向（东方星引仍在东方）；</li>
 *     <li>到星核的水平距离取对数后按中位数分成两段，映射到“视平线 → 最高仰角”的
 *         归一化高度，再切成 {@code starfield.layers} 层（远星更高）；</li>
 *     <li>每层加一个由星核坐标散列出的固定抖动，避免同层全在同一高度；</li>
 *     <li>去重叠：按固定顺序逐颗放置，每颗星在自己层内寻找第一个与已放置星星
 *         夹角不小于 {@code starfield.minAngleDeg} 的仰角；邻格外的星不可能夹角不足，
 *         因此用空间分桶只比对邻近格。</li>
 * </ol>
 *
 * <p>引路星不是星核，但它也会画在天穹上，所以构建时一并追加、参与同一套分层与去重叠。</p>
 */
final class StarFieldLayout {

    /** 层内抖动幅度（度）。默认 4° 保证抖动后仍不越出所在的 10° 层（层角度随配置变化，这里是保守上限）。 */
    private static final double LAYER_JITTER_DEG = 4.0D;

    /** 去重叠搜索仰角时的步长（度）。 */
    private static final double SEARCH_STEP_DEG = 0.5D;

    /** 星核方块中心相对方块原点的偏移。 */
    private static final double BLOCK_CENTER = 0.5D;

    /** 本布局属于哪个星维度。 */
    private final ResourceLocation dimension;

    /** 是否把所有维度的星星合进同一片天穹（单星维度）。 */
    private final boolean merged;

    /** 观测原点（进入观星时脚下那台星核）。 */
    private final BlockPos core;

    /**
     * 构建时使用的星引列表（**缓存引用**）。
     *
     * <p>服务端每次下发星空快照都会在 {@link ClientStarCache} 里整份替换成新的不可变
     * 列表，因此“引用变了”就是“星星数据变了”的可靠判据，不必逐项比对。</p>
     */
    private final List<StarKey> sourceKeys;

    /** 构建时使用的引路星标识（可为空，同样用等值比较参与判据）。 */
    @Nullable
    private final StarKey guidingKey;

    /** 星星的天穹基准方向与渲染元数据。 */
    private final List<Point> points;

    /**
     * 构造一份布局（一律通过 {@link #build} 创建）。
     *
     * @param dimension  星维度
     * @param core       观测原点
     * @param sourceKeys 构建时用的星引列表
     * @param guidingKey 构建时用的引路星
     * @param points     星星点列表（可能为空）
     */
    private StarFieldLayout(ResourceLocation dimension, BlockPos core, boolean merged,
                            List<StarKey> sourceKeys, @Nullable StarKey guidingKey, List<Point> points) {
        this.dimension = dimension;
        this.core = core;
        this.merged = merged;
        this.sourceKeys = sourceKeys;
        this.guidingKey = guidingKey;
        this.points = points;
    }

    /**
     * 构建一份天穹布局。
     *
     * <p>构建时会**排除脚下那台星核**（只排除玩家所在维度里、坐标等于脚下的那一颗）：
     * 别的世界不存在“脚下这台”，同坐标的星引是另一颗完全独立的星星。</p>
     *
     * <p>合并模式（{@code merged}）下会把多个维度的星星放进同一片天穹：引路星不再要求
     * 与 {@code dimension} 同维度；与脚下星核同坐标、但属于其它维度的星星不会被
     * {@code flatDistance} 判据吞掉，而是按星星身份散列给一个固定的伪方位。</p>
     *
     * @param dimension       星维度（单维度布局时是星维度；合并时用玩家所在维度作标识）
     * @param core            观测原点（脚下星核坐标）
     * @param playerDimension 玩家所在维度
     * @param merged          是否把所有维度的星星合进同一片天穹（单星维度）
     * @param sourceKeys      参与布局的星引列表（不含引路星）
     * @param guidingKey      引路星标识（不在本维度时：单维度忽略、合并时纳入）
     * @return 布局；没有可显示的星星时 {@link #points()} 为空列表
     */
    static StarFieldLayout build(ResourceLocation dimension, BlockPos core,
                                 ResourceLocation playerDimension, boolean merged,
                                 List<StarKey> sourceKeys, @Nullable StarKey guidingKey) {
        List<StarKey> allStars = new ArrayList<>(sourceKeys.size() + 1);
        allStars.addAll(sourceKeys);
        StarKey effectiveGuiding = null;
        if (guidingKey != null && (merged || guidingKey.dimension().equals(dimension))) {
            allStars.add(guidingKey);
            effectiveGuiding = guidingKey;
        }

        // 1. 收集可显示的星星：方位 + 到“自己这台星引”的对数距离
        double coreCenterX = core.getX() + BLOCK_CENTER;
        double coreCenterZ = core.getZ() + BLOCK_CENTER;
        List<Point> points = new ArrayList<>(allStars.size());
        for (StarKey star : allStars) {
            BlockPos starPos = star.pos();
            // 不显示自己正站着的星引所对应的星星（只有“同维度 + 同坐标”才是脚下这台）
            if (star.dimension().equals(playerDimension) && starPos.equals(core)) {
                continue;
            }
            double deltaX = starPos.getX() + BLOCK_CENTER - coreCenterX;
            double deltaZ = starPos.getZ() + BLOCK_CENTER - coreCenterZ;
            double flatDistance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
            double directionX = deltaX;
            double directionZ = deltaZ;
            if (flatDistance < 1.0E-4D) {
                if (!merged) {
                    // 单维度布局里与观测点同坐标的星没有可用方位，保持原行为直接跳过
                    continue;
                }
                // 合并模式下，其它维度里恰好与脚下星核同坐标的星不能被吞掉：
                // 用星星身份散列出稳定方位，距离取 1（对数距离落到中下层）
                long hash = starHash(star);
                double angle = ((hash >>> 16) & 0xFFFFL) / 65536.0D * Math.PI * 2.0D;
                directionX = Math.cos(angle);
                directionZ = Math.sin(angle);
                flatDistance = 1.0D;
            } else {
                directionX /= flatDistance;
                directionZ /= flatDistance;
            }
            points.add(new Point(star, directionX, directionZ,
                    Math.log1p(flatDistance), effectiveGuiding != null && effectiveGuiding.equals(star)));
        }
        if (points.isEmpty()) {
            return new StarFieldLayout(dimension, core, merged, sourceKeys, effectiveGuiding, List.of());
        }

        // 2. 固定按星核坐标排序：保证每颗星的位置在不同帧、不同会话之间稳定
        points.sort(Comparator.comparingLong(point -> point.star.pos().asLong()));

        // 3. 用对数距离的中位数确定“中间层”
        int layerCount = Math.max(2, Config.starfieldLayers);
        double layerAngle = Config.starfieldMaxElevationDeg / layerCount;
        double[] logDistances = new double[points.size()];
        double maxLogDistance = 0.0D;
        for (int i = 0; i < points.size(); i++) {
            logDistances[i] = points.get(i).logDistance;
            maxLogDistance = Math.max(maxLogDistance, logDistances[i]);
        }
        double medianLogDistance = median(logDistances);

        // 4. 先算出每颗星所在层与基础仰角（层中心 + 层内抖动）
        for (Point point : points) {
            double ratio = elevationRatio(point.logDistance, medianLogDistance, maxLogDistance);
            point.layer = Mth.clamp((int) Math.floor(ratio * layerCount) + 1, 1, layerCount);
            point.elevationDeg = (point.layer - 0.5D) * layerAngle + layerJitter(point.star);
        }

        // 5. 去重叠：逐颗放置，寻找与已放置星星夹角足够大的仰角。
        // 用单位球上的三维空间分桶只查 3×3×3 邻格（格子边长取最小夹角的弦长），
        // 邻格外的星不可能夹角不足，判定与遍历全部已放置星等价
        Map<Long, List<Vector3f>> grid = new HashMap<>();
        double cellSize = Math.max(1.0E-6D, chordCellSize());
        double cosLimit = Math.cos(Math.toRadians(Config.starfieldMinAngleDeg));
        for (Point point : points) {
            point.elevationDeg = findFreeElevation(point, grid, cellSize, cosLimit, layerAngle);
            point.baseDirection = direction(point.directionX, point.directionZ, point.elevationDeg);
            // 基准方向确定后才能算演出式的升起 / 落下弧线（依赖它在“南北轴天球”里的纬度）
            point.prepareHorizon();
            addToGrid(grid, point.baseDirection, cellSize);
        }

        return new StarFieldLayout(dimension, core, merged, sourceKeys, effectiveGuiding, List.copyOf(points));
    }

    /**
     * 本布局是否已经与“当前星星数据”不一致。
     *
     * <p>星引列表用引用比较：服务端每次同步都会整份替换成新的不可变列表。引路星用等值比较
     * （它可能换目标，也可能会被清掉）。</p>
     *
     * @param keys    当前星引列表
     * @param guiding 当前引路星（可为空）
     * @return 数据变了返回 {@code true}，需要重建布局
     */
    boolean isStale(List<StarKey> keys, @Nullable StarKey guiding) {
        return this.sourceKeys != keys || !java.util.Objects.equals(this.guidingKey, guiding);
    }

    /** 星维度。 */
    ResourceLocation dimension() {
        return this.dimension;
    }

    /** 是否把所有维度的星星合成同一片天穹（单星维度）。 */
    boolean merged() {
        return this.merged;
    }

    /** 观测原点（脚下星核坐标）。 */
    BlockPos core() {
        return this.core;
    }

    /** 星星点列表（不可变）。 */
    List<Point> points() {
        return this.points;
    }

    /**
     * 一颗星的稳定散列值，用于闪烁相位与层内抖动。
     *
     * <p>为什么不能只用坐标：主世界与下界可能有坐标完全相同的两台星引，若散列只看坐标，
     * 两颗星会得到同一个相位、同一个抖动，看起来像“复制品”。这里把维度 ID 的
     * {@code String#hashCode()} 混进高位——该算法是 Java 规范的一部分，跨 JVM、跨会话都稳定。</p>
     *
     * @param star 星星标识（维度 + 星核坐标）
     * @return 稳定的散列值
     */
    static long starHash(StarKey star) {
        return star.pos().asLong() ^ ((long) star.dimension().toString().hashCode() << 32);
    }

    /**
     * 由星星坐标散列出一个固定的层内抖动角度。
     *
     * @param star 星星标识（维度 + 星核坐标）
     * @return -4°~+4° 的抖动角度
     */
    private static double layerJitter(StarKey star) {
        // 使用与闪烁相位不同的散列位段，避免高度与闪烁同步
        long mixed = starHash(star) * 0x94D049BB133111EBL;
        int hash = (int) (mixed >>> 48) & 0xFFFF;
        double unit = hash / 65535.0D;
        return (unit * 2.0D - 1.0D) * LAYER_JITTER_DEG;
    }

    /**
     * 由水平方位与仰角构造天穹上的单位方向向量。
     *
     * @param directionX 水平方位 X 分量（单位向量）
     * @param directionZ 水平方位 Z 分量（单位向量）
     * @param elevation  仰角（度）
     * @return 世界空间单位方向向量
     */
    private static Vector3f direction(double directionX, double directionZ, double elevation) {
        double radians = Math.toRadians(elevation);
        double horizontal = Math.cos(radians);
        return new Vector3f((float) (directionX * horizontal), (float) Math.sin(radians),
                (float) (directionZ * horizontal));
    }

    /**
     * 在星星所在层内寻找一个不会与已放置星星重叠的仰角。
     *
     * <p>从基础仰角开始向上下交替搜索；层内空间不够时才继续向相邻层借位，
     * 避免同方位星星在屏幕上叠在一起。实在找不到空位时退回基础仰角。</p>
     *
     * @param point      待放置的星星
     * @param grid       已放置星星的空间分桶（格键 → 方向列表）
     * @param cellSize   分桶单格边长（单位球弦长）
     * @param cosLimit   最小夹角对应的余弦阈值
     * @param layerAngle 每层占用的仰角（度）
     * @return 最终仰角（度）
     */
    private static double findFreeElevation(Point point, Map<Long, List<Vector3f>> grid,
                                            double cellSize, double cosLimit, double layerAngle) {
        double base = point.elevationDeg;
        // 当前层的仰角范围（留 0.5° 边距，避免压线）
        double layerMin = (point.layer - 1) * layerAngle + 0.5D;
        double layerMax = point.layer * layerAngle - 0.5D;
        // 层内放不下时，允许向相邻层借最多一层的高度
        double searchMin = Math.max(0.5D, layerMin - layerAngle);
        double searchMax = Math.min(Config.starfieldMaxElevationDeg - 0.5D, layerMax + layerAngle);
        double maxOffset = layerAngle + 5.0D;

        for (double offset = 0.0D; offset <= maxOffset; offset += SEARCH_STEP_DEG) {
            double up = base + offset;
            // 下限 0.5°：极端配置（层数很少 + 最高仰角很低）下基础仰角可能被抖动拉到 0 以下，
            // 不加下限会算出“地平线以下”的方向，星星在静止观星时直接消失
            if (up >= 0.5D && up <= searchMax && isFree(point, up, grid, cellSize, cosLimit)) {
                return up;
            }
            if (offset > 0.0D) {
                double down = base - offset;
                if (down >= searchMin && isFree(point, down, grid, cellSize, cosLimit)) {
                    return down;
                }
            }
        }
        // 实在找不到空位：把仰角夹在地平线以上、最高仰角以内，避免出现“地平线以下”的星
        // （演出式按纬度升落依赖 base.y ≥ 0；地平线以下的星也会被渲染直接裁掉）
        return Mth.clamp(base, 0.5D, Math.max(0.5D, searchMax));
    }

    /**
     * 判断某个仰角上的星星是否不会与已放置星星重叠。
     *
     * @param point     待放置的星星
     * @param elevation 候选仰角（度）
     * @param grid      已放置星星的空间分桶
     * @param cellSize  分桶单格边长
     * @param cosLimit  最小夹角对应的余弦阈值
     * @return 夹角都足够大时返回 {@code true}
     */
    private static boolean isFree(Point point, double elevation, Map<Long, List<Vector3f>> grid,
                                  double cellSize, double cosLimit) {
        double radians = Math.toRadians(elevation);
        double horizontal = Math.cos(radians);
        double candidateX = point.directionX * horizontal;
        double candidateY = Math.sin(radians);
        double candidateZ = point.directionZ * horizontal;
        int cellX = (int) Math.floor((candidateX + 1.0D) / cellSize);
        int cellY = (int) Math.floor((candidateY + 1.0D) / cellSize);
        int cellZ = (int) Math.floor((candidateZ + 1.0D) / cellSize);
        // 只需查同格与相邻格：夹角小于 minAngle 的两点弦距小于一个格边长，
        // 三个坐标分量各自跨不过一个格，必然落在 3×3×3 邻域内
        for (int dx = -1; dx <= 1; dx++) {
            int x = cellX + dx;
            if (x < 0) {
                continue;
            }
            for (int dy = -1; dy <= 1; dy++) {
                int y = cellY + dy;
                if (y < 0) {
                    continue;
                }
                for (int dz = -1; dz <= 1; dz++) {
                    int z = cellZ + dz;
                    if (z < 0) {
                        continue;
                    }
                    List<Vector3f> bucket = grid.get(packCell(x, y, z));
                    if (bucket == null) {
                        continue;
                    }
                    for (Vector3f other : bucket) {
                        double dot = other.x * candidateX + other.y * candidateY + other.z * candidateZ;
                        if (dot > cosLimit) {
                            return false;
                        }
                    }
                }
            }
        }
        return true;
    }

    /**
     * 空间分桶的单格边长（单位球弦长）：{@code 2 sin(minAngle / 2)}。
     *
     * @return 单格边长；夹角配置越小格子越细
     */
    private static double chordCellSize() {
        return 2.0D * Math.sin(Math.toRadians(Config.starfieldMinAngleDeg) * 0.5D);
    }

    /**
     * 把单位方向向量登记进空间分桶。
     *
     * @param grid      分桶表
     * @param direction 已放置星星的方向
     * @param cellSize  单格边长
     */
    private static void addToGrid(Map<Long, List<Vector3f>> grid, Vector3f direction, double cellSize) {
        long key = cellKey(direction.x, direction.y, direction.z, cellSize);
        grid.computeIfAbsent(key, ignored -> new ArrayList<>()).add(direction);
    }

    /**
     * 求方向分量所在格的键（坐标平移 +1 后落在非负区间）。
     *
     * @param x        X 分量
     * @param y        Y 分量
     * @param z        Z 分量
     * @param cellSize 单格边长
     * @return 打包后的格键
     */
    private static long cellKey(double x, double y, double z, double cellSize) {
        int cx = (int) Math.floor((x + 1.0D) / cellSize);
        int cy = (int) Math.floor((y + 1.0D) / cellSize);
        int cz = (int) Math.floor((z + 1.0D) / cellSize);
        return packCell(cx, cy, cz);
    }

    /**
     * 把三个格坐标打包成一个 long；分量范围远小于 2²⁰。
     *
     * @param cx 格 X
     * @param cy 格 Y
     * @param cz 格 Z
     * @return 打包键
     */
    private static long packCell(int cx, int cy, int cz) {
        return ((long) cx << 40) | ((long) cy << 20) | (long) cz;
    }

    /**
     * 把“对数距离”映射到星视域中的归一化高度（0 = 视平线，1 = 最高仰角）。
     *
     * @param logDistance 该星星到当前星引的水平距离取对数后的值
     * @param median      所有星星对数距离的中位数
     * @param maxLog      所有星星对数距离中的最大值
     * @return 0~1 的归一化高度
     */
    private static double elevationRatio(double logDistance, double median, double maxLog) {
        // 中位数几乎是 0（所有星星都贴着当前星引）时统一放到中间层
        if (median <= 1.0E-4D) {
            return 0.5D;
        }
        if (logDistance <= median) {
            // 近半段：0 ~ 中位数 → 0 ~ 0.5
            return 0.5D * (logDistance / median);
        }
        double upperSpan = maxLog - median;
        if (upperSpan <= 1.0E-4D) {
            // 最远距离等于中位数（只有一颗星或距离全部相同）时同样居中
            return 0.5D;
        }
        // 远半段：中位数 ~ 最大值 → 0.5 ~ 1
        return 0.5D + 0.5D * ((logDistance - median) / upperSpan);
    }

    /**
     * 计算一组距离的中位数。
     *
     * <p>数量为奇数时取正中间的值，偶数时取中间两个值的平均。</p>
     *
     * @param values 距离数组（不会被修改）
     * @return 中位数；数组为空时返回 0
     */
    private static double median(double[] values) {
        if (values.length == 0) {
            return 0.0D;
        }
        double[] sorted = values.clone();
        Arrays.sort(sorted);
        int middle = sorted.length / 2;
        if (sorted.length % 2 == 1) {
            return sorted[middle];
        }
        return (sorted[middle - 1] + sorted[middle]) / 2.0D;
    }

    /**
     * 一颗待绘制的星星：天穹基准方向 + 渲染元数据。
     */
    static final class Point {

        /** 星星标识（维度 + 星核坐标）。 */
        private final StarKey star;

        /** 是否是引路星：决定颜色、尺寸与闪烁节奏（不影响方位与分层规则）。 */
        private final boolean guiding;

        /** 水平方位单位向量的 X 分量（构建期临时字段，渲染时不再使用）。 */
        private final double directionX;

        /** 水平方位单位向量的 Z 分量（构建期临时字段，渲染时不再使用）。 */
        private final double directionZ;

        /** 到当前星引的水平距离取对数后的值（构建期临时字段，渲染时不再使用）。 */
        private final double logDistance;

        /** 闪烁相位（0~2π），由星星标识散列得到，保证每颗星节奏不同且跨会话稳定。 */
        private final float phase;

        /** 最终的天穹基准方向（世界空间单位向量），渲染只读这个。 */
        private Vector3f baseDirection;

        /**
         * 演出式入场起点：这颗星自己纬线与**东方地平线**的交点。
         *
         * <p>演出式固定以“观察者正北—正南视线”为天穹轴（南北水平轴，等价于赤道观测者：
         * 天极在地平线、天赤道经过正东—天顶—正西）。每颗星沿自己的纬线圈运动，升起点是
         * 它自己纬线与东方地平线的交点——不同星星的升起方位由它所在的“纬度”决定，
         * 不会挤在正东一点。</p>
         */
        private Vector3f eastHorizon;

        /** 演出式入场弧线的转角（弧度，0~π）：从东方交点沿自己的纬线转到基准位置。 */
        private float riseAngle;

        /** 演出式退场弧线的转角（弧度，0~π）：从基准位置沿自己的纬线继续向西转到地平线。 */
        private float setAngle;

        /** 所在层（1~N），由对数距离比例决定（构建期临时字段）。 */
        private int layer;

        /** 最终仰角（度），由“层中心 + 抖动 + 去重叠”共同决定（构建期临时字段）。 */
        private double elevationDeg;

        /**
         * 构造一颗待绘制的星星。
         *
         * @param star        星星标识（维度 + 星核坐标）
         * @param directionX  水平方位单位向量 X 分量
         * @param directionZ  水平方位单位向量 Z 分量
         * @param logDistance 对数距离
         * @param guiding     是否是引路星
         */
        private Point(StarKey star, double directionX, double directionZ, double logDistance,
                      boolean guiding) {
            this.star = star;
            this.directionX = directionX;
            this.directionZ = directionZ;
            this.logDistance = logDistance;
            this.guiding = guiding;
            // 用坐标散列得到固定相位，让每颗星的闪烁节奏互不相同
            int hash = (int) (starHash(star) * 0x9E3779B97F4A7C15L >>> 32);
            this.phase = (hash & 0xFFFF) / 65535.0F * (float) (Math.PI * 2.0D);
        }

        /**
         * 计算演出式升落的东方起点与两条纬线弧的转角。
         *
         * <p>演出式固定以“正北—正南视线”为天穹轴（南北水平轴）。基准方向在这套坐标系里的
         * “纬度” = 它与南北轴的夹角：纬线圈是绕南北轴的圆，与地平线的交点就是星星的升落点。
         * 基准方向的 <b>y ≥ 0</b>（布局仰角至少 0.5°），所以绕轴角度 θ = atan2(y, x) 恒落在
         * <b>0~π</b>：0 = 正东地平线、π = 正西地平线。入场从 θ = 0 转到 θ = θ_base（东升），
         * 退场从 θ = θ_base 继续转到 θ = π（西落）。</p>
         */
        private void prepareHorizon() {
            float z = this.baseDirection.z;
            // 同一纬线上、y = 0 的点：x = ±sqrt(1 - z²)。取 x > 0 的一侧作为东方升起点
            float horizontal = (float) Math.sqrt(Math.max(0.0D, 1.0D - (double) z * z));
            this.eastHorizon = new Vector3f(horizontal, 0.0F, z);
            float theta = (float) Math.atan2(this.baseDirection.y, this.baseDirection.x);
            this.riseAngle = theta;
            this.setAngle = (float) (Math.PI - theta);
        }

        /** 星星标识（维度 + 星核坐标）。 */
        StarKey star() {
            return this.star;
        }

        /** 是否是引路星。 */
        boolean guiding() {
            return this.guiding;
        }

        /** 天穹基准方向（世界空间单位向量）。 */
        Vector3f baseDirection() {
            return this.baseDirection;
        }

        /** 闪烁相位（0~2π）。 */
        float phase() {
            return this.phase;
        }

        /** 演出式入场起点：这颗星自己纬线与东方地平线的交点。 */
        Vector3f eastHorizon() {
            return this.eastHorizon;
        }

        /** 演出式入场弧线的转角（弧度）。 */
        float riseAngle() {
            return this.riseAngle;
        }

        /** 演出式退场弧线的转角（弧度）。 */
        float setAngle() {
            return this.setAngle;
        }
    }
}
