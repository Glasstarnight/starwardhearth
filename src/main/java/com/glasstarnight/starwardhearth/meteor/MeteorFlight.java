package com.glasstarnight.starwardhearth.meteor;

/**
 * 流星飞行参数的纯计算（不碰世界、配置与客户端）。
 *
 * <p>速度与兜底寿命原先分散在触发器与实体里：实体固定 30 秒自毁，而配置允许
 * 160 格生成高度 + 75° 下落角（实际路径约 618 格，约 687 tick），流星会飞到一半
 * 凭空消失。这里把「按实际路径算寿命」独立出来，方便纯逻辑断言；服务端生成时按
 * 起点到落点的距离算，客户端与旧存档用 {@link #DEFAULT_MAX_LIFE_TICKS} 兜底。</p>
 */
public final class MeteorFlight {

    /** 流星下落速度（格 / tick）：0.9 ≈ 每秒 18 格。 */
    public static final double FALL_SPEED = 0.9D;

    /** 最短存活时间（tick）：保留原先 30 秒的兜底，正常路径至少留这么多。 */
    public static final int MIN_LIFE_TICKS = 600;

    /** 实际飞行时间之外的余量（tick）：留给慢 tick、网络延迟与判定误差。 */
    public static final int LIFE_MARGIN_TICKS = 60;

    /**
     * 客户端与旧存档的缺省存活上限（tick）：2400 刻（两分钟）。
     *
     * <p>当前配置允许的最长路径：生成高度 160、流星雨辐射点最偏 85°，
     * 斜距约 1837 格，0.9 格 / tick 约 2041 tick；留出余量后 2400 仍够。
     * 客户端拿不到服务端按落点算出的寿命，因此默认值必须覆盖全部合法配置，
     * 否则客户端会在服务端之前把流星提前删掉。</p>
     */
    public static final int DEFAULT_MAX_LIFE_TICKS = 2400;

    /** 工具类，禁止实例化。 */
    private MeteorFlight() {
    }

    /**
     * 按起点到落点的路径长度算最晚存活刻数（至少 {@link #MIN_LIFE_TICKS}）。
     *
     * @param pathDistance 路径长度（格）
     * @return 最晚存活刻数
     */
    public static int lifeTicksFor(double pathDistance) {
        if (!(pathDistance > 0.0D)) {
            return MIN_LIFE_TICKS;
        }
        long ticks = (long) Math.ceil(pathDistance / FALL_SPEED) + LIFE_MARGIN_TICKS;
        if (ticks < MIN_LIFE_TICKS) {
            return MIN_LIFE_TICKS;
        }
        return ticks > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) ticks;
    }
}
