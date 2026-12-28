package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorText;

/**
 * 领域内**不耗氧**：每秒把氧气值覆盖成数据包给定的值。
 *
 * <p>与 {@link DomainFeedEffect} 同理，没有“氧气不下降”的钩子，覆盖赋值最稳；
 * 水下领域因此可以当作长期呼吸区。</p>
 *
 * <p>属于<b>位置面</b>：只有站在该领域里才补。多个风味同时给出时取较大值。</p>
 *
 * @param text     展示文本
 * @param positive 是否正面（不耗氧 = 正面）
 * @param air      每秒设置的氧气值（0~3000；原版最大值 300）
 */
public record DomainBreathEffect(FlavorText text, boolean positive, int air)
        implements FlavorEffect {

    /** @return 数据包里的原语名 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.DOMAIN_BREATH;
    }

    /** @return 数值效果，但不随等级变化 */
    @Override
    public boolean scalesWithLevel() {
        return false;
    }

    /** 写进位置面累加器：多风味取较大值。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        merger.keepBreath(air);
    }
}
