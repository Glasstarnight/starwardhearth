package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorText;

/**
 * 领域内**玩家被击退的倍率**。
 *
 * <p>只对玩家生效：消费点是 {@code LivingKnockBackEvent}，判定“玩家站在领域里”。
 * 1.20.1 的事件只有“被击退者”，**没有攻击者字段**，所以语义只能是“玩家在领域里被击退时”
 * 的倍率；做不到“领域内玩家打人击退更强”。</p>
 *
 * <p>属于<b>位置面</b>：多个风味之间相乘，等级放大是乘性，最终由 {@code DomainRates}
 * 夹到 0.1~10。倍率 0.1 已经接近“钉在原地”；再小没有意义。</p>
 *
 * @param text       展示文本
 * @param positive   是否正面（倍率 ≤ 1 默认正面：抗击退；&gt; 1 默认负面）
 * @param multiplier 击退倍率（1.0 = 不变）
 */
public record DomainKnockbackEffect(FlavorText text, boolean positive, double multiplier)
        implements FlavorEffect {

    /** @return 数据包里的原语名 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.DOMAIN_KNOCKBACK;
    }

    /** @return 倍率型效果，追加等级符号 */
    @Override
    public boolean scalesWithLevel() {
        return multiplier != 1.0D;
    }

    /** 按等级乘方后写进位置面累加器（各风味之间再相乘）。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        merger.multiplyKnockback(Math.pow(multiplier, level));
    }
}
