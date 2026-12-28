package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.flavor.FlavorLimits;
import com.glasstarnight.starwardhearth.api.FlavorText;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

/**
 * 进入领域时**一次性支付的代价**。
 *
 * <p>挂在领域的「进入」边沿上（{@code DomainEdgeService} 每秒比较一次玩家所在的领域集合），
 * 每次从外面踏进来收一次。与 {@code teleport_toll} 的区别：那个是**用星核传送**要钱，
 * 这个是**走进这片领地**要钱。</p>
 *
 * <p><b>付不起不拒绝进入</b>：拒绝进入要么把玩家传送回门外（在边界上反复触发），
 * 要么直接拦住移动（需要改移动逻辑）。这里的做法是**逐项扣**（够的扣声明值、不够的扣光，
 * 物品不够就不动）并给 10 秒失明，让玩家自己决定要不要继续深入，执行端
 * {@code DomainEdgeService} 里写死。</p>
 *
 * <p>等级放大是线性：费用 × 等级。属于位置面。</p>
 *
 * <p><b>代价可以带一个药水效果</b>（{@code effect} + {@code duration_ticks}）：踏进来的那一刻
 * 施加，例如「进入这片领地就虚弱 10 秒」。效果**不参与付不起的判定**——付不起时照样扣光
 * 能扣的并追加失明，效果不因此取消（它本来就不是「费用」而是「入场的代价」）。</p>
 *
 * @param text          展示文本
 * @param positive      是否正面（收费默认负面，想做成「门票福利」才写 positive）
 * @param hunger        消耗的饥饿点
 * @param experience    消耗的经验等级
 * @param item          额外消耗的物品；{@code null} = 无物品费用
 * @param count         物品数量
 * @param effect        进入后施加的药水效果；{@code null} = 没有效果代价
 * @param durationTicks 效果时长（tick）
 */
public record EntryTollEffect(FlavorText text, boolean positive, int hunger, int experience,
                              @Nullable ResourceLocation item, int count,
                              @Nullable ResourceLocation effect, int durationTicks)
        implements FlavorEffect {

    /** @return 数据包里的原语名 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.DOMAIN_ENTRY_TOLL;
    }

    /** @return 有数值强度，追加等级符号 */
    @Override
    public boolean scalesWithLevel() {
        return hunger > 0 || experience > 0 || item != null || effect != null;
    }

    /** 按等级线性放大后写进位置面累加器。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        int safeLevel = Math.max(1, level);
        // 饱和转换：费用不再硬编码上限，amount × 等级可能溢出 int
        merger.addEntryToll(FlavorLimits.saturatedInt((double) hunger * safeLevel),
                FlavorLimits.saturatedInt((double) experience * safeLevel),
                item,
                FlavorLimits.saturatedInt((double) count * safeLevel),
                effect, durationTicks);
    }
}
