package com.glasstarnight.starwardhearth.flavor.effect.slot;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

/**
 * 进出领域的代价：进门要付、出门要罚。
 *
 * <p>进门费用**累加**（多个风味一起贴就一起收），进门物品先到先得；
 * 离开效果是**列表**——不同效果各自保留（每条都会施加），同一效果才取最长时长。</p>
 */
public interface DomainGateSlots {

    /**
     * 追加一笔「进入领域」的代价。
     *
     * @param hunger        饥饿点
     * @param experience    经验等级
     * @param item          物品 ID；{@code null} = 无物品费用
     * @param count         物品数量
     * @param effect        进入后施加的药水效果；{@code null} = 没有效果代价
     * @param durationTicks 效果时长（tick）
     */
    default void addEntryToll(int hunger, int experience, @Nullable ResourceLocation item, int count,
                              @Nullable ResourceLocation effect, int durationTicks) {
    }

    /**
     * 追加一笔「离开领域」的代价。
     *
     * @param effect         施加的药水效果；{@code null} = 不施加
     * @param durationTicks  效果时长
     * @param experienceLost 扣除的经验等级
     */
    default void addLeavePenalty(@Nullable ResourceLocation effect, int durationTicks, int experienceLost) {
    }
}
