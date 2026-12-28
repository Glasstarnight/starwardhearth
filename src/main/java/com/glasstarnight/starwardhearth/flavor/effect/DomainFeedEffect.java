package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorText;

/**
 * 领域内**不饿**：每秒把饥饿值与饱和度覆盖成数据包给定的值。
 *
 * <p>1.20.1 没有“饥饿不下降”的事件钩子，覆盖赋值是最稳的实现；代价是领域内吃东西
 * 没有意义（饱食度会被反复设置）。</p>
 *
 * <p><b>是覆盖，不是保底</b>：如果其它模组把饱和度设得比 {@code saturation} 更高，
 * 这里会把它压回给定值。纯原版环境没有区别（原版上限就是 20）。</p>
 *
 * <p>属于<b>位置面</b>：只有站在该领域里才补。多个风味同时给出时各取较大值。</p>
 *
 * @param text       展示文本
 * @param positive   是否正面（不饿 = 正面）
 * @param food       每秒设置的饥饿值（0~20）
 * @param saturation 每秒设置的饱和度（0~20）
 */
public record DomainFeedEffect(FlavorText text, boolean positive, int food, float saturation)
        implements FlavorEffect {

    /** @return 数据包里的原语名 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.DOMAIN_FEED;
    }

    /** @return 数值效果，但不随等级变化 */
    @Override
    public boolean scalesWithLevel() {
        return false;
    }

    /** 写进位置面累加器：多风味各取较大值。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        merger.keepFed(food, saturation);
    }
}
