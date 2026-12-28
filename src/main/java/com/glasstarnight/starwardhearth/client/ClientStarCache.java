package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.domain.DomainGeometry;
import com.glasstarnight.starwardhearth.flavor.FlavorLimits;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarKey;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 客户端星空缓存：保存服务端最近一次下发的**全部维度**星星档案（坐标 + 名字）。
 *
 * <p>缓存的是“坐标数据”而不是方块引用，因此渲染时不需要读取区块，
 * 远处未加载的星引同样可以显示；名字也一并缓存在这里，观星时指着星星
 * 就能立刻拿到它的显示名，不用向服务端二次请求。</p>
 *
 * <p><b>为什么按维度分表</b>：跨维度传送要求“这颗星在哪个世界”必须是一等信息，
 * 否则主世界与下界里坐标相同的两颗星无法区分。服务端一次性下发整份快照
 * （维度 → 列表），这里按维度建索引，并额外建一张 {@link StarKey}（维度 + 坐标）
 * 到档案的总索引供按名字查询；渲染端取**当前星维度**（观星时可用右键切换）的那一份，
 * 切换时只换一个维度 ID，不必等任何额外同步。</p>
 *
 * <p>收到消息即**整份替换**：服务端与客户端不会因为漏发某次增量而长期不一致。</p>
 *
 * <p><b>快照不只带坐标</b>：每颗星还带服务端算好的**领域几何**（水平半径 / 垂直半高，
 * {@link #boundsOf}，已含风味倍率）、**边界颜色**（{@link #colorOf}，没有颜色返回 {@code -1}）
 * 与按位置相乘的**挖掘速度倍率**（{@link #mineSpeedAt}）。客户端只反序列化、不自己乘等级与
 * 风味倍率——联机服读不到服务端配置。引路星不是星核、不在本表里，见
 * {@link ClientGuidingStar}；维度清单见 {@link ClientDimensionCache}。</p>
 */
public final class ClientStarCache {

    /** 日志记录器：同步链路出问题时方便在 latest.log 中确认数据是否到达。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 维度 ID → 该维度内的全部星星档案（顺序即服务端给出的顺序）。 */
    private static Map<ResourceLocation, List<StarEntry>> starsByDimension = Map.of();

    /** 维度 ID → 该维度内的全部星核坐标（渲染每帧都要用，预先抽出来避免重复分配）。 */
    private static Map<ResourceLocation, List<BlockPos>> positionsByDimension = Map.of();

    /** 维度 ID → 该维度内的全部星星标识（含身份，渲染 / 选星直接用）。 */
    private static Map<ResourceLocation, List<StarKey>> keysByDimension = Map.of();

    /** 所有维度的星星标识合并成一份（单星维度布局用），随快照整份替换。 */
    private static List<StarKey> allKeys = List.of();

    /** 快照版本号：每次 replaceAll / clear 自增，供客户端派生缓存判断失效。 */
    private static int revision;

    /** 星星标识（身份 + 维度 + 坐标）→ 档案的索引，供“指着某颗星显示名字”快速查询。 */
    private static Map<StarKey, StarEntry> entriesByKey = Map.of();

    /** 星核身份 → 档案的索引，供按身份查名字 / 反查。 */
    private static Map<UUID, StarEntry> entriesById = Map.of();

    /** 星核身份 → 领域几何（服务端按等级 + 风味算好的实际格数；没有领域的不出现）。 */
    private static Map<UUID, DomainGeometry> boundsByStarId = Map.of();

    /** 星核身份 → 领域挖掘速度倍率（没设定倍率的不出现，缺省 1.0）。 */
    private static Map<UUID, Double> mineRatesByStarId = Map.of();

    /** 星核身份 → 领域边界提示颜色（没给颜色的不出现，缺省 -1 = 暖金）。 */
    private static Map<UUID, Integer> colorsByStarId = Map.of();

    /**
     * 该玩家**灰显（忽略）**的星核身份集合。
     *
     * <p>灰显的星仍在星空里，但画成暗色、长按不传送；按 {@code I} 取消，长按两次从星空移除。</p>
     */
    private static Set<UUID> ignoredStarIds = Set.of();

    /** 工具类，禁止实例化。 */
    private ClientStarCache() {
    }

    /**
     * 接收服务端下发的整份星空快照（由 {@code SyncStarsMessage} 在客户端主线程调用）。
     *
     * @param snapshot 维度 ID → 该维度的星星档案列表
     * @param bounds   星核身份 → 领域几何（没有领域的星核不出现）
     * @param mineRates 星核身份 → 领域挖掘速度倍率（没设定倍率的不出现）
     * @param colors   星核身份 → 领域边界颜色（没给颜色的不出现）
     * @param ignored  该玩家灰显（忽略）的星核身份集合
     */
    public static void replaceAll(Map<ResourceLocation, List<StarEntry>> snapshot,
                                  Map<UUID, DomainGeometry> bounds,
                                  Map<UUID, Double> mineRates,
                                  Map<UUID, Integer> colors,
                                  Set<UUID> ignored) {
        // 用 LinkedHashMap 而不是 HashMap：维度列表会被渲染端遍历，顺序应当稳定；
        // 最后的 Map.copyOf 会打乱迭代顺序，改用 unmodifiableMap 包住同一份保序实现
        Map<ResourceLocation, List<StarEntry>> stars = new LinkedHashMap<>();
        Map<ResourceLocation, List<BlockPos>> positions = new LinkedHashMap<>();
        Map<ResourceLocation, List<StarKey>> keys = new LinkedHashMap<>();
        Map<StarKey, StarEntry> index = new LinkedHashMap<>();
        Map<UUID, StarEntry> byId = new LinkedHashMap<>();
        snapshot.forEach((dimension, entries) -> {
            List<StarEntry> copied = List.copyOf(entries);
            stars.put(dimension, copied);
            // 坐标 / 标识列表单独抽一份：渲染每帧遍历，避免每帧 stream 一次
            positions.put(dimension, copied.stream().map(StarEntry::pos).toList());
            keys.put(dimension, copied.stream()
                    .map(entry -> new StarKey(entry.id(), dimension, entry.pos())).toList());
            for (StarEntry entry : copied) {
                index.put(new StarKey(entry.id(), dimension, entry.pos()), entry);
                byId.put(entry.id(), entry);
            }
        });
        // 局部表不再被修改，直接包成不可变视图即可（保序、零拷贝）
        starsByDimension = Collections.unmodifiableMap(stars);
        positionsByDimension = Collections.unmodifiableMap(positions);
        keysByDimension = Collections.unmodifiableMap(keys);
        // 单星维度布局用的合并列表：按维度 ID 排序后拼接，保证不同维度同坐标的星也有稳定顺序；
        // 每次快照整份替换成一个新列表，引用比较即可判断“星星数据变了”
        List<ResourceLocation> orderedDimensions = new ArrayList<>(keys.keySet());
        orderedDimensions.sort(Comparator.comparing(ResourceLocation::toString));
        List<StarKey> merged = new ArrayList<>(index.size());
        for (ResourceLocation dimension : orderedDimensions) {
            merged.addAll(keys.get(dimension));
        }
        allKeys = List.copyOf(merged);
        entriesByKey = Collections.unmodifiableMap(index);
        entriesById = Collections.unmodifiableMap(byId);
        boundsByStarId = Collections.unmodifiableMap(new LinkedHashMap<>(bounds));
        mineRatesByStarId = Collections.unmodifiableMap(new LinkedHashMap<>(mineRates));
        colorsByStarId = Collections.unmodifiableMap(new LinkedHashMap<>(colors));
        ignoredStarIds = Set.copyOf(ignored);
        // 快照里每颗星都带一组格数（没有领域的是 0），日志只统计真有领域的那几颗
        long domainCount = boundsByStarId.values().stream().filter(DomainGeometry::hasDomain).count();
        LOGGER.debug("[StarwardHearth] 收到星空快照：{} 个维度，共 {} 颗星引，{} 个领域，{} 颗灰显",
                starsByDimension.size(), entriesById.size(), domainCount, ignoredStarIds.size());
        revision++;
    }

    /**
     * 清空缓存（退出世界时调用，避免下一个世界沿用上一份数据）。
     */
    public static void clear() {
        starsByDimension = Map.of();
        positionsByDimension = Map.of();
        keysByDimension = Map.of();
        allKeys = List.of();
        entriesByKey = Map.of();
        entriesById = Map.of();
        boundsByStarId = Map.of();
        mineRatesByStarId = Map.of();
        colorsByStarId = Map.of();
        ignoredStarIds = Set.of();
        revision++;
    }

    /**
     * 判断某颗星是否被该玩家灰显（忽略）。
     *
     * @param id 星核身份
     * @return 灰显返回 {@code true}
     */
    public static boolean isIgnored(UUID id) {
        return ignoredStarIds.contains(id);
    }

    /**
     * 判断某颗星是否被该玩家灰显（忽略）。
     *
     * @param star 星星标识（取其身份）
     * @return 灰显返回 {@code true}
     */
    public static boolean isIgnored(StarKey star) {
        return star != null && ignoredStarIds.contains(star.id());
    }

    /**
     * 获取某个维度内的全部星核坐标。
     *
     * @param dimension 维度 ID（通常取玩家当前维度的 {@code player.level().dimension().location()}）
     * @return 不可变坐标列表；该维度没有星星时为空列表
     */
    public static List<BlockPos> positionsIn(ResourceLocation dimension) {
        return positionsByDimension.getOrDefault(dimension, List.of());
    }

    /**
     * 获取某个维度内的全部星星标识（含星核身份）。
     *
     * <p>渲染与选星都应当用这一份而不是纯坐标：身份是唯一标识，坐标只是位置。</p>
     *
     * @param dimension 维度 ID
     * @return 不可变标识列表；该维度没有星星时为空列表
     */
    public static List<StarKey> keysIn(ResourceLocation dimension) {
        return keysByDimension.getOrDefault(dimension, List.of());
    }

    /**
     * 获取某个维度内的全部星星档案。
     *
     * @param dimension 维度 ID
     * @return 不可变档案列表；该维度没有星星时为空列表
     */
    public static List<StarEntry> starsIn(ResourceLocation dimension) {
        return starsByDimension.getOrDefault(dimension, List.of());
    }

    /**
     * 获取所有“有星星”的维度 ID（供多星维度下观星时右键循环切换星维度）。
     *
     * <p>只返回真正有坐标的维度，空维度不会出现在列表里——这正是
     * “切换星空时绝不会切到没有星星的维度”的依据。顺序按维度 ID 排序，
     * 保证同一份数据下每次切换的顺序完全一致（不会因为哈希顺序而乱跳）。</p>
     *
     * @return 不可变的维度 ID 列表（已排序）；没有任何星星时为空列表
     */
    public static List<ResourceLocation> dimensions() {
        List<ResourceLocation> dimensions = new ArrayList<>();
        positionsByDimension.forEach((dimension, positions) -> {
            if (!positions.isEmpty()) {
                dimensions.add(dimension);
            }
        });
        dimensions.sort(Comparator.comparing(ResourceLocation::toString));
        return List.copyOf(dimensions);
    }

    /**
     * 获取所有维度的星星标识（单星维度布局用）。
     *
     * <p>与 {@link #keysIn(ResourceLocation)} 一样，每次服务端下发快照时整份替换，
     * 因此列表引用可以作为“星星数据变了”的判据。</p>
     *
     * @return 不可变的合并列表；没有任何星星时为空列表
     */
    public static List<StarKey> allKeys() {
        return allKeys;
    }

    /**
     * 当前快照版本号。
     *
     * <p>每次收到新的星空快照或清空缓存时自增；派生缓存（如星名标签缓存）
     * 拿它判断整表是否需要作废。</p>
     *
     * @return 单调递增的版本号
     */
    public static int revision() {
        return revision;
    }

    /**
     * 查询某颗星星的显示名。
     *
     * <p>按**身份**查（{@link StarKey} 自带 id），所以主世界与下界坐标相同、甚至同一坐标
     * 先后重建的两台星核都不会取错名字。</p>
     *
     * @param star 星星标识（身份 + 维度 + 坐标）
     * @return 显示名组件；本地缓存里没有这颗星时返回 {@code null}
     */
    @Nullable
    public static Component displayName(StarKey star) {
        StarEntry entry = entriesByKey.get(star);
        return entry == null ? null : entry.displayName();
    }

    /**
     * 按星核身份查询档案。
     *
     * @param id 星核身份
     * @return 档案；本地缓存没有时返回 {@code null}
     */
    @Nullable
    public static StarEntry byId(UUID id) {
        return entriesById.get(id);
    }

    /**
     * 判断某个维度里、某个坐标上是否有一颗**可见**的星核。
     *
     * <p>服务端只下发“该玩家可见”的星星（公有 + 自己的 + 已记录的），因此“缓存里有”等价于
     * “可见”。客户端据此判断右键星核时该走“记录”还是正常交互（改名 / 观星）。
     * 这里只能按坐标反查——右键一个方块时客户端手里只有坐标，没有身份；但任一时刻一个
     * 坐标只会有一台工作中的星核，所以反查结果是确定的。</p>
     *
     * @param dimension 维度 ID
     * @param pos       星核坐标
     * @return 缓存里有这颗星返回 {@code true}
     */
    public static boolean contains(ResourceLocation dimension, BlockPos pos) {
        for (StarKey key : keysIn(dimension)) {
            if (key.pos().equals(pos)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 按坐标反查该维度里那颗可见星核的标识（含身份）。
     *
     * @param dimension 维度 ID
     * @param pos       星核坐标
     * @return 星星标识；该坐标没有可见星核时返回 {@code null}
     */
    @Nullable
    public static StarKey keyAt(ResourceLocation dimension, BlockPos pos) {
        for (StarKey key : keysIn(dimension)) {
            if (key.pos().equals(pos)) {
                return key;
            }
        }
        return null;
    }

    /**
     * 按星核身份查询它的领域几何。
     *
     * <p>注意返回 {@code null} 有两种含义：**这颗星没有领域**（1 级 / 被单独关掉 /
     * 服务端版本较旧没带这个字段）或**客户端缓存里根本没有这颗星**。调用方通常只需要
     * “有形状就画”，不必区分——真要区分时先用 {@link #byId(UUID)} 判断星是否存在。</p>
     *
     * @param id 星核身份
     * @return 领域几何；没有领域或缓存里没有这颗星时返回 {@code null}
     */
    @Nullable
    public static DomainGeometry boundsOf(UUID id) {
        return boundsByStarId.get(id);
    }

    /**
     * 按星核身份查询它的领域边界提示颜色。
     *
     * @param id 星核身份
     * @return 0xRRGGBB；没有风味给颜色（或缓存里没有这颗星）时返回 -1（渲染端用暖金）
     */
    public static int colorOf(UUID id) {
        return colorsByStarId.getOrDefault(id, -1);
    }

    /**
     * 按坐标反查该维度里那颗可见星核的领域几何。
     *
     * @param dimension 维度 ID
     * @param pos       星核坐标
     * @return 领域几何；该坐标没有可见星核、或它没有领域时返回 {@code null}
     */
    @Nullable
    public static DomainGeometry boundsAt(ResourceLocation dimension, BlockPos pos) {
        StarKey key = keyAt(dimension, pos);
        return key == null ? null : boundsByStarId.get(key.id());
    }

    /**
     * 计算某个位置命中的**领域挖掘速度倍率**（多个领域重叠时相乘，最后夹到 0.1~10）。
     *
     * <p>客户端需要它是因为 1.20.1 的方块破坏进度由客户端计算；倍率本身由服务端算好、
     * 随星空快照下发（{@link #mineRatesByStarId}），这里只按服务端下发的领域几何判断
     * “玩家在不在领域里”，再把命中的倍率相乘。</p>
     *
     * <p>只统计该维度里**可见**的星核（快照本身就按可见性过滤）：私有且未记录的星核客户端
     * 根本收不到，它的挖掘倍率对看不到的人生效不了——挖掘速度是个人体验，按可见性处理是刻意的。</p>
     *
     * @param dimension 维度 ID
     * @param pos       玩家脚下方块坐标（与 {@code DomainIndex.rulesAt} 的判定口径一致）
     * @return 合并后的倍率；没有领域或没有风味设定时返回 1.0
     */
    public static double mineSpeedAt(ResourceLocation dimension, BlockPos pos) {
        double multiplier = 1.0D;
        for (StarEntry entry : starsIn(dimension)) {
            DomainGeometry geometry = boundsByStarId.get(entry.id());
            if (geometry == null || !geometry.hasDomain() || !covers(geometry, entry.pos(), pos)) {
                continue;
            }
            multiplier *= mineRatesByStarId.getOrDefault(entry.id(), 1.0D);
        }
        return FlavorLimits.clampRateMultiplier(multiplier);
    }

    /**
     * 判断一个位置是否落在某颗星核的领域里（与服务端 {@code Domain#covers} 同一口径）。
     *
     * @param geometry 领域几何
     * @param center   星核坐标
     * @param pos      待判断的方块坐标
     * @return 在领域内返回 {@code true}
     */
    private static boolean covers(DomainGeometry geometry, BlockPos center, BlockPos pos) {
        long dx = (long) pos.getX() - center.getX();
        long dz = (long) pos.getZ() - center.getZ();
        long radius = geometry.radius();
        if (dx * dx + dz * dz > radius * radius) {
            return false;
        }
        return Math.abs(pos.getY() - center.getY()) <= geometry.verticalHalf();
    }
}
