package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorText;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

/**
 * 传送费用：从这台星核出发时，先检查玩家付不付得起，付不起就拒绝传送；付得起则在
 * 传送成功之后扣除。
 *
 * <p><b>只对普通星核传送生效</b>：引路星不是星核，按既有约定不结算任何代价
 * （见 {@code GuidingStarTeleport}）。</p>
 *
 * <p><b>扣费时机是“传送成功之后”</b>：跨维度可能被其它模组或世界规则拦下，
 * 先扣再传会让玩家白白损失。</p>
 *
 * <p>属于<b>星核面</b>：与位置无关。多个风味的费用会累加。</p>
 *
 * <p><b>费用可以带一个药水效果</b>（{@code effect} + {@code duration_ticks}）：传送成功之后
 * 施加，例如「传完获得 10 秒虚弱」。效果**不参与付不起的判定**——它不构成「付不起」，
 * 只在扣费成功后照给。</p>
 *
 * @param text          展示文本
 * @param positive      是否正面（收费默认负面，数据包可覆盖 polarity）
 * @param hunger        消耗的饥饿点数
 * @param experience    消耗的经验等级
 * @param item          额外消耗的物品；为 {@code null} 表示只收数值
 * @param count         物品数量
 * @param effect        传送后施加的药水效果；{@code null} = 没有效果代价
 * @param durationTicks 效果时长（tick）
 */
public record TeleportTollEffect(FlavorText text, boolean positive,
                                 int hunger, int experience,
                                 @Nullable ResourceLocation item, int count,
                                 @Nullable ResourceLocation effect, int durationTicks)
        implements FlavorEffect {

    /** @return 数据包里的原语名 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.TELEPORT_TOLL;
    }

    /** @return 费用型效果，不追加等级符号 */
    @Override
    public boolean scalesWithLevel() {
        return false;
    }

    /** 把费用写进星核面累加器（多项费用累加）。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        merger.addToll(hunger, experience, item, count, effect, durationTicks);
    }
}
