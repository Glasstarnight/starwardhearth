package com.glasstarnight.starwardhearth.api;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Set;

/**
 * 一个领域的位置面规则只读视图（合并后的结果）。
 *
 * <p>主模组内部用 {@code flavor.DomainRules} 保存规则；本接口只暴露稳定的只读字段，
 * 内部合并器、累加器与构造方式都不在契约内。缺少某条风味设定时，可空字段为
 * {@code null}（与 {@code 0}/{@code 1.0} 的“设定了但抵消”区分开）。</p>
 *
 * <p>这是规则摘要视图：每秒节拍的高级开关（是否作用于生物、作用槽位、流血是否致死）
 * 不在此接口内；需要按需求再单独开放。</p>
 */
public interface DomainRuleView {

    /** @return 领域免摔规则；{@code null} = 没有风味设定 */
    @Nullable Boolean fallDamage();

    /** @return 领域抑制刷怪规则；{@code null} = 没有风味设定 */
    @Nullable Boolean spawn();

    /** @return 领域防爆规则；{@code null} = 没有风味设定 */
    @Nullable Boolean explosion();

    /** @return 领域内随时可睡规则；{@code null} = 没有风味设定 */
    @Nullable Boolean sleep();

    /** @return 领域内持续给予的玩家药水效果 */
    List<PlayerEffect> playerEffects();

    /** @return 领域内玩家受伤倍率；{@code null} = 没有风味设定 */
    @Nullable Double damageTaken();

    /** @return 领域内玩家被击退倍率；{@code null} = 没有风味设定 */
    @Nullable Double knockback();

    /** @return 领域内玩家挖掘速度倍率；{@code null} = 没有风味设定 */
    @Nullable Double mineSpeed();

    /** @return 领域内玩家获得经验倍率；{@code null} = 没有风味设定 */
    @Nullable Double expGain();

    /** @return 领域内要清除的药水效果 ID */
    List<ResourceLocation> clearedEffects();

    /** @return 每秒设置的饥饿值；{@code -1} = 不干预 */
    int feedFood();

    /** @return 每秒设置的饱和度；{@code -1} = 不干预 */
    float feedSaturation();

    /** @return 每秒设置的氧气值；{@code -1} = 不干预 */
    int breathAir();

    /** @return 领域内不生成的实体类型 */
    Set<ResourceLocation> blockedMobs();

    /** @return 领域内不生成的生物类别名 */
    Set<String> blockedCategories();

    /** @return 领域内只允许生成的实体类型（白名单） */
    Set<ResourceLocation> onlyMobs();

    /** @return 领域内只允许生成的生物类别名（白名单） */
    Set<String> onlyCategories();

    /** @return 领域内是否允许创造飞行 */
    boolean allowFlight();

    /** @return 单次伤害上限；{@code 0} = 不设上限 */
    int damageCap();

    /** @return 单次伤害下限；{@code 0} = 不设下限 */
    int damageFloor();

    /** @return 领域内移动速度倍率（{@code 1.0} = 不变） */
    double speed();

    /** @return 领域内附赠护甲点数（{@code 0} = 不变） */
    int armor();

    /** @return 领域内幸运加成（{@code 0} = 不变） */
    int luck();

    /** @return 每轮回血点（{@code 0} = 无） */
    int pulseHeal();

    /** @return 每轮流血点（{@code 0} = 无） */
    int pulseBleed();

    /** @return 每轮修复耐久点（{@code 0} = 无） */
    int pulseRepair();

    /** @return 每轮磨损护甲耐久点（{@code 0} = 无） */
    int pulseArmorWear();

    /** @return 每轮扣除的经验点（{@code 0} = 无） */
    int pulseDrainExperience();

    /** @return 每轮增加的饥饿消耗度（{@code 0} = 无） */
    float pulseStarve();

    /** @return 进入领域消耗的饥饿点 */
    int entryHunger();

    /** @return 进入领域消耗的经验等级 */
    int entryExperience();

    /** @return 进入领域额外消耗的物品；{@code null} = 无物品费用 */
    @Nullable ResourceLocation entryItem();

    /** @return 进入领域消耗的物品数量 */
    int entryCount();

    /** @return 进入领域后施加的药水效果；{@code null} = 没有效果代价 */
    @Nullable ResourceLocation entryEffect();

    /** @return 进入领域后施加的药水效果时长（tick） */
    int entryEffectTicks();

    /** @return 离开领域时施加的药水效果列表（同效果已去重取最长） */
    List<LeaveEffect> leaveEffects();

    /** @return 离开领域扣除的经验等级 */
    int leaveExperience();

    /**
     * @return 附属原语贡献的外部资源合并值（位置面，多个领域叠加后）
     *
     * <p>注意口径：这里的值来自位置周围多个领域叠加；星核悬停框的净结果来自单颗星核
     * 自己的风味，二者可以不同。需要实际执行的数值时以本视图为准。</p>
     */
    FlavorResourceValues resources();

    /**
     * 领域内持续给予的药水效果。
     *
     * @param effect        药水效果 ID
     * @param amplifier     效果强度（0 = I 级）
     * @param durationTicks 刷新时长（tick）
     */
    record PlayerEffect(ResourceLocation effect, int amplifier, int durationTicks) {
    }

    /**
     * 离开领域时施加的药水效果。
     *
     * @param effect        药水效果 ID
     * @param durationTicks 时长（tick）
     */
    record LeaveEffect(ResourceLocation effect, int durationTicks) {
    }
}
