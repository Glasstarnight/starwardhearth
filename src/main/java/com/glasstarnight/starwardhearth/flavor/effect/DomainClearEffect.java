package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorText;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * 领域内**清除指定的药水效果**（例如中毒 / 凋零 / 失明）。
 *
 * <p>只清数据包里点名的效果，不自动判断“正负面”——那是数据包作者的口径，
 * 模组不做价值判断。每秒由 {@code DomainEffectHandler} 清一次，离开领域后
 * 不再清，但已经赋予的效果不会补回去。</p>
 *
 * <p>属于<b>位置面</b>：与“站在哪个领域里”绑定。同一种效果在多个风味之间取并集。</p>
 *
 * @param text     展示文本
 * @param positive 是否正面（默认清理负面效果 = 正面）
 * @param clear    要清除的药水效果 ID 列表（解析时已校验存在）
 */
public record DomainClearEffect(FlavorText text, boolean positive, List<ResourceLocation> clear)
        implements FlavorEffect {

    /**
     * 规范化构造：列表不可变。
     *
     * @param text     展示文本
     * @param positive 是否正面
     * @param clear    要清除的效果
     */
    public DomainClearEffect {
        clear = List.copyOf(clear);
    }

    /** @return 数据包里的原语名 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.DOMAIN_CLEAR;
    }

    /** @return 列表型效果，不追加等级符号 */
    @Override
    public boolean scalesWithLevel() {
        return false;
    }

    /** 把要清除的效果逐条写进位置面累加器（取并集）。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        for (ResourceLocation id : clear) {
            merger.clearEffect(id);
        }
    }
}
