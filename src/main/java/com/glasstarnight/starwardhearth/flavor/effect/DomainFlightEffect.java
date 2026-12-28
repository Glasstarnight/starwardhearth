package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorText;

/**
 * 领域内**允许创造飞行**：进入领域时给玩家飞行能力，离开时收回。
 *
 * <p>只给“可以飞”的能力（{@code mayfly}），不强制起飞——玩家仍然要自己双击空格/按空格
 * 升降。创造与旁观模式本来就飞得动，服务端不会记录、也不会在离开时动它们。</p>
 *
 * <p>属于<b>位置面</b>：与领域绑定。多个风味任一开启即为真。</p>
 *
 * @param text     展示文本
 * @param positive 是否正面（能飞 = 正面）
 * @param value    {@code true} = 允许
 */
public record DomainFlightEffect(FlavorText text, boolean positive, boolean value)
        implements FlavorEffect {

    /** @return 数据包里的原语名 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.DOMAIN_FLIGHT;
    }

    /** @return 布尔效果，不追加等级符号 */
    @Override
    public boolean scalesWithLevel() {
        return false;
    }

    /** 写进位置面累加器：任一风味开启即为真。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        if (value) {
            merger.allowFlight(true);
        }
    }
}
