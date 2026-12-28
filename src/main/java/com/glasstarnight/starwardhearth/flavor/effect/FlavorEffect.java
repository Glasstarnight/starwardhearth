package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorPrimitive;
import com.glasstarnight.starwardhearth.api.FlavorSink;
import com.glasstarnight.starwardhearth.api.FlavorText;
import com.glasstarnight.starwardhearth.api.PrimitiveEffect;

/**
 * 一种风味效果原语（内部引擎版本）。
 *
 * <p><b>一种效果一个文件</b>：这里只放接口，具体种类在 {@code flavor/effect/} 下各自成类。
 * 接口只描述四件展示所需的事（类型名 / 文本 / 极性 / 是否追加强度符号），外加两件与
 * 管理相关的声明：{@link #kind()} 与 {@link #merge(int, FlavorMerger)}。</p>
 *
 * <p><b>与公开 API 的关系</b>：本接口继承 {@code api.PrimitiveEffect}（展示字段与
 * {@link FlavorSink} 输出口），内部原语与附属原语在分发与查询层是同一个公开类型；
 * 合并内部规则槽位用的 {@link #merge(int, FlavorMerger)} 只存在于内部，不进公开契约。</p>
 *
 * <p><b>为什么 {@link #kind()} 是抽象方法</b>：类型名与面目都只由 {@link FlavorPrimitive}
 * 派生。以前每个 effect 类各自硬编码一份字符串，写错一个字母就会让归属面兜底到星核面、
 * 让文档的实现追踪表对不上，而且不报任何错。</p>
 *
 * <p><b>为什么合并写在效果类里</b>：容器（{@code DomainRules} / {@code StarStats}）不用
 * {@code instanceof} 链识别每种原语；效果自己调用对应槽位，加原语时容器只要不掉新槽位
 * 就不用改。</p>
 *
 * <p>真正的执行不在这里——领域走 {@code DomainIndex} / {@code DomainHandler} /
 * {@code DomainEffectHandler}，传送走 {@code TeleportRegularity}，搜索走
 * {@code AstrolabeSearchService}，破坏走 {@code StarCoreBlock#onRemove}，
 * 表现走 {@code FlavorPresentation}。</p>
 */
public interface FlavorEffect extends PrimitiveEffect {

    /**
     * 归属的原语台账条目（唯一事实源）。
     *
     * @return 台账条目
     */
    @Override
    FlavorPrimitive kind();

    /** @return 悬停框里显示的那句话（JSON 语言对象，不占 lang） */
    @Override
    FlavorText text();

    /** @return 是否属于正面效果（决定悬停框用绿色还是红色） */
    @Override
    boolean positive();

    /** @return 是否属于“带数值强度”的效果：是则在悬停框后面追加等级符号 */
    @Override
    boolean scalesWithLevel();

    /**
     * 是否是**纯表现**（粒子 / 音效），而不是给玩家带来实际收益或代价的效果。
     *
     * <p>默认 {@code false}：新原语默认算“有效果”；只有真正只放粒子 / 放音效的类才覆盖成 {@code true}。</p>
     *
     * @return 纯表现返回 {@code true}
     */
    @Override
    default boolean presentation() {
        return false;
    }

    /**
     * 公开输出口：内置原语不走这里。
     *
     * <p>内置效果由主模组的内建合并槽位执行（{@link #merge(int, FlavorMerger)}）；公开
     * {@link PrimitiveEffect#contribute(int, FlavorSink)} 只用于外部适配器。查询接口返回的
     * 内置效果视图若有人调用本方法，直接抛出以提醒「这是只读视图」。</p>
     *
     * @param level 等级
     * @param sink  外部资源输出口
     */
    @Override
    default void contribute(int level, FlavorSink sink) {
        throw new UnsupportedOperationException("内置原语的效果不通过公开输出口贡献，只由主模组内建合并器执行");
    }

    /**
     * 把自己的效果合并进所属面的累加器。
     *
     * <p>实现方只负责“我想设定什么”（例如“开启免摔”），**不负责与已有值怎么合并**——
     * 合并策略（先到先得 / 相乘 / 取最大）由各面的 {@link FlavorMerger} 实现决定。</p>
     *
     * @param level  所属风味的等级（从 1 开始）
     * @param merger 所属面的合并槽位
     */
    void merge(int level, FlavorMerger merger);
}
