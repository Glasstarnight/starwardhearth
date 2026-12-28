package com.glasstarnight.starwardhearth.domain;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.flavor.DomainGeometryRules;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/**
 * 一台星核的**领域几何**：水平半径 + 垂直半高（格），已经叠好风味倍率。
 *
 * <p><b>为什么单独抽一个类</b>：同一个数有三处消费者——服务端领域索引
 * （{@link DomainIndex}）、星核悬停框的净结果（{@code StarCoreBlockEntity#computeSummary}）、
 * 以及给客户端边界提示用的星空快照（{@code SyncStarsMessage}）。公式一旦分散，风味改一次
 * 就可能只有一半生效；这里保持唯一实现。</p>
 *
 * <p><b>客户端只反序列化、不调用 {@link #of(int, Map)}</b>：那个入口读服务端配置与
 * 数据包里的风味定义，只有服务端拿得到权威值——联机服上客户端的 toml 代表不了服务器，
 * 风味的几何倍率更是根本没下发。客户端的边界提示因此直接吃服务端算好的格数。</p>
 *
 * <p>形状沿用 {@link Domain} 的说明：水平是一个圆、垂直是星核上下各若干格，
 * 所以“在领域内”要两个方向同时成立。</p>
 *
 * <p><b>公式的职责链</b>（唯一入口 {@link #of}）：领域总开关 → 等级门槛
 * → 该等级基础半径（配成 0 就没有领域）→ 风味倍率（已在
 * {@link com.glasstarnight.starwardhearth.flavor.DomainGeometryRules} 夹到
 * {@code 0.25~4.0}）→ 四舍五入 → 夹到 {@code 1~MAX_EXTENT}。</p>
 *
 * @param radius       水平半径（格；0 = 不产生领域）
 * @param verticalHalf 垂直半高（格；领域覆盖 {@code center.y ± verticalHalf}）
 */
public record DomainGeometry(int radius, int verticalHalf) {

    /** 没有领域（等级不够 / 该等级半径配成 0 / 被单独关掉）。 */
    public static final DomainGeometry NONE = new DomainGeometry(0, 0);

    /** 半径与垂直半高的硬上限：配置与风味倍率叠满时防止索引 / 网络包被撑爆。 */
    public static final int MAX_EXTENT = 512;

    /**
     * 规范化构造：夹到 0 ~ {@link #MAX_EXTENT}。
     *
     * @param radius       水平半径
     * @param verticalHalf 垂直半高
     */
    public DomainGeometry {
        radius = Math.max(0, Math.min(MAX_EXTENT, radius));
        verticalHalf = Math.max(0, Math.min(MAX_EXTENT, verticalHalf));
    }

    /**
     * 这台星核此刻到底有没有领域。
     *
     * @return 水平半径为正返回 {@code true}
     */
    public boolean hasDomain() {
        return radius > 0;
    }

    /**
     * 按星引等级与风味算实际几何（**服务端**口径）。
     *
     * <p>领域总开关关闭、等级低于 {@code stargazing.domain.minLevel}、或该等级配置的半径为 0 时
     * 直接没有领域；否则水平半径 = 基础半径 × 风味倍率、垂直半高 = 配置半高 × 风味倍率，
     * 四舍五入后夹到 1 ~ {@link #MAX_EXTENT}（与领域索引、悬停框净结果完全一致）。</p>
     *
     * @param level   星引等级
     * @param flavors 星核身上挂着的风味（风味 ID → 等级）
     * @return 实际几何；不产生领域时返回 {@link #NONE}
     */
    public static DomainGeometry of(int level, Map<ResourceLocation, Integer> flavors) {
        // 总开关关闭时领域一律不生效：索引、悬停框净结果、下发给客户端的边界提示必须一致，
        // 否则会出现“服务端不刷怪了、客户端还在画边界”的错位
        if (!Config.domainEnabled) {
            return NONE;
        }
        if (level < Config.domainMinLevel) {
            return NONE;
        }
        int baseRadius = Config.domainRadiusForLevel(level);
        if (baseRadius <= 0) {
            return NONE;
        }
        // 几何倍率由 DomainGeometryRules 单独合并并夹过区间（FlavorLimits.MIN/MAX_MULTIPLIER），
        // 这里再夹一次最终格数，防止“扩域叠满 + 配置改大”把区块标记撑爆
        DomainGeometryRules rules = DomainGeometryRules.of(flavors);
        return resolve(baseRadius, Config.domainVerticalRadius,
                rules.radiusMultiplier(), rules.verticalMultiplier());
    }

    /**
     * 纯几何：基础值乘倍率，四舍五入后夹到 1 ~ {@link #MAX_EXTENT}。
     *
     * <p>不读静态配置，测试直接喂数字；生产路径仍走 {@link #of(int, Map)}，
     * 保证几何公式只有这一份实现。</p>
     *
     * @param baseRadius        该等级的基础半径（格）
     * @param verticalRadius    配置的垂直半高（格）
     * @param radiusMultiplier  水平倍率
     * @param verticalMultiplier 垂直倍率
     * @return 实际几何
     */
    public static DomainGeometry resolve(int baseRadius, int verticalRadius,
                                         double radiusMultiplier, double verticalMultiplier) {
        int radius = (int) Math.round(baseRadius * radiusMultiplier);
        int verticalHalf = (int) Math.round(verticalRadius * verticalMultiplier);
        return new DomainGeometry(Math.max(1, radius), Math.max(1, verticalHalf));
    }
}
