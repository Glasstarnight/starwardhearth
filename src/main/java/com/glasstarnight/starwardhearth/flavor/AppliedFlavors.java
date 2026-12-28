package com.glasstarnight.starwardhearth.flavor;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 一台星核身上**当前挂着的风味**（风味 ID → 等级）的不可变值对象。
 *
 * <p><b>为什么不直接塞一个 {@code List}</b>：“同一种风味重复附加 = 升一级”是作者确认的
 * 规则（每种风味有各自的等级上限），所以存储天然是映射；等级同时决定领域几何、搜索倍率
 * 与玩家状态的强度。</p>
 *
 * <p><b>为什么风味跟着物品走</b>（作者确认）：它属于“这颗星星记得的东西”，与自定义名、
 * 公有私有同一层级——精准采集搬家后风味仍在。因此 NBT 读写放在星核方块实体的
 * {@code writeCarriedStarTag} 里，与名字 / 公有位共用同一段数据。</p>
 */
public final class AppliedFlavors {

    /** NBT 键：单个风味条目的风味 ID。 */
    private static final String KEY_ID = "id";

    /** NBT 键：单个风味条目的等级。 */
    private static final String KEY_LEVEL = "level";

    /** 读取时允许的最高等级：与 {@link FlavorLimits#MAX_LEVEL} 同源，防止被手工改写的存档越界。 */
    private static final int MAX_LOADED_LEVEL = FlavorLimits.MAX_LEVEL;

    /** 空集合（无风味）。 */
    public static final AppliedFlavors EMPTY = new AppliedFlavors(Map.of());

    /** 风味 ID → 等级（保持插入顺序，便于 NBT 与界面稳定）。 */
    private final Map<ResourceLocation, Integer> levels;

    /**
     * 私有构造：外部一律走 {@link #with(ResourceLocation, int)} / {@link #without(ResourceLocation)}
     * 这类返回新实例的方法。
     *
     * @param levels 风味 ID → 等级
     */
    private AppliedFlavors(Map<ResourceLocation, Integer> levels) {
        this.levels = Collections.unmodifiableMap(new LinkedHashMap<>(levels));
    }

    /**
     * 从一份映射构造（用于注册表落盘时把 {@code StarEntry} 的风味写回 NBT）。
     *
     * @param levels 风味 ID → 等级；为 {@code null} 时视为空
     * @return 风味集合
     */
    public static AppliedFlavors of(@Nullable Map<ResourceLocation, Integer> levels) {
        if (levels == null || levels.isEmpty()) {
            return EMPTY;
        }
        Map<ResourceLocation, Integer> copied = new LinkedHashMap<>();
        levels.forEach((id, level) -> {
            if (id != null && level != null && level >= 1) {
                copied.put(id, Math.min(MAX_LOADED_LEVEL, level));
            }
        });
        return copied.isEmpty() ? EMPTY : new AppliedFlavors(copied);
    }

    /**
     * 判断是否一个风味都没有。
     *
     * @return 空返回 {@code true}
     */
    public boolean isEmpty() {
        return levels.isEmpty();
    }

    /**
     * 当前挂着的风味集合。
     *
     * @return 不可变映射（风味 ID → 等级）
     */
    public Map<ResourceLocation, Integer> levels() {
        return levels;
    }

    /**
     * 取某种风味的等级。
     *
     * @param id 风味 ID
     * @return 等级；没有这种风味时返回 0
     */
    public int levelOf(@Nullable ResourceLocation id) {
        if (id == null) {
            return 0;
        }
        return levels.getOrDefault(id, 0);
    }

    /**
     * 生成“附加 / 升级某种风味”后的新实例。
     *
     * @param id    风味 ID
     * @param level 新等级（小于 1 时视为移除）
     * @return 新的风味集合
     */
    public AppliedFlavors with(ResourceLocation id, int level) {
        if (level < 1) {
            return without(id);
        }
        Map<ResourceLocation, Integer> copy = new LinkedHashMap<>(levels);
        copy.put(id, Math.min(MAX_LOADED_LEVEL, level));
        return new AppliedFlavors(copy);
    }

    /**
     * 生成“移除某种风味”后的新实例。
     *
     * @param id 风味 ID
     * @return 新的风味集合（本来就没有时返回当前实例）
     */
    public AppliedFlavors without(ResourceLocation id) {
        if (!levels.containsKey(id)) {
            return this;
        }
        Map<ResourceLocation, Integer> copy = new LinkedHashMap<>(levels);
        copy.remove(id);
        return new AppliedFlavors(copy);
    }

    /**
     * 把风味集合写入指定 NBT 标签。
     *
     * @param parent 父标签（方块实体 NBT 或物品的 {@code BlockEntityTag}）
     * @param key    写入的键名
     */
    public void save(CompoundTag parent, String key) {
        ListTag list = new ListTag();
        levels.forEach((id, level) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString(KEY_ID, id.toString());
            entry.putInt(KEY_LEVEL, level);
            list.add(entry);
        });
        parent.put(key, list);
    }

    /**
     * 从指定 NBT 标签读出风味集合。
     *
     * @param parent 父标签
     * @param key    键名
     * @return 风味集合；键不存在或全部条目非法时返回 {@link #EMPTY}
     */
    public static AppliedFlavors load(CompoundTag parent, String key) {
        if (!parent.contains(key, Tag.TAG_LIST)) {
            return EMPTY;
        }
        ListTag list = parent.getList(key, Tag.TAG_COMPOUND);
        if (list.isEmpty()) {
            return EMPTY;
        }
        Map<ResourceLocation, Integer> loaded = new LinkedHashMap<>();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            ResourceLocation id = ResourceLocation.tryParse(entry.getString(KEY_ID));
            if (id == null) {
                continue;
            }
            int level = entry.getInt(KEY_LEVEL);
            if (level >= 1) {
                loaded.put(id, Math.min(MAX_LOADED_LEVEL, level));
            }
        }
        return loaded.isEmpty() ? EMPTY : new AppliedFlavors(loaded);
    }
}
