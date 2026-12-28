package com.glasstarnight.starwardhearth.flavor;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.api.FlavorResource;
import com.glasstarnight.starwardhearth.api.FlavorResourceValues;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorEffect;
import com.glasstarnight.starwardhearth.api.FlavorFace;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorMerger;
import com.glasstarnight.starwardhearth.flavor.effect.ItemSlotScope;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 风味合并结果的**「位置面」**：站在某个坐标上会怎样。
 *
 * <p>它回答的是「这里免不免摔、刷不刷怪、炸不炸得坏、能不能随时睡、身上挂什么状态、
 * 受伤 / 击退 / 挖掘 / 经验各乘多少」——所以它天生与 **位置** 绑定：多个领域重叠时用
 * {@link #combine} 合并，靠前者优先。
 * 与它相对的是 {@link StarStats}（星核面：搜索倍率 / 视为露天 / 破坏产物），
 * 那些是星核自己的属性，**与位置无关、永远不参与 combine**。</p>
 *
 * <p><b>几何倍率不在这里</b>：领域多大是星核自己的属性（与玩家站哪儿无关），合并两份位置规则时
 * 也没有任何消费点会读“合并后的倍率”。它由 {@link DomainGeometryRules} 单独合并，
 * 半径由 {@code DomainGeometry#of} 从单颗星核算——这样 {@link #combine} 里不会再出现
 * 「合并不存在的语义」，那正是当初拆出 {@link StarStats} 时要消灭的东西。</p>
 *
 * <p><b>为什么附加项另收进 {@link DomainExtras}</b>：清除效果 / 不饿 / 不耗氧 / 不生成 /
 * 允许飞行属于“想到了就加”的一类，数量会持续增长；它们焊在主 record 里时，每加一种
 * 都要改构造、{@code EMPTY}、{@code hasAny}、累加器与文档。拆出去之后，主 record 只保留
 * 五个基础槽位（四条规则 / 玩家状态 / 数值倍率 / 附加项），组件数不再随原语增长。
 * 为了不把调用点搅乱，本类仍提供 {@code clearedEffects()} / {@code feedFood()} 这些
 * 便捷访问器，转交给 {@link #extras}。</p>
 *
 * <p><b>叠加语义</b>（作者确认：各效果独立共存，带总上限）：</p>
 * <ul>
 *     <li>领域四条规则（免摔 / 刷怪 / 防爆 / 随时可睡）：**先到先得**——同一台星核上按附加顺序，第一条给出该规则的风味说了算，
 *         之后再附加方向相反的风味不会覆盖它；</li>
 *     <li>玩家状态：同一效果的强度取最高、时长取最长；</li>
 *     <li>附加项：清除效果取并集、饥饿 / 氧气取较大值、飞行取或；</li>
 *     <li>玩家数值倍率（受伤 / 击退 / 挖掘 / 经验）：各自相乘，最终夹到 0.1~10。</li>
 * </ul>
 *
 * @param fallDamage    领域免摔规则；{@code null} = 沿用配置
 * @param spawn         领域抑制刷怪；{@code null} = 沿用配置
 * @param explosion     领域防爆；{@code null} = 沿用配置
 * @param sleep         领域内随时可睡；{@code null} = 没有风味设定
 * @param playerEffects 领域内要持续给予的玩家状态
 * @param rates         领域内玩家的数值倍率（受伤 / 击退 / 挖掘 / 经验）
 * @param extras        领域附加项（清除效果 / 不饿 / 不耗氧 / 禁止生成 / 允许飞行）
 * @param resources     附属原语贡献的外部资源合并值（位置面；没有时为空快照）
 */
public record DomainRules(@Nullable Boolean fallDamage, @Nullable Boolean spawn, @Nullable Boolean explosion,
                          @Nullable Boolean sleep,
                          List<PlayerEffect> playerEffects,
                          DomainRates rates,
                          DomainExtras extras,
                          DomainPulse pulse,
                          DomainDamageWindow window,
                          DomainAttributes attributes,
                          DomainGate gate,
                          FlavorResourceValues resources) {

    /** 日志记录器。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 已警告过的面不匹配（同一资源只报一次，避免每个节拍刷屏）。 */
    private static final Set<String> WARNED_FACE = ConcurrentHashMap.newKeySet();

    /** 没有任何风味时的空规则。 */
    public static final DomainRules EMPTY = new DomainRules(null, null, null, null, List.of(),
            DomainRates.NONE, DomainExtras.EMPTY, DomainPulse.NONE, DomainDamageWindow.NONE,
            DomainAttributes.NONE, DomainGate.EMPTY);

    /**
     * 规范化构造：效果列表不可变，四个组件缺失时用空值兜底。
     *
     * @param fallDamage    领域免摔规则
     * @param spawn         领域抑制刷怪
     * @param explosion     领域防爆
     * @param sleep         领域内随时可睡
     * @param playerEffects 玩家状态列表
     * @param rates         玩家数值倍率
     * @param extras        领域附加项
     * @param pulse         每秒节拍（回血 / 流血 / 修复 / 磨损 / 扣经验 / 饥饿消耗度）
     * @param window        单次伤害的上限与下限
     * @param attributes    移动速度 / 附赠护甲 / 幸运
     * @param gate          进出领域的代价
     * @param resources     外部资源合并值
     */
    public DomainRules {
        playerEffects = List.copyOf(playerEffects);
        rates = rates == null ? DomainRates.NONE : rates;
        extras = extras == null ? DomainExtras.EMPTY : extras;
        pulse = pulse == null ? DomainPulse.NONE : pulse;
        window = window == null ? DomainDamageWindow.NONE : window;
        attributes = attributes == null ? DomainAttributes.NONE : attributes;
        gate = gate == null ? DomainGate.EMPTY : gate;
        resources = resources == null ? FlavorResourceValues.EMPTY : resources;
    }

    /**
     * 兼容旧调用点：不带外部资源时按空快照构造。
     *
     * @param fallDamage    领域免摔规则
     * @param spawn         领域抑制刷怪
     * @param explosion     领域防爆
     * @param sleep         领域内随时可睡
     * @param playerEffects 玩家状态列表
     * @param rates         玩家数值倍率
     * @param extras        领域附加项
     * @param pulse         每秒节拍
     * @param window        单次伤害的上限与下限
     * @param attributes    移动速度 / 附赠护甲 / 幸运
     * @param gate          进出领域的代价
     */
    public DomainRules(@Nullable Boolean fallDamage, @Nullable Boolean spawn, @Nullable Boolean explosion,
                       @Nullable Boolean sleep, List<PlayerEffect> playerEffects,
                       DomainRates rates, DomainExtras extras, DomainPulse pulse,
                       DomainDamageWindow window, DomainAttributes attributes, DomainGate gate) {
        this(fallDamage, spawn, explosion, sleep, playerEffects, rates, extras, pulse,
                window, attributes, gate, FlavorResourceValues.EMPTY);
    }

    /**
     * 判断这份规则是否含有任何实际效果。
     *
     * @return 全是默认值时返回 {@code false}
     */
    public boolean hasAny() {
        return fallDamage != null || spawn != null || explosion != null || sleep != null
                || !playerEffects.isEmpty() || rates.hasAny() || extras.hasAny()
                || pulse.hasAny() || window.hasAny() || attributes.hasAny() || gate.hasAny()
                || !resources.isEmpty();
    }

    /**
     * 判断某种生物是否被这份规则禁止生成。
     *
     * <p>按“实体类型 ID 或生物类别名”任一命中即可。供 {@code DomainHandler} 在刷怪事件里调用。</p>
     *
     * @param type 生物类型
     * @return 应拦下返回 {@code true}
     */
    public boolean blocksMob(EntityType<?> type) {
        return extras.blockedMobs().contains(BuiltInRegistries.ENTITY_TYPE.getKey(type))
                || extras.blockedCategories().contains(type.getCategory().getName());
    }

    /**
     * 判断某种生物是否被**白名单**挡下：白名单非空、且这种生物不在里面。
     *
     * <p>与 {@link #blocksMob(EntityType)} 是并列的两条“额外拦”：黑名单点名拦，
     * 白名单反向只放行点名的。两者都命中时都拦（白名单语义更强，但结果一致）。</p>
     *
     * @param type 生物类型
     * @return 被白名单挡下返回 {@code true}
     */
    public boolean blocksMobByWhitelist(EntityType<?> type) {
        if (extras.onlyMobs().isEmpty() && extras.onlyCategories().isEmpty()) {
            return false;
        }
        if (extras.onlyMobs().contains(BuiltInRegistries.ENTITY_TYPE.getKey(type))) {
            return false;
        }
        return !extras.onlyCategories().contains(type.getCategory().getName());
    }

    /**
     * 领域内要清除的药水效果（便捷访问器，等价于 {@code extras().clearedEffects()}）。
     *
     * @return 要清除的效果 ID 列表
     */
    public List<ResourceLocation> clearedEffects() {
        return extras.clearedEffects();
    }

    /**
     * 每秒设置的饥饿值（便捷访问器）；{@code -1} = 不干预。
     *
     * @return 饥饿值
     */
    public int feedFood() {
        return extras.feedFood();
    }

    /**
     * 每秒设置的饱和度（便捷访问器）；{@code -1} = 不干预。
     *
     * @return 饱和度
     */
    public float feedSaturation() {
        return extras.feedSaturation();
    }

    /**
     * 每秒设置的氧气值（便捷访问器）；{@code -1} = 不干预。
     *
     * @return 氧气值
     */
    public int breathAir() {
        return extras.breathAir();
    }

    /**
     * 领域内不生成的实体类型（便捷访问器）。
     *
     * @return 实体类型集合
     */
    public Set<ResourceLocation> blockedMobs() {
        return extras.blockedMobs();
    }

    /**
     * 领域内不生成的生物类别（便捷访问器）。
     *
     * @return 类别名集合
     */
    public Set<String> blockedCategories() {
        return extras.blockedCategories();
    }

    /**
     * 领域内是否允许创造飞行（便捷访问器）。
     *
     * @return 允许返回 {@code true}
     */
    public boolean allowFlight() {
        return extras.allowFlight();
    }

    /**
     * 从一颗星星的档案合并位置面规则（档案里带的正是风味映射）。
     *
     * @param entry 星星档案；为 {@code null} 时返回 {@link #EMPTY}
     * @return 合并结果
     */
    public static DomainRules of(@Nullable StarEntry entry) {
        return entry == null ? EMPTY : of(entry.flavors());
    }

    /**
     * 从“风味 ID → 等级”的映射合并位置面规则。
     *
     * <p><b>总开关在这里生效</b>：{@code flavor.enabled} 关闭时一律返回 {@link #EMPTY}，
     * 已有风味保留在存档里、但不再产生任何效果。与 {@link StarStats#of(Map)} /
     * {@link DomainGeometryRules#of(Map)} 各自判断一次，是因为三面在类型上就是三条独立入口——
     * 几处都在同一个语义下，不是散落在调用点。</p>
     *
     * @param applied 星核身上挂着的风味（{@link AppliedFlavors#levels()}）
     * @return 合并结果；总开关关闭或一个风味都没有时返回 {@link #EMPTY}
     */
    public static DomainRules of(Map<ResourceLocation, Integer> applied) {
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
                // 数据包把这种风味删了 / 改名了：存档里的旧 ID 静默失效，不做任何破坏性处理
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
     * 合并两份位置面规则（领域重叠时使用）。
     *
     * <p>注意：这条路径**只**合并位置面。星核面的属性（搜索 / 露天 / 破坏）与几何倍率
     * 都不在这里，也不该在这里——它们与“站在哪个坐标”无关。</p>
     *
     * @param first  第一份
     * @param second 第二份
     * @return 合并结果
     */
    public static DomainRules combine(DomainRules first, DomainRules second) {
        Accumulator accumulator = new Accumulator();
        accumulator.add(first);
        accumulator.add(second);
        return accumulator.build();
    }

    /**
     * 合并两个可空布尔规则：**先到先得**。
     *
     * <p>作者确认的口径：同一条规则只认“最先添加”的那一份。已有值（非 {@code null}）
     * 就不再被后附加的风味改写——否则“先给负面风味写了强关，再挂一个正面风味就被静默
     * 翻回开启”，玩家在悬停框里根本看不出是谁赢了。{@code null} 仍然表示“不干预”，
     * 让后面的风味有机会说话。</p>
     *
     * @param current 已有的规则（先到的）
     * @param next    新规则（后到的）
     * @return 合并结果
     */
    @Nullable
    private static Boolean firstWins(@Nullable Boolean current, @Nullable Boolean next) {
        return current != null ? current : next;
    }

    /**
     * 领域内玩家状态（合并后的单条）。
     *
     * @param effect        药水效果 ID
     * @param amplifier     效果强度（0 = I 级）
     * @param durationTicks 刷新时长
     */
    public record PlayerEffect(ResourceLocation effect, int amplifier, int durationTicks) {
    }

    /**
     * 合并过程的可变累加器。
     *
     * <p>只接受位置面的槽位；附加项委托给 {@link DomainExtras.Accumulator}，
     * 几何倍率由 {@link DomainGeometryRules} 自己收，星核面由 {@link StarStats} 收。
     * 这样加新原语时「它属于哪一面」由所在的累加器直接决定。</p>
     *
     * <p><b>不属于本面的槽位不再列出来</b>：{@code FlavorMerger} 的槽位接口全是
     * {@code default} 空实现，这里只写真正收的槽位（2026-12-12 收口，此前要为
     * {@code multiplyGeometry} 与星核面六个方法各写一遍空实现）。</p>
     */
    private static final class Accumulator implements FlavorMerger {

        /** 免摔规则。 */
        private Boolean fallDamage;

        /** 刷怪规则。 */
        private Boolean spawn;

        /** 防爆规则。 */
        private Boolean explosion;

        /** 领域内随时可睡（位置面规则，先到先得）。 */
        private Boolean sleep;

        /** 领域内玩家受伤倍率；{@code null} = 未设定。 */
        private Double damageTaken;

        /** 领域内玩家被击退倍率；{@code null} = 未设定。 */
        private Double knockback;

        /** 领域内玩家挖掘速度倍率；{@code null} = 未设定。 */
        private Double mineSpeed;

        /** 领域内玩家获得经验倍率；{@code null} = 未设定。 */
        private Double expGain;

        /** 玩家状态（按效果 ID 去重）。 */
        private final Map<ResourceLocation, PlayerEffect> playerEffects = new LinkedHashMap<>();

        /** 领域附加项的累加器（清除效果 / 不饿 / 不耗氧 / 禁止生成 / 允许飞行）。 */
        private final DomainExtras.Accumulator extras = new DomainExtras.Accumulator();

        /** 每秒节拍（回血 / 流血 / 修复 / 磨损 / 扣经验 / 饥饿消耗度）。 */
        private DomainPulse pulse = DomainPulse.NONE;

        /** 单次伤害窗口（上限 / 下限）。 */
        private DomainDamageWindow window = DomainDamageWindow.NONE;

        /** 玩家属性加成（移动速度 / 附赠护甲 / 幸运）。 */
        private DomainAttributes attributes = DomainAttributes.NONE;

        /** 进出领域的代价。 */
        private DomainGate gate = DomainGate.EMPTY;

        /** 附属原语贡献的外部资源（位置面）。 */
        private final FlavorResourceValues.Accumulator resources = new FlavorResourceValues.Accumulator();

        /**
         * 接收一条效果原语；不属于位置面的原语直接忽略（由另外两面接收）。
         *
         * @param effect 效果
         * @param level  所属风味的等级
         */
        private void accept(FlavorEffect effect, int level) {
            if (effect.face() != FlavorFace.DOMAIN) {
                return;
            }
            // 效果自己把值写进对应槽位；这里不再用 instanceof 识别每种原语
            effect.merge(level, this);
        }

        /** 位置面槽位：领域免摔（先到先得）。 */
        @Override
        public void fallDamage(boolean value) {
            this.fallDamage = firstWins(this.fallDamage, value);
        }

        /** 位置面槽位：领域刷怪（先到先得）。 */
        @Override
        public void spawn(boolean value) {
            this.spawn = firstWins(this.spawn, value);
        }

        /** 位置面槽位：领域防爆（先到先得）。 */
        @Override
        public void explosion(boolean value) {
            this.explosion = firstWins(this.explosion, value);
        }

        /** 位置面槽位：领域内随时可睡（先到先得）。 */
        @Override
        public void sleep(boolean value) {
            this.sleep = firstWins(this.sleep, value);
        }

        /** 位置面槽位：受伤倍率（各风味相乘）。 */
        @Override
        public void multiplyDamageTaken(double multiplier) {
            this.damageTaken = multiplyInto(this.damageTaken, multiplier);
        }

        /** 位置面槽位：被击退倍率（各风味相乘）。 */
        @Override
        public void multiplyKnockback(double multiplier) {
            this.knockback = multiplyInto(this.knockback, multiplier);
        }

        /** 位置面槽位：挖掘速度倍率（各风味相乘）。 */
        @Override
        public void multiplyMineSpeed(double multiplier) {
            this.mineSpeed = multiplyInto(this.mineSpeed, multiplier);
        }

        /** 位置面槽位：获得经验倍率（各风味相乘）。 */
        @Override
        public void multiplyExpGain(double multiplier) {
            this.expGain = multiplyInto(this.expGain, multiplier);
        }

        /** 位置面槽位：领域内玩家状态（同效果取最高）。 */
        @Override
        public void addPlayerEffect(ResourceLocation effect, int amplifier, int durationTicks) {
            mergePlayerEffect(new PlayerEffect(effect, amplifier, durationTicks));
        }

        /** 位置面槽位：追加要清除的药水效果（委托给附加项累加器）。 */
        @Override
        public void clearEffect(ResourceLocation effect) {
            this.extras.clearEffect(effect);
        }

        /** 位置面槽位：领域内不饿（委托给附加项累加器）。 */
        @Override
        public void keepFed(int food, float saturation) {
            this.extras.keepFed(food, saturation);
        }

        /** 位置面槽位：领域内不耗氧（委托给附加项累加器）。 */
        @Override
        public void keepBreath(int air) {
            this.extras.keepBreath(air);
        }

        /** 位置面槽位：领域内允许创造飞行（委托给附加项累加器）。 */
        @Override
        public void allowFlight(boolean value) {
            this.extras.allowFlight(value);
        }

        /** 位置面槽位：追加不生成的实体（委托给附加项累加器）。 */
        @Override
        public void blockMob(ResourceLocation mobId) {
            this.extras.blockMob(mobId);
        }

        /** 位置面槽位：追加不生成的生物类别（委托给附加项累加器）。 */
        @Override
        public void blockCategory(String category) {
            this.extras.blockCategory(category);
        }

        /** 位置面槽位：每秒回血（各风味取大，与流血是两笔独立的账）。 */
        @Override
        public void heal(int amount, boolean living) {
            this.pulse = DomainPulse.combine(this.pulse, DomainPulse.ofHeal(amount, living));
        }

        /** 位置面槽位：每秒流血（各风味取大；目标 / 致死 / 伤害类型一并合并）。 */
        @Override
        public void bleed(int amount, boolean living, boolean lethal,
                          @Nullable ResourceLocation damageType) {
            this.pulse = DomainPulse.combine(this.pulse,
                    DomainPulse.ofBleed(amount, living, lethal, damageType));
        }

        /** 位置面槽位：每秒修复物品（各风味取大，作用域取并集）。 */
        @Override
        public void repair(int durability, Set<ItemSlotScope> slots) {
            this.pulse = DomainPulse.combine(this.pulse, DomainPulse.ofRepair(durability, slots));
        }

        /** 位置面槽位：每秒磨损物品（各风味取大，作用域取并集）。 */
        @Override
        public void armorWear(int durability, Set<ItemSlotScope> slots) {
            this.pulse = DomainPulse.combine(this.pulse, DomainPulse.ofArmorWear(durability, slots));
        }

        /** 位置面槽位：每秒扣经验（各风味取大）。 */
        @Override
        public void drainExperience(int points) {
            this.pulse = DomainPulse.combine(this.pulse, DomainPulse.ofDrainExperience(points));
        }

        /** 位置面槽位：每秒增加饥饿消耗度（各风味取大）。 */
        @Override
        public void starve(float exhaustion) {
            this.pulse = DomainPulse.combine(this.pulse, DomainPulse.ofStarve(exhaustion));
        }

        /** 位置面槽位：单次伤害上限（多个风味取最小）。 */
        @Override
        public void damageCap(int cap) {
            this.window = DomainDamageWindow.combine(this.window, DomainDamageWindow.ofCap(cap));
        }

        /** 位置面槽位：单次伤害下限（多个风味取最大）。 */
        @Override
        public void damageFloor(int floor) {
            this.window = DomainDamageWindow.combine(this.window, DomainDamageWindow.ofFloor(floor));
        }

        /** 位置面槽位：移动速度倍率（各风味相乘，构造器夹到体感区间）。 */
        @Override
        public void multiplySpeed(double multiplier) {
            this.attributes = DomainAttributes.combine(this.attributes,
                    DomainAttributes.ofSpeed(multiplier));
        }

        /** 位置面槽位：附赠护甲（各风味相加）。 */
        @Override
        public void addArmor(int armor) {
            this.attributes = DomainAttributes.combine(this.attributes,
                    DomainAttributes.ofArmor(armor));
        }

        /** 位置面槽位：幸运（各风味相加）。 */
        @Override
        public void addLuck(int luck) {
            this.attributes = DomainAttributes.combine(this.attributes,
                    DomainAttributes.ofLuck(luck));
        }

        /** 位置面槽位：进入领域的代价（数值累加，物品与效果先到先得）。 */
        @Override
        public void addEntryToll(int hunger, int experience, @Nullable ResourceLocation item, int count,
                                 @Nullable ResourceLocation effect, int durationTicks) {
            this.gate = DomainGate.combine(this.gate,
                    DomainGate.ofEntry(hunger, experience, item, count, effect, durationTicks));
        }

        /** 位置面槽位：离开领域的代价（经验累加；效果按 ID 合并、同效果取最长，不同效果各自保留）。 */
        @Override
        public void addLeavePenalty(@Nullable ResourceLocation effect, int durationTicks, int experienceLost) {
            List<DomainGate.LeaveEffect> single = effect == null
                    ? List.of()
                    : List.of(new DomainGate.LeaveEffect(effect, durationTicks));
            this.gate = DomainGate.combine(this.gate,
                    DomainGate.ofLeave(single, experienceLost));
        }

        /** 位置面槽位：白名单实体（委托给附加项累加器）。 */
        @Override
        public void onlyMob(ResourceLocation mobId) {
            this.extras.onlyMob(mobId);
        }

        /** 位置面槽位：白名单类别（委托给附加项累加器）。 */
        @Override
        public void onlyCategory(String category) {
            this.extras.onlyCategory(category);
        }

        /**
         * 位置面槽位：收下一条外部资源的贡献（只收位置面资源；星核面由 {@link StarStats} 收）。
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
            if (resource.face() != FlavorFace.DOMAIN) {
                String id = String.valueOf(resource.id());
                if (WARNED_FACE.add(id)) {
                    LOGGER.warn("[StarwardHearth] 外部资源贡献被忽略：{} 属于 {} 面，却被位置面原语贡献；"
                            + "请让原语的 face 与资源的 face 保持一致。", id, resource.face());
                }
                return;
            }
            this.resources.offer(resource, value);
        }

        /**
         * 合并一份已算好的规则（领域重叠时用）。
         *
         * @param rules 另一份规则
         */
        private void add(DomainRules rules) {
            this.fallDamage = firstWins(this.fallDamage, rules.fallDamage());
            this.spawn = firstWins(this.spawn, rules.spawn());
            this.explosion = firstWins(this.explosion, rules.explosion());
            this.sleep = firstWins(this.sleep, rules.sleep());
            this.damageTaken = multiplyBoth(this.damageTaken, rules.rates().damageTaken());
            this.knockback = multiplyBoth(this.knockback, rules.rates().knockback());
            this.mineSpeed = multiplyBoth(this.mineSpeed, rules.rates().mineSpeed());
            this.expGain = multiplyBoth(this.expGain, rules.rates().expGain());
            for (PlayerEffect effect : rules.playerEffects()) {
                mergePlayerEffect(effect);
            }
            this.extras.add(rules.extras());
            this.pulse = DomainPulse.combine(this.pulse, rules.pulse());
            this.window = DomainDamageWindow.combine(this.window, rules.window());
            this.attributes = DomainAttributes.combine(this.attributes, rules.attributes());
            this.gate = DomainGate.combine(this.gate, rules.gate());
            this.resources.merge(rules.resources());
        }

        /**
         * 把一条倍率乘进已有值；还没有值时直接取这一条。
         *
         * @param current    已有倍率（可空）
         * @param multiplier 新倍率
         * @return 乘积；{@code current} 为空时返回新倍率
         */
        private static Double multiplyInto(@Nullable Double current, double multiplier) {
            return current == null ? multiplier : current * multiplier;
        }

        /**
         * 合并两份可空倍率（领域重叠时使用）。
         *
         * @param first  已有的倍率
         * @param second 另一份的倍率
         * @return 乘积；两边都为空时返回 {@code null}
         */
        @Nullable
        private static Double multiplyBoth(@Nullable Double first, @Nullable Double second) {
            if (first == null) {
                return second;
            }
            if (second == null) {
                return first;
            }
            return first * second;
        }

        /**
         * 玩家状态去重：同一种效果取最高强度与最长时长。
         *
         * @param effect 新效果
         */
        private void mergePlayerEffect(PlayerEffect effect) {
            PlayerEffect existing = this.playerEffects.get(effect.effect());
            if (existing == null
                    || effect.amplifier() > existing.amplifier()
                    || (effect.amplifier() == existing.amplifier()
                    && effect.durationTicks() > existing.durationTicks())) {
                this.playerEffects.put(effect.effect(), effect);
            }
        }

        /**
         * 产出不可变结果。
         *
         * @return 规则快照
         */
        private DomainRules build() {
            List<PlayerEffect> effects = new ArrayList<>(this.playerEffects.values());
            return new DomainRules(this.fallDamage, this.spawn, this.explosion, this.sleep, effects,
                    new DomainRates(this.damageTaken, this.knockback, this.mineSpeed, this.expGain),
                    this.extras.build(), this.pulse, this.window, this.attributes, this.gate,
                    this.resources.build());
        }
    }
}
