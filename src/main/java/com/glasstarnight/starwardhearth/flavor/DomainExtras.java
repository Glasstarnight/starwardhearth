package com.glasstarnight.starwardhearth.flavor;

import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 风味合并结果的**「位置面·附加项」**：领域里除了三条布尔规则、几何倍率与玩家状态之外，
 * 那些会继续长出来的一组设置——清除药水效果、饥饿保持、氧气保持、禁止生成、允许飞行。
 *
 * <p><b>为什么要从 {@link DomainRules} 里拆出来</b>：三条布尔规则与玩家状态是领域语义的骨架，
 * 而附加项是“以后想到什么就往里加”的一类，数量只会增长。它们焊在一个 record 里时，每加一种
 * 附加原语都要改主 record 的构造、{@code EMPTY}、{@code hasAny}、累加器的 {@code add} /
 * {@code build}，还要在文档与悬停框里各改一处；拆包之后，加附加项只动本类与消费点，
 * 主 record 的组件数不再膨胀。（几何倍率同理，已经独立成 {@link DomainGeometryRules}。）</p>
 *
 * <p><b>与 {@code NetFlavorSummary.Extras} 的区别</b>：那个是**下发快照**（客户端画悬停框用），
 * 本类是**服务端合并结果**（事件与 tick 用）；两者字段刻意相近，但一个走网络、一个走执行，
 * 不合并成一个类——否则要么把网络字段塞进服务端逻辑，要么把执行逻辑带进协议。</p>
 *
 * @param clearedEffects    领域内要清除的药水效果
 * @param feedFood          每秒设置的饥饿值；{@code -1} = 不干预
 * @param feedSaturation    每秒设置的饱和度；{@code -1} = 不干预
 * @param breathAir         每秒设置的氧气值；{@code -1} = 不干预
 * @param blockedMobs       领域内不生成的实体类型
 * @param blockedCategories 领域内不生成的生物类别
 * @param allowFlight       领域内允许创造飞行
 */
