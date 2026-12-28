package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorText;

/**
 * 领域内**玩家获得经验的倍率**。
 *
 * <p>消费点是 {@code PlayerXpEvent.PickupXp}：玩家碰到的经验球在真正给经验之前被放大。
 * 这样挖矿、熔炉、钓鱼、击杀掉落的经验球全都覆盖，语义是“玩家在领域里捡到的经验变多”，
 * 而不是只放大“击杀掉落”（{@code LivingExperienceDropEvent} 覆盖不到非战斗经验球）。</p>
 *
 * <p>只对玩家生效，判定“玩家站在领域里”。属于<b>位置面</b>：多个风味之间相乘，
 * 等级放大是乘性，最终由 {@code DomainRates} 夹到 0.1~10。</p>
 *
 * @param text       展示文本
 * @param positive   是否正面（倍率 ≥ 1 默认正面：经验更多；&lt; 1 默认负面）
 * @param multiplier 经验倍率（1.0 = 不变）
 */
public record DomainExpEffect(FlavorText text, boolean positive, double multiplier)
        implements FlavorEffect {

    /** @return 数据包里的原语名 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.DOMAIN_EXP;
    }

    /** @return 倍率型效果，追加等级符号 */
    @Override
    public boolean scalesWithLevel() {
        return multiplier != 1.0D;
    }

    /** 按等级乘方后写进位置面累加器（各风味之间再相乘）。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        merger.multiplyExpGain(Math.pow(multiplier, level));
    }
}
