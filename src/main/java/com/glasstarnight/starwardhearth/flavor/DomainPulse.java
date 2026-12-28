package com.glasstarnight.starwardhearth.flavor;

import com.glasstarnight.starwardhearth.flavor.effect.ItemSlotScope;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * 风味合并结果的**「位置面·每秒节拍」**：玩家站在领域里时，每一秒（20 tick）对身上发生的事。
 *
 * <p><b>为什么单独成类</b>：这一组原语共享同一个执行时机——{@code DomainEffectHandler} 的
 * 每秒轮询。把它们绑在一个 record 里，「同一处算完」就成了结构上的事实：谁先谁后写在
 * 执行点里一次，不需要在十几种原语之间维护顺序约定。</p>
 *
 * <p><b>合并策略是「各取较大」</b>：正面与负面分属不同字段（回血 / 流血、修复 / 磨损），
 * 两个风味同时给回血 2 与流血 3 时各记各的，净效果是每秒 -1 点——这正是「有得就有失」
 * 想要的效果：不互相抵消成一个数字，玩家在悬停框里能看到两笔账。</p>
 *
 * <p><b>回血 / 流血可以作用于所有生物</b>（{@code healLiving} / {@code bleedLiving}）：
 * 开了之后，同一秒里对领域内每个非玩家 {@code LivingEntity} 也执行一次（由
 * {@code DomainEffectHandler} 用 AABB 查询，只在真有这种风味时付这份成本）。
 * 玩家始终走合并后的规则，生物走各自领域的规则。</p>
 *
 * <p><b>修复 / 磨损的作用域</b>（{@code repairSlots} / {@code armorWearSlots}）：
 * 默认分别只作用于主手 / 四件护甲，数据包可以扩到副手与背包。多个风味各要不同槽位时
 * **作用域取并集**、数值仍取较大值——「两个风味都要修装备」不该变成「只修先附加的那个槽」。</p>
 *
 * <p><b>流血默认杀不死人</b>（{@code bleedLethal = false}）：执行端用专用伤害类型
 * {@code starwardhearth:domain_pulse} 并保底留 1 点血，且该伤害类型在
 * {@code DomainPlayerHandler} 里被排除在受伤倍率与伤害窗口之外——否则
 * {@code domain_damage_floor} 会把“保底留 1 点血”抬成必死。想要“流血也能杀”就写
 * {@code lethal: true}，改用普通魔法伤害、正常参与结算。</p>
 *
 * @param heal              每轮回血点（0 = 无）
 * @param healLiving        回血是否也作用于领域内所有生物
 * @param bleed             每轮掉血点（0 = 无）
 * @param bleedLiving       流血是否也作用于领域内所有生物
 * @param bleedLethal       流血是否允许致死（false = 保底留 1 点血）
 * @param bleedDamageType   致死时使用的伤害类型；{@code null} = 默认魔法伤害
 * @param repair            每轮修复耐久点（0 = 无）
 * @param repairSlots       修复的作用域
 * @param armorWear         每轮磨损耐久点（0 = 无）
 * @param armorWearSlots    磨损的作用域
 * @param drainExperience   每轮扣经验点（0 = 无）
 * @param starve            每轮增加的饥饿消耗度（0 = 无）
 */
