package com.glasstarnight.starwardhearth.flavor;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.api.FlavorResource;
import com.glasstarnight.starwardhearth.api.FlavorResourceValues;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorEffect;
import com.glasstarnight.starwardhearth.api.FlavorFace;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorMerger;
import com.glasstarnight.starwardhearth.flavor.effect.ParticleSpec;
import com.glasstarnight.starwardhearth.flavor.effect.SoundSpec;
import com.glasstarnight.starwardhearth.star.StarEntry;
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
 * 风味合并结果的**「星核面」**：这台星核自己是什么样。
 *
 * <p>它回答的是「用它占星时能搜多远、它算不算露天、砸掉它产出什么」——这三件事
 * <b>与玩家站在哪个坐标无关</b>，所以本类<b>刻意不提供 combine</b>：领域重叠、位置查询
 * 都不该改动它们。旧版把它们塞进位置规则快照，导致 {@code combine} 会合并破坏产物，
 * 而消费点又从不读合并结果，属于「合并不存在的语义」。</p>
 *
 * <p>与 {@link DomainRules}（位置面）的关系：两者都从同一份「风味 ID → 等级」合并而来，
 * 各自只收自己那一面的原语，互不引用。</p>
 *
 * @param searchMultiplier 占星仪搜索半径倍率
 * @param treatAsOutdoors  是否被视为露天（只绕过传送判定第一条）
 * @param shatter          星核被破坏时是否粉碎
 * @param shatterDust      粉碎掉落的星尘数量
 * @param particles        触发点要放的粒子
 * @param sounds           触发点要播的音效
 * @param toll             传送费用
 * @param resources        附属原语贡献的外部资源合并值（星核面；没有时为空快照）
 */
