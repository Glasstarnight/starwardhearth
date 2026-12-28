package com.glasstarnight.starwardhearth.flavor;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;

/**
 * 一条风味材料条件：**具体物品**或**物品标签**，两者二选一。
 *
 * <p>从 {@link FlavorType} 里拆出来单独成类：材料是“玩家把什么扔进星核”的判定，
 * 和风味的效果定义是两件互不相关的事，放在一个文件里容易看串。</p>
 *
 * <p>写法三种（见 {@link #parse} 的注释）：</p>
 * <ul>
 *     <li>{@code "minecraft:amethyst_shard"} —— 纯物品 ID（**字符串只当物品 ID**，不认 {@code "#tag"} 前缀）；</li>
 *     <li>{@code {"item": "minecraft:amethyst_shard"}} —— 显式物品；</li>
 *     <li>{@code {"tag": "forge:gems/amethyst"}} —— 物品标签。</li>
 * </ul>
 *
 * @param itemId 具体物品 ID；与 {@code tagId} 二选一
 * @param tagId  物品标签 ID；与 {@code itemId} 二选一
 */
public record FlavorIngredient(@Nullable ResourceLocation itemId, @Nullable ResourceLocation tagId) {

    /**
     * 判断给到的物品是否满足这条条件。
     *
     * @param stack 待判断的物品
     * @return 满足返回 {@code true}
     */
    public boolean matches(ItemStack stack) {
        if (itemId != null) {
            return itemId.equals(ForgeRegistries.ITEMS.getKey(stack.getItem()));
        }
        if (tagId != null) {
            return stack.is(TagKey.create(Registries.ITEM, tagId));
        }
        return false;
    }

    /**
     * 解析一条材料条件。
     *
     * <p>支持三种写法：{@code "minecraft:amethyst_shard"}、{@code {"item": "..."}}、
     * {@code {"tag": "forge:gems/amethyst"}}。纯字符串**只按物品 ID** 解析——写成
     * {@code "#forge:gems/amethyst"} 会解析失败（{@code "#"} 不是合法的命名空间字符），
     * 标签必须用对象写法。</p>
     *
     * @param element JSON 元素
     * @return 解析结果；非法时返回 {@code null}
     */
    @Nullable
    public static FlavorIngredient parse(@Nullable JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return null;
        }
        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
            ResourceLocation item = ResourceLocation.tryParse(element.getAsString());
            return item == null ? null : new FlavorIngredient(item, null);
        }
        if (!element.isJsonObject()) {
            return null;
        }
        JsonObject object = element.getAsJsonObject();
        if (object.has("item")) {
            ResourceLocation item = ResourceLocation.tryParse(object.get("item").getAsString());
            return item == null ? null : new FlavorIngredient(item, null);
        }
        if (object.has("tag")) {
            ResourceLocation tag = ResourceLocation.tryParse(object.get("tag").getAsString());
            return tag == null ? null : new FlavorIngredient(null, tag);
        }
        return null;
    }
}
