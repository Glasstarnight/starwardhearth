package com.glasstarnight.starwardhearth.flavor;

/**
 * 风味合并结果的**「位置面·最终伤害窗口」**：单次伤害的下限与上限。
 *
 * <p><b>与 {@link DomainRates#damageTaken()} 的分工</b>：倍率管「整体疼不疼」，
 * 窗口管「会不会被一下秒 / 有没有保底」。两者正交：倍率 ×0.5 仍可能被监守者一击带走，
 * 而上限 3 点能扛住任何爆发；下限 2 点则让伤害吸收之心也挡不住持续损耗。</p>
 *
 * <p><b>执行顺序固定</b>：先乘倍率，再压上限，最后抬下限——因此 {@code cap < floor} 时
 * <b>下限赢</b>。代价语义优先于愿望语义：数据包同时写了「最多掉 1 点」与「至少掉 2 点」，
 * 玩家实际掉 2 点。</p>
 *
 * <p><b>合并方向不对称</b>：上限取<b>最小</b>（多个风味都想要更硬的天花板），
 * 下限取<b>最大</b>（多个风味都在强调「必须受伤」）。这与 {@link DomainExtras} 的
 * 「取大」不是一回事，所以单独成类，不塞进附加项。</p>
 *
 * <p>{@code 0} 表示「没有这一头」，不是「上限 0 点」——上限 0 会让玩家完全免伤，
 * 那是另一件事（用 {@code domain_damage} 的倍率表达）。</p>
 *
 * @param cap   单次伤害上限（0 = 不设上限）
 * @param floor 单次伤害下限（0 = 不设下限）
 */
public record DomainDamageWindow(int cap, int floor) {

    /** 没有任何窗口限制时的空值。 */
    public static final DomainDamageWindow NONE = new DomainDamageWindow(0, 0);

    /**
     * 「只有上限」的命名构造。
     *
     * <p>两头同型的 `(cap, floor)` 位置参数虽然不容易错位，但调用点写
     * `new DomainDamageWindow(cap, 0)` / `new DomainDamageWindow(0, floor)` 时，
     * 「哪个是上限」全靠读者自己数位次。合并层（{@code DomainRules.Accumulator}）
     * 一律走这两个工厂。</p>
     *
     * @param cap 单次伤害上限（0 = 不设）
     * @return 只有上限的窗口
     */
    public static DomainDamageWindow ofCap(int cap) {
        return new DomainDamageWindow(cap, 0);
    }

    /**
     * 「只有下限」的命名构造。
     *
     * @param floor 单次伤害下限（0 = 不设）
     * @return 只有下限的窗口
     */
    public static DomainDamageWindow ofFloor(int floor) {
        return new DomainDamageWindow(0, floor);
    }

    /**
     * 规范化构造：两头都夹到 0~100，避免数据包写出荒唐数字。
     *
     * @param cap   上限
     * @param floor 下限
     */
    public DomainDamageWindow {
        // 不设玩法上限：万血整合包里“单次最多掉 1000 点”是合理的，
        // 上限只剩 int 本身的边界；0 仍然表示“没有这一头”。
        cap = Math.max(0, cap);
        floor = Math.max(0, floor);
    }

    /**
     * 判断是否设定了任何一头。
     *
     * @return 两头都是 0 时返回 {@code false}
     */
    public boolean hasAny() {
        return cap > 0 || floor > 0;
    }

    /**
     * 合并两份窗口（领域重叠时使用）：上限取较小、下限取较大。
     *
     * @param first  第一份
     * @param second 第二份
     * @return 合并结果
     */
    public static DomainDamageWindow combine(DomainDamageWindow first, DomainDamageWindow second) {
        int cap = first.cap <= 0 ? second.cap
                : second.cap <= 0 ? first.cap
                : Math.min(first.cap, second.cap);
        int floor = Math.max(first.floor, second.floor);
        return new DomainDamageWindow(cap, floor);
    }
}
