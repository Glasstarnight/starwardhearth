package com.glasstarnight.starwardhearth.domain;

import com.glasstarnight.starwardhearth.flavor.DomainRules;
import com.glasstarnight.starwardhearth.flavor.StarStats;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 星引领域：**一台正在工作的星核周围的一块“温和区”**。
 *
 * <p><b>本类只是纯数据</b>（不可变值对象）：中心、水平半径、垂直半高、等级、所属星核身份。
 * 它不订阅任何事件、不持有 {@code Level}、不读写存档——</p>
 * <ul>
 *     <li>“某个位置在不在领域里”由 {@link DomainIndex} 回答；</li>
 *     <li>“在领域里要做什么”（免摔、抑制刷怪、保护方块不被炸）由 {@link DomainHandler} 执行。</li>
 * </ul>
 *
 * <p>这样拆开的好处：领域会随星引的激活 / 解除 / 破坏频繁生灭，而<b>事件监听器永远只有一份</b>；
 * 以后想加“领域级开关”（某颗星单独关掉爆炸保护）也只是在本类多一个字段，处理器不用改。</p>
 *
 * <p><b>形状是柱状而不是球</b>：水平方向是一个半径 {@link #radius()} 的圆，垂直方向以星核所在
 * 高度为基准上下各 {@link #verticalRadius()} 格。星核常常摆在地表或地下室，球形会让领域
 * “埋在地下时顶上只剩一小块”，柱状对“基地保护”的直觉更友好，判断也只要两次比较。</p>
 *
 * <p><b>领域是“世界规则”而不是“个人效果”</b>：它一旦存在，对所有人一视同仁。原因见
 * {@link DomainHandler} 里“为什么抑制刷怪不能按玩家分别生效”的说明——服务端只有一个世界，
 * 刷不刷怪不可能“你看得到、我看不到”。因此本类不带拥有者 / 公有 / 已记录这类可见性字段。</p>
 *
 * @param dimension      星核所在维度（只用于日志与调试；索引本身已按维度分表）
 * @param center         星核方块坐标（领域中心）
 * @param radius         水平半径（格；0 表示不产生领域）
 * @param verticalRadius 垂直半高（格；领域覆盖 {@code center.y ± verticalRadius}）
 * @param level          产生领域的星引等级（由结构 JSON 定义，激活时写入）
 * @param starId         所属星核的唯一身份（调试 / 将来做“领域级配置”时定位用）
 * @param flavorRules    这颗星核的「位置面」风味规则（无风味时是 {@link DomainRules#EMPTY}）
 * @param flavorStats    这颗星核的「星核面」属性（表现触发点 / 搜索费用；无风味时是
 *                       {@link StarStats#EMPTY}）——**进入 / 离开领域的一次性表现**要读它
 * @param flavors        这颗星核当前挂着的风味（风味 ID → 等级），供附属 API 查询
 */
public record Domain(ResourceLocation dimension, BlockPos center, int radius, int verticalRadius,
                     int level, UUID starId, DomainRules flavorRules, StarStats flavorStats,
                     Map<ResourceLocation, Integer> flavors) {

    /**
     * 规范化构造：坐标转不可变副本，半径与等级夹到合法范围。
     *
     * <p>半径与垂直半高允许为 0（表示“这一级不产生领域”），但负值一律归一为 0——
     * 配置被手工改成负数时不该出现“负半径”这种没有意义的状态。</p>
     */
    public Domain {
        dimension = Objects.requireNonNull(dimension, "dimension");
        center = Objects.requireNonNull(center, "center").immutable();
        radius = Math.max(0, radius);
        verticalRadius = Math.max(0, verticalRadius);
        level = Math.max(1, level);
        starId = Objects.requireNonNull(starId, "starId");
        flavorRules = flavorRules == null ? DomainRules.EMPTY : flavorRules;
        flavorStats = flavorStats == null ? StarStats.EMPTY : flavorStats;
        Map<ResourceLocation, Integer> copied = new LinkedHashMap<>();
        if (flavors != null) {
            flavors.forEach((id, flavorLevel) -> {
                if (id != null && flavorLevel != null && flavorLevel >= 1) {
                    copied.put(id, flavorLevel);
                }
            });
        }
        flavors = Collections.unmodifiableMap(copied);
    }

    /**
     * 兼容旧调用点：不带星核面属性时按“没有表现”构造。
     *
     * @param dimension      星核所在维度
     * @param center         星核坐标
     * @param radius         水平半径
     * @param verticalRadius 垂直半高
     * @param level          星引等级
     * @param starId         星核身份
     * @param flavorRules    位置面风味规则
     */
    public Domain(ResourceLocation dimension, BlockPos center, int radius, int verticalRadius,
                  int level, UUID starId, DomainRules flavorRules) {
        this(dimension, center, radius, verticalRadius, level, starId, flavorRules, StarStats.EMPTY, Map.of());
    }

    /**
     * 兼容旧调用点：不带风味时按“没有风味”构造。
     *
     * @param dimension      星核所在维度
     * @param center         星核坐标
     * @param radius         水平半径
     * @param verticalRadius 垂直半高
     * @param level          星引等级
     * @param starId         星核身份
     */
    public Domain(ResourceLocation dimension, BlockPos center, int radius, int verticalRadius,
                  int level, UUID starId) {
        this(dimension, center, radius, verticalRadius, level, starId, DomainRules.EMPTY, StarStats.EMPTY,
                Map.of());
    }

    /**
     * 判断一个方块是否落在领域内（取方块坐标与中心坐标的整数差）。
     *
     * @param pos 待判断的方块坐标
     * @return 在领域内返回 {@code true}
     */
    public boolean covers(BlockPos pos) {
        return covers(pos.getX(), pos.getY(), pos.getZ());
    }

    /**
     * 判断一个坐标点是否落在领域内（刷怪事件给的是实体中心的浮点坐标）。
     *
     * <p>水平用圆判定、垂直用绝对值判定，全程不产生对象、不开根号：
     * 先比 {@code dx² + dz² <= r²}，再比 {@code |dy| <= verticalRadius}。</p>
     *
     * @param x 世界 X 坐标
     * @param y 世界 Y 坐标
     * @param z 世界 Z 坐标
     * @return 在领域内返回 {@code true}
     */
    public boolean covers(double x, double y, double z) {
        double dx = x - this.center.getX();
        double dz = z - this.center.getZ();
        double dy = y - this.center.getY();
        return dx * dx + dz * dz <= (double) this.radius * this.radius
                && Math.abs(dy) <= this.verticalRadius;
    }

    /**
     * 判断某个区块**是否可能与领域相交**（供 {@link DomainIndex} 建 chunk 索引）。
     *
     * <p>只按水平方向判断：垂直范围在精确判定里再查——领域通常只占一层楼高，
     * 而一个区块是一整根竖直的柱子，不可能被“垂直全覆盖”，所以这里只回答
     * “这个区块的水平方块范围与领域圆有没有交集”。</p>
     *
     * <p>用的是“区块 AABB 到圆心的最近点距离”，不是拿区块中心拍脑袋：中心距离会把
     * 四个角的区块漏掉，导致领域边缘的保护出现缺口。</p>
     *
     * @param chunkX 区块 X 坐标
     * @param chunkZ 区块 Z 坐标
     * @return 可能相交返回 {@code true}
     */
    public boolean mayAffectChunk(int chunkX, int chunkZ) {
        int minX = chunkX << 4;
        int minZ = chunkZ << 4;
        int maxX = minX + 15;
        int maxZ = minZ + 15;
        int centerX = this.center.getX();
        int centerZ = this.center.getZ();
        // 区块矩形上离圆心最近的点：每个轴分别把圆心的坐标夹到 [min, max]
        int dx = Math.max(0, Math.max(minX - centerX, centerX - maxX));
        int dz = Math.max(0, Math.max(minZ - centerZ, centerZ - maxZ));
        return (long) dx * dx + (long) dz * dz <= (long) this.radius * this.radius;
    }
}
