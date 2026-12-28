package com.glasstarnight.starwardhearth.star;

import com.glasstarnight.starwardhearth.api.SearchKind;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;
import java.util.UUID;

/**
 * 一条“已发现目标”记录：谁、在哪个维度、搜的哪一类、哪一次、在哪发现的。
 *
 * <p>记录按**类型 + 目标 + 坐标**去重（{@link #key()}）。结构模式下目标是结构 ID——占星仪按结构搜，
 * 命中的也就是这个结构；群系模式同理——“这片平原”比“采样点恰好落在平原”更重要。</p>
 *
 * <p><b>{@code structureSet} 是历史遗留的字段名</b>：旧版本的目标是结构集合 ID，NBT 键至今仍叫
 * {@code set}。协议 47 起目标改成结构 ID；旧存档在 {@code StarDiscoveryData} 读档时会把目标归一为
 * 命中的结构 ID，之后的读写、去重与历史过滤都按新口径，不必改 NBT 键。</p>
 *
 * <p><b>为什么要有 {@link SearchKind}</b>：结构与群系共用这份记录表（共用上限、共享开关、历史列表），
 * 但两者的目标 ID 是两套注册表（结构 / 群系），光靠 ID 分不开；而且界面要靠它决定
 * 显示名走 {@code structure.*} 还是 {@code biome.*} 翻译键。旧存档没有这个字段，读出来
 * 按 {@link SearchKind#STRUCTURE} 处理，正好对得上旧语义。</p>
 *
 * <p>为什么记录发现者：{@code search.sharedDiscoveries} 开启时，历史列表要显示“由谁发现”；
 * 关闭时只列自己的记录，发现者字段自然用不上，但保留它可以让切换配置不丢信息。</p>
 *
 * @param playerId     发现者的 UUID
 * @param playerName   发现者名字（共享模式显示用）
 * @param dimension    目标所在维度
 * @param structureSet 搜索目标 ID（结构 ID / 群系 ID；字段名沿用旧名）
 * @param structure    实际命中的结构 ID（群系模式下与目标相同——采样点无法区分同一群系的不同变体）
 * @param pos          命中坐标（结构起点 / 群系采样点）
 * @param gameTime     发现时的游戏时间（用于排序与淘汰）
 * @param kind         搜索目标类型（结构 / 群系）
 */
public record DiscoveryEntry(UUID playerId, String playerName, ResourceLocation dimension,
                             ResourceLocation structureSet, ResourceLocation structure,
                             BlockPos pos, long gameTime, SearchKind kind) {

    /**
     * 规范化构造：坐标转不可变副本，名字 / ID / 类型统一成非 null。
     */
    public DiscoveryEntry {
        playerId = Objects.requireNonNull(playerId, "playerId");
        dimension = Objects.requireNonNull(dimension, "dimension");
        structureSet = Objects.requireNonNull(structureSet, "structureSet");
        structure = Objects.requireNonNull(structure, "structure");
        pos = Objects.requireNonNull(pos, "pos").immutable();
        playerName = playerName == null ? "" : playerName;
        kind = SearchKind.orDefault(kind);
    }

    /**
     * 兼容旧调用方的构造：不给类型时一律按「结构」处理。
     *
     * @param playerId     发现者 UUID
     * @param playerName   发现者名字
     * @param dimension    维度
     * @param structureSet 搜索目标 ID（结构 / 群系）
     * @param structure    命中的结构 ID
     * @param pos          坐标
     * @param gameTime     发现时间
     */
    public DiscoveryEntry(UUID playerId, String playerName, ResourceLocation dimension,
                          ResourceLocation structureSet, ResourceLocation structure,
                          BlockPos pos, long gameTime) {
        this(playerId, playerName, dimension, structureSet, structure, pos, gameTime,
                SearchKind.STRUCTURE);
    }

    /**
     * 去重键：类型 + 维度 + 目标 + 坐标。
     *
     * <p>用长整型坐标压缩后拼字符串，避免每次查询都构造复杂对象；查询发生在搜索任务的
     * 每个圆心（最多几千次），字符串比较足够快。</p>
     *
     * @return 去重键
     */
    public String key() {
        return key(kind, dimension, structureSet, pos);
    }

    /**
     * 生成去重键（静态版本，供未构造条目的查询使用）。
     *
     * @param kind         搜索目标类型
     * @param dimension    维度
     * @param structureSet 搜索目标 ID
     * @param pos          坐标
     * @return 去重键
     */
    public static String key(SearchKind kind, ResourceLocation dimension,
                             ResourceLocation structureSet, BlockPos pos) {
        return SearchKind.orDefault(kind) + "|" + dimension + "|" + structureSet + "|" + pos.asLong();
    }
}
