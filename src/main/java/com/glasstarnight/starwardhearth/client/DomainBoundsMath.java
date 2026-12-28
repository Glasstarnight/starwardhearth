package com.glasstarnight.starwardhearth.client;

/**
 * 星引领域边界提示的纯计算（从 {@link ClientDomainBounds} 与 {@link DomainEdgeParticles} 拆出）。
 *
 * <p>只收「玩家到领域边界还有多远、提示强度与阈值、竖直形态占比、飞行权重过渡、粒子数、
 * 风味颜色换算」这些不碰客户端世界 / 粒子的判定；真正的缓存与粒子生成仍在两个客户端类里。
 * 这些数写错不会编译报错，只会让边界星尘永远不亮、位置漂移或颜色发黑，因此抽出来供纯逻辑断言锁定。</p>
 */
public final class DomainBoundsMath {

    /** 提示阈值的最小格数：缩域风味把半径压到很小的时候也不会一进领域就全亮。 */
    public static final double MIN_THRESHOLD = 6.0D;

    /** 提示阈值的最大格数：原版粒子默认只渲染 16 格内，夹到 14 留余量。 */
    public static final double MAX_THRESHOLD = 14.0D;

    /** 阈值占几何（半径与垂直半高中较小者）的比例。 */
    public static final double THRESHOLD_RATIO = 0.25D;

    /** 满强度时每 tick 的边界弧粒子数（非飞行形态）。 */
    public static final int BASE_COUNT = 4;

    /** 满强度时每 tick 的飞行尘埃数（飞行形态）。 */
    public static final int FLY_COUNT = 6;

    /** 单 tick 生成上限：再近也不该糊成一片。 */
    public static final int MAX_COUNT = 10;

    /** 每 tick 向飞行形态靠拢的权重步长（0.08 ≈ 0.6 秒完成过渡）。 */
    public static final double FADE_PER_TICK = 0.08D;

    /** 水平距离小于这个值视为玩家正好在星核正上方，方向退化。 */
    private static final double DEGENERATE_HORIZONTAL = 1.0E-4D;

    /** 工具类，禁止实例化。 */
    private DomainBoundsMath() {
    }

    /**
     * 玩家相对柱状领域的两个方向余量。
     *
     * @param horizontal 水平余量（半径 − 到星核方块中心的水平距离）
     * @param vertical   竖直余量（垂直半高 − |玩家 Y − 星核 Y|）
     * @param remaining  两方向中更紧的余量（&gt; 0 表示还在领域里）
     */
    public record Measure(double horizontal, double vertical, double remaining) {
    }

    /**
     * 水平外法线方向（从星核指向玩家）。
     *
     * @param x 单位向量 X
     * @param z 单位向量 Z
     */
    public record Outward(double x, double z) {
    }

    /**
     * 0~1 的风味颜色分量。
     *
     * @param r 红
     * @param g 绿
     * @param b 蓝
     */
    public record Rgb(float r, float g, float b) {
    }

    /**
     * 计算玩家相对柱状领域的余量（几何中心取星核方块中心；dy 取玩家脚 Y 与星核 Y 的差）。
     *
     * @param px           玩家 X
     * @param py           玩家 Y
     * @param pz           玩家 Z
     * @param centerX      星核方块 X
     * @param centerY      星核方块 Y
     * @param centerZ      星核方块 Z
     * @param radius       水平半径（格）
     * @param verticalHalf 垂直半高（格）
     * @return 两方向余量与更紧的余量
     */
    public static Measure measure(double px, double py, double pz,
                                  int centerX, int centerY, int centerZ,
                                  int radius, int verticalHalf) {
        double dx = px - (centerX + 0.5D);
        double dz = pz - (centerZ + 0.5D);
        double dy = py - centerY;
        double horizontal = radius - Math.sqrt(dx * dx + dz * dz);
        double vertical = verticalHalf - Math.abs(dy);
        return new Measure(horizontal, vertical, Math.min(horizontal, vertical));
    }

