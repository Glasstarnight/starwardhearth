package com.glasstarnight.starwardhearth.api;

import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * 一条可合并的外部风味资源（数值 / 状态）。
 *
 * <p>外部原语的 {@link PrimitiveEffect#contribute(int, FlavorSink)} 调用
 * {@link FlavorSink#offer(FlavorResource, Object)} 贡献值，主模组会按本接口的 {@link #merge}
 * 把多个风味、多个重叠领域贡献的值合并起来。合并结果不参与内置原语自己的执行——需要消费它
 * 的附属模组自己订阅事件或使用查询 API 读取。</p>
 *
 * <p>实现了 {@link #describe} 的资源，其最终值会由服务端算成展示行放进星核悬停框的
 * 「净结果」段并经方块实体同步到客户端，客户端**不需要**安装附属模组也能显示。
 * 注意悬停框算的是**这一颗星核自己的风味合并结果**（单星口径）；玩家实际处于多个领域
 * 重叠处时，执行器按叠加后的规则结算（见 {@link DomainRuleView#resources()}），两处
 * 数值可以不同。</p>
 *
 * <p><b>边界</b>：外部资源不进入主模组的固定净结果字段与内置消费点，也不会被主模组内置的
 * 数值夹取规则自动处理。需要上限 / 下限时，请在自己的 {@link #merge}、{@link #contribute}
 * 或展示函数里夹好。</p>
 *
 * @param <T> 值类型；同一个资源的值在合并过程中只在本模组与注册它的附属之间流转
 */
public interface FlavorResource<T> {

    /**
     * 资源 ID（必须用 {@code modid:name} 形式并先注册）。
     *
     * @return 资源 ID
     */
    ResourceLocation id();

    /**
     * 归属面：位置面（领域重叠时合并）或星核面（每颗星核单独算）。
     *
     * @return 归属面
     */
    FlavorFace face();

    /**
     * 没有贡献时读取到的默认值（不能为 {@code null}）。
     *
     * @return 默认值
     */
    T defaultValue();

    /**
     * 合并两份贡献值，返回新值（不要把输入对象改掉，值会被快照保存）。
     *
     * @param first  先到的值
     * @param second 后到的值
     * @return 合并结果
     */
    T merge(T first, T second);

    /**
     * 把合并后的值翻成净结果段里的展示行（多语言文本）。
     *
     * <p>默认不展示；需要出现在悬停框净结果段里的资源应覆盖它，并用自己的
     * {@link #id()} / {@link #face()} 构造 {@link FlavorSummaryRow}。</p>
     *
     * <p>这是无上下文版本：需要世界 / 坐标 / 星核身份 / 查看者时请改为覆盖
     * {@link #describe(Object, FlavorDescribeContext)}；本方法仍会被无上下文调用方用到，
     * 新资源请同时实现两者或只依赖带上下文的重载。</p>
     *
     * @param value 合并后的最终值
     * @return 展示行；不展示时返回空列表
     */
    default List<FlavorSummaryRow> describe(T value) {
        return List.of();
    }

    /**
     * 带上下文的展示函数：需要按世界、星核坐标、玩家不同而变化时覆盖它。
     *
     * <p>默认转调 {@link #describe(Object)}，所以只实现了旧方法的资源行为不变。
     * 悬停框刷新时上下文带服务端维度 / 星核坐标 / 星核身份，<b>没有查看者</b>
     * （{@link FlavorDescribeContext#viewer()} 为 {@code null}）；附属自己给某名玩家生成
     * 展示行时可以传入带查看者的上下文。若想让物品名本地化，把
     * {@link FlavorTranslatable} 放进 {@link FlavorSummaryRow}，不要依赖查看者的客户端语言。</p>
     *
     * @param value   合并后的最终值
     * @param context 展示上下文
     * @return 展示行；不展示时返回空列表
     */
    default List<FlavorSummaryRow> describe(T value, FlavorDescribeContext context) {
        return describe(value);
    }
}
