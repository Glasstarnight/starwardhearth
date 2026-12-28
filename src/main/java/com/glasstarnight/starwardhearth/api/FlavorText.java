package com.glasstarnight.starwardhearth.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 一条**按语言分开**的展示文本（风味名 / 效果名）。
 *
 * <p>为什么不用原版 lang 键：风味定义是数据包内容，服主新增一种风味时不该被迫再去
 * 改模组自带的 lang 文件；而联机服上客户端读不到服务器的 {@code data/} 目录，
 * 所以文本必须由服务端随风味定义整份下发。这里就把“语言 → 文本”直接写进 JSON，
 * 服务端与客户端用同一段字符串，不经过翻译表。</p>
 *
 * <p>JSON 支持两种写法：</p>
 * <ul>
 *     <li>字符串：{@code "text": "视为露天"}——所有语言共用一句；</li>
 *     <li>语言对象：{@code "text": {"zh_cn": "视为露天", "en_us": "Treated as outdoors"}}。</li>
 * </ul>
 *
 * <p>本类型在公开 API 包内，是稳定契约的一部分；服务端与客户端都会使用它。</p>
 *
 * @param values 语言代码 → 文本；至少一项
 */
public record FlavorText(Map<String, String> values) {

    /** 语言对象缺失时回退的语言。 */
    public static final String FALLBACK_LANGUAGE = "en_us";

    /**
     * 规范化构造：复制成**保序**的不可变映射。
     *
     * <p>不能换成 {@code Map.copyOf}：它会打乱迭代顺序，而 {@link #resolve} 在两种语言都
     * 取不到时会“取第一条”，顺序一乱这条回退就变得随机。</p>
     *
     * @param values 语言代码 → 文本
     */
    public FlavorText {
        values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    /**
     * 按客户端当前语言取文本，取不到就回退 {@code en_us}，再取不到就取第一条。
     *
     * <p>服务端不调用本方法（它没有“当前语言”），只有客户端 HUD 会用到。</p>
     *
     * @param language 客户端语言代码（如 {@code zh_cn}）
     * @return 可显示的文本；映射为空时返回空串
     */
    public String resolve(String language) {
        String value = values.get(language);
        if (value != null) {
            return value;
        }
        value = values.get(FALLBACK_LANGUAGE);
        if (value != null) {
            return value;
        }
        return values.values().stream().findFirst().orElse("");
    }

    /**
     * 解析 JSON 里的展示文本。
     *
     * @param element 字符串或语言对象；为 {@code null} 时返回空文本
     * @return 解析结果（非法内容会被跳过，不会抛异常）
     */
    public static FlavorText parse(@Nullable JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return new FlavorText(Map.of("zh_cn", ""));
        }
        if (element instanceof JsonPrimitive primitive && primitive.isString()) {
            String value = primitive.getAsString();
            return new FlavorText(Map.of("zh_cn", value, "en_us", value));
        }
        if (element instanceof JsonObject object) {
            Map<String, String> values = new LinkedHashMap<>();
            for (String key : object.keySet()) {
                JsonElement value = object.get(key);
                if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
                    values.put(key, value.getAsString());
                }
            }
            if (values.isEmpty()) {
                return new FlavorText(Map.of("zh_cn", ""));
            }
            return new FlavorText(values);
        }
        return new FlavorText(Map.of("zh_cn", ""));
    }
}
