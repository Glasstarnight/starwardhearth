package com.glasstarnight.starwardhearth.star;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.api.SearchKind;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 已发现结构记录（{@code data/starwardhearth_discoveries.dat}）。
 *
 * <p><b>为什么需要它</b>：原版结构定位只能返回“范围内最近的一个”。如果占星仪每次搜索都
 * 返回同一个最近结构，玩家会得到“占星仪只认这一个”的体验。记录每个玩家已经搜到过的
 * 结构，下次搜索跳过它们，才能继续找新的。</p>
 *
 * <p><b>两种范围</b>：</p>
 * <ul>
 *     <li>默认按玩家：每个人搜自己的，后来者不受前人影响；</li>
 *     <li>{@code search.sharedDiscoveries = true}：全服共享，先到先得——别人搜过的结构
 *         你也会跳过。数据层不需要两套存储，切换只是查询时看不同索引。</li>
 * </ul>
 *
 * <p><b>存储结构</b>：玩家 UUID → 有序记录表（插入顺序即发现顺序），外加一份
 * {@code key → 条目} 的全局索引供共享模式查询。每条记录按“维度 + 目标 + 坐标”去重。
 * 记录数与存档大小都受 {@code search.discoveryLimitPerPlayer} 限制，超出淘汰最旧的。</p>
 *
 * <p>线程：与其它 {@link SavedData} 一样只在主线程读写；搜索任务本身就在服务端 tick 里推进。</p>
 */
public class StarDiscoveryData extends SavedData {

    /** 存档内数据文件名（实际落盘为 {@code data/starwardhearth_discoveries.dat}）。 */
    public static final String DATA_NAME = "starwardhearth_discoveries";

    /** NBT 键：玩家记录列表。 */
    private static final String KEY_PLAYERS = "players";

    /** NBT 键：单个玩家的 UUID。 */
    private static final String KEY_PLAYER_ID = "playerId";

    /** NBT 键：单个玩家的名字（共享模式显示用）。 */
    private static final String KEY_PLAYER_NAME = "playerName";

    /** NBT 键：单个玩家的记录列表。 */
    private static final String KEY_DISCOVERIES = "discoveries";

    /** NBT 键：维度 ID。 */
    private static final String KEY_DIMENSION = "dimension";

    /** NBT 键：搜索目标 ID（结构 / 群系；旧存档这里是结构集合 ID，读档时归一为结构）。 */
    private static final String KEY_SET = "set";

    /** NBT 键：实际命中的结构 ID。 */
    private static final String KEY_STRUCTURE = "structure";

    /** NBT 键：结构起点坐标（长整型压缩）。 */
    private static final String KEY_POS = "pos";

    /** NBT 键：发现时的游戏时间。 */
    private static final String KEY_TIME = "time";

    /**
     * NBT 键：搜索目标类型（0 = 结构，1 = 群系）。
     *
     * <p>旧存档里没有这个键——读不到时按 0（结构）处理，旧数据继续可用。</p>
     */
    private static final String KEY_KIND = "kind";

    /** 玩家 UUID → 该玩家的记录（保持发现顺序，便于淘汰最旧）。 */
    private final Map<UUID, LinkedHashMap<String, DiscoveryEntry>> byPlayer = new HashMap<>();

    /** 全局索引：去重键 → 记录（共享模式查询用；同一个键保留最早发现者）。 */
    private final Map<String, DiscoveryEntry> globalIndex = new HashMap<>();

