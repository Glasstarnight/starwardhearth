package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.flavor.FlavorLimits;
import com.glasstarnight.starwardhearth.api.FlavorText;

/**
 * 领域内的**玩家属性加成**：移动速度 / 附赠护甲 / 幸运。
 *
 * <p>三条都是原版属性，由 {@code DomainAttributeService} 用临时修饰符管理生命周期；
 * 这里只负责把它们写进位置面累加器。</p>
 *
 * <p><b>等级放大按项不同</b>：移动速度是倍率，乘方（与其他倍率原语一致）；
 * 护甲与幸运是点数，线性叠加。把点数据也乘方会让 3 点护甲在 3 级变成 27 点，
 * 直接把原版的护甲曲线压扁。</p>
 *
 * <p><b>移动速度是双面的</b>：{@code amount < 1} 是迟缓。极性要显式写——数值变大不一定
 * 是好事，客户端不该替数据包猜。</p>
 *
 * @param text     展示文本
 * @param positive 是否正面
 * @param stat     哪一项属性（不能叫 {@code kind}：接口的 {@link #kind()} 返回台账条目）
 * @param amount   倍率（速度）或点数（护甲 / 幸运）
 */
public record DomainAttributeEffect(FlavorText text, boolean positive, Kind stat, double amount)
        implements FlavorEffect {

    /** 三种属性。 */
    public enum Kind {

        /** 移动速度倍率。 */
        SPEED(FlavorEffectKind.DOMAIN_SPEED),

        /** 附赠护甲（负值 = 破甲）。 */
        ARMOR(FlavorEffectKind.DOMAIN_ARMOR),

        /** 幸运（负值 = 厄运）。 */
        LUCK(FlavorEffectKind.DOMAIN_LUCK);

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
        return stat.kind();
    }

    /** @return 有数值强度，追加等级符号 */
    @Override
    public boolean scalesWithLevel() {
        return amount != (stat == Kind.SPEED ? 1.0D : 0.0D);
    }

    /** 写进位置面累加器：速度乘方、点数量线性。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        int safeLevel = Math.max(1, level);
        switch (stat) {
            case SPEED -> merger.multiplySpeed(Math.pow(amount, safeLevel));
            // 护甲 / 幸运可负：用“允许负数”的饱和转换，否则破甲会被归零
            case ARMOR -> merger.addArmor(FlavorLimits.saturatedIntSigned(amount * safeLevel));
            case LUCK -> merger.addLuck(FlavorLimits.saturatedIntSigned(amount * safeLevel));
        }
    }
}
