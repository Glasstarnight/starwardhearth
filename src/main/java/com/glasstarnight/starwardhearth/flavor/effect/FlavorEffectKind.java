package com.glasstarnight.starwardhearth.flavor.effect;

import com.google.gson.JsonObject;
import com.glasstarnight.starwardhearth.api.FlavorFace;
import com.glasstarnight.starwardhearth.api.FlavorPrimitive;
import com.glasstarnight.starwardhearth.api.FlavorText;
import com.glasstarnight.starwardhearth.api.PrimitiveEffect;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 原语台账：全部风味效果原语的**唯一清单**（「三步管理方案」第 1 步）。
 *
 * <p>每种原语在这里占一行，声明三件事：</p>
 * <ol>
 *     <li><b>数据包里的 type</b>（{@link #id()}）——{@code flavors/*.json} 里写的就是它；</li>
 *     <li><b>归属面</b>（{@link #face()}）——位置面还是星核面，决定它进哪个合并容器；</li>
 *     <li><b>解析函数</b>（{@link #parser()}）——{@link FlavorEffectParsers} 里的静态方法。</li>
 * </ol>
 *
 * <p><b>为什么要有这张表</b>：以前 {@code FlavorEffects} 的 switch、容器里的 {@code instanceof}
 * 链、文档里的原语列表各写一遍；加一种原语要人记着改三处。现在清单只在这里，
 * {@code FlavorEffects} 按 type 查表，文档照着这张表写。</p>
 *
 * <p><b>加一种原语的顺序</b>：先在这里占一行 → 写解析函数 → 写 effect 类（{@code kind()} 返回
 * 这里的枚举、{@link FlavorEffect#merge} 写合并）→ 接消费点。容器只在需要**新槽位**时才改。</p>
 *
 * <p><b>类型名与归属面只有这一个来源</b>：{@link FlavorEffect#type()} 与 {@link FlavorEffect#face()}
 * 都是从 effect 的 {@code kind()}（也就是本枚举的某个常量）派生的默认方法。effect 类里不再写
 * 字符串，写错枚举名编译不过，漏写 {@code kind()} 也编译不过——加原语时这一层不会再静默偏离。</p>
 *
 * <p>枚举同时实现 {@link FlavorPrimitive}，这样内部原语与附属注册的外部原语在分发层
 * 是同一个类型；附属原语不进这个枚举（它仍是编译期封闭的），走
 * {@link com.glasstarnight.starwardhearth.api.FlavorPrimitiveRegistry}。</p>
 *
 * <p><b>旧写法</b>：{@link #DOMAIN_RULES} 保留兼容，解析时会拆成最多三条
 * {@link DomainRuleEffect}；新数据包请直接用三条独立原语。</p>
 */
public enum FlavorEffectKind implements FlavorPrimitive {

    /** 领域内落地免摔。 */
    DOMAIN_FALL_DAMAGE("domain_fall_damage", FlavorFace.DOMAIN,
            "领域内落地免摔", FlavorEffectParsers::domainRule),

    /** 领域内抑制自然刷怪。 */
    DOMAIN_SPAWN("domain_spawn", FlavorFace.DOMAIN,
            "领域内抑制刷怪", FlavorEffectParsers::domainRule),

    /** 领域内方块免疫爆炸。 */
    DOMAIN_EXPLOSION("domain_explosion", FlavorFace.DOMAIN,
            "领域内方块免疫爆炸", FlavorEffectParsers::domainRule),

    /** 旧复合写法：一个块里塞三条布尔规则。 */
    DOMAIN_RULES("domain_rules", FlavorFace.DOMAIN,
            "旧复合写法（拆成最多三条规则）", FlavorEffectParsers::legacyDomainRules),

    /** 领域半径 / 垂直半高倍率。 */
    DOMAIN_GEOMETRY("domain_geometry", FlavorFace.DOMAIN,
            "领域水平半径与垂直半高倍率", FlavorEffectParsers::domainGeometry),

    /** 领域内持续给予的药水效果。 */
    PLAYER_STATUS("player_status", FlavorFace.DOMAIN,
            "领域内玩家药水效果", FlavorEffectParsers::playerStatus),

    /** 占星仪搜索半径倍率。 */
    SEARCH("search", FlavorFace.STAR,
            "占星仪搜索半径倍率", FlavorEffectParsers::search),

    /** 传送判定：视为露天。 */
    TELEPORT("teleport", FlavorFace.STAR,
            "传送时视为露天", FlavorEffectParsers::teleport),

    /** 破坏产物：粉碎成星尘。 */
    ON_BREAK("on_break", FlavorFace.STAR,
            "破坏后粉碎成星尘", FlavorEffectParsers::onBreak),

    /** 触发点粒子。 */
    PARTICLE("particle", FlavorFace.STAR,
            "触发点放粒子", FlavorEffectParsers::particle),

    /** 触发点音效。 */
    SOUND("sound", FlavorFace.STAR,
            "触发点播音效", FlavorEffectParsers::sound),

    /** 领域内清除指定药水效果。 */
    DOMAIN_CLEAR("domain_clear", FlavorFace.DOMAIN,
            "领域内清除指定药水效果", FlavorEffectParsers::domainClear),

    /** 领域内不饿。 */
    DOMAIN_FEED("domain_feed", FlavorFace.DOMAIN,
            "领域内不饿", FlavorEffectParsers::domainFeed),

    /** 领域内不耗氧。 */
    DOMAIN_BREATH("domain_breath", FlavorFace.DOMAIN,
            "领域内不耗氧", FlavorEffectParsers::domainBreath),

    /** 领域内允许创造飞行。 */
    DOMAIN_FLIGHT("domain_flight", FlavorFace.DOMAIN,
            "领域内允许创造飞行", FlavorEffectParsers::domainFlight),

    /** 领域内不生成指定生物。 */
    DOMAIN_MOB("domain_mob", FlavorFace.DOMAIN,
            "领域内不生成指定生物", FlavorEffectParsers::domainMob),

    /** 领域内随时可睡（白天也算）。 */
    DOMAIN_SLEEP("domain_sleep", FlavorFace.DOMAIN,
            "领域内随时可睡", FlavorEffectParsers::domainRule),

    /** 领域内玩家受到的伤害倍率。 */
    DOMAIN_DAMAGE("domain_damage", FlavorFace.DOMAIN,
            "领域内玩家受伤倍率", FlavorEffectParsers::domainDamage),

    /** 领域内玩家被击退的倍率。 */
    DOMAIN_KNOCKBACK("domain_knockback", FlavorFace.DOMAIN,
            "领域内玩家击退倍率", FlavorEffectParsers::domainKnockback),

    /** 领域内玩家挖掘速度倍率。 */
    DOMAIN_MINE_SPEED("domain_mine_speed", FlavorFace.DOMAIN,
            "领域内玩家挖掘速度倍率", FlavorEffectParsers::domainMineSpeed),

    /** 领域内玩家获得经验的倍率。 */
    DOMAIN_EXP("domain_exp", FlavorFace.DOMAIN,
            "领域内玩家经验倍率", FlavorEffectParsers::domainExp),

    /** 传送费用。 */
    TELEPORT_TOLL("teleport_toll", FlavorFace.STAR,
            "传送消耗饥饿 / 经验 / 物品", FlavorEffectParsers::teleportToll),

    /** 领域内每秒回血。 */
    DOMAIN_HEAL("domain_heal", FlavorFace.DOMAIN,
            "领域内每秒回血", FlavorEffectParsers::domainPulse),

    /** 领域内每秒流血。 */
    DOMAIN_BLEED("domain_bleed", FlavorFace.DOMAIN,
            "领域内每秒流血", FlavorEffectParsers::domainPulse),

    /** 领域内每秒修复主手。 */
    DOMAIN_REPAIR("domain_repair", FlavorFace.DOMAIN,
            "领域内每秒修复主手物品", FlavorEffectParsers::domainPulse),

    /** 领域内每秒磨损护甲。 */
    DOMAIN_ARMOR_WEAR("domain_armor_wear", FlavorFace.DOMAIN,
            "领域内每秒磨损护甲", FlavorEffectParsers::domainPulse),

    /** 领域内每秒扣经验。 */
    DOMAIN_DRAIN_XP("domain_drain_xp", FlavorFace.DOMAIN,
            "领域内每秒扣经验", FlavorEffectParsers::domainPulse),

    /** 领域内每秒增加饥饿消耗度。 */
    DOMAIN_STARVE("domain_starve", FlavorFace.DOMAIN,
            "领域内每秒增加饥饿消耗度", FlavorEffectParsers::domainPulse),

    /** 单次伤害上限。 */
    DOMAIN_DAMAGE_CAP("domain_damage_cap", FlavorFace.DOMAIN,
            "单次伤害上限", FlavorEffectParsers::damageWindow),

    /** 单次伤害下限。 */
    DOMAIN_DAMAGE_FLOOR("domain_damage_floor", FlavorFace.DOMAIN,
            "单次伤害下限", FlavorEffectParsers::damageWindow),

    /** 领域内移动速度。 */
    DOMAIN_SPEED("domain_speed", FlavorFace.DOMAIN,
            "领域内移动速度倍率", FlavorEffectParsers::attribute),

    /** 领域内附赠护甲。 */
    DOMAIN_ARMOR("domain_armor", FlavorFace.DOMAIN,
            "领域内附赠护甲", FlavorEffectParsers::attribute),

    /** 领域内幸运。 */
    DOMAIN_LUCK("domain_luck", FlavorFace.DOMAIN,
            "领域内幸运加成", FlavorEffectParsers::attribute),

    /** 进入领域的代价。 */
    DOMAIN_ENTRY_TOLL("domain_entry_toll", FlavorFace.DOMAIN,
            "进入领域时消耗饥饿 / 经验 / 物品", FlavorEffectParsers::entryToll),

    /** 离开领域的代价。 */
    DOMAIN_LEAVE_PENALTY("domain_leave_penalty", FlavorFace.DOMAIN,
            "离开领域时施加惩罚", FlavorEffectParsers::leavePenalty),

    /** 占星仪搜索的经验费用。 */
    DISCOVERY_TOLL("discovery_toll", FlavorFace.STAR,
            "占星仪搜索消耗经验", FlavorEffectParsers::searchToll);

    /** 数据包里的 type。 */
    private final String id;

    /** 归属面。 */
    private final FlavorFace face;

    /** 一句话说明（日志 / 文档用）。 */
    private final String description;

    /** 解析函数。 */
    private final FlavorEffectParser parser;

    /**
     * @param id          数据包里的 type
     * @param face        归属面
     * @param description 一句话说明
     * @param parser      解析函数
     */
    FlavorEffectKind(String id, FlavorFace face, String description, FlavorEffectParser parser) {
        this.id = id;
        this.face = face;
        this.description = description;
        this.parser = parser;
    }

    /** @return 数据包里的 type */
    public String id() {
        return id;
    }

    /** @return 归属面 */
    public FlavorFace face() {
        return face;
    }

    /** @return 一句话说明 */
    public String description() {
        return description;
    }

    /**
     * 解析一个效果 JSON 块。
     *
     * @param flavorId 所属风味 ID
     * @param json     效果块 JSON
     * @param text     已解析好的展示文本
     * @return 解析出的效果；失败时为空列表
     */
    public List<PrimitiveEffect> parse(ResourceLocation flavorId, JsonObject json, FlavorText text) {
        // 内部解析器仍产出内部 FlavorEffect；对外返回公开视图契约（内部接口已继承 PrimitiveEffect）
        List<FlavorEffect> parsed = parser.parse(this, flavorId, json, text);
        List<PrimitiveEffect> effects = new ArrayList<>(parsed.size());
        effects.addAll(parsed);
        return effects;
    }

    /**
     * 按数据包里的 type 查原语。
     *
     * @param id type 字符串（大小写不敏感）
     * @return 对应原语；未知时返回 {@code null}
     */
    @Nullable
    public static FlavorEffectKind byId(@Nullable String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        for (FlavorEffectKind kind : values()) {
            if (kind.id.equalsIgnoreCase(id)) {
                return kind;
            }
        }
        return null;
    }
}
