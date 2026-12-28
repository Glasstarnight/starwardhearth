package com.glasstarnight.starwardhearth.bridge;

import com.glasstarnight.starwardhearth.api.DomainContext;
import com.glasstarnight.starwardhearth.api.DomainGeometryView;
import com.glasstarnight.starwardhearth.api.DomainRuleView;
import com.glasstarnight.starwardhearth.api.PrimitiveEffect;
import com.glasstarnight.starwardhearth.api.StarStatView;
import com.glasstarnight.starwardhearth.domain.Domain;
import com.glasstarnight.starwardhearth.flavor.DomainRules;
import com.glasstarnight.starwardhearth.flavor.DomainGeometryRules;
import com.glasstarnight.starwardhearth.flavor.FlavorRegistry;
import com.glasstarnight.starwardhearth.flavor.FlavorType;
import com.glasstarnight.starwardhearth.flavor.StarStats;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorEffect;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorEffects;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * 把内部领域快照转成公开的 {@link DomainContext}。
 *
 * <p>为什么转换逻辑放在内部包而不是 {@code api.StarwardHearthApi}：公开 API 包不能再
 * import 内部类型；内部领域原型、规则合并结果与原语实例都只能在这一侧读取，再把基本值
 * 与公开视图交给签名。</p>
 */
public final class DomainContexts {

    /** 工具类，禁止实例化。 */
    private DomainContexts() {
    }

    /**
     * 转换一份内部领域列表。
     *
     * @param domains 内部领域列表
     * @return 公开领域上下文列表（不可变）
     */
    public static List<DomainContext> of(List<Domain> domains) {
        if (domains == null || domains.isEmpty()) {
            return List.of();
        }
        List<DomainContext> contexts = new ArrayList<>(domains.size());
        for (Domain domain : domains) {
            contexts.add(of(domain));
        }
        return List.copyOf(contexts);
    }

    /**
     * 转换单个内部领域。
     *
     * @param domain 内部领域
     * @return 公开领域上下文
     */
    public static DomainContext of(Domain domain) {
        List<PrimitiveEffect> effects = new ArrayList<>();
        for (ResourceLocation flavorId : domain.flavors().keySet()) {
            FlavorType flavor = FlavorRegistry.byId(flavorId);
            if (flavor == null) {
                continue;
            }
            for (FlavorEffect effect : flavor.effects()) {
                effects.add(FlavorEffects.apiView(effect));
            }
        }
        DomainGeometryRules geometry = DomainGeometryRules.of(domain.flavors());
        return new DomainContext(domain.dimension(), domain.center(), domain.radius(),
                domain.verticalRadius(), domain.level(), domain.starId(),
                new DomainGeometryView(geometry.radiusMultiplier(), geometry.verticalMultiplier()),
                domain.flavors(), ruleView(domain.flavorRules()), statView(domain.flavorStats()), effects);
    }

    /**
     * 把内部规则转成公开规则视图（事件里发合并规则时也走这里）。
     *
     * @param rules 内部合并后的规则
     * @return 公开规则视图
     */
    public static DomainRuleView ruleView(DomainRules rules) {
        return DomainRuleViews.of(rules);
    }

    /**
     * 把内部星核面属性转成公开视图。
     *
     * @param stats 内部星核面属性
     * @return 公开视图
     */
    public static StarStatView statView(StarStats stats) {
        return StarStatViews.of(stats);
    }
}
