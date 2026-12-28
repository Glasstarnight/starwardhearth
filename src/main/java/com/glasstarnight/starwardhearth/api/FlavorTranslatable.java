package com.glasstarnight.starwardhearth.api;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Objects;

/**
 * 一条可本地化的展示文本：翻译键 + 参数。
 *
 * <p>为什么需要它：{@link FlavorText} 是服务端按语言写死的字符串，附属想在悬停框里显示
 * 物品 / 实体 / 药水效果的名字只能自己存字符串（例如直接显示 {@code minecraft:bread}）。
 * 翻译键在客户端用玩家当前语言解析，原版键（{@code item.minecraft.bread} 等）即使客户端
 * 没装附属也能显示正确名字；附属自己的 lang 键则在装了附属的客户端上解析。</p>
 *
 * <p>参数按字符串传入（{@link java.lang.String}），由原版 {@code Component.translatable}
 * 的格式规则替换：请使用 {@code %s} 占位符；数字也请按字符串传入，不要用 {@code %d}，
 * 否则可能触发格式化异常。客户端解析不到键时回退到 {@link FlavorSummaryRow#text()}。</p>
 *
 * @param key  翻译键（不能为 {@code null}）
 * @param args 翻译参数（字符串，可为空）
 */
public record FlavorTranslatable(String key, List<String> args) {

    /**
     * 规范化构造：键不能为空，参数复制成不可变列表。
     *
     * @param key  翻译键
     * @param args 翻译参数，可为 {@code null}（按空处理）
     */
    public FlavorTranslatable {
        key = Objects.requireNonNull(key, "key");
        args = args == null ? List.of() : List.copyOf(args);
    }

    /**
     * 没有参数的翻译键。
     *
     * @param key 翻译键
     * @return 可翻译文本
     */
    public static FlavorTranslatable of(String key) {
        return new FlavorTranslatable(key, List.of());
    }

    /**
     * 带参数的翻译键。
     *
     * @param key  翻译键
     * @param args 字符串参数
     * @return 可翻译文本
     */
    public static FlavorTranslatable of(String key, String... args) {
        return new FlavorTranslatable(key, args == null ? List.of() : List.of(args));
    }

    /**
     * 没有参数时的 {@code null} 安全写法。
     *
     * @param key 翻译键，可为 {@code null}
     * @return 键为 {@code null} 时返回 {@code null}，否则返回无参数的可翻译文本
     */
    @Nullable
    public static FlavorTranslatable orNull(@Nullable String key) {
        return key == null ? null : of(key);
    }
}
