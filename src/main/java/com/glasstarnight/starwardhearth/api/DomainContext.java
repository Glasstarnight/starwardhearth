package com.glasstarnight.starwardhearth.api;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 一个星引领域的只读快照（给附属模组查询用）。
 *
 * <p>记录里只使用公开 API 类型与 MC 类型：规则 / 星核属性是只读视图，
 * 原语实例是 {@link PrimitiveEffect}。内部实现（{@code flavor.DomainRules} /
 * {@code flavor.StarStats} / {@code flavor.effect.FlavorEffect}）不出现在签名中。</p>
 *
 * @param dimension      所属维度
 * @param center         星核方块坐标（领域中心）
 * @param radius         水平半径（格）
 * @param verticalRadius 垂直半高（格）
 * @param level          星引等级
 * @param starId         所属星核身份
 * @param geometry       领域几何倍率只读视图
 * @param flavors        风味 ID → 等级（保持附加顺序）
 * @param rules          位置面规则的只读视图
 * @param stats          星核面属性的只读视图
 * @param effects        该领域全部风味的解析效果（按附加顺序，内部按 kind().id() 过滤）
 */
public record DomainContext(ResourceLocation dimension, BlockPos center, int radius, int verticalRadius,
                            int level, UUID starId, DomainGeometryView geometry,
                            Map<ResourceLocation, Integer> flavors,
                            DomainRuleView rules, StarStatView stats, List<PrimitiveEffect> effects) {

    /**
     * 规范化构造：风味映射保序不可变；视图与效果列表不能为空。
     */
    public DomainContext {
        Map<ResourceLocation, Integer> copied = new LinkedHashMap<>();
        if (flavors != null) {
            flavors.forEach((id, flavorLevel) -> {
                if (id != null && flavorLevel != null && flavorLevel >= 1) {
                    copied.put(id, flavorLevel);
                }
            });
        }
        flavors = Collections.unmodifiableMap(copied);
        geometry = Objects.requireNonNull(geometry, "geometry");
        rules = Objects.requireNonNull(rules, "rules");
        stats = Objects.requireNonNull(stats, "stats");
        effects = List.copyOf(Objects.requireNonNull(effects, "effects"));
    }

    /**
     * 找出这个领域里某个原语的全部参数实例（按风味附加顺序）。
     *
     * <p>内部只按 {@code effect.kind().id()} 比较，不做等级换算；需要等级从 {@link #flavors()}
     * 里取，或者直接读已合并的 {@link DomainRuleView#resources()} / {@link StarStatView#resources()}。</p>
     *
     * @param primitiveId 原语 type（如 {@code mymod:domain_lifesteal}）
     * @return 效果实例列表；没有时为空列表
     */
    public List<PrimitiveEffect> effectsOf(String primitiveId) {
        if (primitiveId == null) {
            return List.of();
        }
        List<PrimitiveEffect> found = new ArrayList<>();
        for (PrimitiveEffect effect : effects) {
            if (effect != null && effect.kind() != null && primitiveId.equals(effect.kind().id())) {
                found.add(effect);
            }
        }
        return List.copyOf(found);
    }

    /**
     * 找出这个领域里某个原语的全部参数实例。
     *
     * @param primitive 原语定义
     * @return 效果实例列表；primitive 为空时为空列表
     */
    public List<PrimitiveEffect> effectsOf(FlavorPrimitive primitive) {
        return primitive == null ? List.of() : effectsOf(primitive.id());
    }
}
