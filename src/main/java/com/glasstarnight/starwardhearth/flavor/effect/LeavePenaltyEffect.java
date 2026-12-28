package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.flavor.FlavorLimits;
import com.glasstarnight.starwardhearth.api.FlavorText;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

/**
 * 离开领域时**一次性施加的惩罚**。
 *
 * <p>挂在领域的「离开」边沿上（{@code DomainEdgeService}）。<b>换维度与死亡会清掉
 * 边沿缓存</b>，不会误报「离开」——否则每次下界传送都会被扣一笔，玩家根本看不出原因。</p>
 *
 * <p>给的是原版药水效果（例如虚弱 / 缓慢），外加可选的扣经验。效果时长不随等级放大：
 * 数据包想让「越高级扣越久」就直接写 {@code duration_ticks}，不猜。</p>
 *
 * <p>属于位置面。</p>
 *
 * @param text           展示文本
 * @param positive       是否正面
 * @param effect         施加的药水效果；{@code null} = 只扣经验
 * @param durationTicks  效果时长（tick，20 = 1 秒）
 * @param experienceLost 扣除的经验等级
 */
public record LeavePenaltyEffect(FlavorText text, boolean positive,
                                 @Nullable ResourceLocation effect, int durationTicks,
                                 int experienceLost) implements FlavorEffect {

    /** @return 数据包里的原语名 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.DOMAIN_LEAVE_PENALTY;
    }

    /** @return 有数值强度，追加等级符号 */
    @Override
    public boolean scalesWithLevel() {
        return experienceLost > 0;
    }

    /** 经验按等级线性放大，效果时长原样写进位置面累加器。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        int safeLevel = Math.max(1, level);
        merger.addLeavePenalty(effect, durationTicks,
                FlavorLimits.saturatedInt((double) experienceLost * safeLevel));
    }
}
