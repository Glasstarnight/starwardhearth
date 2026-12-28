package com.glasstarnight.starwardhearth.flavor;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorEffect;
import com.glasstarnight.starwardhearth.api.FlavorFace;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorMerger;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/**
 * 风味合并结果的**「几何倍率」**：这台星核的领域要乘多大。
 *
 * <p><b>为什么它不放在 {@link DomainRules} 里</b>：几何倍率是**星核自己的属性**——它只回答
 * “这台星核的领域该多大”，与玩家站在哪个坐标无关。把它塞进位置面容器会带来一个无法自洽的
 * 语义：领域重叠时 {@link DomainRules#combine} 该不该把两个倍率相乘？答案是没有意义——
 * 半径一律由 {@link com.glasstarnight.starwardhearth.domain.DomainGeometry#of(int, Map)} 从
 * **单颗星核**算。那种「合并不存在的语义」正是当初把 {@link StarStats} 拆出去时要消灭的东西，
 * 只是上一次漏在了位置面里。现在倍率有自己的合并入口，{@code combine} 里不会再出现它。</p>
 *
 * <p><b>为什么不是直接遍历 effect 找 {@code DomainGeometryEffect}</b>：原语统一通过
 * {@link FlavorMerger} 槽位写入，这个类只是又一个“面”的累加器；用 {@code instanceof} 识别
 * 具体效果类会把「加原语」的扩展点重新焊死。代价是要实现接口里的空槽位——与
 * {@link DomainRules} / {@link StarStats} 的累加器完全同一套写法。</p>
 *
 * <p>倍率夹取放在构造器里，与 {@link FlavorLimits#clampMultiplier(double)} 同源；
 * 等级放大仍是乘性（N 级 = 原倍率^N），由 {@code DomainGeometryEffect#merge} 乘方后写进来。</p>
 *
 * @param radiusMultiplier   水平半径倍率
 * @param verticalMultiplier 垂直半高倍率
 */
public record DomainGeometryRules(double radiusMultiplier, double verticalMultiplier) {

    /** 没有风味时的空倍率（两个方向都不变）。 */
    public static final DomainGeometryRules NONE = new DomainGeometryRules(1.0D, 1.0D);

    /**
     * 规范化构造：把倍率夹到公共区间，避免数据包写出把索引撑爆的数字。
     *
     * @param radiusMultiplier   水平半径倍率
     * @param verticalMultiplier 垂直半高倍率
     */
    public DomainGeometryRules {
        radiusMultiplier = FlavorLimits.clampMultiplier(radiusMultiplier);
        verticalMultiplier = FlavorLimits.clampMultiplier(verticalMultiplier);
    }

    /**
     * 从“风味 ID → 等级”的映射合并几何倍率。
     *
     * <p>口径与另外两面一致：{@code flavor.enabled} 关闭时返回 {@link #NONE}；数据包已删除的
     * 风味静默跳过；等级夹到该风味的 {@code max_level}。</p>
     *
     * @param applied 星核身上挂着的风味
     * @return 合并后的倍率；总开关关闭或没有风味时返回 {@link #NONE}
     */
    public static DomainGeometryRules of(Map<ResourceLocation, Integer> applied) {
        if (!Config.flavorEnabled) {
            return NONE;
        }
        if (applied.isEmpty()) {
            return NONE;
        }
        Accumulator accumulator = new Accumulator();
        for (Map.Entry<ResourceLocation, Integer> entry : applied.entrySet()) {
            FlavorType flavor = FlavorRegistry.byId(entry.getKey());
            if (flavor == null) {
                continue;
            }
            int level = Math.max(1, Math.min(flavor.maxLevel(), entry.getValue()));
            for (FlavorEffect effect : flavor.effects()) {
                // 几何原语属于位置面；其它面的原语调到的槽位在本累加器里是空实现
                if (effect.face() != FlavorFace.DOMAIN) {
                    continue;
                }
                effect.merge(level, accumulator);
            }
        }
        return accumulator.build();
    }

    /**
     * 几何倍率的累加器：只收 {@link com.glasstarnight.starwardhearth.flavor.effect.slot.GeometrySlots#multiplyGeometry}。
     *
     * <p>其余三组槽位不在这里实现——{@code FlavorMerger} 那边全是 {@code default} 空实现，
     * 空实现不再需要在每个累加器里各写一遍（2026-12-12 收口）。</p>
     *
     * <p>各风味的倍率按等级乘方后相乘，最后在 {@link DomainGeometryRules} 构造器里夹取。</p>
     */
    private static final class Accumulator implements FlavorMerger {

        /** 水平半径倍率。 */
        private double radiusMultiplier = 1.0D;

        /** 垂直半高倍率。 */
        private double verticalMultiplier = 1.0D;

        /** 位置面槽位：乘入几何倍率（调用方已按等级乘方）。 */
        @Override
        public void multiplyGeometry(double radiusMultiplier, double verticalMultiplier) {
            this.radiusMultiplier *= radiusMultiplier;
            this.verticalMultiplier *= verticalMultiplier;
        }

        /**
         * 产出不可变的倍率快照。
         *
         * @return 合并结果
         */
        private DomainGeometryRules build() {
            return new DomainGeometryRules(this.radiusMultiplier, this.verticalMultiplier);
        }
    }
}
