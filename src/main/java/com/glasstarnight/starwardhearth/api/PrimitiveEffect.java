package com.glasstarnight.starwardhearth.api;

/**
 * 一条解析后的风味效果（对外视图）。
 *
 * <p>附属模组实现 {@link FlavorPrimitive#parse} 时返回本接口的实现；主模组会把它适配进
 * 自己的合并流程。查询领域上下文时（{@link DomainContext#effectsOf(String)}）拿到的也是本
 * 接口：外部原语返回的是附属解析时产出的同一个对象，可以直接强转取自己的参数；内置原语
 * 返回的是只读视图。</p>
 *
 * <p>{@link #contribute(int, FlavorSink)} 只在主模组合并外部原语时调用，附属不需要自己调用。
 * 内置原语的视图调它会抛 {@link UnsupportedOperationException}（内置行为由主模组自己的
 * 合并槽位执行，不经过公开的输出口）。</p>
 */
public interface PrimitiveEffect {

    /**
     * 归属的原语定义（注册表里返回的是同一个对象）。
     *
     * @return 原语定义
     */
    FlavorPrimitive kind();

    /**
     * 数据包里的原语类型名（如 {@code domain_spawn}），由 {@link #kind()} 派生。
     *
     * @return 类型名
     */
    default String type() {
        return kind().id();
    }

    /**
     * 悬停框 / 物品提示里显示的那句话。
     *
     * @return 按语言分开的展示文本
     */
    FlavorText text();

    /** @return 是否属于正面效果（决定悬停框用绿色还是红色） */
    boolean positive();

    /** @return 数值是否随风味等级放大（决定悬停框是否追加等级符号） */
    boolean scalesWithLevel();

    /**
     * 是否是纯表现（粒子 / 音效）。
     *
     * @return 纯表现返回 {@code true}，默认 {@code false}
     */
    default boolean presentation() {
        return false;
    }

    /**
     * 归属面：位置面或星核面，由 {@link #kind()} 派生。
     *
     * @return 归属面
     */
    default FlavorFace face() {
        return kind().face();
    }

    /**
     * 把这条效果按等级贡献进合并流程（由主模组调用）。
     *
     * @param level 所属风味的等级（从 1 开始）
     * @param sink  外部资源输出口
     */
    void contribute(int level, FlavorSink sink);
}
