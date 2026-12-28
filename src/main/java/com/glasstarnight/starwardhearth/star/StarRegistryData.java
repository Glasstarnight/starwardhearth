package com.glasstarnight.starwardhearth.star;

import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.flavor.AppliedFlavors;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 星引注册表：**正在工作的星核**的活跃索引，记录其身份、位置与星星信息。
 *
 * <p><b>谁是权威</b>：星星信息的权威载体是星核方块实体（{@link StarCoreBlockEntity}）——
 * 身份 UUID、创建者、自定义名、等级、公有私有都随方块落盘。本注册表只是“把此刻正在工作的
 * 星核汇总成一份可以远程查询 / 网络下发的索引”：观星要显示远处星核的星星，而那些区块往往
 * 没有加载，服务端读不到方块实体，因此必须有一份不依赖区块加载的坐标 + 名字副本。</p>
 *
 * <p><b>生命周期（与星核“工作与否”严格对齐）</b>：</p>
 * <ul>
 *     <li>星引激活 → 星核开始工作 → 登记一条；</li>
 *     <li>星引解除 → 星核停止工作 → <b>注销</b>（星空里看不到、不能传送），但星星信息
 *         仍留在方块实体里，重新激活即恢复；</li>
 *     <li>星核方块被精准采集破坏 → 方块实体销毁，但星星信息随物品走（身份不变），
 *         搬到别处重新激活后重新登记；</li>
 *     <li>星核方块被普通破坏 → 方块实体销毁 → 星星彻底消失。</li>
 * </ul>
 *
 * <p><b>身份 vs 坐标</b>：条目带唯一 {@code id}（UUID）。查询“某颗星”的身份一律用 id，
 * 坐标只用于定位与反查。玩家“已记录”清单同样按 **id** 存——这样同一坐标上星核被拆掉重建，
 * 新星核换了新 id，就不会沿用旧记录（否则会凭空看见别人的私有星引）。</p>
 *
 * <p><b>存储结构</b>：{@code 维度 ID → 坐标 → 档案}（任一时刻一个坐标只会有一台工作中的星核），
 * 外加 {@code id → 档案} 总索引供按身份精确查找。</p>
 *
 * <p><b>可见性与个人视图</b>：下发给某位玩家前按「公有 + 自己的 + 已记录」过滤，私有且
 * 未记录的星不泄露坐标；「已记录」按星核 id 存。另有两条**只影响该玩家**的个人视图——
 * 灰显（仍下发、画暗、不可传送）与移除（从星空移除、不再下发），不删全局记录，
 * 并计入快照指纹；{@code prune} 删记录时用 {@link #forgetOverrides} 清残留。</p>
 *
 * <p><b>另外两笔账也在这里</b>：被单独关掉星引领域的星核身份集合（{@code domainDisabled}，
 * 落盘、领域索引重建时跳过），以及每颗星的风味映射（运行时只走 {@link #setFlavors}；
 * 首次激活 / 旧存档补登记时由 {@code StarCoreBlock#registerStar} 走 {@code add} 一并带进来）。
 * 两条路变更都会 {@code revision++}，让领域索引重建。</p>
 *
 * <p><b>{@code prune}</b>：清理「记录在、方块确认已不是 star_core」的失效星星，支持只预览；
 * 维度未加载 / 读盘异常一律跳过。复制品检测用「该身份是否已登记在别处」判定，
 * 精准采集复制出的星核激活时会被换发新身份。</p>
 */
public class StarRegistryData extends SavedData {

    /** 存档内数据文件名（实际落盘为 {@code data/starwardhearth_stars.dat}）。 */
    public static final String DATA_NAME = "starwardhearth_stars";

    /** NBT 键：维度条目列表。 */
    private static final String KEY_DIMENSIONS = "dimensions";

    /** NBT 键：单个维度条目的维度 ID。 */
    private static final String KEY_DIMENSION = "dimension";

    /** NBT 键：单个维度条目里的星星档案列表（当前格式）。 */
    private static final String KEY_STARS = "stars";

    /** NBT 键：旧格式里单个维度条目的星核坐标数组（只为兼容旧存档读取）。 */
    private static final String KEY_POSITIONS = "positions";

    /** NBT 键：星核唯一身份 UUID。 */
    private static final String KEY_ID = "id";

    /** NBT 键：星星坐标（压缩后的长整型）。 */
    private static final String KEY_POS = "pos";

    /** NBT 键：星星创建者名字（用于拼默认名字）。 */
    private static final String KEY_OWNER = "owner";

    /** NBT 键：创建者 UUID 字符串（旧存档缺失时为空串，判定退回名字匹配）。 */
    private static final String KEY_OWNER_UUID = "ownerUuid";

    /** NBT 键：玩家自定义名字，空串表示未自定义。 */
    private static final String KEY_CUSTOM_NAME = "name";

    /** 日志记录器。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** NBT 键：星引等级（缺失时读作 0，由 {@link StarEntry} 兜底归一为 1）。 */
    private static final String KEY_LEVEL = "level";

    /** NBT 键：星核是否公有（缺失时读作 false = 私有）。 */
    private static final String KEY_PUBLIC = "public";

    /** NBT 键：星核身上挂着的风味（风味 ID → 等级）。 */
    private static final String KEY_FLAVORS = "flavors";

    /** NBT 键：玩家“已记录星核”清单（玩家 UUID → 星核身份集合）。 */
    private static final String KEY_DISCOVERED = "discovered";

    /** NBT 键：玩家主动忽略（灰显）的星核身份清单。 */
    private static final String KEY_IGNORED = "ignored";

    /** NBT 键：玩家从自己星空移除（个人隐藏）的星核身份清单。 */
    private static final String KEY_HIDDEN = "hidden";

    /** NBT 键：单条记录里的玩家 UUID。 */
    private static final String KEY_UUID = "uuid";

    /** NBT 键：单条记录里的星核身份集合（每个元素是一个 UUID 字符串）。 */
    private static final String KEY_IDS = "ids";

    /** NBT 键：被显式关闭了星引领域的星核身份集合（每个元素是一个 UUID 字符串）。 */
    private static final String KEY_DOMAIN_DISABLED = "domainDisabled";

    /** NBT 键：活跃星引的稳定度状态列表（只存正在工作的星引；未激活星引的状态在方块实体里）。 */
    private static final String KEY_STABILITY = "stability";

    /** NBT 键：稳定度列表条目里的状态子标签。 */
    private static final String KEY_STABILITY_STATE = "state";

    /** 可见快照指纹的初始种子（FNV-1a 的 64 位偏移基数）。 */
    private static final long FINGERPRINT_SEED = 0xCBF29CE484222325L;

    /** 可见快照指纹的混合乘数（FNV-1a 的 64 位素数）。 */
    private static final long FINGERPRINT_PRIME = 0x100000001B3L;

    /** 维度 ID → 该维度内“工作中星核”的“坐标 → 档案”映射（保持插入顺序，同步顺序稳定）。 */
    private final Map<ResourceLocation, Map<BlockPos, StarEntry>> starsByDimension = new HashMap<>();

    /** 星核身份 → 档案的总索引（按身份精确查找，跨维度同一份数据）。 */
    private final Map<UUID, StarEntry> starsById = new HashMap<>();

    /** 玩家 UUID → 该玩家“已记录”的星核身份集合（记录后即使星核私有也始终可见）。 */
    private final Map<UUID, Set<UUID>> discoveredByPlayer = new HashMap<>();

    /**
     * 玩家 UUID → 该玩家主动**忽略**（灰显）的星核身份集合。
     *
     * <p>灰显的星仍然下发、仍然在星空里，只是画得暗、长按不传送；仅影响这名玩家自己的视图，
     * 不碰注册表、不碰方块、不碰别人的星空。典型来源是“传送时发现星核已经不在了”的自动忽略。</p>
     */
    private final Map<UUID, Set<UUID>> ignoredByPlayer = new HashMap<>();

    /**
     * 玩家 UUID → 该玩家从自己星空**移除**（个人隐藏）的星核身份集合。
     *
     * <p>隐藏的星不再下发：这名玩家的星空里彻底看不到它，也传不过去。同样只影响自己。
     * 个人隐藏优先于忽略，恢复时两者一起清。</p>
     */
    private final Map<UUID, Set<UUID>> hiddenByPlayer = new HashMap<>();

    /**
     * 被显式关闭了星引领域的星核身份集合（缺省 = 开启，这里只记“关掉的那些”）。
     *
     * <p><b>为什么记在这里而不是方块实体里</b>：领域索引（{@code DomainIndex}）是从本注册表
     * 派生的，它刻意不加载区块——远处星核的方块实体读不到，开关必须存在于这份不依赖区块的
     * 数据里。</p>
     *
     * <p><b>为什么按 UUID 而不是坐标</b>：坐标只是“此刻长在哪儿”，同一颗星搬家后坐标会变。</p>
     *
     * <p><b>重激活会恢复默认开启</b>（作者确认）：星引每次激活时由 {@code StarCoreBlock}
     * 显式把它从本集合里移除，所以拆掉 / 搬走再激活不会继承旧的“关闭”状态。</p>
     */
    private final Set<UUID> domainsDisabled = new HashSet<>();

    /**
     * 活跃星引的稳定度状态（星核身份 → 值 / 下次变化刻 / 关闭锁存）。
     *
     * <p><b>为什么镜像在注册表</b>：伤害扣减与自然演变必须能在星核区块未加载时按“绝对经过
     * 时间”推进，方块实体读不到就会让远处星引卡住；这与 {@code domainsDisabled} 记在注册表
     * 而不是方块实体是同一个理由。星核解除结构时把这份状态回写到方块实体再删掉条目，
     * 因此未激活星引的数值仍跟随身份保存在方块实体 / 精准采集物品上。</p>
     */
    private final Map<UUID, StabilityState> stabilityById = new HashMap<>();

    /**
     * 内存版本号：登记 / 注销 / 档案内容变化 / 领域开关变化时自增一次。
     *
     * <p>只用于让派生缓存知道“注册表变了、该重建了”（当前唯一使用者是
     * {@code DomainIndex} 的星引领域索引）。**刻意不落盘**：它只是一份进程内的“脏标记”，
     * 重启后从 0 重新开始，缓存侧用 {@code Long.MIN_VALUE} 作初始值，第一次查询必然重建。</p>
     */
    private long revision;

    /**
     * 从主世界的维度数据存储中取出注册表，不存在时自动创建。
     *
     * <p>所有维度共用主世界这一份数据，避免每个维度各存一份、同步时还要合并。</p>
     *
     * @param server 当前服务器实例
     * @return 全局唯一的星引注册表
     */
    public static StarRegistryData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage()
                .computeIfAbsent(StarRegistryData::load, StarRegistryData::new, DATA_NAME);
    }

    /**
     * 从某个维度的世界取出全局星引注册表。
     *
     * @param level 任意服务端维度
     * @return 全局唯一的星引注册表
     */
    public static StarRegistryData get(ServerLevel level) {
        return get(level.getServer());
    }

    /**
     * 从 NBT 还原注册表（由 {@link #get(MinecraftServer)} 在首次访问时调用）。
     *
     * <p>兼容三种历史格式：当前格式（含 id / ownerUuid / public）、早期“只有名字”格式、
     * 最早期“只有坐标”格式。缺失的身份一律现场补一个新 UUID（旧存档的星核在下次激活时会
     * 从方块实体取到自己的 id 并覆盖，因此补的是一次性兜底值）。</p>
     *
     * @param tag 存档中的 NBT 标签
     * @return 还原后的注册表
     */
    public static StarRegistryData load(CompoundTag tag) {
        StarRegistryData data = new StarRegistryData();
        ListTag dimensionList = tag.getList(KEY_DIMENSIONS, Tag.TAG_COMPOUND);
        for (int i = 0; i < dimensionList.size(); i++) {
            CompoundTag dimensionTag = dimensionList.getCompound(i);
            // 维度 ID 解析失败（存档损坏或维度被移除）时直接跳过，避免整个存档读不出来
            ResourceLocation dimension = ResourceLocation.tryParse(dimensionTag.getString(KEY_DIMENSION));
            if (dimension == null) {
                continue;
            }
            Map<BlockPos, StarEntry> entries = new LinkedHashMap<>();
            // 新格式：带身份 / 名字 / 公有标志的完整档案
            ListTag starList = dimensionTag.getList(KEY_STARS, Tag.TAG_COMPOUND);
            for (int j = 0; j < starList.size(); j++) {
                CompoundTag starTag = starList.getCompound(j);
                BlockPos pos = BlockPos.of(starTag.getLong(KEY_POS));
                UUID id = parseUuid(starTag.getString(KEY_ID));
                // 旧存档没有 id：补一个随机身份，避免与其它条目撞成同一颗
                if (id == null) {
                    id = UUID.randomUUID();
                }
                entries.put(pos, new StarEntry(id, pos,
                        starTag.getString(KEY_OWNER), starTag.getString(KEY_OWNER_UUID),
                        starTag.getString(KEY_CUSTOM_NAME), starTag.getInt(KEY_LEVEL),
                        starTag.getBoolean(KEY_PUBLIC),
                        AppliedFlavors.load(starTag, KEY_FLAVORS).levels()));
            }
            // 旧格式：只有坐标数组，没有名字信息
            long[] packedPositions = dimensionTag.getLongArray(KEY_POSITIONS);
            for (long packed : packedPositions) {
                BlockPos pos = BlockPos.of(packed);
                entries.putIfAbsent(pos,
                        StarEntry.created(UUID.randomUUID(), pos, "", "", 1));
            }
            if (!entries.isEmpty()) {
                data.starsByDimension.put(dimension, entries);
            }
        }
        // 玩家“已记录”清单：按星核身份（UUID）存
        ListTag discoveredList = tag.getList(KEY_DISCOVERED, Tag.TAG_COMPOUND);
        for (int i = 0; i < discoveredList.size(); i++) {
            CompoundTag playerTag = discoveredList.getCompound(i);
            UUID playerUuid = parseUuid(playerTag.getString(KEY_UUID));
            if (playerUuid == null) {
                continue;
            }
            ListTag idList = playerTag.getList(KEY_IDS, Tag.TAG_STRING);
            Set<UUID> ids = new HashSet<>();
            for (int j = 0; j < idList.size(); j++) {
                UUID id = parseUuid(idList.getString(j));
                if (id != null) {
                    ids.add(id);
                }
            }
            if (!ids.isEmpty()) {
                data.discoveredByPlayer.put(playerUuid, ids);
            }
        }
        // 个人忽略（灰显）与个人隐藏（从星空移除）：与“已记录”同一套“玩家 → 星核身份集合”结构
        data.ignoredByPlayer.putAll(readPlayerIds(tag, KEY_IGNORED));
        data.hiddenByPlayer.putAll(readPlayerIds(tag, KEY_HIDDEN));
        // 关闭了星引领域的星核身份集合：缺省为空 = 全部开启
        ListTag domainDisabledList = tag.getList(KEY_DOMAIN_DISABLED, Tag.TAG_STRING);
        for (int i = 0; i < domainDisabledList.size(); i++) {
            UUID id = parseUuid(domainDisabledList.getString(i));
            if (id != null) {
                data.domainsDisabled.add(id);
            }
        }
        // 活跃星引的稳定度状态；旧存档没有这个列表时留空，首次启用机制后再按初始值建立
        ListTag stabilityList = tag.getList(KEY_STABILITY, Tag.TAG_COMPOUND);
        for (int i = 0; i < stabilityList.size(); i++) {
            CompoundTag entryTag = stabilityList.getCompound(i);
            UUID id = parseUuid(entryTag.getString(KEY_ID));
            StabilityState state = StabilityState.readFrom(entryTag.getCompound(KEY_STABILITY_STATE));
            if (id != null && state != null) {
                data.stabilityById.put(id, state);
            }
        }
        data.rebuildIdIndex();
        // 只保留活跃星引的状态；未激活星引的数值在方块实体里，注册表里的孤儿条目不能继续落盘
        data.stabilityById.keySet().removeIf(id -> !data.starsById.containsKey(id));
        return data;
    }

    /**
     * 把注册表写入 NBT。
     *
     * @param tag 待写入的 NBT 标签
     * @return 写入完成的 NBT 标签
     */
    @Override
    @Nonnull
    public CompoundTag save(@Nonnull CompoundTag tag) {
        ListTag dimensionList = new ListTag();
        starsByDimension.forEach((dimension, entries) -> {
            CompoundTag dimensionTag = new CompoundTag();
            dimensionTag.putString(KEY_DIMENSION, dimension.toString());
            ListTag starList = new ListTag();
            entries.values().forEach(entry -> {
                CompoundTag starTag = new CompoundTag();
                starTag.putString(KEY_ID, entry.id().toString());
                starTag.putLong(KEY_POS, entry.pos().asLong());
                starTag.putString(KEY_OWNER, entry.owner());
                starTag.putString(KEY_OWNER_UUID, entry.ownerUuid());
                starTag.putString(KEY_CUSTOM_NAME, entry.customName());
                starTag.putInt(KEY_LEVEL, entry.level());
                starTag.putBoolean(KEY_PUBLIC, entry.publicFlag());
                AppliedFlavors.of(entry.flavors()).save(starTag, KEY_FLAVORS);
                starList.add(starTag);
            });
            dimensionTag.put(KEY_STARS, starList);
            dimensionList.add(dimensionTag);
        });
        tag.put(KEY_DIMENSIONS, dimensionList);
        // 玩家“已记录”清单随存档落盘：记录是低频操作，但必须持久，否则重启后私有星核全“失联”
        ListTag discoveredList = new ListTag();
        discoveredByPlayer.forEach((playerUuid, ids) -> {
            CompoundTag playerTag = new CompoundTag();
            playerTag.putString(KEY_UUID, playerUuid.toString());
            ListTag idList = new ListTag();
            for (UUID id : ids) {
                idList.add(StringTag.valueOf(id.toString()));
            }
            playerTag.put(KEY_IDS, idList);
            discoveredList.add(playerTag);
        });
        tag.put(KEY_DISCOVERED, discoveredList);
        // 个人忽略 / 个人隐藏同样要落盘：它们决定玩家自己的星空里看得见、传得动哪些星
        writePlayerIds(tag, KEY_IGNORED, ignoredByPlayer);
        writePlayerIds(tag, KEY_HIDDEN, hiddenByPlayer);
        // 关闭了星引领域的星核身份：低频数据，直接按字符串列表落盘（顺序无关）
        ListTag domainDisabledList = new ListTag();
        for (UUID id : domainsDisabled) {
            domainDisabledList.add(StringTag.valueOf(id.toString()));
        }
        tag.put(KEY_DOMAIN_DISABLED, domainDisabledList);
        // 活跃星引的稳定度状态：与领域开关同级的低频 / 小数据量
        ListTag stabilityList = new ListTag();
        stabilityById.forEach((id, state) -> {
            CompoundTag entryTag = new CompoundTag();
            entryTag.putString(KEY_ID, id.toString());
            CompoundTag stateTag = new CompoundTag();
            state.writeTo(stateTag);
            entryTag.put(KEY_STABILITY_STATE, stateTag);
            stabilityList.add(entryTag);
        });
        tag.put(KEY_STABILITY, stabilityList);
        return tag;
    }

    /**
     * 从字符串解析 UUID。
     *
     * @param raw UUID 字符串
     * @return 解析成功返回 UUID；格式非法时返回 {@code null}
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
     * 重建“身份 → 档案”总索引（加载与每次写入后调用，保证两份数据一致）。
     */
    /**
     * 读取“玩家 UUID → 星核身份集合”的表（忽略 / 隐藏与“已记录”共用同一 NBT 结构）。
     *
     * @param tag 存档标签
     * @param key 表键名
     * @return 玩家 UUID → 星核身份集合；空表返回空映射
     */
    private static Map<UUID, Set<UUID>> readPlayerIds(CompoundTag tag, String key) {
        Map<UUID, Set<UUID>> result = new HashMap<>();
        ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag playerTag = list.getCompound(i);
            UUID playerUuid = parseUuid(playerTag.getString(KEY_UUID));
            if (playerUuid == null) {
                continue;
            }
            ListTag idList = playerTag.getList(KEY_IDS, Tag.TAG_STRING);
            Set<UUID> ids = new HashSet<>();
            for (int j = 0; j < idList.size(); j++) {
                UUID id = parseUuid(idList.getString(j));
                if (id != null) {
                    ids.add(id);
                }
            }
            if (!ids.isEmpty()) {
                result.put(playerUuid, ids);
            }
        }
        return result;
    }

    /**
     * 把“玩家 UUID → 星核身份集合”的表写入 NBT。
     *
     * @param tag   待写入的标签
     * @param key   表键名
     * @param table 玩家 UUID → 星核身份集合
     */
    private static void writePlayerIds(CompoundTag tag, String key, Map<UUID, Set<UUID>> table) {
        ListTag list = new ListTag();
        table.forEach((playerUuid, ids) -> {
            CompoundTag playerTag = new CompoundTag();
            playerTag.putString(KEY_UUID, playerUuid.toString());
            ListTag idList = new ListTag();
            for (UUID id : ids) {
                idList.add(StringTag.valueOf(id.toString()));
            }
            playerTag.put(KEY_IDS, idList);
            list.add(playerTag);
        });
        tag.put(key, list);
    }

    private void rebuildIdIndex() {
        starsById.clear();
        for (Map<BlockPos, StarEntry> entries : starsByDimension.values()) {
            for (StarEntry entry : entries.values()) {
                starsById.put(entry.id(), entry);
            }
        }
    }

    /**
     * 登记一台正在工作的星核（星引刚激活），或就地更新它的档案。
     *
     * <p><b>同一个坐标、同一个身份再次登记时不是简单的“已存在”</b>：星引等级由结构 JSON
     * 定义、每次激活按当时匹配到的结构重算，所以同一颗星换了一套更高级的祭坛重新激活后，
     * 注册表里的等级必须跟着变——占星仪的搜索半径与星引领域半径都读这个等级。
     * 因此这里把“内容有变化”当作一次更新：覆盖档案并让版本号自增，让派生缓存重建。
     * 内容完全一致时才什么都不做。</p>
     *
     * @param level  星核所在的服务端维度
     * @param entry  已经带有身份与星星信息的档案（来自星核方块实体）
     * @return 有新增或内容有更新返回 {@code true}；档案与已登记内容完全一致返回 {@code false}
     */
    public boolean add(ServerLevel level, StarEntry entry) {
        Map<BlockPos, StarEntry> entries = starsByDimension
                .computeIfAbsent(level.dimension().location(), key -> new LinkedHashMap<>());
        BlockPos key = entry.pos().immutable();
        // 同一台星核重复激活只保留一条；同一坐标被别的星核占用时以新星核为准（旧星核已被破坏）
        StarEntry existing = entries.get(key);
        if (existing != null && existing.id().equals(entry.id())) {
            if (existing.equals(entry)) {
                return false;
            }
            // 身份没变、内容变了（典型是换了更高级的结构重新激活）：就地覆盖，并让缓存重建。
            // 名字 / 公有位也可能在这里更新——它们不影响领域，但让注册表始终与方块实体一致。
            entries.put(key, entry);
            starsById.put(entry.id(), entry);
            revision++;
            setDirty();
            return true;
        }
        if (existing != null) {
            // 同一坐标换了新身份：旧身份已不在这颗星球上，必须从总索引里清掉，
            // 否则 byId 会一直指向一个已经不存在的位置，传送校验会拿到过期坐标。
            starsById.remove(existing.id());
            // 旧身份连同它的稳定度一起消失；不能留给恰好使用同一坐标的新星核
            stabilityById.remove(existing.id());
        }
        entries.put(key, entry);
        starsById.put(entry.id(), entry);
        revision++;
        setDirty();
        return true;
    }

    /**
     * 清理「记录还在、星核方块已经不在了」的失效星星（幽灵星引）。
     *
     * <p><b>为什么需要</b>：星星记录与星核方块是两份数据——记录在本 SavedData 里，方块在区块里。
     * 正常情况下破坏星核会走 {@code onRemove} 注销，但下面这些情况会只留下记录：旧版本的结构重写
     * 挪走了旧方块、维度数据被外部删除（服务器删 DIM1）、存档被回档/复制、方块被数据包或命令
     * 以不触发 {@code onRemove} 的方式替换。结果就是星空里还挂着一颗星，传送过去却没有星引。</p>
     *
     * <p><b>只删能确认失效的</b>：维度没加载时无法判断（返回 {@code null}），整张表跳过不删——
     * 否则一个从未去过的末地会被误清空。方块检查会按需读盘/生成目标区块，记录很多时可能耗时，
     * 所以做成 op 命令由服主主动触发，而不是每次启动都跑。</p>
     *
     * <p><b>可先预览再执行</b>：{@code dryRun = true} 时只统计、只打日志，一条都不删。
     * 删除记录不可逆（方块恢复后需要重新激活星核才会重新登记），先用预览确认名单再执行更稳妥。</p>
     *
     * @param server 服务端实例（用来按维度取已加载的 {@link ServerLevel}）
     * @param dryRun 为 {@code true} 时只列出候选，不实际删除
     * @return 清理结果（删掉/将要删掉几条、跳过几个未加载维度）
     */
    public PruneResult prune(MinecraftServer server, boolean dryRun) {
        int removed = 0;
        int skipped = 0;
        for (ResourceLocation dimension : new ArrayList<>(starsByDimension.keySet())) {
            Map<BlockPos, StarEntry> entries = starsByDimension.get(dimension);
            if (entries == null) {
                continue;
            }
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
            if (level == null) {
                // 维度这次没加载：判断不了方块在不在，整张表留着
                skipped++;
                continue;
            }
            for (BlockPos pos : new ArrayList<>(entries.keySet())) {
                boolean present;
                try {
                    // getBlockState 会按需加载区块。读盘异常（区块文件损坏、IO 抖动）
                    // 必须当“判断不了”跳过，绝不能当成“方块没了”——否则一次读盘抖动
                    // 就会把整片正常星核的记录清空，而记录删掉是不可逆的。
                    present = level.getBlockState(pos).is(ModBlocks.STAR_CORE.get());
                } catch (RuntimeException e) {
                    continue;
                }
                if (present) {
                    continue;
                }
                StarEntry entry = entries.get(pos);
                if (entry == null) {
                    continue;
                }
                // 每条候选都留痕：服主事后能查是哪颗星、在哪个坐标被判定失效
                LOGGER.info("[StarwardHearth] prune {}星核 {} 于 {} {} 已不存在（{}）",
                        dryRun ? "预览：" : "删除", entry.id(), dimension, pos.toShortString(),
                        dryRun ? "未实际删除" : "已删除");
                removed++;
                if (!dryRun) {
                    entries.remove(pos);
                    starsById.remove(entry.id());
                    stabilityById.remove(entry.id());
                    forgetDiscovered(entry.id());
                    // 记录没了，个人忽略 / 隐藏表里的这个 id 也没有意义了，一起清掉
                    forgetOverrides(entry.id());
                }
            }
            if (!dryRun && entries.isEmpty()) {
                starsByDimension.remove(dimension);
            }
        }
        if (!dryRun && removed > 0) {
            revision++;
            setDirty();
        }
        return new PruneResult(removed, skipped);
    }

    /**
     * 从所有玩家的「已发现」集合里移除某个星核身份。
     *
     * @param id 已失效星核的身份
     */
    private void forgetDiscovered(UUID id) {
        for (Set<UUID> ids : discoveredByPlayer.values()) {
            ids.remove(id);
        }
    }

    /**
     * 一次清理的结果。
     *
     * @param removed          实际删掉的失效星星数量
     * @param skippedDimensions 因为维度未加载而无法检查、被跳过的维度数量
     */
    public record PruneResult(int removed, int skippedDimensions) {
    }

    /**
     * 注销某台正在工作的星核（星引被解除，或星核方块被破坏）。
     *
     * @param level 星核所在的服务端维度
     * @param pos   星核坐标
     * @return 确实移除了记录返回 {@code true}
     */
    public boolean remove(ServerLevel level, BlockPos pos) {
        Map<BlockPos, StarEntry> entries = starsByDimension.get(level.dimension().location());
        if (entries == null) {
            return false;
        }
        StarEntry removed = entries.remove(pos);
        if (removed == null) {
            return false;
        }
        // 流水线：先把活跃镜像里的稳定度写回方块实体（解除结构时身份/数值都要保留），
        // 再从注册表删掉镜像条目。普通破坏时方块实体会随之销毁，这次回写无害。
        StabilityState stability = stabilityById.remove(removed.id());
        if (stability != null && level.getBlockEntity(pos) instanceof StarCoreBlockEntity core) {
            core.setStabilityState(stability);
        }
        starsById.remove(removed.id());
        // 空映射没有保存价值，顺手清掉，避免 NBT 里留下空维度条目
        if (entries.isEmpty()) {
            starsByDimension.remove(level.dimension().location());
        }
        revision++;
        setDirty();
        return true;
    }

    /**
     * 当前注册表的版本号（内存计数，不落盘）。
     *
     * <p>派生缓存（星引领域索引）靠它判断“注册表变过没有”：每次登记 / 注销 / 档案更新都会
     * 自增一次，缓存侧记下上次看到的版本，对不上就重建。数值本身没有业务含义，只用于比较相等。</p>
     *
     * @return 版本号（只增不减）
     */
    public long revision() {
        return revision;
    }

    /**
     * 判断某颗星是否关掉了星引领域。
     *
     * @param id 星核身份
     * @return 被显式关闭返回 {@code true}；从未关闭（默认开启）返回 {@code false}
     */
    public boolean isDomainDisabled(UUID id) {
        return domainsDisabled.contains(id);
    }

    /**
     * 开关某颗星的星引领域，并让派生缓存（领域索引）重建。
     *
     * <p>只改这份注册表与落盘标记，不碰 {@link StarEntry}——领域是纯服务端规则，客户端只需在
     * 改名界面里看到当前状态，那由打开界面的网络包单独携带，不必进星空同步。</p>
     *
     * @param id      星核身份
     * @param enabled {@code true} 开启（从集合里移除），{@code false} 关闭（加入集合）
     * @return 状态确实变了返回 {@code true}；原本就是这个状态返回 {@code false}
     */
    public boolean setDomainEnabled(UUID id, boolean enabled) {
        boolean changed = enabled ? domainsDisabled.remove(id) : domainsDisabled.add(id);
        if (changed) {
            revision++;
            setDirty();
        }
        return changed;
    }

    /**
     * 取某颗活跃星引的稳定度状态。
     *
     * @param id 星核身份
     * @return 状态；没有记录（旧存档 / 未激活）时返回 {@code null}
     */
    @Nullable
    public StabilityState stability(UUID id) {
        return stabilityById.get(id);
    }

    /**
     * 写入某颗活跃星引的稳定度状态。
     *
     * <p>只有“是否关闭”发生变化时才让 {@link #revision()} 自增——领域索引只关心领域是否
     * 存在，数值每掉一点就重建索引会把战斗中的每次伤害都变成一次全量重建。数值变化仍需
     * {@link #setDirty()} 落盘。</p>
     *
     * @param id    星核身份
     * @param state 新状态
     * @return 内容确实变化返回 {@code true}
     */
    public boolean setStability(UUID id, StabilityState state) {
        if (state == null) {
            return false;
        }
        StabilityState old = stabilityById.get(id);
        if (state.equals(old)) {
            return false;
        }
        stabilityById.put(id, state);
        boolean closedChanged = old == null || old.closed() != state.closed();
        if (closedChanged) {
            revision++;
        }
        setDirty();
        return true;
    }

    /**
     * 判断某颗星的领域当前是否真正生效（手动开关与稳定度关闭都算）。
     *
     * <p>{@link #isDomainDisabled} 只表示“所有者手动关掉”的那一票；这里的口径才是领域索引、
     * 星空几何与公开 API 真正要展示的“领域是否开着”。稳定度开关关闭机制时，稳定度关闭的
     * 锁存不参与判定（关闭机制就完全回到旧行为）。</p>
     *
     * @param id 星核身份
     * @return 领域生效返回 {@code true}
     */
    public boolean isDomainActive(UUID id) {
        if (domainsDisabled.contains(id)) {
            return false;
        }
        if (!Config.stabilityEnabled) {
            return true;
        }
        StabilityState state = stabilityById.get(id);
        return state == null || !state.closed();
    }

    /**
     * 判断某个维度里的某颗星核是否正在工作（已登记）。
     *
     * @param dimension 星核所在维度 ID
     * @param pos       星核坐标
     * @return 已登记返回 {@code true}
     */
    public boolean contains(ResourceLocation dimension, BlockPos pos) {
        Map<BlockPos, StarEntry> entries = starsByDimension.get(dimension);
        return entries != null && entries.containsKey(pos);
    }

    /**
     * 按坐标取出某台工作中星核的档案。
     *
     * @param level 星核所在的服务端维度
     * @param pos   星核坐标
     * @return 星星档案；该坐标没有工作中的星核时返回 {@code null}
     */
    @Nullable
    public StarEntry star(ServerLevel level, BlockPos pos) {
        return star(level.dimension().location(), pos);
    }

    /**
     * 按坐标取出某台工作中星核的档案（跨维度查询入口）。
     *
     * @param dimension 星核所在维度 ID
     * @param pos       星核坐标
     * @return 星星档案；该坐标没有工作中的星核时返回 {@code null}
     */
    @Nullable
    public StarEntry star(ResourceLocation dimension, BlockPos pos) {
        Map<BlockPos, StarEntry> entries = starsByDimension.get(dimension);
        return entries == null ? null : entries.get(pos);
    }

    /**
     * 按**身份**取出档案（身份是唯一标识，跨维度也不会取错）。
     *
     * @param id 星核身份
     * @return 星星档案；该星核不在此刻的活跃索引里时返回 {@code null}
     */
    @Nullable
    public StarEntry byId(UUID id) {
        return starsById.get(id);
    }

    /**
     * 判断某个身份是否已经登记在**别处**（别的坐标或别的维度），供精准采集复制品检测。
     *
     * <p>精准采集让“星星身份”可以跟着星核物品搬家，于是复制物品（创造模式中键、命令克隆 NBT、
     * 存档回档）会造出两台共用同一个 {@code starId} 的星核。注册表的“身份 → 档案”总索引只存
     * 一条，两条同 id 记录会互相覆盖，表现为“观星里选中的星”和“实际传送到的坐标”错位。
     * 激活时用本方法识别“这一台是复制品”，给它换发新身份。</p>
     *
     * <p>“原坐标拆掉重装”不会命中：破坏时 {@code onRemove} 已把旧条目注销，登记表里查不到
     * 同 id，于是这颗星星能带着原身份与别人的记录顺利回到原位。</p>
     *
     * @param id        星核身份
     * @param dimension 本次激活所在维度
     * @param pos       本次激活所在坐标
     * @return 该身份已登记在其它坐标或其它维度时返回 {@code true}
     */
    public boolean isRegisteredElsewhere(UUID id, ResourceLocation dimension, BlockPos pos) {
        StarEntry entry = starsById.get(id);
        if (entry == null) {
            return false;
        }
        // 同维度 + 同坐标 = 同一台星核重新激活，不算“别处”
        return !entry.pos().equals(pos.immutable()) || !isInDimension(dimension, entry);
    }

    /**
     * 判断某条档案是否位于指定维度。
     *
     * <p>{@code starsById} 只存档案不存维度，因此要拿维度反查一次分表：档案对象是同一份引用，
     * 用身份比较即可（identity 比较，不必 O(n) 深比）。</p>
     *
     * @param dimension 维度 ID
     * @param entry     待查档案
     * @return 该档案确实登记在这个维度里时返回 {@code true}
     */
    private boolean isInDimension(ResourceLocation dimension, StarEntry entry) {
        Map<BlockPos, StarEntry> entries = starsByDimension.get(dimension);
        if (entries == null) {
            return false;
        }
        StarEntry found = entries.get(entry.pos());
        return found != null && found.id().equals(entry.id());
    }

    /**
     * 覆盖一颗星星的风味映射（附加 / 升级 / 洗掉风味后调用）。
     *
     * <p><b>为什么必须走这里、不能只改方块实体</b>：星引领域索引
     * （{@code DomainIndex}）是从本注册表派生的，它刻意不加载区块——远处星核的方块实体
     * 读不到。风味决定领域半径 / 规则 / 玩家状态，因此必须同步进这份不依赖区块的数据，
     * 并让 {@link #revision()} 自增触发索引重建。</p>
     *
     * @param level   星核所在的服务端维度
     * @param pos     星核坐标
     * @param flavors 新的风味映射（风味 ID → 等级）
     * @return 内容确实变了返回 {@code true}
     */
    public boolean setFlavors(ServerLevel level, BlockPos pos, Map<ResourceLocation, Integer> flavors) {
        Map<BlockPos, StarEntry> entries = starsByDimension.get(level.dimension().location());
        if (entries == null) {
            return false;
        }
        StarEntry entry = entries.get(pos);
        if (entry == null) {
            return false;
        }
        StarEntry updated = entry.withFlavors(flavors);
        if (updated == entry) {
            return false;
        }
        entries.put(pos, updated);
        starsById.put(updated.id(), updated);
        revision++;
        setDirty();
        return true;
    }

    /**
     * 查询一颗星星的风味映射。
     *
     * @param level 星核所在的服务端维度
     * @param pos   星核坐标
     * @return 风味映射；该坐标没有工作中的星核时返回空映射
     */
    public Map<ResourceLocation, Integer> flavorsAt(ServerLevel level, BlockPos pos) {
        StarEntry entry = star(level, pos);
        return entry == null ? Map.of() : entry.flavors();
    }

    /**
     * 修改一颗星星的名字。
     *
     * @param level      星核所在的服务端维度
     * @param pos        星核坐标
     * @param customName 新的自定义名字（会经 {@link StarEntry#sanitize(String)} 清洗）
     * @return 修改成功返回 {@code true}；该坐标没有工作中的星核时返回 {@code false}
     */
    public boolean rename(ServerLevel level, BlockPos pos, String customName) {
        Map<BlockPos, StarEntry> entries = starsByDimension.get(level.dimension().location());
        if (entries == null) {
            return false;
        }
        StarEntry entry = entries.get(pos);
        if (entry == null) {
            return false;
        }
        StarEntry updated = entry.withCustomName(customName);
        entries.put(pos, updated);
        starsById.put(updated.id(), updated);
        setDirty();
        return true;
    }

    /**
     * 修改一颗星星的公有 / 私有标志。
     *
     * @param level      星核所在的服务端维度
     * @param pos        星核坐标
     * @param publicFlag 新的公有标志
     * @return 修改成功返回 {@code true}；该坐标没有工作中的星核时返回 {@code false}
     */
    public boolean setPublic(ServerLevel level, BlockPos pos, boolean publicFlag) {
        Map<BlockPos, StarEntry> entries = starsByDimension.get(level.dimension().location());
        if (entries == null) {
            return false;
        }
        StarEntry entry = entries.get(pos);
        if (entry == null) {
            return false;
        }
        if (entry.publicFlag() == publicFlag) {
            // 值未变化，不标脏也不广播，避免无意义的全量下发
            return true;
        }
        StarEntry updated = entry.withPublic(publicFlag);
        entries.put(pos, updated);
        starsById.put(updated.id(), updated);
        setDirty();
        return true;
    }

    /**
     * 记录一台星核给指定玩家（“发现”）。
     *
     * <p>按**星核身份**记录，不按坐标：同一地点星核被拆掉重建后会换新身份，旧记录自然失效，
     * 不会沿用“已记录”状态去偷看别人的私有星核。</p>
     *
     * @param playerUuid 玩家 UUID
     * @param id         星核身份
     * @return 本次确实新增了记录返回 {@code true}；已经记录过则返回 {@code false}
     */
    public boolean discover(UUID playerUuid, UUID id) {
        Set<UUID> ids = discoveredByPlayer.computeIfAbsent(playerUuid, k -> new HashSet<>());
        boolean added = ids.add(id);
        if (added) {
            setDirty();
        }
        return added;
    }

    /**
     * 查询某玩家是否已经记录过指定星核。
     *
     * @param playerUuid 玩家 UUID
     * @param id         星核身份
     * @return 已记录返回 {@code true}
     */
    public boolean hasDiscovered(UUID playerUuid, UUID id) {
        Set<UUID> ids = discoveredByPlayer.get(playerUuid);
        return ids != null && ids.contains(id);
    }

    /**
     * 判断某玩家是否把某颗星设为**忽略（灰显）**——灰显的星仍然可见，但不能传送。
     *
     * @param playerUuid 玩家 UUID
     * @param id         星核身份
     * @return 灰显或已隐藏时返回 {@code true}
     */
    public boolean isIgnored(UUID playerUuid, UUID id) {
        Set<UUID> ignored = ignoredByPlayer.get(playerUuid);
        if (ignored != null && ignored.contains(id)) {
            return true;
        }
        Set<UUID> hidden = hiddenByPlayer.get(playerUuid);
        return hidden != null && hidden.contains(id);
    }

    /**
     * 判断某玩家是否把某颗星从自己星空**移除**（个人隐藏）。
     *
     * @param playerUuid 玩家 UUID
     * @param id         星核身份
     * @return 已隐藏时返回 {@code true}
     */
    public boolean isHidden(UUID playerUuid, UUID id) {
        Set<UUID> hidden = hiddenByPlayer.get(playerUuid);
        return hidden != null && hidden.contains(id);
    }

    /**
     * 设置某颗星对该玩家的“忽略（灰显）”状态。
     *
     * <p>只改个人视图：不删记录、不碰方块、不影响别人的星空。灰显变化会让该玩家的星空
     * 快照指纹变化，从而触发一次重发（客户端据此重画暗色与长按行为）。</p>
     *
     * @param playerUuid 玩家 UUID
     * @param id         星核身份
     * @param ignored    为 {@code true} 时记为灰显，{@code false} 时取消
     * @return 状态确实发生变化返回 {@code true}
     */
    public boolean setIgnored(UUID playerUuid, UUID id, boolean ignored) {
        if (ignored) {
            boolean added = ignoredByPlayer.computeIfAbsent(playerUuid, key -> new HashSet<>()).add(id);
            if (added) {
                setDirty();
            }
            return added;
        }
        Set<UUID> ids = ignoredByPlayer.get(playerUuid);
        boolean removed = ids != null && ids.remove(id);
        if (removed) {
            if (ids.isEmpty()) {
                ignoredByPlayer.remove(playerUuid);
            }
            setDirty();
        }
        return removed;
    }

    /**
     * 设置某颗星对该玩家的“个人隐藏（从星空移除）”状态。
     *
     * <p>隐藏优先于灰显：升级为隐藏时顺手把灰显项清掉，避免两张表同时记同一颗星。</p>
     *
     * @param playerUuid 玩家 UUID
     * @param id         星核身份
     * @param hidden     为 {@code true} 时隐藏，{@code false} 时恢复显示
     * @return 状态确实发生变化返回 {@code true}
     */
    public boolean setHidden(UUID playerUuid, UUID id, boolean hidden) {
        if (hidden) {
            boolean added = hiddenByPlayer.computeIfAbsent(playerUuid, key -> new HashSet<>()).add(id);
            Set<UUID> ignored = ignoredByPlayer.get(playerUuid);
            if (ignored != null) {
                ignored.remove(id);
                if (ignored.isEmpty()) {
                    ignoredByPlayer.remove(playerUuid);
                }
            }
            if (added) {
                setDirty();
            }
            return added;
        }
        Set<UUID> ids = hiddenByPlayer.get(playerUuid);
        boolean removed = ids != null && ids.remove(id);
        if (removed) {
            if (ids.isEmpty()) {
                hiddenByPlayer.remove(playerUuid);
            }
            setDirty();
        }
        return removed;
    }

    /**
     * 取某玩家“灰显”的星核身份集合（已隐藏的不在里面）。
     *
     * <p>快照下发时用：这些星照常下发，但客户端会把它们画成暗色、长按不传送。</p>
     *
     * @param playerUuid 玩家 UUID
     * @return 不可变集合；没有灰显星时为空集合
     */
    public Set<UUID> ignoredIds(UUID playerUuid) {
        Set<UUID> ids = ignoredByPlayer.get(playerUuid);
        if (ids == null || ids.isEmpty()) {
            return Set.of();
        }
        Set<UUID> visible = new HashSet<>(ids);
        Set<UUID> hidden = hiddenByPlayer.get(playerUuid);
        if (hidden != null) {
            visible.removeAll(hidden);
        }
        return Set.copyOf(visible);
    }

    /**
     * 清理某个星核身份在所有玩家忽略 / 隐藏表里的残留（记录被删除时调用）。
     *
     * @param id 已失效的星核身份
     */
    public void forgetOverrides(UUID id) {
        for (Map<UUID, Set<UUID>> table : List.of(ignoredByPlayer, hiddenByPlayer)) {
            table.values().forEach(ids -> ids.remove(id));
        }
    }

    /**
     * 按“该玩家可见”过滤某个维度里的星星档案。
     *
     * <p>可见性 = 公有 或 是所有者 或 已记录。私有且未记录的星星不会下发到该玩家的客户端，
     * 因此它既看不见、也选不中、更传不过去。</p>
     *
     * @param playerUuid 玩家 UUID 字符串
     * @param playerName 玩家名字（旧存档缺 UUID 时用于所有权退回判定）
     * @param dimension  维度 ID
     * @return 该玩家可见的档案列表；没有可见星星时为空列表
     */
    public List<StarEntry> visibleStarsIn(UUID playerUuid, String playerName, ResourceLocation dimension) {
        Map<BlockPos, StarEntry> entries = starsByDimension.get(dimension);
        if (entries == null) {
            return List.of();
        }
        List<StarEntry> visible = new ArrayList<>();
        for (StarEntry entry : entries.values()) {
            // 个人隐藏的星不下发：这名玩家的星空里彻底看不到它（灰显的仍下发，只是暗色）
            if (isHidden(playerUuid, entry.id())) {
                continue;
            }
            boolean discovered = hasDiscovered(playerUuid, entry.id());
            if (entry.isVisibleTo(playerUuid.toString(), playerName, discovered)) {
                visible.add(entry);
            }
        }
        return List.copyOf(visible);
    }

    /**
     * 统计该玩家夜空中**可以传送**的星核数量（引路星不在本注册表里，天然不计入）。
     *
     * <p>口径与星空显示一致：可见性按「公有 + 自己的 + 已记录」过滤；个人隐藏的不出现，
     * 灰显的不能传送；观星时脚下那台星核在当前维度会被排除。跨维度传送关闭时，
     * 其它维度的星传不了，只数当前维度。{@code crossDimensionEnabled} 由调用方读配置传入，
     * 本类不依赖 {@code Config}。</p>
     *
     * @param playerUuid            玩家 UUID
     * @param playerName            玩家名字
     * @param currentDimension      玩家此刻所在维度
     * @param crossDimensionEnabled 是否允许跨维度传送
     * @param ownCore               脚下星核的坐标；不排除任何星时传 {@code null}
     * @return 可以传送的星核数量
     */
    public int teleportableStarCount(UUID playerUuid, String playerName, ResourceLocation currentDimension,
                                     boolean crossDimensionEnabled, @Nullable BlockPos ownCore) {
        int count = 0;
        for (ResourceLocation dimension : dimensions()) {
            // 跨维度传送关闭时，别的维度的星在这名玩家手里传不了，不算「可以传送」
            if (!crossDimensionEnabled && !dimension.equals(currentDimension)) {
                continue;
            }
            for (StarEntry entry : visibleStarsIn(playerUuid, playerName, dimension)) {
                // 观星时脚下那台星核在当前维度不画在天穹上，也不计入夜空
                if (ownCore != null && dimension.equals(currentDimension) && entry.pos().equals(ownCore)) {
                    continue;
                }
                // 灰显的星仍然可见，但长按不能传送（隐藏的星已被 visibleStarsIn 排除）
                if (isIgnored(playerUuid, entry.id())) {
                    continue;
                }
                count++;
            }
        }
        return count;
    }

    /**
     * 计算“该玩家可见快照”的指纹，用来在广播前判断内容是否真的变了。
     *
     * <p>只覆盖客户端真正会展示的字段（身份 / 坐标 / 拥有者 / 名字 / 等级 / 公有位），
     * 可见性判定必须与 {@link #snapshotVisible(UUID, String)} 保持一致——两处要同改，
     * 否则会出现“内容变了却没发”或“内容没变却反复发”。</p>
     *
     * <p>纯计算、只分配一个 UUID 字符串：广播前每个在线玩家算一次，内容没变的人
     * 直接跳过重发，这是“一次私有星改名只惊动相关玩家”的关键。</p>
     *
     * @param playerUuid 玩家 UUID
     * @param playerName 玩家名字（旧存档缺 UUID 时用于所有权退回判定）
     * @return 可见快照的 64 位指纹
     */
    public long visibleFingerprint(UUID playerUuid, String playerName) {
        String uuid = playerUuid.toString();
        long hash = FINGERPRINT_SEED;
        for (ResourceLocation dimension : dimensions()) {
            Map<BlockPos, StarEntry> entries = starsByDimension.get(dimension);
            if (entries == null) {
                continue;
            }
            for (StarEntry entry : entries.values()) {
                // 隐藏的星既不展示也不参与指纹；灰显状态要进指纹，否则忽略 / 取消后客户端不会重画
                if (isHidden(playerUuid, entry.id())) {
                    continue;
                }
                if (!entry.isVisibleTo(uuid, playerName, hasDiscovered(playerUuid, entry.id()))) {
                    continue;
                }
                hash = mixFingerprint(hash, dimension.hashCode());
                hash = mixFingerprint(hash, entry.id().hashCode());
                hash = mixFingerprint(hash, entry.pos().hashCode());
                hash = mixFingerprint(hash, entry.owner().hashCode());
                hash = mixFingerprint(hash, entry.ownerUuid().hashCode());
                hash = mixFingerprint(hash, entry.customName().hashCode());
                hash = mixFingerprint(hash, entry.level());
                hash = mixFingerprint(hash, entry.publicFlag() ? 1 : 0);
                // 领域当前是否生效要进指纹：手动开关 / 稳定度关闭都会改变下发的领域几何
                hash = mixFingerprint(hash, isDomainActive(entry.id()) ? 1 : 0);
                hash = mixFingerprint(hash, isIgnored(playerUuid, entry.id()) ? 1 : 0);
                // 风味等级也进指纹：附加 / 升级后星核悬停框要立刻看到新列表
                for (Map.Entry<ResourceLocation, Integer> flavor : entry.flavors().entrySet()) {
                    hash = mixFingerprint(hash, flavor.getKey().hashCode());
                    hash = mixFingerprint(hash, flavor.getValue());
                }
            }
        }
        return hash;
    }

    /**
     * 把一段内容混进指纹（FNV-1a 的一步：异或后乘素数）。
     *
     * @param hash  当前指纹
     * @param value 待混入的整数
     * @return 新指纹
     */
    private static long mixFingerprint(long hash, int value) {
        return (hash ^ value) * FINGERPRINT_PRIME;
    }

    /**
     * 导出“维度 → 该玩家可见星星档案列表”的过滤快照，供星空同步按玩家下发。
     *
     * @param playerUuid 玩家 UUID
     * @param playerName 玩家名字
     * @return 该玩家可见的不可变快照（维度按 ID 排序，空维度不出现）
     */
    public Map<ResourceLocation, List<StarEntry>> snapshotVisible(UUID playerUuid, String playerName) {
        Map<ResourceLocation, List<StarEntry>> snapshot = new LinkedHashMap<>();
        for (ResourceLocation dimension : dimensions()) {
            List<StarEntry> visible = visibleStarsIn(playerUuid, playerName, dimension);
            if (!visible.isEmpty()) {
                snapshot.put(dimension, visible);
            }
        }
        return Collections.unmodifiableMap(snapshot);
    }

    /**
     * 按维度 ID 取出该维度内所有**工作中**星核的档案。
     *
     * @param dimension 维度 ID
     * @return 不可变档案列表；没有星星时为空列表
     */
    public List<StarEntry> starsIn(ResourceLocation dimension) {
        Map<BlockPos, StarEntry> entries = starsByDimension.get(dimension);
        return entries == null ? List.of() : List.copyOf(entries.values());
    }

    /**
     * 取出所有“有工作中星核”的维度 ID（按 ID 排序，保证编码与顺序稳定）。
     *
     * @return 不可变的维度 ID 集合（已排序）
     */
    public Set<ResourceLocation> dimensions() {
        List<ResourceLocation> sorted = new ArrayList<>(starsByDimension.keySet());
        sorted.sort(Comparator.comparing(ResourceLocation::toString));
        return Collections.unmodifiableSet(new LinkedHashSet<>(sorted));
    }

    /**
     * 导出“维度 → 全部档案”的完整快照（管理员 / 调试用途）。
     *
     * @return 不可变快照（维度按 ID 排序）
     */
    public Map<ResourceLocation, List<StarEntry>> snapshot() {
        Map<ResourceLocation, List<StarEntry>> snapshot = new LinkedHashMap<>();
        for (ResourceLocation dimension : dimensions()) {
            snapshot.put(dimension, starsIn(dimension));
        }
        return Collections.unmodifiableMap(snapshot);
    }
}
