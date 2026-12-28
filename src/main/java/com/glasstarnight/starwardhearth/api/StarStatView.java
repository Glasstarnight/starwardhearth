package com.glasstarnight.starwardhearth.api;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 一颗星核的星核面属性只读视图（不参与领域重叠合并）。
 *
 * <p>主模组内部的 {@code flavor.StarStats} 是执行用形状，本接口只承诺这里列出的只读字段；
 * 粒子 / 音效表现等内部表现规格不在此接口内。</p>
 */
public interface StarStatView {

    /** @return 占星仪搜索半径倍率 */
    double searchMultiplier();

    /** @return 传送判定里是否被视为露天（只绕过第一条判据） */
    boolean treatAsOutdoors();

    /** @return 星核被破坏时是否粉碎成星尘 */
    boolean shatter();

    /** @return 粉碎时掉落的星尘数量 */
    int shatterDust();

    /** @return 每次占星仪搜索消耗的经验等级 */
    int searchToll();

    /** @return 传送费用 */
    Toll toll();

    /** @return 附属原语贡献的外部资源合并值（星核面） */
    FlavorResourceValues resources();

    /**
     * 传送费用：饥饿 / 经验 / 物品 / 可选药水效果。
     *
     * @param hunger        饥饿点数
     * @param experience    经验等级
     * @param items         物品 ID → 数量
     * @param effect        传送后施加的药水效果；{@code null} = 无
     * @param durationTicks 效果时长（tick）
     */
    record Toll(int hunger, int experience, Map<ResourceLocation, Integer> items,
                @Nullable ResourceLocation effect, int durationTicks) {

        /**
         * 规范化构造：物品表保序不可变；没有效果时把时长归零，避免自相矛盾的值。
         */
        public Toll {
            items = Collections.unmodifiableMap(new LinkedHashMap<>(items == null ? Map.of() : items));
            // 效果缺失时时长没有意义：统一归零，读取方不必再判一次
            durationTicks = effect == null ? 0 : durationTicks;
        }
    }
}
