package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.flavor.FlavorLimits;
import com.glasstarnight.starwardhearth.api.FlavorText;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Set;

/**
 * 领域内的**每秒节拍**：回血 / 流血 / 修复 / 磨损 / 扣经验 / 饥饿消耗度。
 *
 * <p><b>六种行为共用一个类</b>：它们的执行时机与合并方式完全一致（每 20 tick 一次、
 * 多个风味各取较大值），差别只在“动哪一项”。一种行为一个文件只会把六个几乎相同的类
 * 抄六遍，反而让「同一处算完」这个关键约定更难维持。</p>
 *
 * <p><b>等级放大是线性</b>（{@code amount × 等级}），不是乘方：这类原语的单位是
 * 「每轮多少点」，2 点/秒 在 3 级变成 8 点/秒会直接变成秒杀 / 秒回；而倍率型原语
 * （{@code domain_damage} 之类）乘方才有意义。这条差异写进了 FlavorPrimitives.md。</p>
 *
 * <p><b>回血 / 流血的目标可以扩展</b>（{@code target}）：默认只影响玩家；写
 * {@code "target": "living"} 后，领域内的所有生物（含玩家）都吃这一份节拍。
 * 执行端只在真的有这种风味时才做 AABB 查询，默认零成本。</p>
 *
 * <p><b>流血默认不可致死</b>（{@code lethal: false}）：执行端用专用伤害类型
 * {@code starwardhearth:domain_pulse} + 保底留 1 点血，并在
 * {@code DomainPlayerHandler} 里把该伤害类型排除在受伤倍率与伤害窗口之外——
 * 否则 {@code domain_damage_floor} 会让“保底留血”失效、组合起来必死。
 * {@code lethal: true} 时改用 {@code damage_type}（缺省魔法伤害），正常参与结算。</p>
 *
 * <p>属于<b>位置面</b>：与领域绑定，领域重叠时各字段取较大值。</p>
 *
 * @param text         展示文本
 * @param positive     是否正面（回血 / 修复为正，流血 / 磨损 / 扣经验 / 饥饿消耗度为负）
 * @param beat         具体是哪一种节拍（不能叫 {@code kind}：接口的 {@link #kind()} 返回台账条目）
 * @param amount       每轮点数（{@code domain_starve} 用的是饥饿消耗度，其余为整数点）
 * @param livingTarget 是否作用于领域内所有生物（只对回血 / 流血有意义）
 * @param lethal       流血是否允许致死（只对流血有意义）
 * @param damageType   致死时使用的伤害类型；{@code null} = 默认魔法伤害
 * @param slots        作用域（只对修复 / 磨损有意义；空集合 = 用各自的默认槽位）
 */
public record DomainPulseEffect(FlavorText text, boolean positive, Kind beat, double amount,
                                boolean livingTarget, boolean lethal,
                                @Nullable ResourceLocation damageType,
                                Set<ItemSlotScope> slots)
        implements FlavorEffect {

    /** 解析层不写 slots 时的空作用域（执行端的工厂会兜成各自默认值）。 */
    public DomainPulseEffect {
        slots = slots == null || slots.isEmpty() ? Set.of() : Set.copyOf(slots);
    }

    /** 每秒节拍的六种行为。 */
    public enum Kind {

        /** 每秒回血。 */
        HEAL(FlavorEffectKind.DOMAIN_HEAL),

        /** 每秒流血。 */
        BLEED(FlavorEffectKind.DOMAIN_BLEED),

        /** 每秒修复主手耐久。 */
        REPAIR(FlavorEffectKind.DOMAIN_REPAIR),

        /** 每秒磨损护甲耐久。 */
        ARMOR_WEAR(FlavorEffectKind.DOMAIN_ARMOR_WEAR),

        /** 每秒扣经验点。 */
        DRAIN_XP(FlavorEffectKind.DOMAIN_DRAIN_XP),

        /** 每秒增加饥饿消耗度。 */
        STARVE(FlavorEffectKind.DOMAIN_STARVE);

        /** 台账条目：类型名与归属面的唯一来源。 */
        private final FlavorEffectKind kind;

        /**
         * @param kind 台账条目
         */
        Kind(FlavorEffectKind kind) {
            this.kind = kind;
        }

        /** @return 台账条目 */
        public FlavorEffectKind kind() {
            return kind;
        }

        /** @return 数据包里的原语名（由台账派生） */
        public String typeId() {
            return kind.id();
        }
    }

    /** @return 台账条目 */
    @Override
    public FlavorEffectKind kind() {
        return beat.kind();
    }

    /** @return 有数值强度，追加等级符号 */
    @Override
    public boolean scalesWithLevel() {
        return amount != 0.0D;
    }

    /** 按等级线性放大后写进位置面累加器。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        double scaled = amount * Math.max(1, level);
        // 饱和转换：数量型原语不再设玩法上限，溢出时必须夹到 int 边界而不是截断成负数
        int points = FlavorLimits.saturatedInt(scaled);
        switch (beat) {
            case HEAL -> merger.heal(points, livingTarget);
            case BLEED -> merger.bleed(points, livingTarget, lethal, damageType);
            case REPAIR -> merger.repair(points, slots);
            case ARMOR_WEAR -> merger.armorWear(points, slots);
            case DRAIN_XP -> merger.drainExperience(points);
            case STARVE -> merger.starve((float) scaled);
        }
    }
}
