package com.glasstarnight.starwardhearth.bridge;

import com.glasstarnight.starwardhearth.api.FlavorResourceValues;
import com.glasstarnight.starwardhearth.api.StarStatView;
import com.glasstarnight.starwardhearth.flavor.StarStats;

/**
 * 把内部星核面属性 {@link StarStats} 转成公开只读视图。
 */
final class StarStatViews {

    /** 工具类，禁止实例化。 */
    private StarStatViews() {
    }

    /**
     * @param stats 内部星核面属性
     * @return 公开只读视图
     */
    static StarStatView of(StarStats stats) {
        return new StarStatView() {
            /** @return 搜索半径倍率 */
            @Override
            public double searchMultiplier() {
                return stats.searchMultiplier();
            }

            /** @return 是否视为露天 */
            @Override
            public boolean treatAsOutdoors() {
                return stats.treatAsOutdoors();
            }

            /** @return 是否粉碎 */
            @Override
            public boolean shatter() {
                return stats.shatter();
            }

            /** @return 粉碎星尘数量 */
            @Override
            public int shatterDust() {
                return stats.shatterDust();
            }

            /** @return 搜索经验费用 */
            @Override
            public int searchToll() {
                return stats.searchToll();
            }

            /** @return 传送费用视图 */
            @Override
            public Toll toll() {
                StarStats.TollSpec toll = stats.toll();
                return new Toll(toll.hunger(), toll.experience(), toll.items(),
                        toll.effect(), toll.durationTicks());
            }

            /** @return 外部资源合并值 */
            @Override
            public FlavorResourceValues resources() {
                return stats.resources();
            }
        };
    }
}
