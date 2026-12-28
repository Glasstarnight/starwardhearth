package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorText;
import net.minecraft.resources.ResourceLocation;

/**
 * 领域内玩家状态：持续给予一种原版药水效果。
 *
 * <p>每 20 tick 由 {@code DomainEffectHandler} 刷一次短时长效果，离开领域后自然过期。
 * 强度 = {@code amplifierBase + amplifierPerLevel × (风味等级 − 1)}：默认
 * {@code amplifierBase = 0} 时「1 级 = I 级，之后每级再加 {@code amplifierPerLevel}」；
 * 数据包想让 1 级就直接给更高强度时，把 {@code amplifier_base} 写成 1（I 级基础上 +1 = II 级）
 * 即可，不必逼玩家先升到 2 级。</p>
 *
 * @param text              展示文本
 * @param positive          是否正面
 * @param effect            药水效果 ID（解析时已校验存在于注册表）
 * @param amplifierBase     1 级时的基础强度（0 = I 级）
 * @param amplifierPerLevel 每升一级增加的强度（0 表示不随等级成长）
 * @param durationTicks     效果刷新时长（每 20 tick 重刷一次）
 */
public record PlayerStatusEffect(FlavorText text, boolean positive, ResourceLocation effect,
                                 int amplifierBase, int amplifierPerLevel, int durationTicks) implements FlavorEffect {

    /** @return 固定类型标识 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.PLAYER_STATUS;
    }

    /** @return 有成长强度时才追加符号 */
    @Override
    public boolean scalesWithLevel() {
        return amplifierPerLevel > 0;
    }

    /** 写进位置面累加器：强度按等级线性增长，同效果取最高。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        merger.addPlayerEffect(effect, amplifierBase + amplifierPerLevel * Math.max(0, level - 1), durationTicks);
    }
}