public record DomainPulse(int heal, boolean healLiving,
                          int bleed, boolean bleedLiving, boolean bleedLethal,
                          @Nullable ResourceLocation bleedDamageType,
                          int repair, Set<ItemSlotScope> repairSlots,
                          int armorWear, Set<ItemSlotScope> armorWearSlots,
                          int drainExperience, float starve) {

    /** 没有任何每秒节拍时的空值。 */
    public static final DomainPulse NONE = new DomainPulse(0, false, 0, false, false, null,
            0, Set.of(), 0, Set.of(), 0, 0.0F);

    // ------------------------------------------------------------------
    // 命名构造：每个工厂只填自己那一项，其余一律是「不干预」的零值。
    //
    // 为什么不直接 new：本 record 有 12 个组件，类型在 int / boolean /
    // ResourceLocation / Set / float 之间交错，`new DomainPulse(0, false, 0, false, ...)`
    // 这种写法是编译期完全不受保护的——漏一个 0 或多个 false 只会让值悄悄
    // 落到隔壁字段上（回血变流血、修复变磨损），没有任何报错。合并层
    // （DomainRules.Accumulator）一律走这些工厂，加字段时只需改工厂一处。
    // ------------------------------------------------------------------

    /**
     * 「每秒回血」这一项的命名构造。
     *
     * @param amount 每轮回血点（0 = 不干预）
     * @param living 是否也作用于领域内所有生物
     * @return 只含回血项的节拍
     */
    public static DomainPulse ofHeal(int amount, boolean living) {
        return new DomainPulse(amount, living, 0, false, false, null,
                0, Set.of(), 0, Set.of(), 0, 0.0F);
    }

    /**
     * 「每秒流血」这一项的命名构造。
     *
     * @param amount     每轮掉血点（0 = 不干预）
     * @param living     是否也作用于领域内所有生物
     * @param lethal     是否允许致死
     * @param damageType 致死时使用的伤害类型；{@code null} = 默认
     * @return 只含流血项的节拍
     */
    public static DomainPulse ofBleed(int amount, boolean living, boolean lethal,
                                      @Nullable ResourceLocation damageType) {
        return new DomainPulse(0, false, amount, living, lethal, damageType,
                0, Set.of(), 0, Set.of(), 0, 0.0F);
    }

    /**
     * 「每秒修复物品」这一项的命名构造。
     *
     * @param durability 每轮修复的耐久点（0 = 不干预）
     * @param slots      作用域；空集合按「只修主手」处理（与数据包不写 slots 一致）
     * @return 只含修复项的节拍
     */
    public static DomainPulse ofRepair(int durability, Set<ItemSlotScope> slots) {
        return new DomainPulse(0, false, 0, false, false, null, durability,
                defaultRepairSlots(slots), 0, Set.of(), 0, 0.0F);
    }

    /**
     * 「每秒磨损物品」这一项的命名构造。
     *
     * @param durability 每轮磨损的耐久点（0 = 不干预）
     * @param slots      作用域；空集合按「只磨四件护甲」处理
     * @return 只含磨损项的节拍
     */
    public static DomainPulse ofArmorWear(int durability, Set<ItemSlotScope> slots) {
        return new DomainPulse(0, false, 0, false, false, null, 0, Set.of(), durability,
                defaultArmorWearSlots(slots), 0, 0.0F);
    }

    /**
     * 修复的作用域兜底：空集合 = 只修主手（与数据包不写 {@code slots} 时的默认值一致）。
     *
     * @param slots 数据包给的作用域（可为空）
     * @return 非空作用域
     */
    private static Set<ItemSlotScope> defaultRepairSlots(Set<ItemSlotScope> slots) {
        return slots.isEmpty() ? Set.of(ItemSlotScope.MAINHAND) : slots;
    }

    /**
     * 磨损的作用域兜底：空集合 = 只磨四件护甲。
     *
     * @param slots 数据包给的作用域（可为空）
     * @return 非空作用域
     */
    private static Set<ItemSlotScope> defaultArmorWearSlots(Set<ItemSlotScope> slots) {
        return slots.isEmpty() ? Set.of(ItemSlotScope.ARMOR) : slots;
    }

    /**
     * 「每秒扣经验」这一项的命名构造。
     *
     * @param points 每轮扣的经验点（0 = 不干预）
     * @return 只含扣经验项的节拍
     */
    public static DomainPulse ofDrainExperience(int points) {
        return new DomainPulse(0, false, 0, false, false, null,
                0, Set.of(), 0, Set.of(), points, 0.0F);
    }

    /**
     * 「每秒增加饥饿消耗度」这一项的命名构造。
     *
     * @param exhaustion 每轮饥饿消耗度（0 = 不干预）
     * @return 只含饥饿消耗度项的节拍
     */
    public static DomainPulse ofStarve(float exhaustion) {
        return new DomainPulse(0, false, 0, false, false, null,
                0, Set.of(), 0, Set.of(), 0, exhaustion);
    }

    /**
     * 规范化构造：逐项夹到安全范围，防止数据包写错把玩家一轮打死。
     *
     * @param heal            每轮回血点
     * @param healLiving      回血是否作用于所有生物
     * @param bleed           每轮掉血点
     * @param bleedLiving     流血是否作用于所有生物
     * @param bleedLethal     流血是否允许致死
     * @param bleedDamageType 致死时使用的伤害类型
     * @param repair          每轮修复耐久点
     * @param armorWear       每轮磨损护甲耐久点
     * @param drainExperience 每轮扣经验点
     * @param starve          每轮饥饿消耗度
     */
    public DomainPulse {
        // 只保底“非负”，**不设玩法上限**：整合包的生命值 / 耐久尺度可以远大于原版，
        // 上限交给消费点按实际尺度夹（heal 不超过最大生命、bleed 不超过当前生命、
        // repair / wear 不超过物品耐久、drain_xp 不超过现有经验）。
        heal = Math.max(0, heal);
        bleed = Math.max(0, bleed);
        repair = Math.max(0, repair);
        repairSlots = copySlots(repairSlots);
        armorWear = Math.max(0, armorWear);
        armorWearSlots = copySlots(armorWearSlots);
        drainExperience = Math.max(0, drainExperience);
        starve = Math.max(0.0F, starve);
    }

    /**
     * 判断这份节拍里是否真的设置了什么。
     *
     * @return 数值全为 0 时返回 {@code false}
     */
    public boolean hasAny() {
        return heal > 0 || bleed > 0 || repair > 0 || armorWear > 0
                || drainExperience > 0 || starve > 0.0F;
    }

    /**
     * 合并两份节拍（领域重叠时使用）：每一项各取较大值。
     *
     * <p>不做加减：回血与流血是两笔独立的账，合并掉会让玩家看不出发生了什么。</p>
     *
     * <p>两个开关的合并方向刻意不同：</p>
     * <ul>
     *     <li>{@code healLiving} / {@code bleedLiving} 取**或**——任一片领地要求影响生物，
     *         生物就会被影响；</li>
     *     <li>{@code bleedLethal} 也取**或**——只要有一份风味显式写了“可以致死”，
     *         流血就能杀人。取“与”会让显式写 true 的那份永远无效（默认值是 false）。</li>
     * </ul>
     *
     * @param first  第一份
     * @param second 第二份
     * @return 合并结果
     */
    public static DomainPulse combine(DomainPulse first, DomainPulse second) {
        ResourceLocation damageType = first.bleedDamageType != null
                ? first.bleedDamageType : second.bleedDamageType;
        return new DomainPulse(
                Math.max(first.heal, second.heal),
                first.healLiving || second.healLiving,
                Math.max(first.bleed, second.bleed),
                first.bleedLiving || second.bleedLiving,
                first.bleedLethal || second.bleedLethal,
                damageType,
                Math.max(first.repair, second.repair),
                unionSlots(first.repairSlots, second.repairSlots),
                Math.max(first.armorWear, second.armorWear),
                unionSlots(first.armorWearSlots, second.armorWearSlots),
                Math.max(first.drainExperience, second.drainExperience),
                Math.max(first.starve, second.starve));
    }

    /**
     * 把作用域规范化成不可变集合。
     *
     * <p>{@link EnumSet#copyOf(java.util.Collection)} 对空集合会抛
     * {@link IllegalArgumentException}，所以空集合要单独走 {@link Set#of()}。</p>
     *
     * @param slots 原始作用域；{@code null} 视为空
     * @return 不可变作用域
     */
    private static Set<ItemSlotScope> copySlots(@Nullable Set<ItemSlotScope> slots) {
        if (slots == null || slots.isEmpty()) {
            return Set.of();
        }
        return Collections.unmodifiableSet(EnumSet.copyOf(slots));
    }

    /**
     * 合并两份作用域：**取并集**。
     *
     * <p>两个风味都要修装备时，只修「先附加的那个槽」显然不是任何一方的本意；
     * 数值仍走 {@code Math.max}，作用域则并集——两边都满足。</p>
     *
     * @param first  第一份
     * @param second 第二份
     * @return 并集（不可变）
     */
    private static Set<ItemSlotScope> unionSlots(Set<ItemSlotScope> first, Set<ItemSlotScope> second) {
        if (first.isEmpty()) {
            return second;
        }
        if (second.isEmpty()) {
            return first;
        }
        EnumSet<ItemSlotScope> union = EnumSet.copyOf(first);
        union.addAll(second);
        return union;
    }
}
