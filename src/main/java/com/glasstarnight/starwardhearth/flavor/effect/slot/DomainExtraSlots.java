package com.glasstarnight.starwardhearth.flavor.effect.slot;

import net.minecraft.resources.ResourceLocation;

/**
 * 领域内持续存在的附加设置：药水效果 / 清除效果 / 不饿 / 不耗氧 / 允许飞行 / 生成白黑名单。
 *
 * <p>这些是「会持续增长的设置」而不是数值，所以合并策略是**取大 / 并集 / 或**，
 * 绝不要塞进 {@link DomainRateSlots}（那边必须相乘）。</p>
 */
public interface DomainExtraSlots {

    /**
     * 追加一条领域内玩家状态（同效果取最高强度）。
     *
     * @param effect        药水效果 ID
     * @param amplifier     强度（0 = I 级）
     * @param durationTicks 刷新时长
     */
    default void addPlayerEffect(ResourceLocation effect, int amplifier, int durationTicks) {
    }

    /**
     * 追加一种「领域内要清除的药水效果」。
     *
     * @param effect 药水效果 ID
     */
    default void clearEffect(ResourceLocation effect) {
    }

    /**
     * 设定「领域内不饿」：每秒把饥饿值与饱和度**覆盖**成给定值。
     *
     * <p>多个风味同时给出时各取较大值；{@code food} 为负数表示「不干预」。</p>
     *
     * @param food       饥饿值（0~20）
     * @param saturation 饱和度（0~20）
     */
    default void keepFed(int food, float saturation) {
    }

    /**
     * 设定「领域内不耗氧」：每秒把氧气值**覆盖**成给定值。
     *
     * <p>多个风味同时给出时取较大值；{@code air} 为负数表示「不干预」。</p>
     *
     * @param air 氧气值（0~3000）
     */
    default void keepBreath(int air) {
    }

    /**
     * 设定「领域内允许创造飞行」。
     *
     * @param value {@code true} = 允许
     */
    default void allowFlight(boolean value) {
    }

    /**
     * 追加一种「领域内不生成的生物」。
     *
     * @param mobId 实体类型 ID
     */
    default void blockMob(ResourceLocation mobId) {
    }

    /**
     * 追加一种「领域内不生成的生物类别」。
     *
     * @param category 类别名（{@code monster} / {@code creature} ...）
     */
    default void blockCategory(String category) {
    }

    /**
     * 追加一种「领域内只允许生成」的实体（白名单）。
     *
     * @param mobId 实体类型 ID
     */
    default void onlyMob(ResourceLocation mobId) {
    }

    /**
     * 追加一种「领域内只允许生成」的类别（白名单）。
     *
     * @param category 类别名
     */
    default void onlyCategory(String category) {
    }
}
