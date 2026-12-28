package com.glasstarnight.starwardhearth.star;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 一颗星星的完整档案：绑定的星核坐标 + 创建者名字/身份 + 玩家自定义名字 + 星引等级 + 公有标志。
 *
 * <p>为什么把“名字”拆成 {@code owner} 与 {@code customName} 两段而不是直接存一个字符串：
 * 默认名字需要按客户端语言显示（中文“XX的星引” / 英文“XX's Starward”），若在服务端
 * 拼好字符串再下发，服务端语言会决定所有玩家看到的文案。拆开后只下发“谁的星引”，
 * 由客户端 {@link #displayName()} 用翻译键现场拼装，中英文客户端各显示各的。</p>
 *
 * <p>{@code ownerUuid} 是创建者的 UUID 字符串，与用于显示的 {@code owner} 名字分开存放：
 * 所有权判定（改名 / 切换公有私有 / 记录豁免）必须用 UUID——离线服务器允许重名，
 * 用名字判定会让同名玩家串用别人的星引。名字只负责拼默认名，UUID 负责权限。
 * 旧存档没有该字段时读作空串，权限判定退回用名字匹配（见 {@link #isOwnedBy(String, String)}）。</p>
 *
 * <p>{@code publicFlag} 是星引的公有 / 私有属性：激活时默认私有（{@code false}，只有所有者
 * 与“记录过”它的玩家可见可用）；所有者在改名界面里把它公有化（{@code true}）后，所有玩家
 * 都可见可用。与 Waystones 路径点的“全局 / 私有 + 已发现”机制一致。</p>
 *
 * <p>{@code level} 是星引等级：由激活时匹配到的结构配方决定（配方 JSON 的 {@code level}
 * 字段，默认 1），为日后建造不同等级的星引（不同外观 / 能力 / 代价）预留。</p>
 *
 * <p>不可变值对象：{@code customName} 为空串表示“使用默认名字”，非空则是玩家自定义名字。</p>
 *
 * <p><b>身份是 {@code id}（UUID），不是坐标</b>：坐标只是“这颗星星此刻长在哪儿”，同一地点
 * 先后放下两台星核是两台完全不同的星引，绝不能被当成同一颗星星（否则 A 记录过的坐标、
 * 星核重建后被别人拿下，就会误判为“已记录”）。{@code id} 随星核方块实体走，
 * 星核被破坏重建即换新 id。</p>
 *
 * @param id         星核唯一身份（UUID）
 * @param pos        绑定的星核坐标（已转成不可变副本）
 * @param owner      激活这台星引的玩家名，用于拼默认名字
 * @param ownerUuid  创建者 UUID 字符串（空串表示旧存档缺省，判定退回名字匹配）
 * @param customName 玩家自定义名字；空串表示未自定义
 * @param level      星引等级（小于 1 时归一为 1）
 * @param publicFlag 是否公有（true = 所有玩家可见可用；false = 仅所有者与已记录玩家可见可用）
 * @param flavors    星核身上挂着的风味（风味 ID → 等级）；空映射表示没有风味
 */
public record StarEntry(UUID id, BlockPos pos, String owner, String ownerUuid, String customName, int level,
                        boolean publicFlag, Map<ResourceLocation, Integer> flavors) {

    /** 自定义名字最大长度（按 Unicode 码点计）。 */
    public static final int MAX_NAME_LENGTH = 32;

    /** 默认名字的翻译键：参数 1 为创建者名字。 */
    public static final String DEFAULT_NAME_KEY = "hud.starwardhearth.star.default_name";

    /** 找不到创建者时（旧存档升级上来的星星）使用的翻译键。 */
    public static final String UNNAMED_KEY = "hud.starwardhearth.star.unnamed";

    /**
     * 规范化构造：坐标转不可变副本，名字字段统一成非 null（null 视为空串），
     * 等级小于 1 时归一为 1（旧存档缺等级字段时读作 0，这里兜底成 1 级）。
     */
    public StarEntry {
        id = Objects.requireNonNull(id, "id");
        pos = Objects.requireNonNull(pos, "pos").immutable();
        owner = owner == null ? "" : owner;
        ownerUuid = ownerUuid == null ? "" : ownerUuid;
        customName = customName == null ? "" : customName;
        level = Math.max(1, level);
        // 风味映射：过滤掉等级非正的条目，复制成不可变且保持插入顺序
        Map<ResourceLocation, Integer> copied = new LinkedHashMap<>();
        if (flavors != null) {
            flavors.forEach((flavorId, flavorLevel) -> {
                if (flavorId != null && flavorLevel != null && flavorLevel >= 1) {
                    copied.put(flavorId, flavorLevel);
                }
            });
        }
        flavors = Collections.unmodifiableMap(copied);
    }

    /**
     * 兼容旧调用点：不带风味字段时按“没有风味”构造。
     *
     * <p>旧存档加载、网络包解码等只关心基础字段的地方用它，避免每处都写一个空映射；
     * 真正带风味的构造请用主构造器或 {@link #withFlavors(Map)}。</p>
     *
     * @param id         星核唯一身份
     * @param pos        绑定的星核坐标
     * @param owner      创建者名字
     * @param ownerUuid  创建者 UUID 字符串
     * @param customName 玩家自定义名字
     * @param level      星引等级
     * @param publicFlag 是否公有
     */
    public StarEntry(UUID id, BlockPos pos, String owner, String ownerUuid, String customName, int level,
                     boolean publicFlag) {
        this(id, pos, owner, ownerUuid, customName, level, publicFlag, Map.of());
    }

    /**
     * 兼容旧调用点：不指定身份与公有标志时，按“随机身份、私有、无 UUID”构造。
     *
     * <p>只用于旧存档加载与临时拼装显示名等场景；真正新建星星请走
     * {@link #created(UUID, BlockPos, String, String, int)}。</p>
     *
     * @param pos        星核坐标
     * @param owner      创建者名字
     * @param customName 自定义名字
     * @param level      星引等级
     */
    public StarEntry(BlockPos pos, String owner, String customName, int level) {
        this(UUID.randomUUID(), pos, owner, "", customName, level, false);
    }

    /**
     * 创建一颗新星星（只带默认名字，默认私有）。
     *
     * @param id        星核唯一身份
     * @param pos       星核坐标
     * @param owner     激活星引的玩家名
     * @param ownerUuid 激活星引的玩家 UUID
     * @param level     星引等级
     * @return 未自定义名字、私有的星星档案
     */
    public static StarEntry created(UUID id, BlockPos pos, String owner, String ownerUuid, int level) {
        return new StarEntry(id, pos, owner, ownerUuid, "", level, false);
    }

    /**
     * 是否已经被玩家自定义过名字。
     *
     * @return 有自定义名字返回 {@code true}
     */
    public boolean hasCustomName() {
        return !customName.isBlank();
    }

    /**
     * 构造用于显示的星星名字。
     *
     * <p>优先级：自定义名字 → “XX的星引” → “无名星引”。</p>
     *
     * @return 可直接显示的文本组件
     */
    public Component displayName() {
        return displayName(owner, customName);
    }

    /**
     * 按“自定义名 → 默认名 → 无名”的优先级拼出星星显示名（静态版本）。
     *
     * <p>之所以抽成静态方法：携带星星信息的星核物品（{@code StarCoreItem}）只有一段
     * 星星 NBT、没有完整的 {@link StarEntry}（它连坐标都还没有），但 tooltip 必须与
     * 星空里显示的名字**完全一致**。让两条路径共用同一段拼装逻辑，就不会出现
     * “物品上写着 A、放下后星空里叫 B”的错位。</p>
     *
     * @param owner      创建者名字（空串表示未知）
     * @param customName 自定义名字（空串表示未自定义）
     * @return 可直接显示的文本组件
     */
    public static Component displayName(String owner, String customName) {
        if (customName != null && !customName.isBlank()) {
            return Component.literal(customName);
        }
        if (owner != null && !owner.isBlank()) {
            return Component.translatable(DEFAULT_NAME_KEY, owner);
        }
        return Component.translatable(UNNAMED_KEY);
    }

    /**
     * 生成一份更换了自定义名字的新档案（保持身份、坐标、创建者、等级与公有标志不变）。
     *
     * @param name 玩家输入的名字，会先经过 {@link #sanitize(String)} 清洗
     * @return 新的星星档案
     */
    public StarEntry withCustomName(String name) {
        return new StarEntry(id, pos, owner, ownerUuid, sanitize(name), level, publicFlag, flavors);
    }

    /**
     * 生成一份更换了公有标志的新档案（保持其余字段不变）。
     *
     * @param publicFlag 新的公有标志
     * @return 新的星星档案
     */
    public StarEntry withPublic(boolean publicFlag) {
        return new StarEntry(id, pos, owner, ownerUuid, customName, level, publicFlag, flavors);
    }

    /**
     * 生成一份更换了风味映射的新档案（其余字段不变）。
     *
     * <p>风味变化会影响领域索引（半径、规则、玩家状态），因此注册表在写入后必须让
     * {@code revision()} 自增，派生缓存才会重建；这一步由 `StarRegistryData#setFlavors` 负责。</p>
     *
     * @param newFlavors 新的风味映射
     * @return 新的星星档案
     */
    public StarEntry withFlavors(Map<ResourceLocation, Integer> newFlavors) {
        if (Objects.equals(flavors, newFlavors)) {
            return this;
        }
        return new StarEntry(id, pos, owner, ownerUuid, customName, level, publicFlag, newFlavors);
    }

    /**
     * 判断这颗星核是否挂着风味。
     *
     * @return 至少一种风味返回 {@code true}
     */
    public boolean hasFlavors() {
        return !flavors.isEmpty();
    }

    /**
     * 生成一份更换了坐标的新档案（身份与所有星星信息保持不变）。
     *
     * <p>为“星核被精准采集搬到新位置”预留：搬家后仍是同一颗星星，只是长在另一个坐标。</p>
     *
     * @param newPos 新坐标
     * @return 新的星星档案
     */
    public StarEntry withPos(BlockPos newPos) {
        return new StarEntry(id, newPos, owner, ownerUuid, customName, level, publicFlag, flavors);
    }

    /**
     * 判断指定玩家是否是这颗星引的所有者。
     *
     * <p>优先用 UUID 匹配（离线服务器重名也不会串）；旧存档缺 UUID 时退回名字匹配，
     * 保证升级上来的星引仍能认出它的主人。</p>
     *
     * @param playerUuid 玩家 UUID 字符串
     * @param playerName 玩家名字
     * @return 是所有者返回 {@code true}
     */
    public boolean isOwnedBy(String playerUuid, String playerName) {
        if (!ownerUuid.isEmpty()) {
            return ownerUuid.equals(playerUuid);
        }
        return owner.equals(playerName);
    }

    /**
     * 判断这颗星对指定玩家是否“可见可用”。
     *
     * <p>三种情况任一成立即可见：星引公有；玩家是所有者；玩家已经记录过它。
     * 私有且未被记录的星引对其它玩家不可见、不可选、不可传送。</p>
     *
     * @param playerUuid   玩家 UUID 字符串
     * @param playerName   玩家名字
     * @param discovered   是否已记录（由注册表判定后传入）
     * @return 可见返回 {@code true}
     */
    public boolean isVisibleTo(String playerUuid, String playerName, boolean discovered) {
        return publicFlag || isOwnedBy(playerUuid, playerName) || discovered;
    }

    /**
     * 清洗玩家输入的名字。
     *
     * <p>网络包里的文本完全由客户端提供，必须当作不可信输入处理：去掉首尾空白、
     * 去掉控制字符（换行、制表、格式化字符 §），并按码点截断到最大长度，
     * 避免名字被用来注入格式化代码或撑爆界面宽度。</p>
     *
     * @param raw 原始输入
     * @return 可安全保存的名字；输入非法时返回空串（表示恢复默认名字）
     */
    public static String sanitize(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        raw.strip().codePoints()
                // 控制字符与段落符号 § 一律剔除：前者会让界面排版错乱，后者能被当成旧版格式代码
                .filter(codePoint -> !Character.isISOControl(codePoint))
                .filter(codePoint -> codePoint != 0xA7)
                .limit(MAX_NAME_LENGTH)
                .forEach(builder::appendCodePoint);
        return builder.toString().strip();
    }
}
