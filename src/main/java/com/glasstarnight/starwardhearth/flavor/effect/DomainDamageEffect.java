package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorText;

/**
 * 领域内**玩家受到的伤害倍率**。
 *
 * <p>只对玩家生效：消费点是 {@code LivingDamageEvent}，判定“玩家站在领域里”。
 * 事件在护甲与附魔减免**之后**、真正扣血之前触发，所以改的是**最终扣血**——
 * 这与“原始伤害倍率”是两回事，不要两个事件都挂。</p>
 *
 * <p>属于<b>位置面</b>：只有站在该领域里的玩家才吃这个倍率。多个风味之间相乘，
 * 等级放大是乘性（N 级 = 原倍率^N），最终由 {@code DomainRates} 夹到 0.1~10。</p>
 *
 * @param text       展示文本
 * @param positive   是否正面（倍率 ≤ 1 默认正面：减伤；&gt; 1 默认负面）
 * @param multiplier 受伤倍率（1.0 = 不变）
 */
public record DomainDamageEffect(FlavorText text, boolean positive, double multiplier)
        implements FlavorEffect {

    /** @return 数据包里的原语名 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.DOMAIN_DAMAGE;
    }

    /** @return 倍率型效果，追加等级符号 */
    @Override
    public boolean scalesWithLevel() {
        return multiplier != 1.0D;
    }

    /** 按等级乘方后写进位置面累加器（各风味之间再相乘）。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        merger.multiplyDamageTaken(Math.pow(multiplier, level));
    }
}
