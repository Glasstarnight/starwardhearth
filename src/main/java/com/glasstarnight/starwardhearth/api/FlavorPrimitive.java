package com.glasstarnight.starwardhearth.api;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * 一条风味效果原语的定义：数据包里的 {@code type}、归属面、解析函数。
 *
 * <p>实现这个接口并交给 {@link FlavorPrimitiveRegistry#register} 之后，数据包里的
 * {@code flavors/*.json} 就可以用你的 {@code type} 写效果块。解析函数返回的每个
 * {@link PrimitiveEffect} 必须让 {@code kind()} 返回**同一个对象**（不是同 id 的另一个实例），
 * 否则主模组会记一条警告，类型名与归属面按效果自己返回的原语走。</p>
 */
public interface FlavorPrimitive {

    /**
     * 数据包里的 type 名。
     *
     * <p>附属模组注册时必须用 {@code modid:name} 形式（已规范化、小写）；主模组内置原语
     * 仍使用不带冒号的裸名。</p>
     *
     * @return 规范化的 type 名
     */
    String id();

    /**
     * 归属面：位置面（随领域重叠合并）或星核面（不参与合并）。
     *
     * @return 归属面
     */
    FlavorFace face();

    /**
     * 一句话说明，日志与台账用。
     *
     * @return 中文说明
     */
    String description();

    /**
     * 解析一条效果 JSON 块。
     *
     * @param flavorId 所属风味 ID（只用于日志定位）
     * @param json     效果块 JSON
     * @param text     已解析好的展示文本
     * @return 解析出的效果列表（失败返回空列表）；每条效果的 kind() 必须返回本对象
     */
    List<PrimitiveEffect> parse(ResourceLocation flavorId, JsonObject json, FlavorText text);
}
