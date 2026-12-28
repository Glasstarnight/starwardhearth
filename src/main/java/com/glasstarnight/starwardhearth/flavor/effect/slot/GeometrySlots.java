package com.glasstarnight.starwardhearth.flavor.effect.slot;

/**
 * 几何倍率：领域水平半径与垂直半高。
 *
 * <p>**只有这一个方法**——倍率是星核自己的属性（与坐标无关），由
 * {@code DomainGeometryRules#of} 单独合并，不进 {@code DomainRules}。
 * 单独一个接口的好处是那个累加器改完只剩一个实现，不用为空实现另外 39 个方法。</p>
 */
public interface GeometrySlots {

    /**
     * 乘入领域几何倍率（调用方已按等级乘方）。
     *
     * @param radiusMultiplier   水平半径倍率
     * @param verticalMultiplier 垂直半高倍率
     */
    default void multiplyGeometry(double radiusMultiplier, double verticalMultiplier) {
    }
}
