package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.client.AstrolabeScreen;
import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.star.DiscoveryEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import java.util.Objects;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * 服务端 → 客户端：打开占星仪界面。
 *
 * <p>一次带齐界面需要的全部数据，避免打开时再往返：</p>
 * <ul>
 *     <li>占星仪坐标、借到的星引等级、换算后的搜索半径（格）；</li>
 *     <li>当前维度可搜索的**结构**目录（结构 ID；客户端按 {@code structure.*} 翻译键拼显示名）；</li>
 *     <li>当前维度可搜索的**群系**目录（群系 ID；客户端按 {@code biome.*} 翻译键显示，
 *         原版自带全量翻译）。两种目录一次都发，切换模式不再往返；</li>
 *     <li>该玩家可见的历史记录（最近 200 条，含类型、发现者名字）；</li>
 *     <li>该玩家是否已有一个正在跑的搜索任务（附类型与摘要），用于界面顶部的进度条。</li>
 * </ul>
 *
 * <p>半径与等级由服务端下发，客户端不读自己的配置，保证“界面显示的”就是“服务端实际算的”。</p>
 */
public class OpenAstrolabeMessage {

    /** 网络包中玩家名字的最大字符数。 */
    private static final int MAX_NAME_LENGTH = 64;

    /** 占星仪坐标。 */
    private final BlockPos astrolabePos;

    /** 借到的星引等级。 */
    private final int starLevel;

    /** 该等级对应的搜索半径（格）。 */
    private final int radiusBlocks;

    /** 当前维度可搜索的结构目录（结构 ID）。 */
    private final List<ResourceLocation> structures;

    /** 当前维度可搜索的群系目录（按 ID 排序）。 */
    private final List<ResourceLocation> biomes;

    /** 该玩家可见的历史记录（最近 200 条）。 */
    private final List<DiscoveryEntry> history;

    /** 正在跑的任务摘要；没有任务时为 {@code null}。 */
    @Nullable
    private final TaskSummary task;

    /** 服务端允许本次打开界面使用的结构算法候选（第一项为默认）。 */
    private final List<AlgorithmEntry> structureAlgorithms;

    /** 服务端允许本次打开界面使用的群系算法候选（第一项为默认）。 */
    private final List<AlgorithmEntry> biomeAlgorithms;

    /**
     * 一个可供玩家选择的服务端搜索算法。
     *
     * @param id          算法 ID
     * @param displayName 界面展示名（服务端下发的可翻译文本，客户端按自己的语言渲染）
     */
    public record AlgorithmEntry(ResourceLocation id, Component displayName) {

        /**
         * 规范化构造：字段不可为空。
         */
        public AlgorithmEntry {
            id = Objects.requireNonNull(id, "id");
            displayName = Objects.requireNonNull(displayName, "displayName");
        }
    }

    /**
     * 任务摘要：界面顶部的进度条用。
     *
     * @param astrolabePos 任务绑定的占星仪坐标（与当前打开的可能是两台）
     * @param dimension    任务所在维度（与当前打开的可能是两个世界）
     * @param kind         正在搜索的目标类型
     * @param targetId     正在搜索的目标 ID
     * @param percent      已扫描百分比
     * @param etaSeconds   预计剩余秒数
     */
    public record TaskSummary(BlockPos astrolabePos, ResourceLocation dimension, SearchKind kind,
                              ResourceLocation targetId, int percent, int etaSeconds) {

        /**
         * 规范化构造：类型不可为 null。
         */
        public TaskSummary {
            kind = SearchKind.orDefault(kind);
        }
    }

