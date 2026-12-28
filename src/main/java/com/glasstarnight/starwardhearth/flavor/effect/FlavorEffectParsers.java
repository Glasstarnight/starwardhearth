package com.glasstarnight.starwardhearth.flavor.effect;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.glasstarnight.starwardhearth.flavor.FlavorLimits;
import com.glasstarnight.starwardhearth.api.FlavorText;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * 全部原语的解析函数集合（「三步管理方案」第 2 步的落地）。
 *
 * <p>每种原语一个静态方法，签名为 {@link FlavorEffectParser}；{@link FlavorEffectKind}
 * 的每个常量挂一个方法引用。{@code FlavorEffects} 只负责“按 type 查表并转交”，不再有
 * 越来越长的 switch。</p>
 *
 * <p><b>失败是局部的</b>：任何一个块解析失败只让这一块失效（返回空列表），不打断整份
 * 风味的加载；参数写错一律 {@code warn} 并点名风味 ID 与原始字符串——静默丢会让上层只报
 * 「缺少效果」，查不到真正原因。</p>
 */
public final class FlavorEffectParsers {

    /** 日志记录器。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 工具类，禁止实例化。 */
    private FlavorEffectParsers() {
    }

    /**
     * 三条领域规则之一（{@code domain_fall_damage} / {@code domain_spawn} / {@code domain_explosion}）。
     *
     * @param kind     具体是哪条规则
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条规则；参数非法时返回空列表
     */
    public static List<FlavorEffect> domainRule(FlavorEffectKind kind, ResourceLocation flavorId,
                                                JsonObject json, FlavorText text) {
        DomainRuleEffect.Rule rule = DomainRuleEffect.Rule.byType(kind.id());
        if (rule == null) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的领域规则「{}」没有对应的规则枚举，这一条已忽略",
                    flavorId, kind.id());
            return List.of();
        }
        Boolean value = readBoolean(json, "value");
        if (value == null) {
            // value 是这三条原语的必填项：写成字符串 "false" / 缺省时读作 null，效果会静默消失
            LOGGER.warn("[StarwardHearth] 风味 {} 的「{}」缺少布尔 value（true / false），这一条已忽略",
                    flavorId, kind.id());
            return List.of();
        }
        return List.of(new DomainRuleEffect(text, rule, value));
    }

    /**
     * 旧复合写法 {@code domain_rules}：拆成最多三条独立规则。
     *
     * @param kind     固定是 {@code DOMAIN_RULES}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 拆出来的规则；一条都没有时返回空列表
     */
    public static List<FlavorEffect> legacyDomainRules(FlavorEffectKind kind, ResourceLocation flavorId,
                                                       JsonObject json, FlavorText text) {
        List<FlavorEffect> effects = new ArrayList<>(3);
        // 极性不再沿用旧的 polarity——旧块只有一个 polarity，本来就没法同时表达
        // “免摔是好事、关刷怪抑制是坏事”，这里按 value 重推
        Boolean fall = readBoolean(json, "fall_damage");
        if (fall != null) {
            effects.add(new DomainRuleEffect(text, DomainRuleEffect.Rule.FALL_DAMAGE, fall));
        }
        Boolean spawn = readBoolean(json, "spawn");
        if (spawn != null) {
            effects.add(new DomainRuleEffect(text, DomainRuleEffect.Rule.SPAWN, spawn));
        }
        Boolean explosion = readBoolean(json, "explosion");
        if (explosion != null) {
            effects.add(new DomainRuleEffect(text, DomainRuleEffect.Rule.EXPLOSION, explosion));
        }
        return effects;
    }

    /**
     * 领域几何倍率。
     *
     * @param kind     固定是 {@code DOMAIN_GEOMETRY}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条几何效果
     */
    public static List<FlavorEffect> domainGeometry(FlavorEffectKind kind, ResourceLocation flavorId,
                                                    JsonObject json, FlavorText text) {
        double radius = clamp(readDouble(json, "radius_multiplier", 1.0D), 0.1D, 10.0D);
        double vertical = clamp(readDouble(json, "vertical_multiplier", 1.0D), 0.1D, 10.0D);
        Double radiusCap = readGeometryCap(json, "radius_cap", flavorId);
        Double verticalCap = readGeometryCap(json, "vertical_cap", flavorId);
        boolean positive = readPolarity(json, radius >= 1.0D && vertical >= 1.0D);
        return List.of(new DomainGeometryEffect(text, positive, radius, vertical,
                radiusCap, verticalCap));
    }

    /**
     * 读几何倍率的自身上限（{@code radius_cap} / {@code vertical_cap}）。
     *
     * <p>只接受 &gt; 1 的值：上限写成 &lt;= 1 会把「扩域风味」变成缩域，那是笔误不是玩法，
     * 这里点名警告并当成没写。上限本身再夹到
     * {@link FlavorLimits#MAX_MULTIPLIER}——比全局上限还大就等于没设。</p>
     *
     * @param json     效果块 JSON
     * @param key      字段名
     * @param flavorId 所属风味 ID
     * @return 上限；没写或非法时为 {@code null}（= 不设上限）
     */
    @Nullable
    private static Double readGeometryCap(JsonObject json, String key, ResourceLocation flavorId) {
        if (!json.has(key)) {
            return null;
        }
        double value = readDouble(json, key, 1.0D);
        if (value <= 1.0D) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的 domain_geometry 的 {} 写成了 {}（必须大于 1），"
                    + "已忽略这个上限", flavorId, key, value);
            return null;
        }
        return Math.min(value, FlavorLimits.MAX_MULTIPLIER);
    }

    /**
     * 领域内玩家状态（药水效果）。
     *
     * @param kind     固定是 {@code PLAYER_STATUS}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条玩家状态；效果 ID 非法时返回空列表
     */
    public static List<FlavorEffect> playerStatus(FlavorEffectKind kind, ResourceLocation flavorId,
                                                  JsonObject json, FlavorText text) {
        String effectId = json.has("effect") ? json.get("effect").getAsString() : "";
        ResourceLocation id = ResourceLocation.tryParse(effectId);
        if (id == null || !ForgeRegistries.MOB_EFFECTS.containsKey(id)) {
            // 效果 ID 拼错 / 引用了已卸载模组的效果：静默丢会让整条效果莫名消失，必须点名
            LOGGER.warn("[StarwardHearth] 风味 {} 的 player_status 引用了不存在或非法的药水效果「{}」，这一条已忽略",
                    flavorId, effectId);
            return List.of();
        }
        int amplifierBase = clamp(readInt(json, "amplifier_base", 0), 0, 9);
        int amplifier = clamp(readInt(json, "amplifier_per_level", 0), 0, 9);
        // 时长下限取两个刷新间隔：恰好等于刷新间隔会卡在「过期 / 重刷」边界上闪一 tick
        int duration = clamp(readInt(json, "duration_ticks", FlavorLimits.MIN_STATUS_DURATION_TICKS),
                FlavorLimits.MIN_STATUS_DURATION_TICKS, 600);
        return List.of(new PlayerStatusEffect(text, readPolarity(json, true), id, amplifierBase, amplifier, duration));
    }

    /**
     * 占星仪搜索半径倍率。
     *
     * @param kind     固定是 {@code SEARCH}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条搜索效果
     */
    public static List<FlavorEffect> search(FlavorEffectKind kind, ResourceLocation flavorId,
                                            JsonObject json, FlavorText text) {
        double multiplier = clamp(readDouble(json, "radius_multiplier", 1.0D), 0.1D, 10.0D);
        return List.of(new SearchEffect(text, readPolarity(json, multiplier >= 1.0D), multiplier));
    }

    /**
     * 传送修正（视为露天）。
     *
     * @param kind     固定是 {@code TELEPORT}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条传送效果
     */
    public static List<FlavorEffect> teleport(FlavorEffectKind kind, ResourceLocation flavorId,
                                              JsonObject json, FlavorText text) {
        return List.of(new TeleportEffect(text, readPolarity(json, true),
                readBoolean(json, "treat_as_outdoors") == Boolean.TRUE));
    }

    /**
     * 破坏产物（粉碎成星尘）。
     *
     * @param kind     固定是 {@code ON_BREAK}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条破坏效果
     */
    public static List<FlavorEffect> onBreak(FlavorEffectKind kind, ResourceLocation flavorId,
                                             JsonObject json, FlavorText text) {
        boolean shatter = readBoolean(json, "shatter") == Boolean.TRUE;
        int dust = clamp(readInt(json, "dust", 3), 0, 64);
        return List.of(new OnBreakEffect(text, readPolarity(json, !shatter), shatter, dust));
    }

    /**
     * 触发点粒子。
     *
     * @param kind     固定是 {@code PARTICLE}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条粒子效果；粒子 ID 非法时返回空列表
     */
    public static List<FlavorEffect> particle(FlavorEffectKind kind, ResourceLocation flavorId,
                                              JsonObject json, FlavorText text) {
        String rawParticle = json.has("particle") ? json.get("particle").getAsString() : "";
        ResourceLocation particleId = ResourceLocation.tryParse(rawParticle);
        if (particleId == null || !ForgeRegistries.PARTICLE_TYPES.containsKey(particleId)) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的 particle 引用了不存在或非法的粒子「{}」，这一条已忽略",
                    flavorId, rawParticle);
            return List.of();
        }
        int count = clamp(readInt(json, "count", 8), 1, 64);
        double radius = clamp(readDouble(json, "radius", 1.5D), 0.1D, 8.0D);
        double height = clamp(readDouble(json, "height", 1.0D), 0.0D, 8.0D);
        double speed = clamp(readDouble(json, "speed", 0.01D), 0.0D, 1.0D);
        return List.of(new ParticleEffect(text, readPolarity(json, true), particleId,
                count, radius, height, speed, readTrigger(flavorId, json)));
    }

    /**
     * 触发点音效。
     *
     * @param kind     固定是 {@code SOUND}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条音效效果；音效 ID 非法时返回空列表
     */
    public static List<FlavorEffect> sound(FlavorEffectKind kind, ResourceLocation flavorId,
                                           JsonObject json, FlavorText text) {
        String rawSound = json.has("sound") ? json.get("sound").getAsString() : "";
        ResourceLocation soundId = ResourceLocation.tryParse(rawSound);
        if (soundId == null || !ForgeRegistries.SOUND_EVENTS.containsKey(soundId)) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的 sound 引用了不存在或非法的音效「{}」，这一条已忽略",
                    flavorId, rawSound);
            return List.of();
        }
        float volume = (float) clamp(readDouble(json, "volume", 1.0D), 0.0D, 4.0D);
        float pitch = (float) clamp(readDouble(json, "pitch", 1.0D), 0.5D, 2.0D);
        return List.of(new SoundEffect(text, readPolarity(json, true), soundId,
                volume, pitch, readTrigger(flavorId, json)));
    }

    /**
     * 领域内清除指定药水效果。
     *
     * @param kind     固定是 {@code DOMAIN_CLEAR}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条清除效果；没有一个合法效果 ID 时返回空列表
     */
    public static List<FlavorEffect> domainClear(FlavorEffectKind kind, ResourceLocation flavorId,
                                                 JsonObject json, FlavorText text) {
        List<ResourceLocation> clear = new ArrayList<>();
        if (json.has("clear") && json.get("clear").isJsonArray()) {
            for (JsonElement element : json.getAsJsonArray("clear")) {
                if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
                    continue;
                }
                String raw = element.getAsString();
                ResourceLocation id = ResourceLocation.tryParse(raw);
                if (id == null || !ForgeRegistries.MOB_EFFECTS.containsKey(id)) {
                    LOGGER.warn("[StarwardHearth] 风味 {} 的 domain_clear 引用了不存在或非法的药水效果「{}」，已跳过",
                            flavorId, raw);
                    continue;
                }
                if (!clear.contains(id)) {
                    clear.add(id);
                }
            }
        }
        if (clear.isEmpty()) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的 domain_clear 没有可清除的有效效果，这一条已忽略", flavorId);
            return List.of();
        }
        return List.of(new DomainClearEffect(text, readPolarity(json, true), clear));
    }

    /**
     * 领域内不饿。
     *
     * @param kind     固定是 {@code DOMAIN_FEED}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条效果；旧写法 {@code value:false} 时返回空列表
     */
    public static List<FlavorEffect> domainFeed(FlavorEffectKind kind, ResourceLocation flavorId,
                                                JsonObject json, FlavorText text) {
        // 兼容旧的布尔开关写法：显式关掉就整条不生效
        if (readBoolean(json, "value") == Boolean.FALSE) {
            return List.of();
        }
        int food = clamp(readInt(json, "food", 20), 0, 20);
        float saturation = (float) clamp(readDouble(json, "saturation", 20.0D), 0.0D, 20.0D);
        return List.of(new DomainFeedEffect(text, readPolarity(json, true), food, saturation));
    }

    /**
     * 领域内不耗氧。
     *
     * @param kind     固定是 {@code DOMAIN_BREATH}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条效果；旧写法 {@code value:false} 时返回空列表
     */
    public static List<FlavorEffect> domainBreath(FlavorEffectKind kind, ResourceLocation flavorId,
                                                  JsonObject json, FlavorText text) {
        if (readBoolean(json, "value") == Boolean.FALSE) {
            return List.of();
        }
        int air = clamp(readInt(json, "air", 300), 0, 3000);
        return List.of(new DomainBreathEffect(text, readPolarity(json, true), air));
    }

    /**
     * 领域内允许创造飞行。
     *
     * @param kind     固定是 {@code DOMAIN_FLIGHT}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条效果
     */
    public static List<FlavorEffect> domainFlight(FlavorEffectKind kind, ResourceLocation flavorId,
                                                  JsonObject json, FlavorText text) {
        boolean value = readBoolean(json, "value") != Boolean.FALSE;
        return List.of(new DomainFlightEffect(text, readPolarity(json, true), value));
    }

    /**
     * 领域内不生成指定生物。
     *
     * @param kind     固定是 {@code DOMAIN_MOB}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条效果；实体与类别都为空时返回空列表
     */
    public static List<FlavorEffect> domainMob(FlavorEffectKind kind, ResourceLocation flavorId,
                                               JsonObject json, FlavorText text) {
        List<ResourceLocation> mobs = new ArrayList<>();
        List<String> categories = new ArrayList<>();
        if (json.has("mobs") && json.get("mobs").isJsonArray()) {
            for (JsonElement element : json.getAsJsonArray("mobs")) {
                if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
                    continue;
                }
                String raw = element.getAsString();
                ResourceLocation id = ResourceLocation.tryParse(raw);
                if (id == null || !ForgeRegistries.ENTITY_TYPES.containsKey(id)) {
                    LOGGER.warn("[StarwardHearth] 风味 {} 的 domain_mob 引用了不存在或非法的实体「{}」，已跳过",
                            flavorId, raw);
                    continue;
                }
                if (!mobs.contains(id)) {
                    mobs.add(id);
                }
            }
        }
        if (json.has("categories") && json.get("categories").isJsonArray()) {
            for (JsonElement element : json.getAsJsonArray("categories")) {
                if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
                    continue;
                }
                String raw = element.getAsString();
                String normalized = normalizeCategory(raw);
                if (normalized == null) {
                    LOGGER.warn("[StarwardHearth] 风味 {} 的 domain_mob 引用了未知生物类别「{}」，已跳过",
                            flavorId, raw);
                    continue;
                }
                if (!categories.contains(normalized)) {
                    categories.add(normalized);
                }
            }
        }
        if (mobs.isEmpty() && categories.isEmpty()) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的 domain_mob 没有可拦截的生物或类别，这一条已忽略", flavorId);
            return List.of();
        }
        // only = 反向用法：领域内「只允许」生成点名的生物（白名单）
        boolean only = readBoolean(json, "only") == Boolean.TRUE;
        // 黑名单默认正面（拦刷怪是好事），白名单默认负面（只允许某些 = 限制）
        return List.of(new DomainMobEffect(text, readPolarity(json, !only), mobs, categories, only));
    }

    /**
     * 领域内玩家受伤倍率（最终扣血）。
     *
     * <p>倍率方向与「大小」相反：{@code <= 1} 是减伤（正面）、{@code > 1} 是挨打更疼（负面），
     * 所以缺省极性不能像几何 / 搜索那样按 {@code >= 1} 推。</p>
     *
     * @param kind     固定是 {@code DOMAIN_DAMAGE}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条受伤倍率
     */
    public static List<FlavorEffect> domainDamage(FlavorEffectKind kind, ResourceLocation flavorId,
                                                  JsonObject json, FlavorText text) {
        double multiplier = clamp(readDouble(json, "multiplier", 1.0D),
                FlavorLimits.MIN_RATE_MULTIPLIER, FlavorLimits.MAX_RATE_MULTIPLIER);
        return List.of(new DomainDamageEffect(text, readPolarity(json, multiplier <= 1.0D), multiplier));
    }

    /**
     * 领域内玩家被击退倍率。
     *
     * <p>与受伤一致：{@code <= 1} 是抗击退（正面）、{@code > 1} 是被打飞更远（负面）。</p>
     *
     * @param kind     固定是 {@code DOMAIN_KNOCKBACK}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条击退倍率
     */
    public static List<FlavorEffect> domainKnockback(FlavorEffectKind kind, ResourceLocation flavorId,
                                                     JsonObject json, FlavorText text) {
        double multiplier = clamp(readDouble(json, "multiplier", 1.0D),
                FlavorLimits.MIN_RATE_MULTIPLIER, FlavorLimits.MAX_RATE_MULTIPLIER);
        return List.of(new DomainKnockbackEffect(text, readPolarity(json, multiplier <= 1.0D), multiplier));
    }

    /**
     * 领域内玩家挖掘速度倍率。
     *
     * <p>方向与受伤相反：{@code >= 1} 是挖得快（正面）、{@code < 1} 是变慢（负面）。</p>
     *
     * @param kind     固定是 {@code DOMAIN_MINE_SPEED}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条挖掘倍率
     */
    public static List<FlavorEffect> domainMineSpeed(FlavorEffectKind kind, ResourceLocation flavorId,
                                                     JsonObject json, FlavorText text) {
        double multiplier = clamp(readDouble(json, "multiplier", 1.0D),
                FlavorLimits.MIN_RATE_MULTIPLIER, FlavorLimits.MAX_RATE_MULTIPLIER);
        return List.of(new DomainMineSpeedEffect(text, readPolarity(json, multiplier >= 1.0D), multiplier));
    }

    /**
     * 领域内玩家获得经验倍率。
     *
     * <p>方向同挖掘：{@code >= 1} 是经验更多（正面）、{@code < 1} 是变少（负面）。</p>
     *
     * @param kind     固定是 {@code DOMAIN_EXP}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条经验倍率
     */
    public static List<FlavorEffect> domainExp(FlavorEffectKind kind, ResourceLocation flavorId,
                                               JsonObject json, FlavorText text) {
        double multiplier = clamp(readDouble(json, "multiplier", 1.0D),
                FlavorLimits.MIN_RATE_MULTIPLIER, FlavorLimits.MAX_RATE_MULTIPLIER);
        return List.of(new DomainExpEffect(text, readPolarity(json, multiplier >= 1.0D), multiplier));
    }

    /**
     * 传送费用。
     *
     * @param kind     固定是 {@code TELEPORT_TOLL}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条效果；三项费用都没有时返回空列表
     */
    public static List<FlavorEffect> teleportToll(FlavorEffectKind kind, ResourceLocation flavorId,
                                                  JsonObject json, FlavorText text) {
        int hunger = clamp(readInt(json, "hunger", 0), 0, 20);
        int experience = clamp(readInt(json, "experience", 0), 0, 100);
        ResourceLocation item = null;
        int count = 0;
        if (json.has("item")) {
            String raw = json.get("item").getAsString();
            item = ResourceLocation.tryParse(raw);
            if (item == null || !ForgeRegistries.ITEMS.containsKey(item)) {
                LOGGER.warn("[StarwardHearth] 风味 {} 的 teleport_toll 引用了不存在或非法的物品「{}」，已忽略该物品",
                        flavorId, raw);
                item = null;
            } else {
                count = clamp(readInt(json, "count", 1), 1, 64);
            }
        }
        if (hunger <= 0 && experience <= 0 && item == null && !json.has("effect")) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的 teleport_toll 没有任何费用，这一条已忽略", flavorId);
            return List.of();
        }
        // 效果代价：与数值费用各自独立，不参与「付不起」的判定
        ResourceLocation effect = readEffectOrNull(json, "effect", flavorId, "teleport_toll");
        int effectTicks = effect == null ? 0 : FlavorLimits.clampOneShotTicks(
                readInt(json, "duration_ticks", FlavorLimits.MIN_ONE_SHOT_EFFECT_TICKS));
        // 收费默认负面：正面要显式写 polarity
        return List.of(new TeleportTollEffect(text, readPolarity(json, false),
                hunger, experience, item, count, effect, effectTicks));
    }

    /**
     * 每秒节拍之一（{@code domain_heal} / {@code domain_bleed} / {@code domain_repair} /
     * {@code domain_armor_wear} / {@code domain_drain_xp} / {@code domain_starve}）。
     *
     * <p>统一用 {@code amount} 作为参数名：单位随 type 变（点数 / 饥饿消耗度），
     * 数据包作者只需要记一个字段。{@code amount} 缺省时取各项的保守值。</p>
     *
     * @param kind     具体是哪种节拍
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条节拍；参数非法时返回空列表
     */
    public static List<FlavorEffect> domainPulse(FlavorEffectKind kind, ResourceLocation flavorId,
                                                 JsonObject json, FlavorText text) {
        DomainPulseEffect.Kind pulseKind = switch (kind) {
            case DOMAIN_HEAL -> DomainPulseEffect.Kind.HEAL;
            case DOMAIN_BLEED -> DomainPulseEffect.Kind.BLEED;
            case DOMAIN_REPAIR -> DomainPulseEffect.Kind.REPAIR;
            case DOMAIN_ARMOR_WEAR -> DomainPulseEffect.Kind.ARMOR_WEAR;
            case DOMAIN_DRAIN_XP -> DomainPulseEffect.Kind.DRAIN_XP;
            case DOMAIN_STARVE -> DomainPulseEffect.Kind.STARVE;
            default -> null;
        };
        if (pulseKind == null) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的「{}」没有对应的节拍类型，这一条已忽略",
                    flavorId, kind.id());
            return List.of();
        }
        double defaultValue = pulseKind == DomainPulseEffect.Kind.STARVE ? 2.0D : 1.0D;
        // 不设玩法上限：消费点会按实际尺度夹（生命 / 耐久 / 经验）
        double amount = Math.max(0.0D, readDouble(json, "amount", defaultValue));
        if (amount <= 0.0D) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的「{}」amount 为 0，这一条已忽略", flavorId, kind.id());
            return List.of();
        }
        // 回血 / 修复默认正面，其余默认负面（流血 / 磨损 / 扣经验 / 饥饿消耗度都是代价）
        boolean defaultPositive = pulseKind == DomainPulseEffect.Kind.HEAL
                || pulseKind == DomainPulseEffect.Kind.REPAIR;
        // 目标 / 致死 / 伤害类型只对回血与流血有意义；其它节拍读到了也不会被消费
        boolean livingTarget = false;
        if (json.has("target")) {
            String raw = json.get("target").getAsString();
            livingTarget = "living".equalsIgnoreCase(raw) || "all".equalsIgnoreCase(raw);
            if (!livingTarget && !"player".equalsIgnoreCase(raw)) {
                LOGGER.warn("[StarwardHearth] 风味 {} 的「{}」target「{}」无法识别，已按 player 处理",
                        flavorId, kind.id(), raw);
            }
        }
        boolean lethal = readBoolean(json, "lethal") == Boolean.TRUE;
        ResourceLocation damageType = null;
        if (json.has("damage_type")) {
            String raw = json.get("damage_type").getAsString();
            damageType = ResourceLocation.tryParse(raw);
            if (damageType == null) {
                LOGGER.warn("[StarwardHearth] 风味 {} 的「{}」damage_type「{}」非法，已按默认魔法伤害处理",
                        flavorId, kind.id(), raw);
            }
        }
        return List.of(new DomainPulseEffect(text, readPolarity(json, defaultPositive),
                pulseKind, amount, livingTarget, lethal, damageType,
                readSlotScopes(json, flavorId, kind.id())));
    }

    /**
     * 读一个可选的药水效果（费用类原语的 {@code effect} 字段）。
     *
     * <p>没写返回 {@code null}（= 没有效果代价）；写了但解析不出 / 未注册时也返回
     * {@code null} 并点名——不能把「写错了」静默当成「没写」，否则数据包作者会以为
     * 效果生效了。</p>
     *
     * @param json     效果块 JSON
     * @param key      字段名
     * @param flavorId 所属风味 ID
     * @param typeName 原语名（日志用）
     * @return 药水效果 ID；没写或非法时为 {@code null}
     */
    @Nullable
    private static ResourceLocation readEffectOrNull(JsonObject json, String key,
                                                     ResourceLocation flavorId, String typeName) {
        if (!json.has(key)) {
            return null;
        }
        String raw = json.get(key).getAsString();
        ResourceLocation id = ResourceLocation.tryParse(raw);
        if (id == null || !ForgeRegistries.MOB_EFFECTS.containsKey(id)) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的 {} 引用了不存在或非法的药水效果「{}」，已忽略该效果",
                    flavorId, typeName, raw);
            return null;
        }
        return id;
    }

    /**
     * 读「作用在哪些物品上」（{@code domain_repair} / {@code domain_armor_wear} 的 {@code slots}）。
     *
     * <p>不写或写空 = 空集合，由消费端的命名工厂兜成各自默认值（修复→主手、磨损→护甲），
     * 所以旧数据包行为不变。写错的项逐个点名并跳过；一个都认不出来时也退回空集合
     * （= 默认槽位），而不是让整条效果消失。</p>
     *
     * @param json     效果块 JSON
     * @param flavorId 所属风味 ID
     * @param typeName 原语名（日志用）
     * @return 作用域；没写 / 全非法时为空集合
     */
    private static Set<ItemSlotScope> readSlotScopes(JsonObject json, ResourceLocation flavorId,
                                                     String typeName) {
        if (!json.has("slots")) {
            return Set.of();
        }
        JsonElement raw = json.get("slots");
        if (!raw.isJsonArray()) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的「{}」slots 必须是数组，已按默认槽位处理",
                    flavorId, typeName);
            return Set.of();
        }
        Set<ItemSlotScope> scopes = EnumSet.noneOf(ItemSlotScope.class);
        for (JsonElement element : raw.getAsJsonArray()) {
            if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
                LOGGER.warn("[StarwardHearth] 风味 {} 的「{}」slots 里有非字符串项，已跳过",
                        flavorId, typeName);
                continue;
            }
            String id = element.getAsString();
            ItemSlotScope scope = ItemSlotScope.byId(id);
            if (scope == null) {
                LOGGER.warn("[StarwardHearth] 风味 {} 的「{}」slots 无法识别「{}」，已跳过"
                        + "（可用：mainhand / offhand / armor / inventory）", flavorId, typeName, id);
                continue;
            }
            scopes.add(scope);
        }
        return scopes;
    }

    /**
     * 单次伤害的窗口（{@code domain_damage_cap} / {@code domain_damage_floor}）。
     *
     * @param kind     上限还是下限
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条窗口；参数非法时返回空列表
     */
    public static List<FlavorEffect> damageWindow(FlavorEffectKind kind, ResourceLocation flavorId,
                                                  JsonObject json, FlavorText text) {
        boolean cap = kind == FlavorEffectKind.DOMAIN_DAMAGE_CAP;
        // 不设玩法上限：万血整合包里“单次最多掉 1000 点”是合理的
        int amount = Math.max(0, readInt(json, "amount", 1));
        if (amount <= 0) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的「{}」amount 为 0，这一条已忽略", flavorId, kind.id());
            return List.of();
        }
        return List.of(new DomainDamageWindowEffect(text, readPolarity(json, cap),
                cap ? DomainDamageWindowEffect.Kind.CAP : DomainDamageWindowEffect.Kind.FLOOR, amount));
    }

    /**
     * 玩家属性加成（{@code domain_speed} / {@code domain_armor} / {@code domain_luck}）。
     *
     * @param kind     哪一项属性
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条属性；参数无效时返回空列表
     */
    public static List<FlavorEffect> attribute(FlavorEffectKind kind, ResourceLocation flavorId,
                                               JsonObject json, FlavorText text) {
        DomainAttributeEffect.Kind attrKind;
        double amount;
        if (kind == FlavorEffectKind.DOMAIN_SPEED) {
            attrKind = DomainAttributeEffect.Kind.SPEED;
            amount = clamp(readDouble(json, "multiplier", 1.0D), 0.1D, 10.0D);
        } else if (kind == FlavorEffectKind.DOMAIN_ARMOR) {
            attrKind = DomainAttributeEffect.Kind.ARMOR;
            // 护甲 / 幸运不设玩法上限：整合包改过护甲公式时尺度由它自己决定
            amount = readInt(json, "amount", 2);
        } else {
            attrKind = DomainAttributeEffect.Kind.LUCK;
            amount = readInt(json, "amount", 1);
        }
        boolean neutral = attrKind == DomainAttributeEffect.Kind.SPEED ? amount == 1.0D : amount == 0.0D;
        if (neutral) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的「{}」是中性值（{}），这一条已忽略",
                    flavorId, kind.id(), amount);
            return List.of();
        }
        boolean defaultPositive = attrKind == DomainAttributeEffect.Kind.SPEED
                ? amount >= 1.0D : amount > 0.0D;
        return List.of(new DomainAttributeEffect(text, readPolarity(json, defaultPositive), attrKind, amount));
    }

    /**
     * 进入领域的代价（{@code domain_entry_toll}）。
     *
     * @param kind     固定是 {@code DOMAIN_ENTRY_TOLL}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条代价；三项费用都为 0 时返回空列表
     */
    public static List<FlavorEffect> entryToll(FlavorEffectKind kind, ResourceLocation flavorId,
                                               JsonObject json, FlavorText text) {
        int hunger = clamp(readInt(json, "hunger", 0), 0, 20);
        // 经验等级不设玩法上限（整合包的经验尺度不同）：只保底非负，
        // 实际扣多少由 DomainEdgeService 按玩家现有等级夹
        int experience = Math.max(0, readInt(json, "experience", 0));
        ResourceLocation item = null;
        int count = 0;
        if (json.has("item")) {
            String raw = json.get("item").getAsString();
            item = ResourceLocation.tryParse(raw);
            if (item == null || !ForgeRegistries.ITEMS.containsKey(item)) {
                LOGGER.warn("[StarwardHearth] 风味 {} 的 domain_entry_toll 引用了不存在或非法的物品「{}」，已忽略该物品",
                        flavorId, raw);
                item = null;
            } else {
                count = clamp(readInt(json, "count", 1), 1, 64);
            }
        }
        if (hunger <= 0 && experience <= 0 && item == null && !json.has("effect")) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的 domain_entry_toll 没有任何费用，这一条已忽略", flavorId);
            return List.of();
        }
        // 效果代价：不参与「付不起」的判定，付不起时照样给（它表达的是「入场的代价」）
        ResourceLocation effect = readEffectOrNull(json, "effect", flavorId, "domain_entry_toll");
        int effectTicks = effect == null ? 0 : FlavorLimits.clampOneShotTicks(
                readInt(json, "duration_ticks", FlavorLimits.MIN_ONE_SHOT_EFFECT_TICKS));
        return List.of(new EntryTollEffect(text, readPolarity(json, false),
                hunger, experience, item, count, effect, effectTicks));
    }

    /**
     * 离开领域的代价（{@code domain_leave_penalty}）。
     *
     * @param kind     固定是 {@code DOMAIN_LEAVE_PENALTY}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条代价；效果与经验都没有时返回空列表
     */
    public static List<FlavorEffect> leavePenalty(FlavorEffectKind kind, ResourceLocation flavorId,
                                                  JsonObject json, FlavorText text) {
        ResourceLocation effect = null;
        if (json.has("effect")) {
            String raw = json.get("effect").getAsString();
            ResourceLocation id = ResourceLocation.tryParse(raw);
            if (id == null || !ForgeRegistries.MOB_EFFECTS.containsKey(id)) {
                LOGGER.warn("[StarwardHearth] 风味 {} 的 domain_leave_penalty 引用了不存在或非法的药水效果「{}」，已忽略该效果",
                        flavorId, raw);
            } else {
                effect = id;
            }
        }
        // 时长上下限与 DomainGate 共用 FlavorLimits 的两个常量（1 秒 ~ 1 小时）。
        // 曾经这里写死 20~600，把构造器放宽到的 72000 整整截掉两个数量级
        int duration = clamp(readInt(json, "duration_ticks", 200),
                FlavorLimits.MIN_LEAVE_EFFECT_TICKS, FlavorLimits.MAX_LEAVE_EFFECT_TICKS);
        // 经验等级不设玩法上限：只保底非负，扣多少由 DomainEdgeService 按玩家现有等级夹
        int experience = Math.max(0, readInt(json, "experience", 0));
        if (effect == null && experience <= 0) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的 domain_leave_penalty 没有任何代价，这一条已忽略", flavorId);
            return List.of();
        }
        return List.of(new LeavePenaltyEffect(text, readPolarity(json, false), effect, duration, experience));
    }

    /**
     * 占星仪搜索的经验费用（{@code discovery_toll}）。
     *
     * @param kind     固定是 {@code DISCOVERY_TOLL}
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     展示文本
     * @return 单条费用；经验为 0 时返回空列表
     */
    public static List<FlavorEffect> searchToll(FlavorEffectKind kind, ResourceLocation flavorId,
                                                JsonObject json, FlavorText text) {
        int experience = clamp(readInt(json, "experience", 1), 0, 100);
        if (experience <= 0) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的 discovery_toll 经验为 0，这一条已忽略", flavorId);
            return List.of();
        }
        return List.of(new SearchTollEffect(text, readPolarity(json, false), experience));
    }

    /**
     * 把生物类别名规范成 {@link MobCategory#getName()} 的写法。
     *
     * @param raw 数据包里的类别名
     * @return 规范名；无法识别时返回 {@code null}
     */
    private static String normalizeCategory(String raw) {
        for (MobCategory category : MobCategory.values()) {
            if (category.getName().equalsIgnoreCase(raw)) {
                return category.getName();
            }
        }
        return null;
    }

    /**
     * 读触发点：缺省或无法识别时回退 {@link PresentationTrigger#ACTIVATE}。
     *
     * @param flavorId 所属风味 ID（日志定位）
     * @param json     效果块 JSON
     * @return 触发点
     */
    private static PresentationTrigger readTrigger(ResourceLocation flavorId, JsonObject json) {
        String raw = json.has("trigger") ? json.get("trigger").getAsString() : "activate";
        PresentationTrigger trigger = PresentationTrigger.byId(raw);
        if (trigger == null) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的 trigger「{}」无法识别，已按 activate 处理", flavorId, raw);
            return PresentationTrigger.ACTIVATE;
        }
        return trigger;
    }

    /**
     * 读极性：缺省用给定默认值。
     *
     * @param json        效果块 JSON
     * @param defaultTrue 缺省是否为正面
     * @return 正面返回 {@code true}
     */
    private static boolean readPolarity(JsonObject json, boolean defaultTrue) {
        if (!json.has("polarity")) {
            return defaultTrue;
        }
        JsonElement element = json.get("polarity");
        // polarity 写成对象 / 数组时 getAsString() 会抛异常，整份风味会因这一条失效；
        // 这里降级成“按缺省处理”并点名，别让一个装饰性字段毁掉整份数据包
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            LOGGER.warn("[StarwardHearth] polarity 不是字符串（{}），已按缺省处理", element);
            return defaultTrue;
        }
        String value = element.getAsString();
        if ("negative".equalsIgnoreCase(value) || "neg".equalsIgnoreCase(value)) {
            return false;
        }
        if ("positive".equalsIgnoreCase(value) || "pos".equalsIgnoreCase(value)) {
            return true;
        }
        return defaultTrue;
    }

    /**
     * 读可空布尔：缺省返回 {@code null}（表示“不干预”）。
     *
     * @param json 效果块 JSON
     * @param key  字段名
     * @return 布尔值或 {@code null}
     */
    private static Boolean readBoolean(JsonObject json, String key) {
        if (!json.has(key)) {
            return null;
        }
        if (json.get(key) instanceof JsonPrimitive primitive && primitive.isBoolean()) {
            return primitive.getAsBoolean();
        }
        return null;
    }

    /**
     * 读双精度数值，缺失或类型不对时用默认值。
     *
     * @param json         效果块 JSON
     * @param key          字段名
     * @param defaultValue 默认值
     * @return 读到的数值
     */
    private static double readDouble(JsonObject json, String key, double defaultValue) {
        if (!json.has(key)) {
            return defaultValue;
        }
        try {
            return json.get(key).getAsDouble();
        } catch (RuntimeException ignored) {
            return defaultValue;
        }
    }

    /**
     * 读整数，缺失或类型不对时用默认值。
     *
     * @param json         效果块 JSON
     * @param key          字段名
     * @param defaultValue 默认值
     * @return 读到的整数
     */
    private static int readInt(JsonObject json, String key, int defaultValue) {
        if (!json.has(key)) {
            return defaultValue;
        }
        try {
            return json.get(key).getAsInt();
        } catch (RuntimeException ignored) {
            return defaultValue;
        }
    }

    /**
     * 把数值夹到合法区间。
     *
     * @param value 原值
     * @param min   下限
     * @param max   上限
     * @return 夹取后的值
     */
    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    /**
     * 把整数夹到合法区间。
     *
     * @param value 原值
     * @param min   下限
     * @param max   上限
     * @return 夹取后的值
     */
    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
