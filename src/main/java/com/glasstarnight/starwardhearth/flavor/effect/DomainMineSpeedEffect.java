package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorText;

/**
 * 领域内**玩家挖掘速度倍率**。
 *
 * <p>消费点是客户端 {@code ClientDomainBreakSpeedHandler}：服务端把每颗可见星核的合并结果
 * 随星空快照下发（{@code SyncStarsMessage#mineRates}），客户端在 {@code BreakSpeed} 事件里
 * 按玩家位置相乘。**不能只改服务端事件**：1.20.1 的破坏进度由客户端自己计算，服务端改了
 * 玩家看不到；1.20.1 也没有可用的挖掘速度属性。</p>
 *
 * <p>不改变工具等级：挖不动需要正确工具的方块时，倍率再高也挖不动（与急迫效果一致）。
 * 属于<b>位置面</b>：多个风味之间相乘，等级放大是乘性，最终由 {@code DomainRates}
 * 夹到 0.1~10。</p>
 *
 * @param text       展示文本
 * @param positive   是否正面（倍率 ≥ 1 默认正面：挖得快；&lt; 1 默认负面）
 * @param multiplier 挖掘速度倍率（1.0 = 不变）
 */
public record DomainMineSpeedEffect(FlavorText text, boolean positive, double multiplier)
        implements FlavorEffect {

    /** @return 数据包里的原语名 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.DOMAIN_MINE_SPEED;
    }

    /** @return 倍率型效果，追加等级符号 */
    @Override
    public boolean scalesWithLevel() {
        return multiplier != 1.0D;
    }

    /** 按等级乘方后写进位置面累加器（各风味之间再相乘）。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        merger.multiplyMineSpeed(Math.pow(multiplier, level));
    }
}
