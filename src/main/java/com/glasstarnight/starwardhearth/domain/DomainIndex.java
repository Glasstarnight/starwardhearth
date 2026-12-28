package com.glasstarnight.starwardhearth.domain;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.flavor.DomainRules;
import com.glasstarnight.starwardhearth.flavor.StarStats;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 星引领域的**服务端索引与查询入口**。
 *
 * <p><b>领域从哪来</b>：不单独存一份数据。领域的定义就是“星引已激活（因此登记在
 * {@link StarRegistryData} 里）+ 等级达到门槛 + 该等级配了正半径 + 没有被单独关掉”——
 * 所以这里每次都从<b>活跃星核索引</b>派生，星核被解除 / 破坏 / 搬走时领域自动消失，
 * 重启服务器后也会随活跃索引一起恢复，不需要新增任何存档文件。</p>
 *
 * <p><b>为什么要缓存而不是每次现算</b>：{@link #covers} 会被两类高频路径调用——
 * 刷怪判定（每 tick 每个玩家周围多次）与爆炸（每个受影响方块一次）。现算等于反复遍历
 * 所有维度、所有星核并重新解析等级，绝不能放在事件里做。</p>
 *
 * <p><b>什么时候重建</b>：用 {@link StarRegistryData#revision()} 当版本号。注册表在
 * 登记 / 注销 / 更新档案时自增一次，这里比对版本号，发现变了才重建一次（领域变化是低频操作）。
 * 同时比对注册表实例本身：单人游戏退出存档再进另一个存档时，{@link StarRegistryData}
 * 是另一个实例，静态字段却还留着上一局的缓存，光比版本号会认错。</p>
 *
 * <p><b>两层索引</b>：</p>
 * <ol>
 *     <li>维度 → 该维度的领域列表；</li>
 *     <li>维度 → 一组“可能被领域覆盖的区块”。查询先看区块标记，绝大多数方块 / 刷怪位置
 *         在这一步就被排除，连遍历领域列表都不需要（详见 {@link Domain#mayAffectChunk}）。</li>
 * </ol>
 *
 * <p><b>线程模型</b>：只在服务端主线程读写（事件、玩家 tick 都在主线程），因此用普通
 * {@link HashMap}、不加锁。重建也只是把整个 map 换掉，成本在领域变化时付一次。</p>
 */
public final class DomainIndex {

    /** 日志记录器（领域重建属于排查信息，按项目约定用 debug）。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 维度 ID → 该维度的领域索引。 */
    private static final Map<ResourceLocation, DimensionDomains> BY_DIMENSION = new HashMap<>();

    /** 上次建索引依据的注册表实例；与 {@link #indexedRevision} 一起判定缓存是否过期。 */
    private static StarRegistryData indexedRegistry;

    /** 上次建索引时注册表的版本号（{@link StarRegistryData#revision()}）。 */
    private static long indexedRevision = Long.MIN_VALUE;

    /**
     * 上次建索引时风味星核总开关的状态。
     *
     * <p>开关本身**不改变注册表版本号**（它不碰存档），但会改变“风味还算不算数”——
     * 关闭后领域半径要退回配置基础值、领域规则要退回 EMPTY。因此必须单独比对一次，
     * 否则关掉总开关后，缓存里的旧领域半径 / 旧规则会一直用到下次激活 / 解除为止。</p>
     */
    private static boolean indexedFlavorEnabled;

    /**
     * 上次建索引时星引稳定度总开关的状态。
     *
     * <p>与风味开关同理：稳定度关闭锁存改变了“领域是否生效”，但开关本身不碰注册表
     * 版本号；不单独比对的话，打开 / 关闭机制后旧索引会一直用错的有效领域集合。</p>
     */
    private static boolean indexedStabilityEnabled;

    /** 工具类，禁止实例化。 */
    private DomainIndex() {
    }

    /**
     * 判断某个方块是否落在**任意一个**领域里（多个领域重叠时取并集）。
     *
     * <p>领域保护是单调性质：只要有一台星引的领域盖住这里，就算“在领域里”。因此命中第一个
     * 领域就立刻返回，重叠不会让判断变慢，也不会出现“两个领域重叠处反而更脆”的荒谬结果。</p>
     *
     * @param level 服务端维度
     * @param pos   待判断的方块坐标
     * @return 在任一个领域内返回 {@code true}
     */
    public static boolean covers(ServerLevel level, BlockPos pos) {
        DimensionDomains domains = current(level);
        return domains != null && domains.covers(pos);
    }

    /**
     * 判断某个坐标点是否落在**任意一个**领域里（刷怪事件给的是浮点坐标）。
     *
     * @param level 服务端维度
     * @param x     世界 X 坐标
     * @param y     世界 Y 坐标
     * @param z     世界 Z 坐标
     * @return 在任一个领域内返回 {@code true}
     */
    public static boolean covers(ServerLevel level, double x, double y, double z) {
        return covers(level, BlockPos.containing(x, y, z));
    }

    /**
     * 查询某个位置命中的领域风味规则（多个领域重叠时合并）。
     *
     * <p>这是风味玩法的核心查询入口：{@code DomainHandler} 的三条规则都从这里读，
     * 而不是只用布尔 {@link #covers}——风味要改的正是“在领域里做什么”，
     * 只看“在不在领域里”是不够的。</p>
     *
     * <p><b>返回值的三种情况</b>：{@code null} = 不在任何领域里（或领域总开关关闭）；
     * {@link DomainRules#EMPTY} = 在领域里但这颗星没有风味；其余 = 合并后的规则。</p>
     *
     * @param level 服务端维度
     * @param pos   待查询的方块坐标
     * @return 合并后的规则，或 {@code null}（不在任何领域里）
     */
    @Nullable
    public static DomainRules rulesAt(ServerLevel level, BlockPos pos) {
        DimensionDomains domains = current(level);
        return domains == null ? null : domains.rulesAt(pos);
    }

    /**
     * 查询某个位置命中的**全部领域**（按索引顺序，去重前不做合并）。
     *
     * <p>供「进入 / 离开领域」的边沿检测使用：它需要知道“这一秒新踏进的是哪几颗星的领域”，
     * 才能在那颗星核的位置播放一次性表现、并收取该领域的进出代价。
     * 与 {@link #rulesAt} 共用同一个区块标记，成本同量级。</p>
     *
     * @param level 服务端维度
     * @param pos   待查询的方块坐标
     * @return 命中的领域列表；不在任何领域里时返回空列表（不是 {@code null}）
     */
    public static List<Domain> domainsAt(ServerLevel level, BlockPos pos) {
        DimensionDomains domains = current(level);
        return domains == null ? List.of() : domains.domainsAt(pos);
    }

    /**
     * 取某个维度里的**全部领域**（不受玩家位置限制）。
     *
     * <p>供 {@code DomainEffectHandler} 的“对生物节拍”使用：它需要知道这一秒哪些领域
     * 声明了 {@code target: "living"}，不能只看玩家踩在哪。未加载的区块自然没有实体，
     * AABB 查询也不会因此加载区块。</p>
     *
     * @param level 服务端维度
     * @return 不可变领域列表；没有领域或总开关关闭时为空列表
     */
    public static List<Domain> allDomains(ServerLevel level) {
        DimensionDomains domains = current(level);
        return domains == null ? List.of() : domains.domains();
    }

    /**
     * 取当前维度可用的领域索引；缓存过期时先重建。
     *
     * @param level 服务端维度
     * @return 该维度的索引；总开关关闭或该维度没有领域时返回 {@code null}
     */
    private static DimensionDomains current(ServerLevel level) {
        if (!Config.domainEnabled) {
            return null;
        }
        StarRegistryData registry = StarRegistryData.get(level);
        // 实例变了（换存档）或版本变了（星引激活 / 解除 / 更新）就重建；风味总开关变了也要重建
        // （它不碰注册表，版本号不会动，但对“风味还算不算数”影响是全局的）。
        // 总开关关着时不会走到这里；重新打开后，若期间版本变过，第一次查询就会重建。
        if (registry != indexedRegistry || registry.revision() != indexedRevision
                || Config.flavorEnabled != indexedFlavorEnabled
                || Config.stabilityEnabled != indexedStabilityEnabled) {
            rebuild(registry);
        }
        return BY_DIMENSION.get(level.dimension().location());
    }

    /**
     * 按活跃星核索引重建全部维度的领域索引。
     *
     * <p>只有“等级达到门槛、且该等级半径为正”的星核才产生领域——1 级星引默认没有领域，
     * 这既是玩法门槛也是性能门槛（绝大多数星引是 1 级）。</p>
     *
     * @param registry 活跃星核注册表
     */
    private static void rebuild(StarRegistryData registry) {
        BY_DIMENSION.clear();
        int totalDomains = 0;
        for (ResourceLocation dimension : registry.dimensions()) {
            List<Domain> domains = new ArrayList<>();
            Set<Long> chunks = new HashSet<>();
            for (StarEntry entry : registry.starsIn(dimension)) {
                // 领域当前没有生效（所有者手动关掉，或稳定度跌至下限后的关闭锁存）：跳过
                if (!registry.isDomainActive(entry.id())) {
                    continue;
                }
                // 等级门槛、基础半径与风味倍率统一交给 DomainGeometry：悬停框净结果与
                // 下发给客户端的边界提示读的是同一份公式，三处不会各算各的
                DomainGeometry geometry = DomainGeometry.of(entry.level(), entry.flavors());
                if (!geometry.hasDomain()) {
                    continue;
                }
                // 领域规则（免摔 / 刷怪 / 防爆…）仍由 DomainRules 提供，几何只是它的两个分量
                DomainRules flavorRules = DomainRules.of(entry);
                // 星核面属性给「进入 / 离开领域」的一次性表现用（与规则同一次合并，不多算一遍）
                StarStats flavorStats = StarStats.of(entry);
                Domain domain = new Domain(dimension, entry.pos(), geometry.radius(),
                        geometry.verticalHalf(), entry.level(), entry.id(), flavorRules, flavorStats,
                        entry.flavors());
                domains.add(domain);
                markChunks(domain, chunks);
                totalDomains++;
            }
            if (!domains.isEmpty()) {
                BY_DIMENSION.put(dimension, new DimensionDomains(dimension, List.copyOf(domains), chunks));
            }
        }
        indexedRegistry = registry;
        indexedRevision = registry.revision();
        indexedFlavorEnabled = Config.flavorEnabled;
        indexedStabilityEnabled = Config.stabilityEnabled;
        // 事件级排查信息用 debug：领域每次激活 / 解除都会刷一条，info 会淹掉日志
        LOGGER.debug("[StarwardHearth] 星引领域索引重建：{} 个领域（版本 {}）", totalDomains, indexedRevision);
    }

    /**
     * 把一个领域可能覆盖的区块标记进索引。
     *
     * <p>枚举范围是领域外接正方形覆盖到的区块，再用 {@link Domain#mayAffectChunk} 做精确
     * “区块矩形与圆相交”判断，把四角擦不到的区块剔掉。半径 64 的领域约标几十个区块，
     * 重建成本仍然可以忽略（领域变化本身就是低频操作）。</p>
     *
     * @param domain 领域
     * @param chunks 该维度的区块标记集合（原地写入）
     */
    private static void markChunks(Domain domain, Set<Long> chunks) {
        int radius = domain.radius();
        int centerX = domain.center().getX();
        int centerZ = domain.center().getZ();
        int minChunkX = (centerX - radius) >> 4;
        int maxChunkX = (centerX + radius) >> 4;
        int minChunkZ = (centerZ - radius) >> 4;
        int maxChunkZ = (centerZ + radius) >> 4;
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                if (domain.mayAffectChunk(chunkX, chunkZ)) {
                    chunks.add(ChunkPos.asLong(chunkX, chunkZ));
                }
            }
        }
    }

    /**
     * 单个维度的领域索引：领域列表 + 可能被覆盖的区块标记。
     *
     * @param dimension 维度 ID（调试用）
     * @param domains   该维度的全部领域（不可变）
     * @param chunks    可能被这些领域覆盖的区块（{@link ChunkPos#asLong(int, int)} 编码）
     */
    private record DimensionDomains(ResourceLocation dimension, List<Domain> domains, Set<Long> chunks) {

        /**
         * 判断某个方块是否落在该维度的任一个领域里。
         *
         * <p>先查区块标记：没被任何领域标到的区块直接放行（这是绝大多数查询的结局），
         * 标到的区块才逐个领域做精确判定。</p>
         *
         * @param pos 待判断的方块坐标
         * @return 在任一个领域内返回 {@code true}
         */
        boolean covers(BlockPos pos) {
            long chunkKey = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
            if (!this.chunks.contains(chunkKey)) {
                return false;
            }
            for (Domain domain : this.domains) {
                if (domain.covers(pos)) {
                    return true;
                }
            }
            return false;
        }

        /**
         * 查询该位置命中的领域风味规则（多个领域重叠时合并）。
         *
         * <p>先查区块标记，绝大多数位置一次哈希就排除；标到的区块才逐个领域做精确判定。
         * 命中但没有任何风味时返回 {@link DomainRules#EMPTY}（非 null），
         * 调用方据此区分“不在领域里”和“在领域里但没风味”。</p>
         *
         * @param pos 待查询的方块坐标
         * @return 合并后的规则；不在任何领域里时返回 {@code null}
         */
        @Nullable
        DomainRules rulesAt(BlockPos pos) {
            long chunkKey = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
            if (!this.chunks.contains(chunkKey)) {
                return null;
            }
            DomainRules merged = null;
            for (Domain domain : this.domains) {
                if (!domain.covers(pos)) {
                    continue;
                }
                merged = merged == null
                        ? domain.flavorRules()
                        : DomainRules.combine(merged, domain.flavorRules());
            }
            return merged;
        }

        /**
         * 查询该位置命中的全部领域（边沿检测用）。
         *
         * @param pos 待查询的方块坐标
         * @return 命中的领域列表；不在任何领域里时返回空列表
         */
        List<Domain> domainsAt(BlockPos pos) {
            long chunkKey = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
            if (!this.chunks.contains(chunkKey)) {
                return List.of();
            }
            List<Domain> hits = new ArrayList<>(2);
            for (Domain domain : this.domains) {
                if (domain.covers(pos)) {
                    hits.add(domain);
                }
            }
            return hits;
        }
    }
}