    /**
     * 计算从星核指向玩家的水平单位向量；玩家在星核正上方时退化，返回 (1, 0)。
     *
     * @param dx 玩家 X − 星核方块中心 X
     * @param dz 玩家 Z − 星核方块中心 Z
     * @return 水平单位向量
     */
    public static Outward outward(double dx, double dz) {
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        if (horizontal < DEGENERATE_HORIZONTAL) {
            // 玩家正好在星核正上方：随便给一个方向，粒子撒在圆周上也不会打结
            return new Outward(1.0D, 0.0D);
        }
        return new Outward(dx / horizontal, dz / horizontal);
    }

    /**
     * 计算提示阈值：按几何缩放的余量，夹在 6~14 格之间。
     *
     * @param radius       水平半径（格）
     * @param verticalHalf 垂直半高（格）
     * @return 阈值（格）
     */
    public static double threshold(int radius, int verticalHalf) {
        double scaled = Math.min(radius, verticalHalf) * THRESHOLD_RATIO;
        return Math.max(MIN_THRESHOLD, Math.min(MAX_THRESHOLD, scaled));
    }

    /**
     * 把“离边界还剩多少格”换算成提示强度（0~1，已做平滑；离边界越近越亮）。
     *
     * @param remaining 到最近边界的余量（格；&gt; 0 表示还在领域里）
     * @param threshold 提示阈值（格）
     * @return 平滑后的强度
     */
    public static double progress(double remaining, double threshold) {
        return smoothstep(1.0D - remaining / threshold);
    }

    /**
     * 把 0~1 的线性值做平滑（smoothstep），让星尘密度是渐变的而不是“到点突然出现”。
     *
     * @param raw 原始比例（可以是负数 = 还远）
     * @return 0~1 的平滑值
     */
    public static double smoothstep(double raw) {
        double t = Math.max(0.0D, Math.min(1.0D, raw));
        return t * t * (3.0D - 2.0D * t);
    }

    /**
     * 计算“竖直形态”的占比（0~1）。
     *
     * <p>两个方向都在提示范围内时按“谁更近”连续分配占比（余量越小占比越高）；只有一边近时
     * 仍然是 0 或 1，保持干净切换。</p>
     *
     * @param horizontal 水平余量（格）
     * @param vertical   竖直余量（格）
     * @param threshold  提示阈值（格）
     * @return 竖直形态的占比
     */
    public static double verticalShare(double horizontal, double vertical, double threshold) {
        if (horizontal <= threshold && vertical <= threshold) {
            // 两个方向都在提示范围：越近的一侧占比越高。0.001 防止除零，也不会把占比推到 1
            double h = Math.max(0.001D, horizontal);
            double v = Math.max(0.001D, vertical);
            return h / (h + v);
        }
        return vertical < horizontal ? 1.0D : 0.0D;
    }

    /**
     * 把飞行权重向目标值（0 或 1）推进一 tick（每 tick 0.08，约 0.6 秒完成过渡）。
     *
     * @param current 当前权重
     * @param target  目标权重
     * @return 推进后的权重
     */
    public static double flyingWeightStep(double current, double target) {
        if (current < target) {
            return Math.min(target, current + FADE_PER_TICK);
        }
        if (current > target) {
            return Math.max(target, current - FADE_PER_TICK);
        }
        return current;
    }

    /**
     * 计算本 tick 生成的边界星尘数量：按进度缩放密度，夹在 1~10 粒。
     *
     * @param progress     提示强度（0~1）
     * @param flyingWeight 飞行形态权重（&gt; 0.5 用飞行密度）
     * @return 粒子数（至少 1）
     */
    public static int particleCount(double progress, double flyingWeight) {
        int density = flyingWeight > 0.5D ? FLY_COUNT : BASE_COUNT;
        return Math.min(MAX_COUNT, Math.max(1, (int) Math.round(density * progress)));
    }

    /**
     * 把 0xRRGGBB 风味颜色换算成 0~1 的 RGB 分量（alpha 位忽略）。
     *
     * @param color 0xRRGGBB
     * @return 三分量
     */
    public static Rgb rgbOf(int color) {
        float r = ((color >> 16) & 0xFF) / 255.0F;
        float g = ((color >> 8) & 0xFF) / 255.0F;
        float b = (color & 0xFF) / 255.0F;
        return new Rgb(r, g, b);
    }
}