    /**
     * 从主世界的数据存储中取出记录，不存在时自动创建。
     *
     * <p>与星引注册表一样，全维度共用主世界这一份，避免每个维度各存一份。</p>
     *
     * @param server 当前服务器
     * @return 全局唯一的已发现记录
     */
    public static StarDiscoveryData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage()
                .computeIfAbsent(StarDiscoveryData::load, StarDiscoveryData::new, DATA_NAME);
    }

    /**
     * 从某个维度取出全局已发现记录。
     *
     * @param level 任意服务端维度
     * @return 全局唯一的已发现记录
     */
    public static StarDiscoveryData get(ServerLevel level) {
        return get(level.getServer());
    }

    /**
     * 从 NBT 还原记录。
     *
     * @param tag 存档中的 NBT
     * @return 还原后的记录
     */
    public static StarDiscoveryData load(CompoundTag tag) {
        StarDiscoveryData data = new StarDiscoveryData();
        ListTag players = tag.getList(KEY_PLAYERS, Tag.TAG_COMPOUND);
        for (int i = 0; i < players.size(); i++) {
            CompoundTag playerTag = players.getCompound(i);
            UUID playerId = parseUuid(playerTag.getString(KEY_PLAYER_ID));
            if (playerId == null) {
                continue;
            }
            String playerName = playerTag.getString(KEY_PLAYER_NAME);
            LinkedHashMap<String, DiscoveryEntry> entries = new LinkedHashMap<>();
            ListTag discoveries = playerTag.getList(KEY_DISCOVERIES, Tag.TAG_COMPOUND);
            for (int j = 0; j < discoveries.size(); j++) {
                DiscoveryEntry entry = readEntry(discoveries.getCompound(j), playerId, playerName);
                if (entry == null) {
                    continue;
                }
                entries.put(entry.key(), entry);
                data.globalIndex.putIfAbsent(entry.key(), entry);
            }
            if (!entries.isEmpty()) {
                data.byPlayer.put(playerId, entries);
            }
        }
        return data;
    }

    /**
     * 读取单条记录（坏数据返回 {@code null}，不拖垮整份存档）。
     *
     * @param tag        单条记录的 NBT
     * @param playerId   发现者 UUID
     * @param playerName 发现者名字
     * @return 记录；字段非法时返回 {@code null}
     */
    @Nullable
    private static DiscoveryEntry readEntry(CompoundTag tag, UUID playerId, String playerName) {
        ResourceLocation dimension = ResourceLocation.tryParse(tag.getString(KEY_DIMENSION));
        ResourceLocation set = ResourceLocation.tryParse(tag.getString(KEY_SET));
        ResourceLocation structure = ResourceLocation.tryParse(tag.getString(KEY_STRUCTURE));
        if (dimension == null || set == null || structure == null) {
            return null;
        }
        // 旧存档没有 kind 键：缺省 0 = 结构，语义与旧版本完全一致
        SearchKind kind = SearchKind.byId(tag.getByte(KEY_KIND));
        // 结构模式的目标已从结构集合改为结构：旧记录 set 是集合 ID、structure 才是命中的结构，
        // 读档时把目标归一到结构 ID，与协议 47 之后的去重 / 历史过滤口径一致（新记录两者本就相同）
        if (kind == SearchKind.STRUCTURE) {
            set = structure;
        }
        return new DiscoveryEntry(playerId, playerName, dimension, set, structure,
                BlockPos.of(tag.getLong(KEY_POS)), tag.getLong(KEY_TIME), kind);
    }

    /**
     * 把记录写入 NBT。
     *
     * @param tag 待写入的 NBT
     * @return 写入完成的 NBT
     */
    @Override
    @Nonnull
    public CompoundTag save(@Nonnull CompoundTag tag) {
        ListTag players = new ListTag();
        byPlayer.forEach((playerId, entries) -> {
            CompoundTag playerTag = new CompoundTag();
            playerTag.putString(KEY_PLAYER_ID, playerId.toString());
            // 名字取该玩家最近一条记录里的名字（同一个玩家名字可能改过，界面只用于显示）
            String playerName = entries.isEmpty() ? "" : entries.values().iterator().next().playerName();
            playerTag.putString(KEY_PLAYER_NAME, playerName);
            ListTag discoveries = new ListTag();
            entries.values().forEach(entry -> {
                CompoundTag entryTag = new CompoundTag();
                entryTag.putString(KEY_DIMENSION, entry.dimension().toString());
                entryTag.putString(KEY_SET, entry.structureSet().toString());
                entryTag.putString(KEY_STRUCTURE, entry.structure().toString());
                entryTag.putLong(KEY_POS, entry.pos().asLong());
                entryTag.putLong(KEY_TIME, entry.gameTime());
                entryTag.putByte(KEY_KIND, entry.kind().id());
                discoveries.add(entryTag);
            });
            playerTag.put(KEY_DISCOVERIES, discoveries);
            players.add(playerTag);
        });
        tag.put(KEY_PLAYERS, players);
        return tag;
    }

    /**
     * 解析 UUID 字符串。
     *
     * @param raw 字符串
     * @return UUID；非法时返回 {@code null}
     */
    @Nullable
    private static UUID parseUuid(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /**
     * 判断某个目标是否已被“当前查询范围”发现（精确坐标判定）。
     *
     * <p>共享模式查全局索引；默认模式只查该玩家自己的表——所以别人搜过的不会影响你。</p>
     *
     * @param playerId  玩家 UUID
     * @param dimension 维度
     * @param kind      搜索目标类型
     * @param target    搜索目标 ID（结构 / 群系）
     * @param pos       命中坐标
     * @return 已发现返回 {@code true}
     */
    public boolean isDiscovered(UUID playerId, ResourceLocation dimension, SearchKind kind,
                                ResourceLocation target, BlockPos pos) {
        String key = DiscoveryEntry.key(kind, dimension, target, pos);
        if (Config.searchSharedDiscoveries) {
            return globalIndex.containsKey(key);
        }
        LinkedHashMap<String, DiscoveryEntry> entries = byPlayer.get(playerId);
        return entries != null && entries.containsKey(key);
    }

    /**
     * 兼容旧调用方的判定：按「结构」类型查询。
     *
     * @param playerId  玩家 UUID
     * @param dimension 维度
     * @param target    搜索目标 ID（结构）
     * @param pos       结构坐标
     * @return 已发现返回 {@code true}
     */
    public boolean isDiscovered(UUID playerId, ResourceLocation dimension,
                                ResourceLocation target, BlockPos pos) {
        return isDiscovered(playerId, dimension, SearchKind.STRUCTURE, target, pos);
    }

    /**
     * 判断某坐标附近是否已有同一个目标的记录（群系模式“同一片群系”判定的唯一实现）。
     *
     * <p><b>为什么群系需要它</b>：群系是连续成片的地形，精确坐标去重没有意义——同一片平原上
     * 相隔几百格的采样点都属于“同一片”。有了最小间距，玩家连续搜索时才会被带到真正分离的
     * 另一片群系，而不是在原地打转。</p>
     *
     * <p>共享模式下按全服记录判定（别人发现过的片区你也会跳过），与 {@link #isDiscovered} 同口径。</p>
     *
     * <p><b>只看水平距离</b>：群系是柱状的，深层档会在同一 (x, z) 的多个 y 层各采样一次；若按三维距离
     * 判定，同一片繁茂洞穴的地表点与地下点会因为垂直差超过阈值而被记成两条，历史里就会出现
     * “同一地点两条记录”。忽略 y 之后，“同一片”就是玩家直觉里的“同一块地方”。</p>
     *
     * @param playerId         玩家 UUID
     * @param dimension        维度
     * @param kind             搜索目标类型
     * @param target           搜索目标 ID
     * @param pos              候选命中坐标
     * @param maxDistanceBlocks 视为“同一片”的最大水平距离（格）
     * @return 附近已有该目标的记录返回 {@code true}
     */
    public boolean hasNearby(UUID playerId, ResourceLocation dimension, SearchKind kind,
                             ResourceLocation target, BlockPos pos, double maxDistanceBlocks) {
        double maxSq = Math.max(0.0D, maxDistanceBlocks * maxDistanceBlocks);
        if (Config.searchSharedDiscoveries) {
            // 共享模式的候选集可能上万条：用传统 for 循环，避免额外复制一份集合
            for (DiscoveryEntry entry : globalIndex.values()) {
                if (matchesTarget(entry, dimension, kind, target) && withinHorizontal(entry, pos, maxSq)) {
                    return true;
                }
            }
            return false;
        }
        LinkedHashMap<String, DiscoveryEntry> entries = byPlayer.get(playerId);
        if (entries == null) {
            return false;
        }
        for (DiscoveryEntry entry : entries.values()) {
            if (matchesTarget(entry, dimension, kind, target) && withinHorizontal(entry, pos, maxSq)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断候选点是否落在某条记录的“同一片”半径内（**只比较水平距离**，忽略 y）。
     *
     * @param entry  已记录条目
     * @param pos    候选命中点
     * @param maxSq  阈值平方（格²）
     * @return 在半径内返回 {@code true}
     */
    private static boolean withinHorizontal(DiscoveryEntry entry, BlockPos pos, double maxSq) {
        long dx = (long) entry.pos().getX() - pos.getX();
        long dz = (long) entry.pos().getZ() - pos.getZ();
        return (double) dx * dx + (double) dz * dz <= maxSq;
    }

    /**
     * 判断一条记录是否属于「同一维度 + 同一类型 + 同一目标」。
     *
     * @param entry     记录
     * @param dimension 维度
     * @param kind      类型
     * @param target    目标 ID
     * @return 匹配返回 {@code true}
     */
    private static boolean matchesTarget(DiscoveryEntry entry, ResourceLocation dimension,
                                         SearchKind kind, ResourceLocation target) {
        return entry.kind() == kind
                && entry.dimension().equals(dimension)
                && entry.structureSet().equals(target);
    }

    /**
     * 记录一个已发现结构。
     *
     * <p>已存在（同一维度 + 目标 + 坐标）时直接忽略；超过每玩家上限时淘汰最旧的一条，
     * 并同步清理全局索引中确实属于它的条目（共享模式下同键可能属于别人，不能误删）。</p>
     *
     * @param entry 记录
     */
    public void record(DiscoveryEntry entry) {
        LinkedHashMap<String, DiscoveryEntry> entries = byPlayer.computeIfAbsent(
                entry.playerId(), key -> new LinkedHashMap<>());
        String key = entry.key();
        if (entries.containsKey(key)) {
            return;
        }
        entries.put(key, entry);
        globalIndex.putIfAbsent(key, entry);

        int limit = Math.max(64, Config.searchDiscoveryLimitPerPlayer);
        while (entries.size() > limit) {
            Iterator<Map.Entry<String, DiscoveryEntry>> iterator = entries.entrySet().iterator();
            Map.Entry<String, DiscoveryEntry> oldest = iterator.next();
            iterator.remove();
            // 引用相等才说明全局索引里这条是它；同键若属于别人，保留别人的
            if (globalIndex.get(oldest.getKey()) == oldest.getValue()) {
                globalIndex.remove(oldest.getKey());
            }
        }
        setDirty();
    }

    /**
     * 取某玩家可见的历史记录（最近发现在前）。
     *
     * <p>共享模式返回全服最近记录（带发现者名字）；默认模式只返回该玩家自己的。
     * 结果数量由调用方限制（界面拿最近 200 条）。</p>
     *
     * @param playerId 玩家 UUID
     * @param limit    最多返回多少条
     * @return 记录列表（时间倒序）
     */
    public List<DiscoveryEntry> entries(UUID playerId, int limit) {
        List<DiscoveryEntry> result;
        if (Config.searchSharedDiscoveries) {
            result = new ArrayList<>(globalIndex.values());
        } else {
            LinkedHashMap<String, DiscoveryEntry> entries = byPlayer.get(playerId);
            result = entries == null ? new ArrayList<>() : new ArrayList<>(entries.values());
        }
        result.sort(Comparator.comparingLong(DiscoveryEntry::gameTime).reversed());
        if (result.size() > limit) {
            return List.copyOf(result.subList(0, limit));
        }
        return List.copyOf(result);
    }

    /**
     * 按目标分页取历史记录（按发现时间倒序，供占星仪右栏“加载更早记录”用）。
     *
     * <p>可见范围与 {@link #entries(UUID, int)} 同一口径：共享模式查询全服索引，
     * 默认只查该玩家自己的表。右栏按「类型 + 目标」展示、不按维度过滤，这里保持一致。
     * 每次请求只排序一次当前可见的匹配项；记录数受配置上限约束。</p>
     *
     * @param playerId 玩家 UUID（共享模式下不参与过滤）
     * @param kind     搜索目标类型
     * @param target   搜索目标 ID
     * @param offset   已加载的目标记录条数（从该位置之后继续取）
     * @param limit    本页最多取多少条
     * @return 该目标的记录切片（按发现时间倒序）
     */
    public List<DiscoveryEntry> entriesForTarget(UUID playerId, SearchKind kind, ResourceLocation target,
                                                 int offset, int limit) {
        Iterable<DiscoveryEntry> source;
        if (Config.searchSharedDiscoveries) {
            source = globalIndex.values();
        } else {
            LinkedHashMap<String, DiscoveryEntry> entries = byPlayer.get(playerId);
            if (entries == null) {
                return List.of();
            }
            source = entries.values();
        }
        List<DiscoveryEntry> matched = new ArrayList<>();
        for (DiscoveryEntry entry : source) {
            if (entry.kind() == kind && entry.structureSet().equals(target)) {
                matched.add(entry);
            }
        }
        // 与 entries() 同一排序：时间倒序；同时间按源表顺序稳定排列
        matched.sort(Comparator.comparingLong(DiscoveryEntry::gameTime).reversed());
        int start = Math.max(0, offset);
        if (start >= matched.size() || limit <= 0) {
            return List.of();
        }
        int end = (int) Math.min(matched.size(), (long) start + limit);
        return List.copyOf(matched.subList(start, end));
    }
}
