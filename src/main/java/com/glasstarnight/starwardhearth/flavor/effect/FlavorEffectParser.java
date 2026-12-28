package com.glasstarnight.starwardhearth.flavor.effect;

import com.google.gson.JsonObject;
import com.glasstarnight.starwardhearth.api.FlavorText;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * 一种原语的解析函数。
 *
 * <p>「三步管理方案」的第 2 步：{@code FlavorEffects} 不再自己写一个越来越长的 switch，
 * 而是按 {@link FlavorEffectKind} 查表、把 JSON 交给对应的解析函数。加一种原语时，
 * 解析逻辑写在 {@link FlavorEffectParsers} 里独立成方法，不碰分发器。</p>
 *
 * <p><b>返回列表而不是单条</b>：旧复合写法 {@code domain_rules} 会拆成最多三条独立规则；
 * 单条原语返回单元素列表。</p>
 *
 * <p><b>必须用传入的 {@code kind} 构造效果</b>：{@code FlavorEffects#fromJson} 会核对
 * 「效果的 {@link FlavorEffect#kind()} = 本次查表的 kind」，不一致时点名 {@code warn}。
 * 这条自检抓的是「解析器把 kind 传错」这类不报编译错的错误。</p>
 *
 * @see FlavorEffectParsers
 */
@FunctionalInterface
public interface FlavorEffectParser {

    /**
     * 解析一个效果 JSON 块。
     *
     * @param kind     走的哪种原语（同一种解析函数可能服务多个 kind，如三条领域规则）
     * @param flavorId 所属风味 ID（只用于日志定位）
     * @param json     效果块 JSON
     * @param text     已解析好的展示文本
     * @return 解析出的效果；无法识别或参数非法时返回空列表
     */
    List<FlavorEffect> parse(FlavorEffectKind kind, ResourceLocation flavorId,
                             JsonObject json, FlavorText text);
}
