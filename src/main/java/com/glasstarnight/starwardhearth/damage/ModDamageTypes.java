package com.glasstarnight.starwardhearth.damage;

import com.glasstarnight.starwardhearth.StarwardHearth;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * 本模组的伤害类型引用。
 *
 * <p>1.19.4 之后伤害类型是“数据包驱动的注册表”，因此这里不注册任何东西，
 * 只提供资源键（对应 {@code data/starwardhearth/damage_type/star_dissonance.json}）
 * 以及从当前世界取出对应 {@link DamageSource} 的工具方法。这样伤害类型
 * 可以被数据包整体覆盖（改数值 / 改死亡消息），也避免与代码注册产生冲突。</p>
 *
 * <p>目前有三种：引星失谐（{@code star_dissonance}，传送落地的代价）、
 * 流星击中（{@code meteor_strike}，带流星实体归因）与领域每秒节拍
 * （{@code domain_pulse}，流血用；`lethal` 开启时改用普通伤害类型）。</p>
 */
public final class ModDamageTypes {

    /** 引星失谐的伤害类型资源键。 */
    public static final ResourceKey<DamageType> STAR_DISSONANCE = ResourceKey.create(
            Registries.DAMAGE_TYPE, new ResourceLocation(StarwardHearth.MOD_ID, "star_dissonance"));

    /** 流星击中的伤害类型资源键（对应 {@code data/starwardhearth/damage_type/meteor_strike.json}）。 */
    public static final ResourceKey<DamageType> METEOR_STRIKE = ResourceKey.create(
            Registries.DAMAGE_TYPE, new ResourceLocation(StarwardHearth.MOD_ID, "meteor_strike"));

    /**
     * 领域每秒节拍（流血）的伤害类型资源键（对应
     * {@code data/starwardhearth/damage_type/domain_pulse.json}）。
     *
     * <p><b>为什么单独一个类型</b>：`domain_bleed` 默认不允许致死，靠的是「保底留 1 点血」；
     * 而 `domain_damage_floor` 会把任何一次伤害抬到下限，两者叠起来必定把玩家磨死。
     * 用专用伤害类型 + {@code DomainPlayerHandler} 里跳过受伤倍率与伤害窗口，
     * 才能让“不许致死”真的成立。数据包作者想要“流血也能杀人”就把 {@code lethal} 写成
     * {@code true}（改用普通魔法伤害、正常参与结算）。</p>
     */
    public static final ResourceKey<DamageType> DOMAIN_PULSE = ResourceKey.create(
            Registries.DAMAGE_TYPE, new ResourceLocation(StarwardHearth.MOD_ID, "domain_pulse"));

    /** 工具类，禁止实例化。 */
    private ModDamageTypes() {
    }

    /**
     * 构造一次“引星失谐”伤害源。
     *
     * <p>伤害源不带任何实体，因此死亡消息固定为 {@code death.attack.star_dissonance}，
     * 不会出现“被某某击杀”的玩家名。</p>
     *
     * @param level 发生伤害的维度（注册表从这里取）
     * @return 引星失谐伤害源；数据包缺失时退化为魔法伤害，保证传送流程不会崩服
     */
    public static DamageSource starDissonance(Level level) {
        try {
            Holder<DamageType> holder = level.registryAccess()
                    .registryOrThrow(Registries.DAMAGE_TYPE)
                    .getHolderOrThrow(STAR_DISSONANCE);
            return new DamageSource(holder);
        } catch (RuntimeException exception) {
            // 数据包被外部移除 / 加载失败时，宁可退化成原版魔法伤害也不让整条传送链路抛异常
            return level.damageSources().magic();
        }
    }

    /**
     * 构造一次“流星击中”伤害源。
     *
     * <p>与引星失谐不同，这里带上了流星的实体引用（direct entity）——死亡消息与
     * 击杀统计都能追溯到“这颗流星”。数据包缺失时退化成原版通用伤害，保证流星
     * 事件不会因为缺一个 json 而崩服。</p>
     *
     * @param level  发生伤害的维度（注册表从这里取）
     * @param meteor 造成伤害的流星实体
     * @return 流星击中伤害源
     */
    public static DamageSource meteorStrike(Level level, Entity meteor) {
        try {
            Holder<DamageType> holder = level.registryAccess()
                    .registryOrThrow(Registries.DAMAGE_TYPE)
                    .getHolderOrThrow(METEOR_STRIKE);
            // 三参构造：(类型, 直接来源实体, 间接归因实体)。没有“开火者”，间接来源留空
            return new DamageSource(holder, meteor, null);
        } catch (RuntimeException exception) {
            return level.damageSources().generic();
        }
    }

    /**
     * 构造一次“领域每秒节拍”伤害源（流血用）。
     *
     * <p>不带任何实体：死亡消息固定为 {@code death.attack.domain_pulse}，不会出现玩家名。
     * 数据包缺失时退化为魔法伤害——此时它会被当成普通伤害、重新吃受伤倍率与伤害窗口
     * （“保底留血”失效），但至少不会让领域 tick 抛异常。</p>
     *
     * @param level 发生伤害的维度（注册表从这里取）
     * @return 领域节拍伤害源
     */
    public static DamageSource domainPulse(Level level) {
        try {
            Holder<DamageType> holder = level.registryAccess()
                    .registryOrThrow(Registries.DAMAGE_TYPE)
                    .getHolderOrThrow(DOMAIN_PULSE);
            return new DamageSource(holder);
        } catch (RuntimeException exception) {
            return level.damageSources().magic();
        }
    }

    /**
     * 按伤害类型 ID 构造伤害源（数据包用 {@code damage_type} 指定时走这里）。
     *
     * <p>找不到该类型时退化为魔法伤害：一个数据包写错的伤害类型不该让领域 tick 抛异常。</p>
     *
     * @param level 发生伤害的维度
     * @param id    伤害类型 ID
     * @return 伤害源
     */
    public static DamageSource byId(Level level, ResourceLocation id) {
        try {
            Holder<DamageType> holder = level.registryAccess()
                    .registryOrThrow(Registries.DAMAGE_TYPE)
                    .getHolderOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE, id));
            return new DamageSource(holder);
        } catch (RuntimeException exception) {
            return level.damageSources().magic();
        }
    }
}
