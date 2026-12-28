package com.glasstarnight.starwardhearth.flavor.effect;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.glasstarnight.starwardhearth.api.FlavorPrimitive;
import com.glasstarnight.starwardhearth.api.FlavorPrimitiveRegistry;
import com.glasstarnight.starwardhearth.api.FlavorText;
import com.glasstarnight.starwardhearth.api.PrimitiveEffect;
import com.glasstarnight.starwardhearth.bridge.ExternalFlavorEffect;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 风味效果原语的**分发入口**。
 *
 * <p>只做三件事：读 type、按 {@link FlavorEffectKind} 查表、把 JSON 转交给对应的解析函数。
 * 解析细节在 {@link FlavorEffectParsers}，原语清单在 {@link FlavorEffectKind}——
 * 这个类从此不再随原语数量增长，加原语不需要改这里。</p>
 *
 * <p>未知 type 会 {@code warn} 并点名风味 ID 与原始字符串：静默丢会让上层只报
 * 「缺少效果」，查不到真正原因（拼错 type 是数据包最常见的事故）。</p>
 *
 * <p><b>解析结果会做一次一致性自检</b>：每条效果的 {@link FlavorEffect#kind()} 必须与
 * 本次查表的原语一致。这条断言防的是「解析器里把 kind 传错」与「内部枚举指向了错误的台账条目」
 * ——这两种错误都不会报编译错误，只会让类型名与归属面在无声中偏离台账。</p>
 *
 * <p><b>{@code per_level: false} 在这里统一处理</b>：读完原语后，若效果块声明了不随等级放大，
 * 就把解析结果包进 {@link FixedLevelEffect}。放在出口而不是各解析器里，是为了让 36 种原语
 * 一次全部支持、也不给以后新加的原语留作业。</p>
 */
public final class FlavorEffects {

    /** 日志记录器。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 工具类，禁止实例化。 */
    private FlavorEffects() {
    }

    /**
     * 解析一个效果块（可能产生 0~3 条效果：旧写法 {@code domain_rules} 会拆成三条）。
     *
     * @param flavorId 所属风味 ID（只用于日志定位）
     * @param json     效果块 JSON
     * @return 解析出的效果；无法识别或参数非法时返回空列表
     */
    public static List<FlavorEffect> fromJson(ResourceLocation flavorId, JsonObject json) {
        String type = json.has("type") ? json.get("type").getAsString() : "";
        FlavorText text = FlavorText.parse(json.get("text"));
        FlavorPrimitive kind = FlavorPrimitiveRegistry.byId(type);
        if (kind == null) {
            LOGGER.warn("[StarwardHearth] 风味 {} 含未知效果原语「{}」，这一条已忽略（可用原语见 FlavorPrimitiveRegistry）",
                    flavorId, type.isEmpty() ? "(缺少 type 字段)" : type);
            return List.of();
        }
        List<PrimitiveEffect> parsed = kind.parse(flavorId, json, text);
        // 内置原语解析出的内部效果直接复用；附属原语返回的公开效果包上内部适配器
        List<FlavorEffect> effects = new ArrayList<>(parsed.size());
        for (PrimitiveEffect effect : parsed) {
            if (effect == null) {
                continue;
            }
            if (effect instanceof FlavorEffect internal) {
                effects.add(internal);
            } else {
                effects.add(new ExternalFlavorEffect(effect));
            }
        }
        for (FlavorEffect effect : effects) {
            if (!matchesKind(kind, effect.kind())) {
                // 不丢弃这条效果：它的数值本身可能是对的，但类型名 / 归属面会按错误的条目走，
                // 必须点名让数据包作者去修解析器或内部枚举
                LOGGER.warn("[StarwardHearth] 风味 {} 的原语「{}」解析成了「{}」——"
                                + "类型名与归属面会按后者走，请检查 FlavorEffectParsers / 内部枚举与台账是否一致",
                        flavorId, kind.id(), effect.kind().id());
            }
        }
        return applyPerLevel(flavorId, type, json, effects);
    }

    /**
     * 把内部效果翻成公开查询视图。
     *
     * <p>外部原语返回附属解析时产出的原始对象（包在外层适配器里、可能再被
     * {@link FixedLevelEffect} 包一层），这样附属可以从 {@code DomainContext#effectsOf} 拿到
     * 自己的对象并强转取参数；内置原语保留原始对象（包括固定等级包装），调用方只做只读检查。</p>
     *
     * @param effect 内部效果
     * @return 公开视图
     */
    public static PrimitiveEffect apiView(FlavorEffect effect) {
        FlavorEffect core = effect;
        if (core instanceof FixedLevelEffect fixed) {
            core = fixed.delegate();
        }
        if (core instanceof ExternalFlavorEffect external) {
            return external.delegate();
        }
        return effect;
    }

    /**
     * 按 {@code per_level} 决定是否给解析结果包一层「固定 1 级」。
     *
     * <p>省略该字段时保持原行为（随等级放大）——旧数据包一个字节都不用改。</p>
     *
     * @param flavorId 所属风味 ID（只用于日志定位）
     * @param type     数据包里的原语名（只用于日志定位）
     * @param json     效果块 JSON
     * @param effects  已解析出的效果（可能为空）
     * @return 可能被包装过的效果列表
     */
    private static List<FlavorEffect> applyPerLevel(ResourceLocation flavorId, String type,
                                                    JsonObject json, List<FlavorEffect> effects) {
        if (effects.isEmpty()) {
            return effects;
        }
        Boolean perLevel = readPerLevel(json);
        if (perLevel == null) {
            // 写成字符串 "false" / 数字时读作 null：降级成默认值，不毁掉整条效果
            LOGGER.warn("[StarwardHearth] 风味 {} 的「{}」per_level 不是布尔值，按 true（随等级放大）处理",
                    flavorId, type);
            return effects;
        }
        if (perLevel) {
            return effects;
        }
        // 本来就不随等级变化的原语（领域规则 / 名单 / 布尔开关）写 per_level 没有意义，
        // 但包装它们也不会出错——只警告一句，免得作者以为自己在调什么
        if (effects.stream().noneMatch(FlavorEffect::scalesWithLevel)) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的「{}」写了 per_level: false，"
                    + "但这类原语本来就不随等级变化，这一项被忽略", flavorId, type);
            return effects;
        }
        // 显式指定上游元素类型：否则 toList() 推断成 List<FixedLevelEffect>，无法当 List<FlavorEffect> 返回
        return effects.stream().<FlavorEffect>map(FixedLevelEffect::new).toList();
    }

    /**
     * 读效果块里的 {@code per_level}。
     *
     * @param json 效果块 JSON
     * @return 省略时 {@code true}；写成非布尔时 {@code null}（由调用方警告后按默认处理）
     */
    @Nullable
    private static Boolean readPerLevel(JsonObject json) {
        if (!json.has("per_level")) {
            return Boolean.TRUE;
        }
        JsonElement element = json.get("per_level");
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isBoolean()) {
            return null;
        }
        return element.getAsBoolean();
    }

    /**
     * 判断解析出的效果是否属于本次查表的原语。
     *
     * <p>唯一例外是旧写法 {@code domain_rules}：一个 JSON 块会拆成最多三条独立的领域规则，
     * 那三条都来自同一次查表，属于预期行为。</p>
     *
     * @param requested 本次查表的原语
     * @param actual    效果自己声明的原语
     * @return 一致返回 {@code true}
     */
    private static boolean matchesKind(FlavorPrimitive requested, FlavorPrimitive actual) {
        if (requested == FlavorEffectKind.DOMAIN_RULES) {
            return actual == FlavorEffectKind.DOMAIN_FALL_DAMAGE
                    || actual == FlavorEffectKind.DOMAIN_SPAWN
                    || actual == FlavorEffectKind.DOMAIN_EXPLOSION;
        }
        // 外部原语跨类加载器实例比较时可能不是同一个对象，按 type 名比较更稳
        return requested.id().equals(actual.id());
    }
}