public record DomainExtras(List<ResourceLocation> clearedEffects,
                           int feedFood,
                           float feedSaturation,
                           int breathAir,
                           Set<ResourceLocation> blockedMobs,
                           Set<String> blockedCategories,
                           Set<ResourceLocation> onlyMobs,
                           Set<String> onlyCategories,
                           boolean allowFlight) {

    /** 没有任何附加项时的空值。 */
    public static final DomainExtras EMPTY = new DomainExtras(List.of(), -1, -1.0F, -1,
            Set.of(), Set.of(), Set.of(), Set.of(), false);

    /**
     * 规范化构造：列表与集合复制成不可变，避免调用方后续改到合并结果。
     *
     * @param clearedEffects    要清除的药水效果
     * @param feedFood          每秒设置的饥饿值（-1 = 不干预）
     * @param feedSaturation    每秒设置的饱和度（-1 = 不干预）
     * @param breathAir         每秒设置的氧气值（-1 = 不干预）
     * @param blockedMobs       不生成的实体类型
     * @param blockedCategories 不生成的生物类别
     * @param onlyMobs          “只允许生成”的实体类型（白名单）
     * @param onlyCategories    “只允许生成”的生物类别（白名单）
     * @param allowFlight       领域内允许创造飞行
     */
    public DomainExtras {
        clearedEffects = List.copyOf(clearedEffects);
        blockedMobs = Set.copyOf(blockedMobs);
        blockedCategories = Set.copyOf(blockedCategories);
        onlyMobs = Set.copyOf(onlyMobs);
        onlyCategories = Set.copyOf(onlyCategories);
    }

    /**
     * 判断这份附加项里是否真的设置了什么。
     *
     * @return 全是默认值时返回 {@code false}
     */
    public boolean hasAny() {
        return !clearedEffects.isEmpty() || feedFood >= 0 || breathAir >= 0
                || !blockedMobs.isEmpty() || !blockedCategories.isEmpty()
                || !onlyMobs.isEmpty() || !onlyCategories.isEmpty() || allowFlight;
    }

    /**
     * 合并两份附加项（领域重叠时使用，{@link DomainRules#combine} 的内部实现）。
     *
     * @param first  第一份
     * @param second 第二份
     * @return 合并结果
     */
    public static DomainExtras combine(DomainExtras first, DomainExtras second) {
        Accumulator accumulator = new Accumulator();
        accumulator.add(first);
        accumulator.add(second);
        return accumulator.build();
    }

    /**
     * 合并过程的可变累加器：只收附加项，合并策略写在这里（并集 / 取大 / 取或）。
     *
     * <p>由 {@link DomainRules.Accumulator} 持有一份，槽位方法直接委托过来——加附加原语时
     * 只需要在本类加一个槽位方法，主 record 不受影响。</p>
     */
    static final class Accumulator {

        /** 要清除的药水效果（去重）。 */
        private final List<ResourceLocation> clearedEffects = new ArrayList<>();

        /** 每秒设置的饥饿值；-1 = 不干预。 */
        private int feedFood = -1;

        /** 每秒设置的饱和度；-1 = 不干预。 */
        private float feedSaturation = -1.0F;

        /** 每秒设置的氧气值；-1 = 不干预。 */
        private int breathAir = -1;

        /** 领域内允许创造飞行。 */
        private boolean allowFlight;

        /** 不生成的实体类型（去重）。 */
        private final Set<ResourceLocation> blockedMobs = new LinkedHashSet<>();

        /** 不生成的生物类别（去重）。 */
        private final Set<String> blockedCategories = new LinkedHashSet<>();

        /** “只允许生成”的实体类型（白名单，去重）。 */
        private final Set<ResourceLocation> onlyMobs = new LinkedHashSet<>();

        /** “只允许生成”的生物类别（白名单，去重）。 */
        private final Set<String> onlyCategories = new LinkedHashSet<>();

        /**
         * 追加一种要清除的药水效果（取并集，上限 16）。
         *
         * @param effect 药水效果 ID
         */
        void clearEffect(ResourceLocation effect) {
            if (this.clearedEffects.size() < 16 && !this.clearedEffects.contains(effect)) {
                this.clearedEffects.add(effect);
            }
        }

        /**
         * 设定“领域内不饿”（多风味各取较大值）。
         *
         * @param food       饥饿值
         * @param saturation 饱和度
         */
        void keepFed(int food, float saturation) {
            this.feedFood = Math.max(this.feedFood, food);
            this.feedSaturation = Math.max(this.feedSaturation, saturation);
        }

        /**
         * 设定“领域内不耗氧”（多风味取较大值）。
         *
         * @param air 氧气值
         */
        void keepBreath(int air) {
            this.breathAir = Math.max(this.breathAir, air);
        }

        /**
         * 设定“领域内允许创造飞行”（取或）。
         *
         * @param value 是否允许
         */
        void allowFlight(boolean value) {
            this.allowFlight |= value;
        }

        /**
         * 追加一种不生成的实体（取并集，上限 64）。
         *
         * @param mobId 实体类型 ID
         */
        void blockMob(ResourceLocation mobId) {
            if (this.blockedMobs.size() < 64) {
                this.blockedMobs.add(mobId);
            }
        }

        /**
         * 追加一种不生成的生物类别（取并集，上限 16）。
         *
         * @param category 类别名
         */
        void blockCategory(String category) {
            if (this.blockedCategories.size() < 16) {
                this.blockedCategories.add(category);
            }
        }

        /**
         * 追加一种“只允许生成”的实体（白名单，取并集，上限 64）。
         *
         * <p>多个风味各给一个白名单时**取并集**：各自都表达“允许这些”，合起来就是允许
         * 所有人的允许项。取交集会让两个风味叠成“什么都不刷”，那不是任何一个风味的本意。</p>
         *
         * @param mobId 实体类型 ID
         */
        void onlyMob(ResourceLocation mobId) {
            if (this.onlyMobs.size() < 64) {
                this.onlyMobs.add(mobId);
            }
        }

        /**
         * 追加一种“只允许生成”的类别（白名单，取并集，上限 16）。
         *
         * @param category 类别名
         */
        void onlyCategory(String category) {
            if (this.onlyCategories.size() < 16) {
                this.onlyCategories.add(category);
            }
        }

        /**
         * 合并一份已算好的附加项（领域重叠时用）。
         *
         * @param extras 另一份附加项
         */
        void add(DomainExtras extras) {
            for (ResourceLocation id : extras.clearedEffects()) {
                clearEffect(id);
            }
            keepFed(extras.feedFood(), extras.feedSaturation());
            keepBreath(extras.breathAir());
            allowFlight(extras.allowFlight());
            for (ResourceLocation id : extras.blockedMobs()) {
                blockMob(id);
            }
            for (String category : extras.blockedCategories()) {
                blockCategory(category);
            }
            for (ResourceLocation id : extras.onlyMobs()) {
                onlyMob(id);
            }
            for (String category : extras.onlyCategories()) {
                onlyCategory(category);
            }
        }

        /**
         * 产出不可变的附加项快照。
         *
         * @return 合并结果
         */
        DomainExtras build() {
            return new DomainExtras(this.clearedEffects, this.feedFood, this.feedSaturation,
                    this.breathAir, this.blockedMobs, this.blockedCategories,
                    this.onlyMobs, this.onlyCategories, this.allowFlight);
        }
    }
}
