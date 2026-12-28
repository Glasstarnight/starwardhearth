package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.flavor.FlavorLimits;
import com.glasstarnight.starwardhearth.api.FlavorText;

/**
 * 领域内的**单次伤害窗口**：上限（保命）与下限（保底受伤）。
 *
 * <p>与 {@code domain_damage} 的倍率正交：倍率是「整体疼不疼」，窗口是「会不会被一下秒」。
 * 两者在 {@code DomainPlayerHandler#onLivingDamage} 的同一个方法里按「倍率 → 上限 → 下限」
 * 的顺序算完，所以窗口与倍率之间不存在顺序歧义。</p>
 *
 * <p><b>等级放大是线性</b>（{@code amount × 等级}）：上限 1 点、3 级时变成 3 点，
 * 是「更硬的护盾」；下限 2 点、3 级时变成 6 点，是「更狠的诅咒」。乘方会让 3 级直接
 * 变成 27 点，把两头都撑爆。</p>
 *
 * @param text     展示文本
 * @param positive 是否正面（上限为正、下限为负）
 * @param bound    上限还是下限（不能叫 {@code kind}：接口的 {@link #kind()} 返回台账条目）
 * @param amount   每次伤害的点数
 */
public record DomainDamageWindowEffect(FlavorText text, boolean positive, Kind bound, int amount)
        implements FlavorEffect {

    /** 窗口的两头。 */
    public enum Kind {

        /** 单次伤害上限。 */
        CAP(FlavorEffectKind.DOMAIN_DAMAGE_CAP),

        /** 单次伤害下限。 */
        FLOOR(FlavorEffectKind.DOMAIN_DAMAGE_FLOOR);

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
        return bound.kind();
    }

    /** @return 有数值强度，追加等级符号 */
    @Override
    public boolean scalesWithLevel() {
        return amount > 0;
    }

    /** 按等级线性放大后写进位置面累加器。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        // 饱和转换：上限不再硬编码，amount × 等级可能溢出 int
        int scaled = FlavorLimits.saturatedInt((double) amount * Math.max(1, level));
        if (bound == Kind.CAP) {
            merger.damageCap(scaled);
        } else {
            merger.damageFloor(scaled);
        }
    }
}
