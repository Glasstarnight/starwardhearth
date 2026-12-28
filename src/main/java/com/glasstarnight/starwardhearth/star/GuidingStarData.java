package com.glasstarnight.starwardhearth.star;

import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.teleport.LandingMode;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 引路星记录（{@code data/starwardhearth_guiding_stars.dat}）。
 *
 * <p><b>为什么是独立的 {@link SavedData}</b>：引路星不是方块、不是星核，它只是
 * “这位玩家希望去的那个占星仪坐标”。把它硬塞进星引注册表会让“正在工作的星核”这份索引
 * 混进没有方块实体的东西，破坏注册表“生命周期与星核工作与否严格对齐”的前提；独立一份表
 * 反而更简单：玩家 UUID → 一条记录。</p>
 *
 * <p><b>每人只留一条</b>：{@link #set(UUID, GuidingStarEntry)} 直接覆盖，并返回“是否顶替了旧的”。
 * 与需求“同时只能存在一颗，选择新的顶替旧的”一致；顶替会换新 id，旧引路星在客户端也会随之消失。</p>
 *
 * <p><b>存档位置</b>：与星引注册表、已发现记录一样存在主世界的数据存储里——全维度共用一份，
 * 换维度不需要各存一份再合并。</p>
 */
public class GuidingStarData extends SavedData {

    /** 存档内数据文件名（实际落盘为 {@code data/starwardhearth_guiding_stars.dat}）。 */
    public static final String DATA_NAME = "starwardhearth_guiding_stars";

    /** NBT 键：全部玩家的引路星列表。 */
    private static final String KEY_PLAYERS = "players";

    /** NBT 键：玩家 UUID。 */
    private static final String KEY_PLAYER_ID = "playerId";

    /** NBT 键：引路星身份。 */
    private static final String KEY_ID = "id";

    /** NBT 键：目标维度。 */
    private static final String KEY_DIMENSION = "dimension";

    /** NBT 键：目标坐标（长整型压缩）。 */
    private static final String KEY_POS = "pos";

    /** NBT 键：搜索目标类型（0 = 结构，1 = 群系）。 */
    private static final String KEY_KIND = "kind";

    /** NBT 键：搜索目标 ID（结构集合 / 群系）。 */
    private static final String KEY_SET = "set";

    /** NBT 键：落点方式（0 = 触地，1 = 高空）。 */
    private static final String KEY_MODE = "mode";

    /** NBT 键：生成它的玩家名。 */
    private static final String KEY_NAME = "name";

    /** NBT 键：生成时的游戏时间。 */
    private static final String KEY_TIME = "time";

    /** 玩家 UUID → 该玩家的引路星（任一时刻每人最多一条）。 */
    private final Map<UUID, GuidingStarEntry> byPlayer = new HashMap<>();

    /**
     * 从主世界的数据存储中取出引路星记录，不存在时自动创建。
     *
     * @param server 当前服务器
     * @return 全局唯一的引路星记录
     */
    public static GuidingStarData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage()
                .computeIfAbsent(GuidingStarData::load, GuidingStarData::new, DATA_NAME);
    }

    /**
     * 从任意服务端维度取出全局引路星记录。
     *
     * @param level 任意服务端维度
     * @return 全局唯一的引路星记录
     */
    public static GuidingStarData get(ServerLevel level) {
        return get(level.getServer());
    }

    /**
     * 从 NBT 还原记录。
     *
     * <p>逐条宽松处理：解析失败的条目只跳过它自己，不让一颗坏数据拖垮整份存档。</p>
     *
     * @param tag 存档中的 NBT
     * @return 还原后的记录
     */
    public static GuidingStarData load(CompoundTag tag) {
        GuidingStarData data = new GuidingStarData();
        ListTag players = tag.getList(KEY_PLAYERS, Tag.TAG_COMPOUND);
        for (int i = 0; i < players.size(); i++) {
            CompoundTag playerTag = players.getCompound(i);
            UUID playerId = parseUuid(playerTag.getString(KEY_PLAYER_ID));
            GuidingStarEntry entry = readEntry(playerTag);
            if (playerId == null || entry == null) {
                continue;
            }
            data.byPlayer.put(playerId, entry);
        }
        return data;
    }

    /**
     * 读取单条引路星记录（坏数据返回 {@code null}）。
     *
     * @param tag 条目的 NBT
     * @return 引路星记录；关键字段非法时返回 {@code null}
     */
    @Nullable
    private static GuidingStarEntry readEntry(CompoundTag tag) {
        UUID id = parseUuid(tag.getString(KEY_ID));
        ResourceLocation dimension = ResourceLocation.tryParse(tag.getString(KEY_DIMENSION));
        ResourceLocation set = ResourceLocation.tryParse(tag.getString(KEY_SET));
        if (id == null || dimension == null || set == null) {
            return null;
        }
        return new GuidingStarEntry(id, dimension, BlockPos.of(tag.getLong(KEY_POS)),
                SearchKind.byId(tag.getByte(KEY_KIND)), set,
                LandingMode.byId(tag.getByte(KEY_MODE)), tag.getString(KEY_NAME), tag.getLong(KEY_TIME));
    }

    /**
     * 把记录写入 NBT。
     *
     * @param tag 待写入的 NBT
     * @return 写入完成的 NBT
     */
    @Override
    @Nonnull
    public CompoundTag save(@Nonnull CompoundTag tag) {
        ListTag players = new ListTag();
        byPlayer.forEach((playerId, entry) -> {
            CompoundTag playerTag = new CompoundTag();
            playerTag.putString(KEY_PLAYER_ID, playerId.toString());
            playerTag.putString(KEY_ID, entry.id().toString());
            playerTag.putString(KEY_DIMENSION, entry.dimension().toString());
            playerTag.putLong(KEY_POS, entry.pos().asLong());
            playerTag.putByte(KEY_KIND, entry.kind().id());
            playerTag.putString(KEY_SET, entry.targetId().toString());
            playerTag.putByte(KEY_MODE, entry.mode().id());
            playerTag.putString(KEY_NAME, entry.playerName());
            playerTag.putLong(KEY_TIME, entry.gameTime());
            players.add(playerTag);
        });
        tag.put(KEY_PLAYERS, players);
        return tag;
    }

    /**
     * 解析 UUID 字符串。
     *
     * @param raw 字符串
     * @return UUID；格式非法时返回 {@code null}
     */
    @Nullable
    private static UUID parseUuid(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /**
     * 取某玩家的引路星。
     *
     * @param playerId 玩家 UUID
     * @return 引路星记录；该玩家还没有引路星时返回 {@code null}
     */
    @Nullable
    public GuidingStarEntry get(UUID playerId) {
        return byPlayer.get(playerId);
    }

    /**
     * 设置（或顶替）某玩家的引路星。
     *
     * @param playerId 玩家 UUID
     * @param entry    新引路星记录
     * @return 顶替了旧的那颗返回 {@code true}；原本没有引路星返回 {@code false}
     */
    public boolean set(UUID playerId, GuidingStarEntry entry) {
        boolean replaced = byPlayer.put(playerId, entry) != null;
        setDirty();
        return replaced;
    }

    /**
     * 删除某玩家的引路星。
     *
     * @param playerId 玩家 UUID
     * @return 确实删掉了一条记录返回 {@code true}
     */
    public boolean remove(UUID playerId) {
        if (byPlayer.remove(playerId) == null) {
            return false;
        }
        setDirty();
        return true;
    }
}
