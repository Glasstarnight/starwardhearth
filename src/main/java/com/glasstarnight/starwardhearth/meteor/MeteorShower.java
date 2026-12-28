package com.glasstarnight.starwardhearth.meteor;

import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;

/**
 * 流星雨的天象层：按「夜」推导今夜是否有雨、雨窗落在时间窗的哪一段、辐射点在哪个方位。
 *
 * <p><b>为什么无状态</b>：只用 {@code dayTime} 与配置就能算出结果，不存档、不联网、不需要同步
 * 「今晚有雨」——同一夜各维度（各自时间窗起点落在同一游戏日）、各玩家算到的是同一份结果，读档后也一致。客户端若要接表现
 * （例如雨夜粒子），也能直接复用这套纯逻辑。</p>
 *
 * <p><b>「夜」的定义</b>：以该维度流星时间窗的起点为界——夜序号取时间窗起点所在的那一游戏日。
 * 跨午夜窗口（如 22000~1300）过了零点仍算同一夜，雨窗不会被零点劈成两半；同一晚所有维度
 * （时间窗相同或起点同属那一天时）共用同一个夜序号，因此「今晚有没有雨」是同一份天象。</p>
 *
 * <p>本类刻意不读 {@code Config}：参数由调用方传入，纯逻辑可直接进自测。</p>
 */
public final class MeteorShower {

    /** 工具类，禁止实例化。 */
    private MeteorShower() {
    }

    /**
     * 当前时刻在某个维度流星时间窗里的位置。
     *
     * @param nightIndex        这一夜所属的游戏日（时间窗起点所在日）
     * @param offsetTicks       已进入时间窗多少刻
     * @param windowLengthTicks 该维度流星时间窗的总长（刻）
     */
    public record NightClock(long nightIndex, int offsetTicks, int windowLengthTicks) {
    }

    /**
     * 一场流星雨的天象状态：雨窗相对时间窗起点的位置 + 辐射点方位角。
     *
     * @param startOffsetTicks  雨窗起点（相对时间窗起点的刻数）
     * @param durationTicks     雨窗实际时长（刻，已按时间窗长度裁剪）
     * @param radiantAzimuthRad 辐射点方位角（弧度，0~2π）
     */
    public record Shower(int startOffsetTicks, int durationTicks, double radiantAzimuthRad) {

        /**
         * 当前是否在这场的雨窗里。
         *
         * @param offsetTicks 相对时间窗起点的刻数
         * @return 在雨窗内（含起点、不含终点）返回 {@code true}
         */
        public boolean isActiveAt(int offsetTicks) {
            return offsetTicks >= startOffsetTicks && offsetTicks < startOffsetTicks + durationTicks;
        }
    }

    /**
     * 求当前时刻在该维度流星时间窗里的位置；不在窗内返回 {@code null}。
     *
     * <p>起点 ≤ 终点按普通区间处理；起点 &gt; 终点按跨午夜处理，过零点后仍归到
     * 「起点所在的那一夜」，这样雨窗的种子在整夜里稳定。</p>
     *
     * @param dayTime     世界总时间（{@code level.getDayTime()}）
     * @param windowStart 时间窗起点（当天第几 tick）
     * @param windowEnd   时间窗终点（不含；可为 24000）
     * @return 时间窗位置；不在窗内返回 {@code null}
     */
    @Nullable
    public static NightClock nightClock(long dayTime, int windowStart, int windowEnd) {
        int timeOfDay = (int) Math.floorMod(dayTime, 24000L);
        int offset;
        int length;
        if (windowStart <= windowEnd) {
            if (timeOfDay < windowStart || timeOfDay >= windowEnd) {
                return null;
            }
            offset = timeOfDay - windowStart;
            length = windowEnd - windowStart;
        } else {
            boolean inWindow = timeOfDay >= windowStart || timeOfDay < windowEnd;
            if (!inWindow) {
                return null;
            }
            boolean beforeMidnight = timeOfDay >= windowStart;
            offset = beforeMidnight ? timeOfDay - windowStart : (24000 - windowStart) + timeOfDay;
            length = (24000 - windowStart) + windowEnd;
        }
        if (length <= 0) {
            return null;
        }
        // 用「当前刻 - 已进入窗口的刻数」回推起点所在日：跨午夜时这一夜仍归到起点那一天
        long nightIndex = Math.floorDiv(dayTime - offset, 24000L);
        return new NightClock(nightIndex, offset, length);
    }

    /**
     * 推导某一夜的流星雨（每夜最多一场）。
     *
     * <p>种子只用夜序号：同一夜重复调用结果一致，不依赖调用顺序或存档。雨窗起点在时间窗
     * 内随机；若配置的雨窗比时间窗还长，裁成整个时间窗（雨不越出允许的触发时间）。</p>
     *
     * @param nightIndex          夜序号（见 {@link #nightClock}）
     * @param windowLengthTicks   时间窗总长（刻）
     * @param durationTicks       配置的雨窗时长（刻）
     * @param chancePerDayPercent 每夜触发概率（百分比，0~100）
     * @return 今夜的一场雨；今夜无雨返回 {@code null}
     */
    @Nullable
    public static Shower showerFor(long nightIndex, int windowLengthTicks, int durationTicks,
                                   double chancePerDayPercent) {
        if (windowLengthTicks <= 0 || durationTicks <= 0 || chancePerDayPercent <= 0.0D) {
            return null;
        }
        int effectiveDuration = Math.min(durationTicks, windowLengthTicks);
        RandomSource random = RandomSource.create(mixSeed(nightIndex));
        // 先掷「今夜有没有雨」：这一掷只看夜序号（时间窗起点所在日），玩家多少不影响结果
        if (random.nextDouble() * 100.0D >= chancePerDayPercent) {
            return null;
        }
        // 雨窗起点在时间窗里随机；时间窗不比雨窗长时只能从头铺满
        int latestStart = windowLengthTicks - effectiveDuration;
        int startOffset = latestStart <= 0 ? 0 : random.nextInt(latestStart + 1);
        double azimuth = random.nextDouble() * Math.PI * 2.0D;
        return new Shower(startOffset, effectiveDuration, azimuth);
    }

    /**
     * 把连续的夜序号打散成种子：LegacyRandomSource 对相邻小整数种子的首个随机数几乎相同，
     * 直接拿去掷「有没有雨」会让前几十夜的结论趋同；过一遍 SplitMix64 才够散。
     *
     * @param nightIndex 夜序号
     * @return 打散后的种子
     */
    private static long mixSeed(long nightIndex) {
        long z = nightIndex + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
