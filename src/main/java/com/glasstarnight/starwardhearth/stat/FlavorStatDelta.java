package com.glasstarnight.starwardhearth.stat;

/**
 * 把一次风味等级变化换算成原版统计的三类口径：附加 / 升级 / 剥离。
 *
 * <p>独立成纯计算是为了能在不启动 Minecraft 的自测里锁住边界：一次丢整组材料可以把
 * 新风味从 0 直接升到多级，第一级算“附加”，多出来的等级算“升级”；降级按级数算
 * “剥离”。这几条口径若写在事件监听器里，只有进游戏才能验。</p>
 */
public final class FlavorStatDelta {

    /**
     * 单条等级变化换算后的三类计数。
     *
     * @param attached 新增风味次数（0 或 1）
     * @param upgraded 升级级数
     * @param stripped 剥离级数
     */
    public record Counts(int attached, int upgraded, int stripped) {
    }

    /** 工具类，禁止实例化。 */
    private FlavorStatDelta() {
    }

    /**
     * 换算一条变化。
     *
     * @param oldLevel 变化前等级（0 = 原本没有）
     * @param newLevel 变化后等级（0 = 已移除）
     * @return 附加 / 升级 / 剥离的次数
     */
    public static Counts of(int oldLevel, int newLevel) {
        int delta = newLevel - oldLevel;
        if (delta > 0) {
            if (oldLevel == 0) {
                // 第一级是“第一次贴上这种风味”，其余等级才是升级
                return new Counts(1, delta - 1, 0);
            }
            return new Counts(0, delta, 0);
        }
        if (delta < 0) {
            return new Counts(0, 0, -delta);
        }
        return new Counts(0, 0, 0);
    }
}
