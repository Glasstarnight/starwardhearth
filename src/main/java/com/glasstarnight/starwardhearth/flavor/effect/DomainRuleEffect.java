package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorText;

/**
 * 领域的一条世界规则：**强制开启或关闭**。
 *
 * <p>四条规则各占一种原语，**一条效果只表达一件事**：</p>
 * <ul>
 *     <li>{@code domain_fall_damage}（{@link Rule#FALL_DAMAGE}）——玩家在领域内落地是否免摔；</li>
 *     <li>{@code domain_spawn}（{@link Rule#SPAWN}）——领域内是否抑制刷怪；</li>
 *     <li>{@code domain_explosion}（{@link Rule#EXPLOSION}）——领域内方块是否免疫爆炸；</li>
 *     <li>{@code domain_sleep}（{@link Rule#SLEEP}）——领域内是否随时可睡（白天也算）。</li>
 * </ul>
 *
 * <p><b>为什么不再用复合的 {@code domain_rules}</b>：一个块里塞三个布尔，却只有一个
 * {@code polarity}——写“免摔开 + 刷怪关”时，这一行在悬停框里只能有一种颜色，
 * 正负混装、看起来像互相抵消。拆成三条后 {@code value = true} 就是“开启该保护”（正面）、
 * {@code false} 就是“关闭该保护”（负面），极性由数值直接推出，不需要手写。</p>
 *
 * @param text  展示文本
 * @param rule  管的是哪条规则
 * @param value {@code true} = 强制开启，{@code false} = 强制关闭
 */
public record DomainRuleEffect(FlavorText text, Rule rule, boolean value) implements FlavorEffect {

    /**
     * 四条领域规则。
     *
     * <p>{@link #kind()} 指向台账条目，{@link #typeId()} 由它派生；四条都是“保护类”规则——
     * 开着是好事、关掉是代价，所以极性直接由 {@code value} 推出。</p>
     */
    public enum Rule {

        /** 领域内落地免摔。 */
        FALL_DAMAGE(FlavorEffectKind.DOMAIN_FALL_DAMAGE),

        /** 领域内抑制自然刷怪。 */
        SPAWN(FlavorEffectKind.DOMAIN_SPAWN),

        /** 领域内方块免疫爆炸。 */
        EXPLOSION(FlavorEffectKind.DOMAIN_EXPLOSION),

        /** 领域内随时可睡（白天也能上床）。 */
        SLEEP(FlavorEffectKind.DOMAIN_SLEEP);

        /** 台账条目：类型名与归属面的唯一来源。 */
        private final FlavorEffectKind kind;

        /**
         * @param kind 台账条目
         */
        Rule(FlavorEffectKind kind) {
            this.kind = kind;
        }

        /** @return 台账条目 */
        public FlavorEffectKind kind() {
            return kind;
        }

        /** @return 数据包里的原语类型名（由台账派生） */
        public String typeId() {
            return kind.id();
        }

        /**
         * 按原语类型名查规则。
         *
         * @param type 类型名
         * @return 对应规则；不是四条领域规则之一时返回 {@code null}
         */
        public static Rule byType(String type) {
            for (Rule rule : values()) {
                if (rule.kind.id().equalsIgnoreCase(type)) {
                    return rule;
                }
            }
            return null;
        }
    }

    /** @return 台账条目 */
    @Override
    public FlavorEffectKind kind() {
        return rule.kind();
    }

    /** @return 开启保护 = 正面，关闭保护 = 负面 */
    @Override
    public boolean positive() {
        return value;
    }

    /** @return 布尔规则不随等级变化，悬停框不追加符号 */
    @Override
    public boolean scalesWithLevel() {
        return false;
    }

    /** 把这条规则写进位置面累加器（合并策略由累加器决定：先到先得）。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        switch (rule) {
            case FALL_DAMAGE -> merger.fallDamage(value);
            case SPAWN -> merger.spawn(value);
            case EXPLOSION -> merger.explosion(value);
            case SLEEP -> merger.sleep(value);
        }
    }
}