    /**
     * 构造打开界面的消息。
     *
     * @param astrolabePos 占星仪坐标
     * @param starLevel    借到的星引等级
     * @param radiusBlocks 搜索半径（格）
     * @param structures   结构目录（结构 ID）
     * @param biomes       群系目录
     * @param history      历史记录
     * @param task         正在跑的任务摘要，可为 {@code null}
     * @param structureAlgorithms 服务端允许的结构算法候选（第一项为默认）
     * @param biomeAlgorithms     服务端允许的群系算法候选（第一项为默认）
     */
    public OpenAstrolabeMessage(BlockPos astrolabePos, int starLevel, int radiusBlocks,
                                List<ResourceLocation> structures, List<ResourceLocation> biomes,
                                List<DiscoveryEntry> history, @Nullable TaskSummary task,
                                List<AlgorithmEntry> structureAlgorithms,
                                List<AlgorithmEntry> biomeAlgorithms) {
        this.astrolabePos = astrolabePos.immutable();
        this.starLevel = starLevel;
        this.radiusBlocks = radiusBlocks;
        this.structures = List.copyOf(structures);
        this.biomes = List.copyOf(biomes);
        this.history = List.copyOf(history);
        this.task = task;
        this.structureAlgorithms = List.copyOf(structureAlgorithms);
        this.biomeAlgorithms = List.copyOf(biomeAlgorithms);
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public OpenAstrolabeMessage(FriendlyByteBuf buffer) {
        this.astrolabePos = buffer.readBlockPos();
        this.starLevel = buffer.readVarInt();
        this.radiusBlocks = buffer.readVarInt();
        this.structures = buffer.readList(FriendlyByteBuf::readResourceLocation);
        this.biomes = buffer.readList(FriendlyByteBuf::readResourceLocation);
        this.history = buffer.readList(OpenAstrolabeMessage::readEntry);
        this.task = buffer.readBoolean()
                ? new TaskSummary(buffer.readBlockPos(), buffer.readResourceLocation(),
                        SearchKind.byId(buffer.readByte()), buffer.readResourceLocation(),
                        buffer.readVarInt(), buffer.readVarInt())
                : null;
        this.structureAlgorithms = buffer.readList(OpenAstrolabeMessage::readAlgorithmEntry);
        this.biomeAlgorithms = buffer.readList(OpenAstrolabeMessage::readAlgorithmEntry);
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeBlockPos(astrolabePos);
        buffer.writeVarInt(starLevel);
        buffer.writeVarInt(radiusBlocks);
        buffer.writeCollection(structures, FriendlyByteBuf::writeResourceLocation);
        buffer.writeCollection(biomes, FriendlyByteBuf::writeResourceLocation);
        buffer.writeCollection(history, OpenAstrolabeMessage::writeEntry);
        buffer.writeBoolean(task != null);
        if (task != null) {
            buffer.writeBlockPos(task.astrolabePos());
            buffer.writeResourceLocation(task.dimension());
            buffer.writeByte(task.kind().id());
            buffer.writeResourceLocation(task.targetId());
            buffer.writeVarInt(task.percent());
            buffer.writeVarInt(task.etaSeconds());
        }
        buffer.writeCollection(structureAlgorithms, OpenAstrolabeMessage::writeAlgorithmEntry);
        buffer.writeCollection(biomeAlgorithms, OpenAstrolabeMessage::writeAlgorithmEntry);
    }

    /**
     * 写入一条算法候选。
     *
     * @param buffer 网络缓冲区
     * @param entry  算法候选
     */
    private static void writeAlgorithmEntry(FriendlyByteBuf buffer, AlgorithmEntry entry) {
        buffer.writeResourceLocation(entry.id());
        buffer.writeComponent(entry.displayName());
    }

    /**
     * 读取一条算法候选。
     *
     * @param buffer 网络缓冲区
     * @return 算法候选
     */
    private static AlgorithmEntry readAlgorithmEntry(FriendlyByteBuf buffer) {
        return new AlgorithmEntry(buffer.readResourceLocation(), buffer.readComponent());
    }

    /**
     * 写入一条历史记录。
     *
     * @param buffer 网络缓冲区
     * @param entry  记录
     */
    static void writeEntry(FriendlyByteBuf buffer, DiscoveryEntry entry) {
        buffer.writeUUID(entry.playerId());
        buffer.writeUtf(entry.playerName(), MAX_NAME_LENGTH);
        buffer.writeResourceLocation(entry.dimension());
        buffer.writeByte(entry.kind().id());
        buffer.writeResourceLocation(entry.structureSet());
        buffer.writeResourceLocation(entry.structure());
        buffer.writeBlockPos(entry.pos());
        buffer.writeLong(entry.gameTime());
    }

    /**
     * 读取一条历史记录。
     *
     * @param buffer 网络缓冲区
     * @return 记录
     */
    static DiscoveryEntry readEntry(FriendlyByteBuf buffer) {
        UUID playerId = buffer.readUUID();
        String playerName = buffer.readUtf(MAX_NAME_LENGTH);
        ResourceLocation dimension = buffer.readResourceLocation();
        SearchKind kind = SearchKind.byId(buffer.readByte());
        ResourceLocation set = buffer.readResourceLocation();
        ResourceLocation structure = buffer.readResourceLocation();
        BlockPos pos = buffer.readBlockPos();
        long gameTime = buffer.readLong();
        return new DiscoveryEntry(playerId, playerName, dimension, set, structure, pos, gameTime, kind);
    }

    /**
     * 客户端处理：打开占星仪界面。
     *
     * <p>用 {@link DistExecutor} 隔离客户端类，专用服务器不会加载界面代码。</p>
     *
     * @param message 打开界面的消息
     */
    public static void handle(OpenAstrolabeMessage message) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> AstrolabeScreen.open(message));
    }

    /** @return 占星仪坐标 */
    public BlockPos astrolabePos() {
        return astrolabePos;
    }

    /** @return 借到的星引等级 */
    public int starLevel() {
        return starLevel;
    }

    /** @return 搜索半径（格） */
    public int radiusBlocks() {
        return radiusBlocks;
    }

    /** @return 结构目录（结构 ID） */
    public List<ResourceLocation> structures() {
        return structures;
    }

    /** @return 群系目录（按 ID 排序） */
    public List<ResourceLocation> biomes() {
        return biomes;
    }

    /** @return 历史记录 */
    public List<DiscoveryEntry> history() {
        return history;
    }

    /** @return 正在跑的任务摘要；没有时为 {@code null} */
    @Nullable
    public TaskSummary task() {
        return task;
    }

    /** @return 服务端允许的结构算法候选（第一项为默认） */
    public List<AlgorithmEntry> structureAlgorithms() {
        return structureAlgorithms;
    }

    /** @return 服务端允许的群系算法候选（第一项为默认） */
    public List<AlgorithmEntry> biomeAlgorithms() {
        return biomeAlgorithms;
    }

    /**
     * 结构目录条目数量（日志用）。
     *
     * @return 结构数量
     */
    public int structureCount() {
        return structures.size();
    }

    /**
     * 群系条目数量（日志用）。
     *
     * @return 群系数量
     */
    public int biomeCount() {
        return biomes.size();
    }
}
