package com.glasstarnight.starwardhearth.api;

/**
 * 一个领域的几何倍率只读视图（由风味原语 {@code domain_geometry} 合并得出）。
 *
 * <p>为什么单独作为一个只读值：它是原语产出的领域结果，但主模组的真实半径还受配置、
 * 等级与上下限影响；这里只公开“倍率”本身，实际格数仍以 {@link DomainContext#radius()} /
 * {@link DomainContext#verticalRadius()} 为准，避免附属重复实现主模组的夹取公式。</p>
 *
 * @param radiusMultiplier   水平半径倍率
 * @param verticalMultiplier 垂直半高倍率
 */
public record DomainGeometryView(double radiusMultiplier, double verticalMultiplier) {
}
