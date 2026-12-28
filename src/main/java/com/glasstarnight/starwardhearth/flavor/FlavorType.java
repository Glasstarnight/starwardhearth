package com.glasstarnight.starwardhearth.flavor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.glasstarnight.starwardhearth.api.FlavorText;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorEffect;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorEffects;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 一种风味的完整定义（数据包 {@code flavors/*.json} 的解析结果）。
 *
 * <p><b>材料是“条件”而不是“专属物品”</b>：JSON 里写 {@code ingredient}（物品 ID、物品标签，
 * 或它们的数组），任何满足条件的物品都能当风味物质用——包括原版物品。这样一个数据包就能
 * 给紫水晶碎片、萤石粉之类的东西赋予风味语义，不需要为每种风味注册新物品。</p>
 *
 * <p><b>一个物品可以同时命中多种风味</b>（作者确认）：附加时把手上的物品与全部风味逐个比对，
 * 命中的全部生效。因此 {@link #matches(ItemStack)} 是“这一个风味是否接受这个物品”，
 * 反向查询由 {@link FlavorRegistry#matching(ItemStack)} 负责。</p>
 *
 * @param id          风味 ID（数据包文件路径）
 * @param name        风味的展示名（按语言分开）
 * @param icon        悬停框里代表这种风味的物品图标
 * @param ingredients 材料条件（任一满足即可）
 * @param maxLevel    单种风味的等级上限（至少 1）
 * @param color       领域边界提示的颜色（0xRRGGBB）；{@code -1} = 用默认暖金
 * @param effects     效果原语列表（至少一项）
 */
public record FlavorType(ResourceLocation id, FlavorText name, ResourceLocation icon,
                         List<FlavorIngredient> ingredients, int maxLevel, int color,
                         List<FlavorEffect> effects) {

    /**
     * 日志记录器。
     *
     * <p>解析失败时要**逐项说明原因**（缺材料 / 图标推导不出 / 效果全部无法解析），
     * 而不是让上层统一报「缺少材料 / 效果 / 图标」——后者在数据包作者眼里等于没报。</p>
     */
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * 规范化构造：列表复制成不可变，等级与上限夹到合法范围。
     *
     * @param id          风味 ID
     * @param name        展示名
     * @param icon        图标物品 ID
     * @param ingredients 材料条件
     * @param maxLevel    等级上限
     * @param color       边界提示颜色（0xRRGGBB，-1 = 默认色）
     * @param effects     效果列表
     */
    public FlavorType {
        ingredients = List.copyOf(ingredients);
        effects = List.copyOf(effects);
        maxLevel = Math.max(1, Math.min(FlavorLimits.MAX_LEVEL, maxLevel));
        color = color < 0 ? -1 : (color & 0xFFFFFF);
    }

    /**
     * 判断这个风味是否接受指定物品作为材料。
     *
     * @param stack 玩家手上的物品
     * @return 任一材料条件命中返回 {@code true}
     */
    public boolean matches(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        for (FlavorIngredient ingredient : ingredients) {
            if (ingredient.matches(stack)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 从 JSON 解析一种风味。
     *
     * <p>名字缺省用文件路径；图标缺省用第一个“具体物品”材料；材料与效果都必需的，
     * 缺任何一项都返回 {@code null}（由加载器记一条警告）。</p>
     *
     * @param id   风味 ID
     * @param json 文件内容
     * @return 解析结果；结构不合法时返回 {@code null}
     */
    @Nullable
    public static FlavorType fromJson(ResourceLocation id, JsonObject json) {
        // 数据包「删掉」一种风味的方式：放一份**同名**文件，内容只写 { "disabled": true }。
        // 资源栈只能覆盖、不能移除，所以「删除」只能靠覆盖成禁用；这里静默跳过并留一条 debug，
        // 因为它是有意为之，按「解析失败」处理会让整合包作者以为自己的数据包写坏了
        JsonElement disabledElement = json.get("disabled");
        if (disabledElement != null && disabledElement.isJsonPrimitive()
                && disabledElement.getAsJsonPrimitive().isBoolean()
                && disabledElement.getAsBoolean()) {
            LOGGER.debug("[StarwardHearth] 风味 {} 被数据包标记为 disabled，已跳过", id);
            return null;
        }
        FlavorText name = json.has("name")
                ? FlavorText.parse(json.get("name"))
                : new FlavorText(java.util.Map.of("zh_cn", id.getPath(), "en_us", id.getPath()));

        List<FlavorIngredient> ingredients = new ArrayList<>();
        JsonElement ingredientElement = json.has("ingredient") ? json.get("ingredient")
                : json.get("ingredients");
        if (ingredientElement != null) {
            if (ingredientElement.isJsonArray()) {
                JsonArray array = ingredientElement.getAsJsonArray();
                for (JsonElement element : array) {
                    FlavorIngredient parsed = FlavorIngredient.parse(element);
                    if (parsed != null) {
                        ingredients.add(parsed);
                    }
                }
            } else {
                FlavorIngredient parsed = FlavorIngredient.parse(ingredientElement);
                if (parsed != null) {
                    ingredients.add(parsed);
                }
            }
        }
        if (ingredients.isEmpty()) {
            LOGGER.warn("[StarwardHearth] 风味 {} 缺少材料（ingredient）：至少需要一个物品 ID 或物品标签", id);
            return null;
        }

        ResourceLocation icon = null;
        if (json.has("icon")) {
            icon = ResourceLocation.tryParse(json.get("icon").getAsString());
        }
        if (icon == null) {
            // 缺省图标：取第一个“具体物品”材料，这样最常见的写法不必重复写 icon
            for (FlavorIngredient ingredient : ingredients) {
                if (ingredient.itemId() != null) {
                    icon = ingredient.itemId();
                    break;
                }
            }
        }
        if (icon == null) {
            // 材料全是物品标签（如 #minecraft:flowers）时推导不出图标——这是最容易踩的坑，
            // 报错必须点到「请显式写 icon」，否则服主只会看到「缺少材料」而材料明明写了
            LOGGER.warn("[StarwardHearth] 风味 {} 无法推导图标：材料全是物品标签，请在 JSON 里显式写 icon（一个物品 ID）", id);
            return null;
        }
        if (!ForgeRegistries.ITEMS.containsKey(icon)) {
            LOGGER.warn("[StarwardHearth] 风味 {} 的图标「{}」不是已注册的物品 ID", id, icon);
            return null;
        }

        // max_level 写错（字符串 / null / 非数值）时按 1 处理：一个坏字段不该让整份风味消失
        int maxLevel = 1;
        if (json.has("max_level")) {
            try {
                maxLevel = json.get("max_level").getAsInt();
            } catch (RuntimeException e) {
                LOGGER.warn("[StarwardHearth] 风味 {} 的 max_level 不是整数，已按 1 处理", id);
            }
        }

        // 可选：领域边界提示的颜色（"#RRGGBB" 或整数 0xRRGGBB）。
        // -1 = 用默认暖金；写错只警告、不毁整份风味（它只是装饰）
        int color = -1;
        if (json.has("color")) {
            try {
                if (json.get("color").getAsJsonPrimitive().isString()) {
                    String raw = json.get("color").getAsString().trim()
                            .replace("#", "").replace("0x", "").replace("0X", "");
                    color = (int) Long.parseLong(raw, 16) & 0xFFFFFF;
                } else {
                    color = json.get("color").getAsInt() & 0xFFFFFF;
                }
            } catch (RuntimeException e) {
                LOGGER.warn("[StarwardHearth] 风味 {} 的 color 解析失败（需要 \"#RRGGBB\" 或整数），已按默认色处理", id);
                color = -1;
            }
        }

        List<FlavorEffect> effects = new ArrayList<>();
        if (json.has("effects") && json.get("effects").isJsonArray()) {
            for (JsonElement element : json.getAsJsonArray("effects")) {
                if (!element.isJsonObject()) {
                    continue;
                }
                // 解析器可能产生多条：旧的复合写法 domain_rules 会被拆成最多三条独立规则
                effects.addAll(FlavorEffects.fromJson(id, element.getAsJsonObject()));
            }
        }
        if (effects.isEmpty()) {
            LOGGER.warn("[StarwardHearth] 风味 {} 没有任何可解析的效果：检查每条 effect 的 type 拼写（上面应有逐条的具体警告）", id);
            return null;
        }
        return new FlavorType(id, name, icon, ingredients, maxLevel, color, effects);
    }
}
