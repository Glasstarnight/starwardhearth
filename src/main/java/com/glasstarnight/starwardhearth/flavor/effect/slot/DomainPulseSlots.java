package com.glasstarnight.starwardhearth.flavor.effect.slot;

import com.glasstarnight.starwardhearth.flavor.effect.ItemSlotScope;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Set;

/**
 * 每秒节拍：回血 / 流血 / 修复 / 磨损 / 扣经验 / 饥饿消耗度。
 *
 * <p>六项**各取最大、互不抵消**——同时贴了回血和流血，玩家该同时承受两边的效果，
 * 而不是让大的吃掉小的。执行顺序写在 {@code DomainEffectHandler} 里，不在合并层。</p>
 */
public interface DomainPulseSlots {

    /**
     * 设定「领域内每秒回血」（只作用于玩家，兼容旧调用点）。
     *
     * @param amount 每轮回血点（0 = 不干预）
     */
    default void heal(int amount) {
        heal(amount, false);
    }

    /**
     * 设定「领域内每秒回血」。
     *
     * @param amount 每轮回血点（0 = 不干预）
     * @param living 是否也作用于领域内所有生物
     */
    default void heal(int amount, boolean living) {
    }

    /**
     * 设定「领域内每秒流血」（只作用于玩家、不可致死，兼容旧调用点）。
     *
     * @param amount 每轮掉血点（0 = 不干预）
     */
    default void bleed(int amount) {
        bleed(amount, false, false, null);
    }

    /**
     * 设定「领域内每秒流血」。
     *
     * @param amount     每轮掉血点（0 = 不干预）
     * @param living     是否也作用于领域内所有生物
     * @param lethal     是否允许致死（{@code false} = 保底留 1 点血，且不吃伤害窗口）
     * @param damageType 致死时使用的伤害类型；{@code null} = 默认魔法伤害
     */
    default void bleed(int amount, boolean living, boolean lethal,
                       @Nullable ResourceLocation damageType) {
    }

    /**
     * 设定「领域内每秒修复物品」。
     *
     * @param durability 每轮修复的耐久点（0 = 不干预）
     * @param slots      作用域（主手 / 副手 / 护甲 / 背包；多个风味取并集）
     */
    default void repair(int durability, Set<ItemSlotScope> slots) {
    }

    /**
     * 设定「领域内每秒磨损物品」。
     *
     * @param durability 每轮磨损的耐久点（0 = 不干预）
     * @param slots      作用域（主手 / 副手 / 护甲 / 背包；多个风味取并集）
     */
    default void armorWear(int durability, Set<ItemSlotScope> slots) {
    }

    /**
     * 设定「领域内每秒扣经验」。
     *
     * @param points 每轮扣的经验点（0 = 不干预）
     */
    default void drainExperience(int points) {
    }

    /**
     * 设定「领域内每秒增加饥饿消耗度」。
     *
     * @param exhaustion 每轮饥饿消耗度（0 = 不干预）
     */
    default void starve(float exhaustion) {
    }
}
