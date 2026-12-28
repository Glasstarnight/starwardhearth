import com.glasstarnight.starwardhearth.meteor.MeteorFlight;

/**
 * 流星飞行寿命的纯逻辑断言：按实际路径算出最晚存活刻数，覆盖配置允许的长路径。
 */
final class MeteorFlightCheck {

    private MeteorFlightCheck() {
    }

    static void run() {
        Check.eq("短路径沿用 600 刻兜底", MeteorFlight.lifeTicksFor(119.0D), 600);
        Check.eq("路径耗时按 0.9 格每 tick 向上取整并留余量",
                MeteorFlight.lifeTicksFor(618.0D), 747);
        Check.isTrue("配置允许的最长路径不超过客户端缺省寿命",
                MeteorFlight.lifeTicksFor(1837.0D) <= MeteorFlight.DEFAULT_MAX_LIFE_TICKS);
        Check.eq("非法路径退回兜底", MeteorFlight.lifeTicksFor(0.0D), 600);
        Check.eq("NaN 路径退回兜底", MeteorFlight.lifeTicksFor(Double.NaN), 600);
    }
}
