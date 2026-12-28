package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.network.OpenAstrolabeMessage;
import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.star.DiscoveryEntry;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * 占星仪界面目录与历史的纯数据处理：来源排序、文本过滤、显示名兜底与本地历史插入。
 *
 * <p>从 {@link AstrolabeScreen} 拆出：这里不碰控件、布局与绘制，只决定“目录按什么顺序排、
 * 哪些条目留下来”，方便单独审查和纯逻辑自测；界面本身只负责把结果画出来。</p>
 */
public final class AstrolabeCatalog {

    /** 工具类，禁止实例化。 */
    private AstrolabeCatalog() {
    }

    /**
     * 按“来源”排序结构目录：原版（{@code minecraft}）全部在前，其它模组 / 数据包的结构按
     * 命名空间分组、组内按路径字典序——这样左栏天然是一段原版、接着一段一个模组。
     *
     * @param entries 服务端下发的结构目录
     * @return 排序后的新列表
     */
    public static List<OpenAstrolabeMessage.CatalogEntry> sortBySource(
            List<OpenAstrolabeMessage.CatalogEntry> entries) {
        List<OpenAstrolabeMessage.CatalogEntry> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator
                .comparingInt((OpenAstrolabeMessage.CatalogEntry entry) ->
                        "minecraft".equals(entry.id().getNamespace()) ? 0 : 1)
                .thenComparing(entry -> entry.id().getNamespace())
                .thenComparing(entry -> entry.id().getPath()));
        return sorted;
    }

    /**
     * 按“来源”排序 ID 目录（群系目录用，与结构目录同一套排序规则）。
     *
     * <p>方法名与结构版不同是刻意的：两个 {@code List} 在擦除后签名相同，同名重载会编译失败。</p>
     *
     * @param ids 原始 ID 列表
     * @return 排序后的新列表
     */
    public static List<ResourceLocation> sortIdsBySource(List<ResourceLocation> ids) {
        List<ResourceLocation> sorted = new ArrayList<>(ids);
        sorted.sort(Comparator
                .comparingInt((ResourceLocation id) -> "minecraft".equals(id.getNamespace()) ? 0 : 1)
                .thenComparing(ResourceLocation::getNamespace)
                .thenComparing(ResourceLocation::getPath));
        return sorted;
    }

    /**
     * 按过滤文本筛目录：匹配显示名或命名空间（都转小写后做包含判断）。
     *
     * <p>显示名通过 {@code displayName} 注入，而不是在这里读语言管理器——这样筛选逻辑
     * 不依赖界面实例与语言状态，且保留“翻译名匹配不到时还能用命名空间搜到”的兜底。</p>
     *
     * @param ids         当前模式的完整目录
     * @param filterText  输入框原文（{@code null} 视为空串）
     * @param displayName 目标 ID → 当前语言的显示名
     * @return 过滤后的新列表，保持原顺序
     */
    public static List<ResourceLocation> filter(List<ResourceLocation> ids, String filterText,
                                         Function<ResourceLocation, String> displayName) {
        String needle = (filterText == null ? "" : filterText).strip().toLowerCase(Locale.ROOT);
        List<ResourceLocation> result = new ArrayList<>();
        for (ResourceLocation id : ids) {
            if (needle.isEmpty()
                    || displayName.apply(id).toLowerCase(Locale.ROOT).contains(needle)
                    || id.getNamespace().toLowerCase(Locale.ROOT).contains(needle)) {
                result.add(id);
            }
        }
        return result;
    }

    /**
     * 当前左栏选中目标的历史搜寻结果（按「类型 + 目标」双重过滤，保持历史原顺序）。
     *
     * <p>结构记录与群系记录共用同一份历史，不能让平原的历史出现在村庄的右栏里。</p>
     *
     * @param history 完整历史列表
     * @param target  当前选中的目标；{@code null} 时返回空列表
     * @param kind    当前界面模式对应的目标类型
     * @return 过滤后的记录列表
     */
    public static List<DiscoveryEntry> coordsFor(List<DiscoveryEntry> history,
                                                 @Nullable ResourceLocation target, SearchKind kind) {
        if (target == null) {
            return List.of();
        }
        List<DiscoveryEntry> result = new ArrayList<>();
        for (DiscoveryEntry entry : history) {
            if (entry.kind() == kind && target.equals(entry.structureSet())) {
                result.add(entry);
            }
        }
        return result;
    }

    /**
     * 把新搜到的记录插到本地历史最前，并按去重键替换已有条目。
     *
     * <p>服务端已落盘，这里只让界面立刻看到；去重键与 {@link DiscoveryEntry#key()} 同源
     * （类型 + 维度 + 目标 + 坐标），同一条只保留最新一次。</p>
     *
     * @param history 本地历史列表（原地修改）
     * @param entry   新记录
     */
    public static void upsertHistory(List<DiscoveryEntry> history, DiscoveryEntry entry) {
        history.removeIf(existing -> existing.key().equals(entry.key()));
        history.add(0, entry);
    }

    /**
     * 把服务端发来的更早一段历史追加到本地列表末尾。
     *
     * <p>首屏已经装下的新记录可能与本页重叠（第一页会从最新的记录开始），这里按去重键
     * 只追加本地还没有的条目，保持原有顺序；不按时间重新排序，避免把刚搜到的结果挤下去。</p>
     *
     * @param history 本地历史（原地修改）
     * @param older   服务端返回的一页（按时间倒序）
     */
    public static void appendHistory(List<DiscoveryEntry> history, List<DiscoveryEntry> older) {
        Set<String> existing = new HashSet<>();
        for (DiscoveryEntry entry : history) {
            existing.add(entry.key());
        }
        for (DiscoveryEntry entry : older) {
            if (existing.add(entry.key())) {
                history.add(entry);
            }
        }
    }

    /**
     * 把下划线路径美化成人读文本（缺翻译时的兜底）。
     *
     * @param path 资源路径
     * @return 美化文本
     */
    public static String prettify(String path) {
        String[] parts = path.split("_");
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append(' ');
            }
            builder.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return builder.toString();
    }

    /**
     * 搜索目标显示名的翻译键选择：返回应当使用的翻译键；没有任何可用翻译时返回 {@code null}
     * （由界面退回 {@link #prettify(String)} 的美化路径）。
     *
     * <p>结构模式按顺序试三种键：集合自己的名字 → 集合内各结构的名字（原版只提供这一种） →
     * 用集合 ID 当结构键的兜底；群系模式只有 {@code biome.<命名空间>.<路径>}。键是否存在由调用方
     * 以 {@code I18n::exists} 注入，这样选择规则本身不依赖语言管理器，可在纯逻辑自测里逐分支断言。</p>
     *
     * @param kind         目标类型
     * @param id           目标 ID
     * @param structureIds 集合内的结构 ID（群系模式 / 未知集合传空列表）
     * @param exists       翻译键是否存在
     * @return 翻译键；没有可用翻译时返回 {@code null}
     */
    @Nullable
    public static String displayNameKey(SearchKind kind, ResourceLocation id,
                                        List<ResourceLocation> structureIds, Predicate<String> exists) {
        if (kind == SearchKind.BIOME) {
            String biomeKey = "biome." + id.getNamespace() + "." + id.getPath();
            return exists.test(biomeKey) ? biomeKey : null;
        }
        String setKey = "structure_set." + id.getNamespace() + "." + id.getPath();
        if (exists.test(setKey)) {
            return setKey;
        }
        // 集合名没有翻译（原版全体如此）：退回集合内结构自己的名字
        for (ResourceLocation structureId : structureIds) {
            String structureKey = "structure." + structureId.getNamespace() + "." + structureId.getPath();
            if (exists.test(structureKey)) {
                return structureKey;
            }
        }
        String structureKey = "structure." + id.getNamespace() + "." + id.getPath();
        return exists.test(structureKey) ? structureKey : null;
    }
}
