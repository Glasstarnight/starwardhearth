package com.glasstarnight.starwardhearth.api;

import javax.annotation.Nullable;

/**
 * 占星仪的搜索目标类型（**结构与群系共用同一套搜索骨架，只用它区分“单次调用查什么”**）。
 *
 * <p>为什么需要它：圆心网格、每 tick 预算、TPS 自适应、慢调用熔断、防饿死推进、记录去重、
 * 历史与“设为引路星”全部是两种模式共用的；唯一不同的是“对一个圆心发什么调用”——
 * 结构走 {@code findNearestMapStructure}，群系走 {@code findBiomeHorizontal}。把差异收在一个
 * 枚举里，任务推进与界面都不需要写两遍。</p>
 *
 * <p>它还会随记录、网络包一起走：{@code DiscoveryEntry} 靠它区分“这条记录是结构还是群系”，
 * 界面靠它决定显示名走 {@code structure_set.*} 还是 {@code biome.*} 翻译键。因此这个枚举放在
 * 服务端 / 客户端都能引用的 {@code search} 包，不依赖任何客户端类。</p>
 */
public enum SearchKind {

    /** 结构（{@code findNearestMapStructure}，目标 ID 是结构集合 ID）。 */
    STRUCTURE(0, "structure"),

    /** 群系（{@code findBiomeHorizontal}，目标 ID 是群系 ID）。 */
    BIOME(1, "biome");

    /** 网络与存档里用的稳定编号（新增类型只能往后加，旧编号不能改）。 */
    private final byte id;

    /** 日志与配置里用的可读名字。 */
    private final String key;

    SearchKind(int id, String key) {
        this.id = (byte) id;
        this.key = key;
    }

    /**
     * 稳定编号（写进网络包与存档）。
     *
     * @return 编号
     */
    public byte id() {
        return id;
    }

    /**
     * 可读名字（日志用，例如“结构 / 群系”）。
     *
     * @return 英文小写单词
     */
    public String key() {
        return key;
    }

    /**
     * 按编号还原类型；认不出的编号一律按「结构」处理。
     *
     * <p>兜底成结构而不是抛异常：旧存档里根本没有这个字段，读到的就是 0，
     * 而 0 本来就是结构——旧数据必须继续可用。</p>
     *
     * @param id 编号
     * @return 对应类型
     */
    public static SearchKind byId(byte id) {
        return id == BIOME.id ? BIOME : STRUCTURE;
    }

    /**
     * 按编号还原类型（{@code null} 安全的版本，供可能缺字段的地方使用）。
     *
     * @param kind 类型，可为 {@code null}
     * @return 对应类型，{@code null} 时按结构处理
     */
    public static SearchKind orDefault(@Nullable SearchKind kind) {
        return kind == null ? STRUCTURE : kind;
    }
}
