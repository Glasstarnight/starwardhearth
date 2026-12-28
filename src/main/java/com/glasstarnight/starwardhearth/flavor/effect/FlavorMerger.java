package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorResource;
import com.glasstarnight.starwardhearth.flavor.effect.slot.DomainAttributeSlots;
import com.glasstarnight.starwardhearth.flavor.effect.slot.DomainExtraSlots;
import com.glasstarnight.starwardhearth.flavor.effect.slot.DomainGateSlots;
import com.glasstarnight.starwardhearth.flavor.effect.slot.DomainPulseSlots;
import com.glasstarnight.starwardhearth.flavor.effect.slot.DomainRateSlots;
import com.glasstarnight.starwardhearth.flavor.effect.slot.DomainRuleSlots;
import com.glasstarnight.starwardhearth.flavor.effect.slot.DomainWindowSlots;
import com.glasstarnight.starwardhearth.flavor.effect.slot.GeometrySlots;
import com.glasstarnight.starwardhearth.flavor.effect.slot.StarSlots;

/**
 * 合并槽位的**组合入口**：原语把自己的效果写进所属面的累加器。
 *
 * <p>这是「三步管理方案」的第 3 步——效果类不再由容器用 {@code instanceof} 链识别，
 * 而是自己调用对应的槽位方法。</p>
 *
 * <p><b>方法不在这里，在 {@link com.glasstarnight.starwardhearth.flavor.effect.slot}</b>：
 * 这个接口只做 {@code extends}，把按资源拆开的九个槽位接口拼成一个门面。这样做的理由是
 * 2026-12-12 的账：原来那一个接口有 40 个方法声明（22 抽象 + 18 default），三个累加器
 * 为了满足抽象方法必须为**不属于自己面的资源**写空实现，合计 82 个方法体。拆开后全部是
 * {@code default} 空实现，每个累加器只实现自己关心的（32 / 7 / 1 个）。</p>
 *
 * <p><b>为什么不改成「effect 返回资源变更值」</b>：那要动 {@link FlavorEffect#merge(int, FlavorMerger)}
 * 的签名、36 个 effect 类，以及净结果（{@code NetFlavorSummary}）按字段编码的 28 个 key。
 * 收益要拿协议兼容去换，不值。现在的形状对**数据包与新原语**是零影响：
 * 数据包只写 {@code type} 字符串；新原语在对应资源接口里加一个 {@code default} 方法即可，
 * 36 个 effect 类与三个累加器都不用改。</p>
 *
 * <p><b>两个面各实现一半</b>：{@code DomainRules} 的累加器只实现位置面那几组，
 * {@code StarStats} 只实现 {@link StarSlots}，{@code DomainGeometryRules} 只实现
 * {@link GeometrySlots}；不属于自己面的槽位是空实现，正常情况下永远不会被调用
 * （{@code accept} 会先按 {@code FlavorFace} 过滤）。</p>
 *
 * <p><b>合并策略写在各面的实现里</b>，不在这里：位置面的布尔规则是「先到先得」、
 * 倍率是相乘；星核面的搜索倍率也是相乘、破坏产物取最大。原语只负责“我想设定什么”，
 * 不负责“和已有的怎么合并”。</p>
 */
public interface FlavorMerger extends DomainRuleSlots, DomainRateSlots, DomainExtraSlots,
        DomainPulseSlots, DomainWindowSlots, DomainAttributeSlots, DomainGateSlots,
        StarSlots, GeometrySlots {

    /**
     * 收下一条**外部资源**的贡献值（附属原语用）。
     *
     * <p>默认空实现：几何累加器与不属于该面的累加器不关心外部资源；实际合并由
     * {@code DomainRules.Accumulator}（位置面）与 {@code StarStats.Accumulator}（星核面）
     * 覆盖。资源必须先用 {@link com.glasstarnight.starwardhearth.api.FlavorResourceRegistry}
     * 注册，否则这条贡献会被忽略。</p>
     *
     * @param resource 资源定义
     * @param value    贡献值（原语自己按等级算好）
     * @param <T>      值类型
     */
    default <T> void offer(FlavorResource<T> resource, T value) {
    }
}
