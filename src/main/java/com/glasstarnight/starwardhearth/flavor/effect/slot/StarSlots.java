package com.glasstarnight.starwardhearth.flavor.effect.slot;

import com.glasstarnight.starwardhearth.flavor.effect.ParticleSpec;
import com.glasstarnight.starwardhearth.flavor.effect.SoundSpec;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

/**
 * 星核面槽位：搜索倍率 / 视为露天 / 破坏产物 / 表现 / 费用。
 *
 * <p>这一组与领域无关——它们描述的是「这颗星核本身是什么」，所以不参与领域重叠时的
 * {@code combine}，由 {@code StarStats} 单独收集（刻意没有 {@code combine}）。</p>
 */
public interface StarSlots {

    /**
     * 乘入占星仪搜索半径倍率（调用方已按等级乘方）。
     *
     * @param multiplier 搜索倍率
     */
    default void multiplySearch(double multiplier) {
    }

    /** 标记「这台星核被视为露天」。 */
    default void treatAsOutdoors() {
    }

    /**
     * 标记「破坏后粉碎」并设定星尘数量。
     *
     * @param dust 星尘数量
     */
    default void shatter(int dust) {
    }

    /**
     * 追加一条粒子表现（同粒子同触发点去重）。
     *
     * @param spec 粒子参数
     */
    default void addParticle(ParticleSpec spec) {
    }

    /**
     * 追加一条音效表现（同音效同触发点去重）。
     *
     * @param spec 音效参数
     */
    default void addSound(SoundSpec spec) {
    }

    /**
     * 追加一笔传送费用（多个风味会累加）。
     *
     * @param hunger        饥饿点数
     * @param experience    经验等级
     * @param item          物品 ID；为 {@code null} 表示只有数值消耗
     * @param count         物品数量
     * @param effect        传送后施加的药水效果；{@code null} = 没有效果代价
     * @param durationTicks 效果时长（tick）
     */
    default void addToll(int hunger, int experience, @Nullable ResourceLocation item, int count,
                         @Nullable ResourceLocation effect, int durationTicks) {
    }

    /**
     * 追加占星仪搜索的经验费用。
     *
     * <p>空实现：不是星核面的累加器会忽略它。</p>
     *
     * @param experience 每次搜索消耗的经验等级
     */
    default void addSearchToll(int experience) {
    }
}
