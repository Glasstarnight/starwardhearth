import com.glasstarnight.starwardhearth.client.DomainBoundsMath;
import com.glasstarnight.starwardhearth.client.DomainBoundsMath.Measure;
import com.glasstarnight.starwardhearth.client.DomainBoundsMath.Outward;
import com.glasstarnight.starwardhearth.client.DomainBoundsMath.Rgb;

/**
 * 星引领域边界提示纯计算（{@link DomainBoundsMath}）的断言。
 *
 * <p>这些公式原先内联在 {@code ClientDomainBounds} / {@code DomainEdgeParticles} 里：余量、
 * 阈值、平滑强度、竖直形态占比、飞行权重过渡、粒子数与颜色换算。写错不会编译报错，
 * 只会让边界星尘永远不亮、某一侧不出现或颜色发黑，因此抽出来在裸 JVM 里锁定。</p>
 */
final class DomainBoundsMathCheck {

    private static final double EPS = 1.0E-9D;

    private DomainBoundsMathCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        threshold();
        measure();
        outward();
        smoothstepAndProgress();
        verticalShare();
        flyingWeightStep();
        particleCount();
        rgb();
    }

    private static void approx(String name, double actual, double expected) {
        Check.isTrue(name + "（实际 " + actual + "，期望 " + expected + "）",
                Math.abs(actual - expected) < EPS);
    }

    private static void threshold() {
        Check.eq("阈值：小几何（10 格）夹到下限 6", DomainBoundsMath.threshold(10, 10), 6.0D);
        Check.eq("阈值：默认 2 级（48 半径 / 75 半高）取 12", DomainBoundsMath.threshold(48, 75), 12.0D);
        Check.eq("阈值：3 级（96 半径 / 75 半高）夹到上限 14", DomainBoundsMath.threshold(96, 75), 14.0D);
        Check.eq("阈值：24 格半径刚好到下限 6", DomainBoundsMath.threshold(24, 75), 6.0D);
        Check.eq("阈值：56 格半径刚好到上限 14", DomainBoundsMath.threshold(56, 75), 14.0D);
        Check.eq("阈值：55 格半径未到上限 13.75", DomainBoundsMath.threshold(55, 75), 13.75D);
        Check.eq("阈值：半径为 0 时仍返回下限 6", DomainBoundsMath.threshold(0, 75), 6.0D);
        Check.eq("阈值：取半径与半高的较小者（半高 60 → 15 夹到 14）",
                DomainBoundsMath.threshold(200, 60), 14.0D);
        Check.eq("阈值：取半径与半高的较小者（半高 20 → 5 夹到 6）",
                DomainBoundsMath.threshold(200, 20), 6.0D);
    }

    private static void measure() {
        // 中心 (10,20,30)，半径 48，垂直半高 75；方块中心在 (10.5, 20, 30.5)
        Measure center = DomainBoundsMath.measure(10.5D, 20.0D, 30.5D, 10, 20, 30, 48, 75);
        Check.eq("正中心水平余量 = 半径", center.horizontal(), 48.0D);
        Check.eq("正中心竖直余量 = 半高", center.vertical(), 75.0D);
        Check.eq("正中心更紧余量 = 48", center.remaining(), 48.0D);

        Measure horizontal10 = DomainBoundsMath.measure(16.5D, 20.0D, 38.5D, 10, 20, 30, 48, 75);
        Check.eq("水平距 10 格：余量 38", horizontal10.horizontal(), 38.0D);
        Check.eq("水平距 10 格：竖直余量仍 75", horizontal10.vertical(), 75.0D);
        Check.eq("水平距 10 格：更紧余量 38", horizontal10.remaining(), 38.0D);

        Measure up20 = DomainBoundsMath.measure(10.5D, 40.0D, 30.5D, 10, 20, 30, 48, 75);
        Check.eq("上方 20 格：水平余量仍 48", up20.horizontal(), 48.0D);
        Check.eq("上方 20 格：竖直余量 55", up20.vertical(), 55.0D);
        Check.eq("上方 20 格：更紧余量 48", up20.remaining(), 48.0D);

        Measure up70 = DomainBoundsMath.measure(10.5D, 90.0D, 30.5D, 10, 20, 30, 48, 75);
        Check.eq("上方 70 格：竖直余量 5 成为更紧", up70.remaining(), 5.0D);

        Measure outsideH = DomainBoundsMath.measure(60.5D, 20.0D, 30.5D, 10, 20, 30, 48, 75);
        Check.eq("水平出界 2 格：水平余量 -2", outsideH.horizontal(), -2.0D);
        Check.eq("水平出界 2 格：更紧余量 -2", outsideH.remaining(), -2.0D);

        Measure below = DomainBoundsMath.measure(10.5D, -60.0D, 30.5D, 10, 20, 30, 48, 75);
        Check.eq("下方 80 格：竖直余量 -5", below.vertical(), -5.0D);
        Check.eq("下方 80 格：更紧余量 -5", below.remaining(), -5.0D);

        Measure corner = DomainBoundsMath.measure(40.5D, 90.0D, 70.5D, 10, 20, 30, 48, 75);
        Check.eq("棱角外（水平距 50 / 上 70）：水平余量 -2", corner.horizontal(), -2.0D);
        Check.eq("棱角外（水平距 50 / 上 70）：竖直余量 5", corner.vertical(), 5.0D);
        Check.eq("棱角外（水平距 50 / 上 70）：更紧余量 -2", corner.remaining(), -2.0D);

        Measure boundaryH = DomainBoundsMath.measure(58.5D, 20.0D, 30.5D, 10, 20, 30, 48, 75);
        Check.eq("水平刚好在边界上：余量 0", boundaryH.remaining(), 0.0D);

        Measure boundaryV = DomainBoundsMath.measure(10.5D, 95.0D, 30.5D, 10, 20, 30, 48, 75);
        Check.eq("竖直刚好在边界上：余量 0", boundaryV.remaining(), 0.0D);

        Measure inside = DomainBoundsMath.measure(50.5D, 20.0D, 30.5D, 10, 20, 30, 48, 75);
        Check.eq("水平距 40 格：余量 8", inside.remaining(), 8.0D);
    }

    private static void outward() {
        Outward diagonal = DomainBoundsMath.outward(3.0D, 4.0D);
        approx("方向 (3,4) 的 X", diagonal.x(), 0.6D);
        approx("方向 (3,4) 的 Z", diagonal.z(), 0.8D);
        Outward negative = DomainBoundsMath.outward(-3.0D, 4.0D);
        approx("方向 (-3,4) 的 X", negative.x(), -0.6D);
        approx("方向 (-3,4) 的 Z", negative.z(), 0.8D);
        Outward zero = DomainBoundsMath.outward(0.0D, 0.0D);
        Check.eq("正上方退化：X 取 1", zero.x(), 1.0D);
        Check.eq("正上方退化：Z 取 0", zero.z(), 0.0D);
        Outward tiny = DomainBoundsMath.outward(1.0E-5D, 0.0D);
        Check.eq("水平极短视为退化：X 取 1", tiny.x(), 1.0D);
        Check.eq("水平极短视为退化：Z 取 0", tiny.z(), 0.0D);
        Outward xAxis = DomainBoundsMath.outward(5.0D, 0.0D);
        Check.eq("水平正 X 轴方向", xAxis.x(), 1.0D);
        Check.eq("水平正 X 轴 Z=0", xAxis.z(), 0.0D);
        Outward zAxis = DomainBoundsMath.outward(0.0D, -2.0D);
        Check.eq("水平负 Z 轴 X=0", zAxis.x(), 0.0D);
        Check.eq("水平负 Z 轴 Z=-1", zAxis.z(), -1.0D);
    }

    private static void smoothstepAndProgress() {
        Check.eq("smoothstep(-1) 夹到 0", DomainBoundsMath.smoothstep(-1.0D), 0.0D);
        Check.eq("smoothstep(0) = 0", DomainBoundsMath.smoothstep(0.0D), 0.0D);
        Check.eq("smoothstep(0.25) = 0.15625", DomainBoundsMath.smoothstep(0.25D), 0.15625D);
        Check.eq("smoothstep(0.5) = 0.5", DomainBoundsMath.smoothstep(0.5D), 0.5D);
        Check.eq("smoothstep(0.75) = 0.84375", DomainBoundsMath.smoothstep(0.75D), 0.84375D);
        Check.eq("smoothstep(1) = 1", DomainBoundsMath.smoothstep(1.0D), 1.0D);
        Check.eq("smoothstep(2) 夹到 1", DomainBoundsMath.smoothstep(2.0D), 1.0D);

        Check.eq("progress：余量=阈值 时为 0", DomainBoundsMath.progress(12.0D, 12.0D), 0.0D);
        Check.eq("progress：余量=0（贴边）时为 1", DomainBoundsMath.progress(0.0D, 12.0D), 1.0D);
        Check.eq("progress：余量=半阈值 时为 0.5", DomainBoundsMath.progress(6.0D, 12.0D), 0.5D);
        Check.eq("progress：余量=四分之一阈值 时为 0.84375", DomainBoundsMath.progress(3.0D, 12.0D), 0.84375D);
        Check.eq("progress：余量超阈值时为 0", DomainBoundsMath.progress(13.0D, 12.0D), 0.0D);
        Check.eq("progress：负余量仍夹到 1（调用方先过滤）",
                DomainBoundsMath.progress(-5.0D, 12.0D), 1.0D);
    }

    private static void verticalShare() {
        Check.eq("两侧都在阈值内：水平更紧时竖直占比 0.75",
                DomainBoundsMath.verticalShare(3.0D, 1.0D, 12.0D), 0.75D);
        Check.eq("两侧都在阈值内：竖直更紧时竖直占比 0.25",
                DomainBoundsMath.verticalShare(1.0D, 3.0D, 12.0D), 0.25D);
        Check.eq("两侧都在阈值内且相等：各占一半",
                DomainBoundsMath.verticalShare(4.0D, 4.0D, 12.0D), 0.5D);
        Check.eq("两侧都贴阈值边界（含等号）：连续分配 0.5",
                DomainBoundsMath.verticalShare(12.0D, 12.0D, 12.0D), 0.5D);
        approx("两侧都在阈值内：10 / (10+2)",
                DomainBoundsMath.verticalShare(10.0D, 2.0D, 12.0D), 10.0D / 12.0D);
        Check.eq("两侧都为 0：防除零后各半",
                DomainBoundsMath.verticalShare(0.0D, 0.0D, 12.0D), 0.5D);
        approx("水平余量 0 / 竖直 4：0.001/(0.001+4)",
                DomainBoundsMath.verticalShare(0.0D, 4.0D, 12.0D), 0.001D / 4.001D);
        Check.eq("只有竖直在阈值内：全竖直 1", DomainBoundsMath.verticalShare(20.0D, 5.0D, 12.0D), 1.0D);
        Check.eq("只有水平在阈值内：全水平 0", DomainBoundsMath.verticalShare(5.0D, 20.0D, 12.0D), 0.0D);
        Check.eq("两侧都超阈值：返回 0（不提示）",
                DomainBoundsMath.verticalShare(20.0D, 20.0D, 12.0D), 0.0D);
        Check.eq("竖直刚超阈值（13）且水平 2：返回 0",
                DomainBoundsMath.verticalShare(2.0D, 13.0D, 12.0D), 0.0D);
        Check.eq("竖直在边界内且更紧（2）水平 13：返回 1",
                DomainBoundsMath.verticalShare(13.0D, 2.0D, 12.0D), 1.0D);
    }

    private static void flyingWeightStep() {
        approx("飞行权重 0 → 1 推进一步", DomainBoundsMath.flyingWeightStep(0.0D, 1.0D), 0.08D);
        approx("飞行权重 0.08 → 1 推进一步", DomainBoundsMath.flyingWeightStep(0.08D, 1.0D), 0.16D);
        Check.eq("飞行权重接近 1 时不越过目标", DomainBoundsMath.flyingWeightStep(0.95D, 1.0D), 1.0D);
        approx("飞行权重 1 → 0 收一步", DomainBoundsMath.flyingWeightStep(1.0D, 0.0D), 0.92D);
        approx("飞行权重 0.92 → 0 再收一步", DomainBoundsMath.flyingWeightStep(0.92D, 0.0D), 0.84D);
        Check.eq("飞行权重接近 0 时不越过目标", DomainBoundsMath.flyingWeightStep(0.05D, 0.0D), 0.0D);
        Check.eq("飞行权重已在目标上：不变", DomainBoundsMath.flyingWeightStep(0.5D, 0.5D), 0.5D);
        Check.eq("飞行权重过渡到非整步目标：夹到目标",
                DomainBoundsMath.flyingWeightStep(0.10D, 0.12D), 0.12D);
        Check.eq("飞行权重 0.1 → 0.1 不变", DomainBoundsMath.flyingWeightStep(0.1D, 0.1D), 0.1D);
        approx("飞行权重 0.5 → 1 推进一步", DomainBoundsMath.flyingWeightStep(0.5D, 1.0D), 0.58D);
    }

    private static void particleCount() {
        Check.eq("粒子数：进度 0 也至少 1", DomainBoundsMath.particleCount(0.0D, 0.0D), 1);
        Check.eq("粒子数：非飞行满强度 = 4", DomainBoundsMath.particleCount(1.0D, 0.0D), 4);
        Check.eq("粒子数：非飞行半强度 = 2", DomainBoundsMath.particleCount(0.5D, 0.0D), 2);
        Check.eq("粒子数：非飞行 0.3 强度四舍五入 = 1", DomainBoundsMath.particleCount(0.3D, 0.0D), 1);
        Check.eq("粒子数：非飞行 0.4 强度四舍五入 = 2", DomainBoundsMath.particleCount(0.4D, 0.0D), 2);
        Check.eq("粒子数：飞行权重恰好 0.5 仍用非飞行密度",
                DomainBoundsMath.particleCount(0.5D, 0.5D), 2);
        Check.eq("粒子数：飞行权重 0.51 用飞行密度（半强度 = 3）",
                DomainBoundsMath.particleCount(0.5D, 0.51D), 3);
        Check.eq("粒子数：飞行满强度 = 6", DomainBoundsMath.particleCount(1.0D, 1.0D), 6);
        Check.eq("粒子数：飞行 0.2 强度四舍五入 = 1", DomainBoundsMath.particleCount(0.2D, 1.0D), 1);
        Check.eq("粒子数：飞行 0.3 强度四舍五入 = 2", DomainBoundsMath.particleCount(0.3D, 1.0D), 2);
        Check.eq("粒子数：飞行 0.1 强度仍至少 1", DomainBoundsMath.particleCount(0.1D, 0.0D), 1);
        Check.eq("粒子数：上限 10（进度 2 × 飞行密度 6）",
                DomainBoundsMath.particleCount(2.0D, 1.0D), 10);
        Check.eq("粒子数：进度溢出仍夹到上限 10",
                DomainBoundsMath.particleCount(5.0D, 1.0D), 10);
        Check.eq("粒子数：负进度夹到下限 1",
                DomainBoundsMath.particleCount(-1.0D, 1.0D), 1);
        Check.eq("粒子数：飞行半强度 = 3", DomainBoundsMath.particleCount(0.5D, 1.0D), 3);
    }

    private static void rgb() {
        Rgb c = DomainBoundsMath.rgbOf(0x112233);
        Check.eq("颜色 0x112233 的 R", c.r(), 17.0F / 255.0F);
        Check.eq("颜色 0x112233 的 G", c.g(), 34.0F / 255.0F);
        Check.eq("颜色 0x112233 的 B", c.b(), 51.0F / 255.0F);
        Rgb white = DomainBoundsMath.rgbOf(0xFFFFFF);
        Check.eq("颜色 0xFFFFFF 的 R", white.r(), 1.0F);
        Check.eq("颜色 0xFFFFFF 的 G", white.g(), 1.0F);
        Check.eq("颜色 0xFFFFFF 的 B", white.b(), 1.0F);
        Rgb black = DomainBoundsMath.rgbOf(0x000000);
        Check.eq("颜色 0x000000 的 R", black.r(), 0.0F);
        Check.eq("颜色 0x000000 的 G", black.g(), 0.0F);
        Check.eq("颜色 0x000000 的 B", black.b(), 0.0F);
        Rgb orange = DomainBoundsMath.rgbOf(0xFF8000);
        Check.eq("颜色 0xFF8000 的 R 为 1", orange.r(), 1.0F);
        Check.eq("颜色 0xFF8000 的 G", orange.g(), 128.0F / 255.0F);
        Check.eq("颜色 0xFF8000 的 B 为 0", orange.b(), 0.0F);
        Rgb withAlpha = DomainBoundsMath.rgbOf(0xFF112233);
        Check.eq("alpha 位被忽略：R", withAlpha.r(), 17.0F / 255.0F);
        Check.eq("alpha 位被忽略：G", withAlpha.g(), 34.0F / 255.0F);
        Check.eq("alpha 位被忽略：B", withAlpha.b(), 51.0F / 255.0F);
    }
}