public record StarStats(double searchMultiplier, boolean treatAsOutdoors, boolean shatter, int shatterDust,
                        List<ParticleSpec> particles, List<SoundSpec> sounds, int searchToll, TollSpec toll,
                        FlavorResourceValues resources) {

    /** 日志记录器。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 已警告过的面不匹配（同一资源只报一次，避免每个节拍刷屏）。 */
    private static final Set<String> WARNED_FACE = ConcurrentHashMap.newKeySet();

    /** 没有任何风味时的空属性。 */
    public static final StarStats EMPTY = new StarStats(1.0D, false, false, 0,
            List.of(), List.of(), 0, TollSpec.EMPTY);

    /**
     * 规范化构造：倍率按公共上限夹取，星尘数量非负。
     *
     * @param searchMultiplier 搜索半径倍率
     * @param treatAsOutdoors  是否视为露天
     * @param shatter          是否粉碎
     * @param shatterDust      粉碎星尘数量
     * @param particles        触发点粒子
     * @param sounds           触发点音效
     * @param searchToll       每次占星仪搜索消耗的经验等级
     * @param toll             传送费用
     * @param resources        外部资源合并值
     */
    public StarStats {
        searchMultiplier = FlavorLimits.clampMultiplier(searchMultiplier);
        shatterDust = Math.max(0, shatterDust);
        searchToll = Math.max(0, searchToll);
        particles = List.copyOf(particles);
        sounds = List.copyOf(sounds);
        resources = resources == null ? FlavorResourceValues.EMPTY : resources;
    }

    /**
     * 兼容旧调用点：不带外部资源时按空快照构造。
     *
     * @param searchMultiplier 占星仪搜索半径倍率
     * @param treatAsOutdoors  是否视为露天
     * @param shatter          是否粉碎
     * @param shatterDust      粉碎星尘数量
     * @param particles        触发点粒子
     * @param sounds           触发点音效
     * @param searchToll       每次占星仪搜索消耗的经验等级
     * @param toll             传送费用
     */
    public StarStats(double searchMultiplier, boolean treatAsOutdoors, boolean shatter, int shatterDust,
                     List<ParticleSpec> particles, List<SoundSpec> sounds, int searchToll, TollSpec toll) {
        this(searchMultiplier, treatAsOutdoors, shatter, shatterDust, particles, sounds, searchToll, toll,
                FlavorResourceValues.EMPTY);
    }

    /**
     * 判断这份属性是否含有任何实际效果。
     *
     * @return 全是默认值时返回 {@code false}
     */
    public boolean hasAny() {
        return searchMultiplier != 1.0D || treatAsOutdoors || shatter || searchToll > 0
                || !particles.isEmpty() || !sounds.isEmpty() || !toll.isEmpty()
                || !resources.isEmpty();
    }

    /**
     * 从一颗星星的档案合并星核面属性。
     *
     * @param entry 星星档案；为 {@code null} 时返回 {@link #EMPTY}
     * @return 合并结果
     */
    public static StarStats of(@Nullable StarEntry entry) {
        return entry == null ? EMPTY : of(entry.flavors());
    }

    /**
     * 从“风味 ID → 等级”的映射合并星核面属性。
     *
     * <p><b>总开关在这里生效</b>：{@code flavor.enabled} 关闭时一律返回 {@link #EMPTY}。
     * 与 {@link DomainRules#of(Map)} 各自判断一次——两面是两条独立入口，语义相同，
     * 不是把开关散落到业务调用点。</p>
     *
     * @param applied 星核身上挂着的风味（{@link AppliedFlavors#levels()}）
     * @return 合并结果；总开关关闭或一个风味都没有时返回 {@link #EMPTY}
     */
    public static StarStats of(Map<ResourceLocation, Integer> applied) {
        if (!Config.flavorEnabled) {
            return EMPTY;
        }
        if (applied.isEmpty()) {
            return EMPTY;
        }
        Accumulator accumulator = new Accumulator();
        for (Map.Entry<ResourceLocation, Integer> entry : applied.entrySet()) {
            FlavorType flavor = FlavorRegistry.byId(entry.getKey());
            if (flavor == null) {
                // 数据包把这种风味删了 / 改名了：存档里的旧 ID 静默失效
                continue;
            }
            int level = Math.max(1, Math.min(flavor.maxLevel(), entry.getValue()));
            for (FlavorEffect effect : flavor.effects()) {
                accumulator.accept(effect, level);
            }
        }
        return accumulator.build();
    }

    /**
     * 合并后的传送费用。
     *
     * <p><b>费用可以带一个药水效果</b>（{@code effect} + {@code durationTicks}）：写完「传送消耗
     * 2 级经验」之后还能再要求「传送后获得 10 秒虚弱」。多个风味各自的数值费用累加，
     * 效果则**先到先得**（与 {@code entryItem} 同一口径）——同一效果出现两次才取最长时长，
     * 不同效果不叠加：一次传送挂三个 debuff 不是任何单一风味的本意。</p>
     *
     * @param hunger        饥饿点数
     * @param experience    经验等级
     * @param items         物品 ID → 数量
     * @param effect        传送后施加的药水效果；{@code null} = 没有效果代价
     * @param durationTicks 效果时长（tick）；{@code effect} 为 {@code null} 时恒为 0
     */
    public record TollSpec(int hunger, int experience, Map<ResourceLocation, Integer> items,
                           @Nullable ResourceLocation effect, int durationTicks) {

        /** 没有费用。 */
        public static final TollSpec EMPTY = new TollSpec(0, 0, Map.of(), null, 0);

        /**
         * 规范化构造：数值非负，物品表不可变且保序，效果时长夹到一次性效果的合法区间。
         *
         * @param hunger        饥饿点数
         * @param experience    经验等级
         * @param items         物品 ID → 数量
         * @param effect        传送后施加的药水效果
         * @param durationTicks 效果时长
         */
        public TollSpec {
            hunger = Math.max(0, hunger);
            experience = Math.max(0, experience);
            items = Collections.unmodifiableMap(new LinkedHashMap<>(items));
            // 没效果就没有时长，避免「null 效果 + 20 tick」这种读起来矛盾的状态
            durationTicks = effect == null ? 0 : FlavorLimits.clampOneShotTicks(durationTicks);
        }

        /**
         * 三项费用与效果是否都为空。
         *
         * @return 没有任何代价返回 {@code true}
         */
        public boolean isEmpty() {
            return hunger <= 0 && experience <= 0 && items.isEmpty() && effect == null;
        }
    }

    /**
     * 合并过程的可变累加器。
     *
     * <p>只接受星核面的原语；其余（领域规则 / 几何 / 玩家状态）由 {@link DomainRules} 收。
     * 这样加新原语时「它属于哪一面」由所在的累加器直接决定。</p>
     *
     * <p><b>不属于本面的槽位不再列出来</b>：{@code FlavorMerger} 那边的槽位接口全是
     * {@code default} 空实现，所以这里只写真正收的 7 个（2026-12-12 收口，此前要为空实现
     * 另外 16 个方法各写一遍）。</p>
     */
    private static final class Accumulator implements FlavorMerger {

        /** 搜索半径倍率。 */
        private double searchMultiplier = 1.0D;

        /** 是否视为露天。 */
        private boolean treatAsOutdoors;

        /** 是否粉碎。 */
        private boolean shatter;

        /** 粉碎星尘数量。 */
        private int shatterDust;

        /** 粒子表现（同粒子同触发点去重）。 */
        private final List<ParticleSpec> particles = new ArrayList<>();

        /** 音效表现（同音效同触发点去重）。 */
        private final List<SoundSpec> sounds = new ArrayList<>();

        /** 表现条目上限：数据包写再多，也不至于一次播出几百条。 */
        private static final int MAX_PRESENTATIONS = 16;

        /** 传送费用：饥饿点数。 */
        private int tollHunger;

        /** 传送费用：经验等级。 */
        private int tollExperience;

        /** 传送费用：物品 ID → 数量。 */
        private final Map<ResourceLocation, Integer> tollItems = new LinkedHashMap<>();

        /** 占星仪搜索的经验费用（多个风味累加）。 */
        private int searchToll;

        /** 传送后施加的药水效果；{@code null} = 没有（多个风味先到先得）。 */
        @Nullable
        private ResourceLocation tollEffect;

        /** 传送效果的时长（tick）。 */
        private int tollEffectTicks;

        /** 附属原语贡献的外部资源（星核面）。 */
        private final FlavorResourceValues.Accumulator resources = new FlavorResourceValues.Accumulator();

        /**
         * 接收一条效果原语；不属于星核面的原语直接忽略（由位置面接收）。
         *
         * @param effect 效果
         * @param level  所属风味的等级
         */
        private void accept(FlavorEffect effect, int level) {
            if (effect.face() != FlavorFace.STAR) {
                return;
            }
            // 效果自己把值写进对应槽位；这里不再用 instanceof 识别每种原语
            effect.merge(level, this);
        }

        /** 星核面槽位：搜索倍率（调用方已乘方，这里只做各风味之间相乘）。 */
        @Override
        public void multiplySearch(double multiplier) {
            this.searchMultiplier *= multiplier;
        }

        /** 星核面槽位：只要有一个风味说“视为露天”就为真。 */
        @Override
        public void treatAsOutdoors() {
            this.treatAsOutdoors = true;
        }

        /** 星核面槽位：粉碎与星尘数量取最大。 */
        @Override
        public void shatter(int dust) {
            this.shatter = true;
            this.shatterDust = Math.max(this.shatterDust, dust);
        }

        /** 星核面槽位：同粒子同触发点去重。 */
        @Override
        public void addParticle(ParticleSpec spec) {
            mergeParticle(spec);
        }

        /** 星核面槽位：同音效同触发点去重。 */
        @Override
        public void addSound(SoundSpec spec) {
            mergeSound(spec);
        }

        /** 星核面槽位：传送费用累加（多个风味相加）。 */
        @Override
        public void addToll(int hunger, int experience, @Nullable ResourceLocation item, int count,
                            @Nullable ResourceLocation effect, int durationTicks) {
            this.tollHunger += Math.max(0, hunger);
            this.tollExperience += Math.max(0, experience);
            if (item != null && count > 0) {
                this.tollItems.merge(item, count, Integer::sum);
            }
            // 效果先到先得：已有不同效果时不覆盖；同一效果出现两次才取最长时长
            if (effect != null) {
                if (this.tollEffect == null) {
                    this.tollEffect = effect;
                    this.tollEffectTicks = durationTicks;
                } else if (this.tollEffect.equals(effect)) {
                    this.tollEffectTicks = Math.max(this.tollEffectTicks, durationTicks);
                }
            }
        }

        /** 星核面槽位：占星仪搜索的经验费用累加。 */
        @Override
        public void addSearchToll(int experience) {
            this.searchToll += Math.max(0, experience);
        }

        /**
         * 星核面槽位：收下一条外部资源的贡献（只收星核面资源；位置面由 {@link DomainRules} 收）。
         *
         * @param resource 资源定义
         * @param value    贡献值
         * @param <T>      值类型
         */
        @Override
        public <T> void offer(FlavorResource<T> resource, T value) {
            if (resource == null) {
                return;
            }
            if (resource.face() != FlavorFace.STAR) {
                String id = String.valueOf(resource.id());
                if (WARNED_FACE.add(id)) {
                    LOGGER.warn("[StarwardHearth] 外部资源贡献被忽略：{} 属于 {} 面，却被星核面原语贡献；"
                            + "请让原语的 face 与资源的 face 保持一致。", id, resource.face());
                }
                return;
            }
            this.resources.offer(resource, value);
        }

        /**
         * 合并一条粒子表现：同粒子 + 同触发点只留一条，参数取较大值。
         *
         * @param spec 新表现
         */
        private void mergeParticle(ParticleSpec spec) {
            for (int i = 0; i < this.particles.size(); i++) {
                ParticleSpec existing = this.particles.get(i);
                if (existing.particle().equals(spec.particle()) && existing.trigger() == spec.trigger()) {
                    this.particles.set(i, new ParticleSpec(spec.particle(),
                            Math.max(existing.count(), spec.count()),
                            Math.max(existing.radius(), spec.radius()),
                            Math.max(existing.height(), spec.height()),
                            Math.max(existing.speed(), spec.speed()),
                            spec.trigger()));
                    return;
                }
            }
            if (this.particles.size() < MAX_PRESENTATIONS) {
                this.particles.add(spec);
            }
        }

        /**
         * 合并一条音效表现：同音效 + 同触发点只留一条，音量 / 音调取较大值。
         *
         * @param spec 新表现
         */
        private void mergeSound(SoundSpec spec) {
            for (int i = 0; i < this.sounds.size(); i++) {
                SoundSpec existing = this.sounds.get(i);
                if (existing.sound().equals(spec.sound()) && existing.trigger() == spec.trigger()) {
                    this.sounds.set(i, new SoundSpec(spec.sound(),
                            Math.max(existing.volume(), spec.volume()),
                            Math.max(existing.pitch(), spec.pitch()),
                            spec.trigger()));
                    return;
                }
            }
            if (this.sounds.size() < MAX_PRESENTATIONS) {
                this.sounds.add(spec);
            }
        }

        /**
         * 产出不可变结果。
         *
         * @return 星核面属性快照
         */
        private StarStats build() {
            return new StarStats(this.searchMultiplier, this.treatAsOutdoors,
                    this.shatter, this.shatterDust, this.particles, this.sounds,
                    this.searchToll,
                    new TollSpec(this.tollHunger, this.tollExperience, this.tollItems,
                            this.tollEffect, this.tollEffectTicks),
                    this.resources.build());
        }
    }
}
