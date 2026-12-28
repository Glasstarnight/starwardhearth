package com.glasstarnight.starwardhearth.flavor.effect.slot;

/**
 * 单次伤害窗口：上限与下限，与倍率正交。
 *
 * <p>合并方向刻意与其它资源相反：**上限取最小、下限取最大**——多个风味都设上限时，
 * 玩家该受最严的那个限制；设下限时该受最狠的那个保护之外的约束。
 * 不要套附加项的「取大」。</p>
 */
public interface DomainWindowSlots {

    /**
     * 设定单次伤害上限。
     *
     * @param cap 上限（0 = 不设）
     */
    default void damageCap(int cap) {
    }

    /**
     * 设定单次伤害下限。
     *
     * @param floor 下限（0 = 不设）
     */
    default void damageFloor(int floor) {
    }
}
