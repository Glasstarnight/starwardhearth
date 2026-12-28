package com.glasstarnight.starwardhearth.bridge;

import com.glasstarnight.starwardhearth.api.DomainRuleView;
import com.glasstarnight.starwardhearth.api.FlavorResourceValues;
import com.glasstarnight.starwardhearth.flavor.DomainGate;
import com.glasstarnight.starwardhearth.flavor.DomainRules;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 把内部合并结果 {@link DomainRules} 转成公开只读视图。
 *
 * <p>视图不暴露内部记录类型，附属只读基本值与 API 值对象；内部字段怎么拆、合并器怎么实现
 * 都不影响这里的签名。</p>
 */
final class DomainRuleViews {

    /** 工具类，禁止实例化。 */
    private DomainRuleViews() {
    }

    /**
     * @param rules 内部合并后的位置面规则
     * @return 公开只读视图
     */
    static DomainRuleView of(DomainRules rules) {
        return new DomainRuleView() {
            /** @return 领域免摔规则 */
            @Override
            @Nullable
            public Boolean fallDamage() {
                return rules.fallDamage();
            }

            /** @return 领域抑制刷怪规则 */
            @Override
            @Nullable
            public Boolean spawn() {
                return rules.spawn();
            }

            /** @return 领域防爆规则 */
            @Override
            @Nullable
            public Boolean explosion() {
                return rules.explosion();
            }

            /** @return 领域内随时可睡规则 */
            @Override
            @Nullable
            public Boolean sleep() {
                return rules.sleep();
            }

            /** @return 玩家药水效果列表（复制为 API 值对象） */
            @Override
            public List<PlayerEffect> playerEffects() {
                List<PlayerEffect> effects = new ArrayList<>();
                for (DomainRules.PlayerEffect effect : rules.playerEffects()) {
                    effects.add(new PlayerEffect(effect.effect(), effect.amplifier(), effect.durationTicks()));
                }
                return List.copyOf(effects);
            }

            /** @return 受伤倍率 */
            @Override
            @Nullable
            public Double damageTaken() {
                return rules.rates().damageTaken();
            }

            /** @return 击退倍率 */
            @Override
            @Nullable
            public Double knockback() {
                return rules.rates().knockback();
            }

            /** @return 挖掘速度倍率 */
            @Override
            @Nullable
            public Double mineSpeed() {
                return rules.rates().mineSpeed();
            }

            /** @return 经验倍率 */
            @Override
            @Nullable
            public Double expGain() {
                return rules.rates().expGain();
            }

            /** @return 要清除的药水效果 */
            @Override
            public List<ResourceLocation> clearedEffects() {
                return rules.clearedEffects();
            }

            /** @return 每秒饥饿值 */
            @Override
            public int feedFood() {
                return rules.feedFood();
            }

            /** @return 每秒饱和度 */
            @Override
            public float feedSaturation() {
                return rules.feedSaturation();
            }

            /** @return 每秒氧气值 */
            @Override
            public int breathAir() {
                return rules.breathAir();
            }

            /** @return 不生成的实体类型 */
            @Override
            public Set<ResourceLocation> blockedMobs() {
                return rules.blockedMobs();
            }

            /** @return 不生成的生物类别 */
            @Override
            public Set<String> blockedCategories() {
                return rules.blockedCategories();
            }

            /** @return 白名单实体类型 */
            @Override
            public Set<ResourceLocation> onlyMobs() {
                return rules.extras().onlyMobs();
            }

            /** @return 白名单生物类别 */
            @Override
            public Set<String> onlyCategories() {
                return rules.extras().onlyCategories();
            }

            /** @return 是否允许飞行 */
            @Override
            public boolean allowFlight() {
                return rules.allowFlight();
            }

            /** @return 伤害上限 */
            @Override
            public int damageCap() {
                return rules.window().cap();
            }

            /** @return 伤害下限 */
            @Override
            public int damageFloor() {
                return rules.window().floor();
            }

            /** @return 移动速度倍率 */
            @Override
            public double speed() {
                return rules.attributes().speed();
            }

            /** @return 护甲点数 */
            @Override
            public int armor() {
                return rules.attributes().armor();
            }

            /** @return 幸运加成 */
            @Override
            public int luck() {
                return rules.attributes().luck();
            }

            /** @return 每轮回血 */
            @Override
            public int pulseHeal() {
                return rules.pulse().heal();
            }

            /** @return 每轮流血 */
            @Override
            public int pulseBleed() {
                return rules.pulse().bleed();
            }

            /** @return 每轮修复 */
            @Override
            public int pulseRepair() {
                return rules.pulse().repair();
            }

            /** @return 每轮护甲磨损 */
            @Override
            public int pulseArmorWear() {
                return rules.pulse().armorWear();
            }

            /** @return 每轮扣经验 */
            @Override
            public int pulseDrainExperience() {
                return rules.pulse().drainExperience();
            }

            /** @return 每轮饥饿消耗度 */
            @Override
            public float pulseStarve() {
                return rules.pulse().starve();
            }

            /** @return 进入消耗饥饿 */
            @Override
            public int entryHunger() {
                return rules.gate().entryHunger();
            }

            /** @return 进入消耗经验 */
            @Override
            public int entryExperience() {
                return rules.gate().entryExperience();
            }

            /** @return 进入消耗物品 */
            @Override
            @Nullable
            public ResourceLocation entryItem() {
                return rules.gate().entryItem();
            }

            /** @return 进入消耗物品数量 */
            @Override
            public int entryCount() {
                return rules.gate().entryCount();
            }

            /** @return 进入后施加的药水效果 */
            @Override
            @Nullable
            public ResourceLocation entryEffect() {
                return rules.gate().entryEffect();
            }

            /** @return 进入效果时长 */
            @Override
            public int entryEffectTicks() {
                return rules.gate().entryEffectTicks();
            }

            /** @return 离开时的药水效果列表（复制为 API 值对象） */
            @Override
            public List<LeaveEffect> leaveEffects() {
                List<LeaveEffect> effects = new ArrayList<>();
                for (DomainGate.LeaveEffect effect : rules.gate().leaveEffects()) {
                    effects.add(new LeaveEffect(effect.effect(), effect.durationTicks()));
                }
                return List.copyOf(effects);
            }

            /** @return 离开扣经验 */
            @Override
            public int leaveExperience() {
                return rules.gate().leaveExperience();
            }

            /** @return 外部资源合并值 */
            @Override
            public FlavorResourceValues resources() {
                return rules.resources();
            }
        };
    }
}
