package com.glasstarnight.starwardhearth.api;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 外部资源合并后的不可变值快照（放在 {@code DomainRules} / {@code StarStats} 里传递）。
 *
 * <p>只保存**实际有贡献的**资源 ID；没有贡献的资源由调用方通过
 * {@link #get(FlavorResource)} 拿到 {@link FlavorResource#defaultValue()}。
 * 这保证「有风味设定了倍率 1.0」与「没有任何风味设定」在净结果里可以区分开。</p>
 *
 * <p><b>口径</b>：一份快照只代表合并它的那个范围——星核悬停框里的快照是单颗星自己的
 * 风味结果；{@link DomainRuleView#resources()} 里的快照是位置周围多个领域叠加后的结果。
 * 两者都用 {@link #describe()} 展示时数值可以不同，这是口径差异，不是丢值。</p>
 */
public final class FlavorResourceValues {

    /** 日志记录器。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 已经警告过的丢弃原因（同一原因只报一次，避免每个节拍刷屏）。 */
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    /** 没有任何外部资源贡献时的空快照。 */
    public static final FlavorResourceValues EMPTY = new FlavorResourceValues(Map.of());

    /** 资源 ID → 合并后的值（保序不可变）。 */
    private final Map<ResourceLocation, Object> values;

    /**
     * 构造一份值快照。
     *
     * @param values 资源 ID → 值；可为 {@code null}（按空处理）
     */
    public FlavorResourceValues(Map<ResourceLocation, Object> values) {
        this.values = Collections.unmodifiableMap(
                new LinkedHashMap<>(values == null ? Map.of() : values));
    }

    /**
     * 是否没有任何资源贡献。
     *
     * @return 空快照返回 {@code true}
     */
    public boolean isEmpty() {
        return values.isEmpty();
    }

    /**
     * 只读视图：资源 ID → 值（保序）。
     *
     * @return 值的只读映射
     */
    public Map<ResourceLocation, Object> asMap() {
        return values;
    }

    /**
     * 读取一条资源的合并值。
     *
     * @param resource 资源定义
     * @param <T>      值类型
     * @return 有贡献时返回合并值，否则返回资源的默认值
     */
    @SuppressWarnings("unchecked")
    public <T> T get(FlavorResource<T> resource) {
        Object value = values.get(resource.id());
        return value == null ? resource.defaultValue() : (T) value;
    }

    /**
     * 判断某条资源是否有贡献。
     *
     * @param resource 资源定义
     * @return 有贡献返回 {@code true}
     */
    public boolean contains(FlavorResource<?> resource) {
        return values.containsKey(resource.id());
    }

    /**
     * 按资源各自的合并策略合并两份快照（领域重叠时使用）。
     *
     * @param other 另一份快照
     * @return 合并结果；未注册的资源无法合并时保留先到的值
     */
    public FlavorResourceValues merge(FlavorResourceValues other) {
        if (other == null || other.isEmpty()) {
            return this;
        }
        Map<ResourceLocation, Object> merged = new LinkedHashMap<>(values);
        for (Map.Entry<ResourceLocation, Object> entry : other.values.entrySet()) {
            Object first = merged.get(entry.getKey());
            if (first == null) {
                merged.put(entry.getKey(), entry.getValue());
                continue;
            }
            FlavorResource<?> resource = FlavorResourceRegistry.byId(entry.getKey());
            if (resource == null) {
                // 资源已不存在（或未注册）：无法知道怎么合并，保留已有值
                warnOnce("merge-unregistered|" + entry.getKey(),
                        "合并外部资源快照时忽略了未注册的资源 " + entry.getKey()
                                + "：注册表里已经没有这个 ID，无法按它的 merge 策略合并。");
                continue;
            }
            merged.put(entry.getKey(), mergeTyped(resource, first, entry.getValue()));
        }
        return new FlavorResourceValues(merged);
    }

    /**
     * 把所有有贡献的资源翻成净结果展示行（按资源注册/贡献顺序）。
     *
     * <p>等价于 {@link #describe(FlavorDescribeContext)} 传入空上下文。</p>
     *
     * @return 展示行（不可变）；资源没有覆盖 describe 时为空
     */
    public List<FlavorSummaryRow> describe() {
        return describe(FlavorDescribeContext.EMPTY);
    }

    /**
     * 把所有有贡献的资源翻成净结果展示行，并把上下文交给资源的
     * {@link FlavorResource#describe(Object, FlavorDescribeContext)}。
     *
     * <p>悬停框刷新时传入世界 / 星核坐标 / 星核身份（无查看者）；附属自己给某名玩家算
     * 展示行时可用带 {@link FlavorDescribeContext#viewer()} 的上下文。注意本快照本身仍是
     * 单星或单次叠加的值，上下文不会改变快照范围。</p>
     *
     * @param context 展示上下文；为 {@code null} 时按空上下文处理
     * @return 展示行（不可变）；资源没有覆盖 describe 时为空
     */
    public List<FlavorSummaryRow> describe(@Nullable FlavorDescribeContext context) {
        if (values.isEmpty()) {
            return List.of();
        }
        FlavorDescribeContext effective = context == null ? FlavorDescribeContext.EMPTY : context;
        List<FlavorSummaryRow> rows = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Object> entry : values.entrySet()) {
            FlavorResource<?> resource = FlavorResourceRegistry.byId(entry.getKey());
            if (resource == null) {
                continue;
            }
            rows.addAll(describeTyped(resource, entry.getValue(), effective));
        }
        return List.copyOf(rows);
    }

    /**
     * 用通配泛型调用资源的合并函数（注册时已保证同 ID 是同一类型）。
     *
     * @param resource 资源
     * @param first    先到的值
     * @param second   后到的值
     * @return 合并结果
     */
    @SuppressWarnings("unchecked")
    private static Object mergeTyped(FlavorResource<?> resource, Object first, Object second) {
        return ((FlavorResource<Object>) resource).merge(first, second);
    }

    /**
     * 用通配泛型调用资源的展示函数。
     *
     * @param resource 资源
     * @param value    合并后的值
     * @param context  展示上下文
     * @return 展示行
     */
    @SuppressWarnings("unchecked")
    private static List<FlavorSummaryRow> describeTyped(FlavorResource<?> resource, Object value,
                                                         FlavorDescribeContext context) {
        return ((FlavorResource<Object>) resource).describe(value, context);
    }

    /**
     * 记录一条被忽略的资源贡献（同一原因只报一次）。
     *
     * <p>为什么是警告而不是抛异常：风味解析在数据包重载路径里，一条坏贡献不该打断整份
     * 数据包；但完全静默会让附属作者只能从「效果没生效」反推。用一次性警告把原因写明。</p>
     *
     * @param key     去重键（原因 + 资源 ID）
     * @param message 日志正文
     */
    private static void warnOnce(String key, String message) {
        if (WARNED.add(key)) {
            LOGGER.warn("[StarwardHearth] {}", message);
        }
    }

    /**
     * 合并过程中的可变累加器：同一资源来一次就按它的合并策略合一次。
     */
    public static final class Accumulator {

        /** 资源 ID → 当前合并值（保序）。 */
        private final Map<ResourceLocation, Object> values = new LinkedHashMap<>();

        /**
         * 收下一份资源贡献。
         *
         * <p>未注册的资源与 {@code null} 值会被忽略：外部原语忘了先注册资源时，
         * 让数据包解析继续、只是这条值不生效，比抛异常打断整份风味加载更好。
         * 忽略时会按原因记录一次性 {@code WARN} 日志，不再完全静默。</p>
         *
         * @param resource 资源定义
         * @param value    贡献值
         * @param <T>      值类型
         */
        public <T> void offer(FlavorResource<T> resource, T value) {
            if (resource == null) {
                return;
            }
            String id = String.valueOf(resource.id());
            if (value == null) {
                warnOnce("null-value|" + id,
                        "外部资源贡献被忽略：" + id + " 的值为 null。请让 contribute 始终给出非空值。");
                return;
            }
            if (FlavorResourceRegistry.byId(resource.id()) != resource) {
                warnOnce("unregistered|" + id,
                        "外部资源贡献被忽略：" + id + " 不是 FlavorResourceRegistry.register(...) 返回的"
                                + "同一对象（未注册，或用了另一份实例）。请把 register 的返回值保存为"
                                + "静态字段并在 contribute 中传入它。");
                return;
            }
            Object existing = values.get(resource.id());
            values.put(resource.id(), existing == null
                    ? value
                    : mergeTyped(resource, existing, value));
        }

        /**
         * 合并一份已算好的快照（领域重叠时使用）。
         *
         * @param other 另一份快照
         */
        public void merge(FlavorResourceValues other) {
            if (other == null || other.isEmpty()) {
                return;
            }
            for (Map.Entry<ResourceLocation, Object> entry : other.asMap().entrySet()) {
                FlavorResource<?> resource = FlavorResourceRegistry.byId(entry.getKey());
                if (resource == null) {
                    warnOnce("merge-unregistered|" + entry.getKey(),
                            "合并外部资源快照时忽略了未注册的资源 " + entry.getKey()
                                    + "：注册表里已经没有这个 ID，无法按它的 merge 策略合并。");
                    continue;
                }
                Object existing = values.get(entry.getKey());
                values.put(entry.getKey(), existing == null
                        ? entry.getValue()
                        : mergeTyped(resource, existing, entry.getValue()));
            }
        }

        /**
         * 产出不可变快照。
         *
         * @return 值快照
         */
        public FlavorResourceValues build() {
            return values.isEmpty() ? EMPTY : new FlavorResourceValues(values);
        }
    }
}
