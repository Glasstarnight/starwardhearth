package com.glasstarnight.starwardhearth.config;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.meteor.MeteorRule;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 配置的**派生表与查询入口**：流星坠落地点表、维度配色表、星引激活的维度限制、等级半径与时间窗判定。
 *
 * <p>这一组数据的共同点是「配置加载时解析一次、运行期只读」：原始文本在
 * {@link Config} 的 spec 里，解析后的表放在这里，热路径（刷怪 / 观星渲染 / 占星仪）
 * 只查表、不碰字符串。因此它们从 {@code Config} 里拆出来：{@code Config} 只管
 * 「定义 + 加载 + 写回」，这里管「用」。</p>
 *
 * <p><b>写入口只有两个</b>：{@link #replaceVenues}（配置加载 / 流星地点编辑界面保存）与
 * {@link #replaceColors}（配置加载）。{@code Config.setMeteorVenues} /
 * {@code Config.setStarColorEntry} 负责先把原始值写回 spec，再调这里重建表——
 * 两边顺序不能反，否则界面显示与运行期规则会错开一拍。</p>
 *
 * <p><b>解析一律宽松</b>：单行格式错误只跳过那一行 / 那个参数并记一条日志，不让整份配置
 * 失效（手抄配置最常见的就是错一个字符）。</p>
 */
public final class ConfigQueries {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** 流星坠落地点的原始条目（配置里写的那几行，编辑界面直接显示它）。 */
    private static List<String> venueEntries = Config.DEFAULT_METEOR_VENUES;

    /** 维度 → 流星规则缓存（{@link #replaceVenues} 时整份重建）。 */
    private static Map<ResourceLocation, MeteorRule> venueRules = Map.of();

    /** 维度 → 星星颜色（{@link #replaceColors} / {@link #putColor} 时重建）。 */
    private static Map<ResourceLocation, Integer> starColors = Map.of();

    /** 星引激活白名单的原始条目（写回 spec / 界面重建时保留另一份名单用）。 */
    private static List<String> activationWhitelistEntries = List.of();

    /** 星引激活黑名单的原始条目。 */
    private static List<String> activationBlacklistEntries = List.of();

    /** 星引激活白名单解析后的维度集合（{@link #replaceActivationDimensions} 时重建）。 */
    private static Set<ResourceLocation> activationWhitelist = Set.of();

    /** 星引激活黑名单解析后的维度集合。 */
    private static Set<ResourceLocation> activationBlacklist = Set.of();

    /** 工具类，禁止实例化。 */
    private ConfigQueries() {
    }

    // ------------------------------------------------------------------
    // 流星坠落地点
    // ------------------------------------------------------------------

    /** 取流星坠落地点的原始字符串条目（编辑界面显示用）。 */
    public static List<String> venueEntries() {
        return venueEntries;
    }

    /**
     * 用一份新的原始条目整份替换地点表，并重建「维度 → 规则」缓存。
     *
     * @param entries 每条形如 {@code 维度ID=群系1,群系2}，行尾可追加
     *                {@code ;window=起:止;chance=百分比;rolls=次数;cooldown=秒;radius=格}
     */
    public static void replaceVenues(List<? extends String> entries) {
        venueEntries = List.copyOf(entries);
        venueRules = parseMeteorRules(venueEntries);
    }

    /** 判断某个维度是否被流星事件「启用」（即出现在地点清单里）。 */
    public static boolean meteorDimensionConfigured(ResourceLocation dimension) {
        return venueRules.containsKey(dimension);
    }

    /** 判断某维度的某群系是否允许触发流星；空群系集合表示该维度全群系。 */
    public static boolean meteorVenueAllows(ResourceLocation dimension, ResourceLocation biome) {
        MeteorRule rule = venueRules.get(dimension);
        return rule != null && rule.allowsBiome(biome);
    }

    /** 取某个维度的流星规则（**触发判定的主入口**）；不在地点清单里时返回 {@code null}。 */
    @Nullable
    public static MeteorRule meteorRule(ResourceLocation dimension) {
        return venueRules.get(dimension);
    }

    /**
     * 判断一天中的某个时刻是否落在时间窗内。
     *
     * <p>起点 ≤ 终点时为普通区间（含头不含尾），起点 &gt; 终点时视为跨过午夜的窗口。
     * 全局窗口与维度规则里的 {@code window=} 共用这一份判定。</p>
     */
    public static boolean meteorWindowContains(int start, int end, long timeOfDay) {
        if (start <= end) {
            return timeOfDay >= start && timeOfDay < end;
        }
        return timeOfDay >= start || timeOfDay < end;
    }

    // ------------------------------------------------------------------
    // 维度配色
    // ------------------------------------------------------------------

    /** 整份替换维度配色表（配置加载时调用）。 */
    public static void replaceColors(List<? extends String> entries) {
        starColors = parseColorEntries(entries);
    }

    /** 全部维度配色（保序、不可变）；界面据此逐维度生成一行。 */
    public static Map<ResourceLocation, Integer> colorEntries() {
        return starColors;
    }

    /** 取某个维度在配色表里的颜色；表里没有时返回 {@code null}。 */
    @Nullable
    public static Integer colorEntry(ResourceLocation dimension) {
        return starColors.get(dimension);
    }

    /**
     * 取某个维度的星星颜色：显式条目优先；没有显式条目时，开启自动取色就按命名空间算色，
     * 否则用调用方给的兜底色。
     *
     * @param dimension       维度 ID
     * @param fallback        自动取色关闭时的兜底色
     * @param autoByNamespace 是否开启按模组命名空间自动取色
     * @return 0xRRGGBB
     */
    public static int colorFor(ResourceLocation dimension, int fallback, boolean autoByNamespace) {
        Integer configured = starColors.get(dimension);
        if (configured != null) {
            return configured;
        }
        return autoByNamespace ? StarColorAuto.colorFor(dimension) : fallback;
    }

    /**
     * 写入 / 覆盖某个维度的颜色，并返回写回 spec 用的字符串列表。
     *
     * <p>用 {@code unmodifiableMap(new LinkedHashMap<>(...))} 而不是 {@code Map.copyOf}：
     * 后者会打乱迭代顺序，这里的顺序就是写回 toml 的行序。</p>
     *
     * @return 形如 {@code 维度ID=RRGGBB} 的不可变列表
     */
    public static List<String> putColor(ResourceLocation dimension, int rgb) {
        Map<ResourceLocation, Integer> updated = new LinkedHashMap<>(starColors);
        updated.put(dimension, rgb & 0xFFFFFF);
        starColors = Collections.unmodifiableMap(updated);
        return toEntryList(updated);
    }

    /**
     * 删除某个维度的显式颜色条目，并返回写回 spec 用的字符串列表。
     *
     * <p>删除后该维度回到自动取色（或自动关闭时的兜底色）；原本就没有条目时等价于无操作，
     * 仍返回当前条目列表，方便调用方无条件写回。</p>
     *
     * @return 形如 {@code 维度ID=RRGGBB} 的不可变列表
     */
    public static List<String> removeColor(ResourceLocation dimension) {
        if (!starColors.containsKey(dimension)) {
            return toEntryList(starColors);
        }
        Map<ResourceLocation, Integer> updated = new LinkedHashMap<>(starColors);
        updated.remove(dimension);
        starColors = Collections.unmodifiableMap(updated);
        return toEntryList(updated);
    }

    // ------------------------------------------------------------------
    // 星引激活的维度限制
    // ------------------------------------------------------------------

    /**
     * 整份替换星引激活的白名单 / 黑名单，并重建解析后的维度集合。
     *
     * <p>配置加载与配置界面的 setter 都走这里；原始条目也一并保存，
     * 这样只改一条名单时，另一条名单能原样写回 spec。</p>
     *
     * @param whitelist 白名单条目（每行一个维度 ID）
     * @param blacklist 黑名单条目（每行一个维度 ID）
     */
    public static void replaceActivationDimensions(List<? extends String> whitelist,
                                                   List<? extends String> blacklist) {
        activationWhitelistEntries = List.copyOf(whitelist);
        activationBlacklistEntries = List.copyOf(blacklist);
        activationWhitelist = ActivationDimensionRule.parse(activationWhitelistEntries, "白名单");
        activationBlacklist = ActivationDimensionRule.parse(activationBlacklistEntries, "黑名单");
    }

    /** 取白名单的原始条目（setter 回写时保留另一份名单用）。 */
    public static List<String> activationWhitelistEntries() {
        return activationWhitelistEntries;
    }

    /** 取黑名单的原始条目（setter 回写时保留另一份名单用）。 */
    public static List<String> activationBlacklistEntries() {
        return activationBlacklistEntries;
    }

    /** 取白名单解析后的维度集合；界面据此显示当前是否在名单里。 */
    public static Set<ResourceLocation> activationWhitelist() {
        return activationWhitelist;
    }

    /** 取黑名单解析后的维度集合。 */
    public static Set<ResourceLocation> activationBlacklist() {
        return activationBlacklist;
    }

    /**
     * 判断某个维度是否允许激活新的星引（黑名单优先；白名单为空 = 不限制）。
     *
     * @param dimension 当前维度 ID
     * @return 允许激活返回 {@code true}
     */
    public static boolean activationAllowed(ResourceLocation dimension) {
        return ActivationDimensionRule.allows(dimension, activationWhitelist, activationBlacklist);
    }

    // ------------------------------------------------------------------
    // 解析工具（public 的两个给 Config 的 onLoad / setter 用）
    // ------------------------------------------------------------------

    /** 解析颜色字符串，失败时记一条警告并退回兜底色（配置被手工改坏时不让星空变黑）。 */
    public static int parseColor(String value, int fallback) {
        Integer parsed = tryParseColor(value);
        if (parsed == null) {
            LOGGER.warn("[StarwardHearth] 无法识别的星星颜色 \"{}\"，已改用 {}",
                    value, hex(fallback));
            return fallback;
        }
        return parsed;
    }

    /** 把整数颜色转成配置里使用的 6 位十六进制字符串。 */
    public static String hex(int rgb) {
        return String.format("%06X", rgb & 0xFFFFFF);
    }

    /**
     * 解析颜色字符串，失败时返回 {@code null}（供 spec 校验器判断“是否合法”）。
     *
     * @param value 形如 {@code FF4A4A} / {@code #ff4a4a} / {@code 0xFF4A4A} 的字符串
     */
    @Nullable
    public static Integer tryParseColor(String value) {
        if (value == null) {
            return null;
        }
        String text = value.trim();
        if (text.startsWith("#")) {
            text = text.substring(1);
        } else if (text.startsWith("0x") || text.startsWith("0X")) {
            text = text.substring(2);
        }
        if (text.length() != 6) {
            return null;
        }
        try {
            return Integer.parseInt(text, 16) & 0xFFFFFF;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    /** 解析“维度 → 颜色”列表；逐条宽松处理，保留条目顺序。 */
    private static Map<ResourceLocation, Integer> parseColorEntries(List<? extends String> entries) {
        Map<ResourceLocation, Integer> colors = new LinkedHashMap<>();
        for (String entry : entries) {
            int separator = entry.indexOf('=');
            if (separator <= 0 || separator == entry.length() - 1) {
                LOGGER.warn("[StarwardHearth] 维度颜色条目 \"{}\" 格式不对，应为 维度ID=RRGGBB，已跳过", entry);
                continue;
            }
            ResourceLocation dimension = ResourceLocation.tryParse(entry.substring(0, separator).trim());
            Integer color = tryParseColor(entry.substring(separator + 1));
            if (dimension == null || color == null) {
                LOGGER.warn("[StarwardHearth] 维度颜色条目 \"{}\" 的维度 ID 或颜色无法识别，已跳过", entry);
                continue;
            }
            colors.put(dimension, color);
        }
        return Collections.unmodifiableMap(colors);
    }

    /** 把“维度 → 颜色”表转成配置里的字符串列表。 */
    private static List<String> toEntryList(Map<ResourceLocation, Integer> colors) {
        List<String> entries = new ArrayList<>(colors.size());
        colors.forEach((dimension, rgb) -> entries.add(dimension + "=" + hex(rgb)));
        return List.copyOf(entries);
    }

    // ------------------------------------------------------------------
    // 流星地点解析
    // ------------------------------------------------------------------

    /** 解析结果：一行地点条目拆出的维度与规则（维度不存进规则里，避免重复）。 */
    private record ParsedVenue(ResourceLocation dimension, MeteorRule rule) {
    }

    /** 解析「流星坠落地点」清单为「维度 → 规则」缓存；宽松处理，整行坏了才丢弃。 */
    private static Map<ResourceLocation, MeteorRule> parseMeteorRules(List<? extends String> entries) {
        Map<ResourceLocation, MeteorRule> rules = new LinkedHashMap<>();
        for (String entry : entries) {
            ParsedVenue parsed = parseMeteorRule(entry);
            if (parsed == null) {
                continue;
            }
            // 同一维度重复出现时后者覆盖前者，与颜色表行为一致
            rules.put(parsed.dimension(), parsed.rule());
        }
        return Collections.unmodifiableMap(rules);
    }

    /**
     * 解析一行流星地点条目：{@code 维度ID=群系段;key=value;...}。
     *
     * @return 维度与规则；整行无法使用时返回 {@code null}
     */
    @Nullable
    private static ParsedVenue parseMeteorRule(String entry) {
        String text = entry.trim();
        if (text.isEmpty()) {
            return null;
        }
        int separator = text.indexOf('=');
        if (separator <= 0 || separator == text.length() - 1) {
            LOGGER.warn("[StarwardHearth] 流星地点条目 \"{}\" 格式不对，应为 维度ID=群系1,群系2（群系可为 *），已跳过", entry);
            return null;
        }
        ResourceLocation dimension = ResourceLocation.tryParse(text.substring(0, separator).trim());
        if (dimension == null) {
            LOGGER.warn("[StarwardHearth] 流星地点条目 \"{}\" 的维度 ID 无法识别，已跳过", entry);
            return null;
        }

        // 第一段是群系列表，后面的分号段是「参数=值」覆盖项
        String[] sections = text.substring(separator + 1).split(";");
        Set<ResourceLocation> biomes = parseBiomeList(sections[0]);

        Integer windowStart = null;
        Integer windowEnd = null;
        Double chance = null;
        Integer rolls = null;
        Integer cooldown = null;
        Integer radius = null;

        for (int i = 1; i < sections.length; i++) {
            String section = sections[i].trim();
            if (section.isEmpty()) {
                continue;
            }
            int equals = section.indexOf('=');
            if (equals <= 0 || equals == section.length() - 1) {
                LOGGER.warn("[StarwardHearth] 流星地点条目 \"{}\" 的参数段 \"{}\" 格式不对，应为 key=value，已跳过",
                        entry, section);
                continue;
            }
            String key = section.substring(0, equals).trim();
            String value = section.substring(equals + 1).trim();
            switch (key) {
                case "window" -> {
                    int[] window = parseMeteorWindow(entry, value);
                    if (window != null) {
                        windowStart = window[0];
                        windowEnd = window[1];
                    }
                }
                case "chance" -> {
                    Double parsed = parseDoubleOrNull(value);
                    if (parsed == null || parsed < 0.0D || parsed > 100.0D) {
                        LOGGER.warn("[StarwardHearth] 流星地点条目 \"{}\" 的 chance 应为 0~100，已忽略该参数", entry);
                    } else {
                        chance = parsed;
                    }
                }
                case "rolls" -> {
                    Integer parsed = parseIntOrNull(value);
                    if (parsed == null || parsed < 1 || parsed > 10) {
                        LOGGER.warn("[StarwardHearth] 流星地点条目 \"{}\" 的 rolls 应为 1~10，已忽略该参数", entry);
                    } else {
                        rolls = parsed;
                    }
                }
                case "cooldown" -> {
                    Integer parsed = parseIntOrNull(value);
                    if (parsed == null || parsed < 0 || parsed > 120) {
                        LOGGER.warn("[StarwardHearth] 流星地点条目 \"{}\" 的 cooldown 应为 0~120，已忽略该参数", entry);
                    } else {
                        cooldown = parsed;
                    }
                }
                case "radius" -> {
                    Integer parsed = parseIntOrNull(value);
                    if (parsed == null || parsed < 8 || parsed > 128) {
                        LOGGER.warn("[StarwardHearth] 流星地点条目 \"{}\" 的 radius 应为 8~128，已忽略该参数", entry);
                    } else {
                        radius = parsed;
                    }
                }
                default -> LOGGER.warn(
                        "[StarwardHearth] 流星地点条目 \"{}\" 里有未知参数 \"{}\"（支持 window/chance/rolls/cooldown/radius），已忽略",
                        entry, key);
            }
        }

        return new ParsedVenue(dimension,
                new MeteorRule(biomes, windowStart, windowEnd, chance, rolls, cooldown, radius));
    }

    /**
     * 解析时间窗参数：{@code always}（全天）或 {@code 起:止}。
     *
     * @return 长度 2 的数组（起点、终点）；解析失败返回 {@code null}
     */
    @Nullable
    private static int[] parseMeteorWindow(String entry, String value) {
        if (value.equalsIgnoreCase("always")) {
            return new int[]{0, 24000};
        }
        int colon = value.indexOf(':');
        Integer start = colon > 0 ? parseIntOrNull(value.substring(0, colon)) : null;
        Integer end = colon > 0 ? parseIntOrNull(value.substring(colon + 1)) : null;
        if (start == null || end == null || start < 0 || start > 23999 || end < 1 || end > 24000) {
            LOGGER.warn("[StarwardHearth] 流星地点条目 \"{}\" 的 window 应为 起:止（0~23999 / 1~24000）或 always，已忽略该参数",
                    entry);
            return null;
        }
        return new int[]{start, end};
    }

    /** 宽松解析整数：空白或非法文本返回 {@code null}，不抛异常。 */
    @Nullable
    private static Integer parseIntOrNull(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /** 宽松解析小数：空白或非法文本返回 {@code null}，不抛异常。 */
    @Nullable
    private static Double parseDoubleOrNull(String value) {
        try {
            return Double.parseDouble(value.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /** 解析逗号分隔的群系 ID 列表；{@code *}（或空白）返回空集合表示「全群系」。 */
    private static Set<ResourceLocation> parseBiomeList(String raw) {
        String text = raw.trim();
        if (text.isEmpty() || text.equals("*")) {
            return Set.of();
        }
        Set<ResourceLocation> biomes = new LinkedHashSet<>();
        for (String part : text.split(",")) {
            String id = part.trim();
            if (id.isEmpty() || id.equals("*")) {
                // 行内出现 * 即视为整维度全群系，直接返回空集合
                return Set.of();
            }
            ResourceLocation biome = ResourceLocation.tryParse(id);
            if (biome == null) {
                LOGGER.warn("[StarwardHearth] 流星地点条目里的群系 ID \"{}\" 无法识别，已跳过", id);
                continue;
            }
            biomes.add(biome);
        }
        return biomes;
    }

    // ------------------------------------------------------------------
    // 等级半径
    // ------------------------------------------------------------------

    /** 按星引等级取占星仪搜索半径（格）；3 级以上按 3 级处理。 */
    public static int searchRadiusForLevel(int level) {
        if (level <= 1) {
            return Config.searchRadiusLevel1;
        }
        if (level == 2) {
            return Config.searchRadiusLevel2;
        }
        return Config.searchRadiusLevel3;
    }

    /** 按星引等级取领域水平半径（格，0 = 该等级不产生领域）；3 级以上按 3 级处理。 */
    public static int domainRadiusForLevel(int level) {
        if (level <= 1) {
            return Config.domainRadiusLevel1;
        }
        if (level == 2) {
            return Config.domainRadiusLevel2;
        }
        return Config.domainRadiusLevel3;
    }
}
