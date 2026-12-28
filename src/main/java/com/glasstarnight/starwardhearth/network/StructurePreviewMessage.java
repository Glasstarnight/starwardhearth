package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.client.ClientStructurePreview;
import com.glasstarnight.starwardhearth.multiblock.StructureRecipe;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 服务端 → 客户端：**星引建造预览**（还差的部件在哪些位置、该放什么方块）。
 *
 * <p><b>为什么必须由服务端下发</b>：结构配方（{@code multiblock/*.json}）只在服务端加载
 * （{@code AddReloadListenerEvent} 是服务端事件），多人游戏里客户端手里根本没有配方。
 * 所以“猜玩家在搭哪份、还差什么”必须由服务端算，客户端只负责把结果画成线框，并在准星
 * 对准某一格时显示这一格可以放的方块候选。</p>
 *
 * <p><b>包有多小</b>：每个缺失部件 = 3 个 short 偏移 + 1~8 个方块 ID + 可选标签 ID，
 * 默认祭坛 8 件也就 1~2 KB，比一次区块更新便宜；由 {@code StructurePreviewService}
 * 做 1 秒节流。</p>
 *
 * <p><b>为什么要带标签、序号与件数</b>：材料 HUD 要显示「任意台阶 ×4」而不是把标签件
 * 写死成某个方块（候选只是等距采样后的一小撮，反推不出原标签）；{@link Header} 里的
 * 序号 / 总数 / 等级 / 已就位件数 / 配方总件数则让 HUD 常驻显示「3/5 · 1 级星引 · 还差 8 格」
 * 与一条进度条，不必再靠一闪即过的动作栏，也不必让客户端拿截断后的条目数瞎猜进度。</p>
 *
 * <p><b>空包 = 清除</b>：结构激活成功、玩家离开范围时，服务端发一个空包让客户端立刻把
 * 线框撤掉，不必等自然过期。</p>
 */
public class StructurePreviewMessage {

    /**
     * 单包最多携带的缺失部件数，与 {@code StructurePreviewService} 的下发上限同源。
     *
     * <p>编解码都按这个上限卡死：解码是防御性的——服务端包理论上可信，但异常代理、
     * 协议错位或未来改包都可能带来一个巨大计数，直接 {@code new ArrayList<>(count)}
     * 会在客户端主线程上要出一次超大内存分配。越界直接拒绝该包（解码异常），
     * 不在客户端上尝试“尽力消费”。</p>
     */
    public static final int MAX_ENTRIES = 128;

    /** 单格最多候选方块数，与 {@link StructureRecipe#MAX_PREVIEW_CANDIDATES} 同源。 */
    public static final int MAX_CANDIDATES = StructureRecipe.MAX_PREVIEW_CANDIDATES;

    /**
     * 预览里的一个缺失部件：相对星核的偏移 + 这里可以放的方块候选（+ 原标签）。
     *
     * <p>候选列表至少一个、最多 {@code StructureRecipe#MAX_PREVIEW_CANDIDATES} 个：
     * 首项用于画线框形状，整份列表供客户端在准星对准这一格时每秒轮换显示。</p>
     *
     * @param offset   相对星核的偏移
     * @param blockIds 可以放的方块 ID 列表
     * @param tag      配方按标签匹配时的标签 ID（方块 / 星核部件为 {@code null}）
     */
    public record Entry(BlockPos offset, List<ResourceLocation> blockIds, @Nullable ResourceLocation tag) {

        /**
         * 构造一个缺失部件（候选列表拷贝成不可变）。
         *
         * @param offset   相对星核的偏移
         * @param blockIds 可以放的方块 ID 列表
         * @param tag      标签 ID（可为空）
         */
        public Entry {
            blockIds = List.copyOf(blockIds);
        }
    }

    /**
     * 这一份候选的“身份 + 进度”摘要（给材料 HUD 的两行头部与进度条用）。
     *
     * <p>{@code matched} / {@code parts} 是**精确值**（服务端按整份配方算的，不受 128 条
     * 截断影响），客户端据此画进度条、写「还差 N 格」；{@code index} / {@code total} 是
     * 「第几份 / 共几份」的切换序号；{@code level} 是这份配方要求的星引等级；
     * {@code truncated} 表示缺失件数超过单包上限、这一次只下发了前 128 格——
     * 由服务端判定，客户端不要拿「收到的条数」去猜（客户端会跳过自己认不出的方块，
     * 那个条数天生比真实缺失数少）。</p>
     *
     * @param index     当前是第几份候选（1 起）
     * @param total     候选配方总数
     * @param level     这一份配方要求的星引等级
     * @param matched   已就位的部件数
     * @param parts     这一份配方的部件总数
     * @param truncated 缺失件数是否超过单包上限（线框只画了一部分）
     */
    public record Header(int index, int total, int level, int matched, int parts, boolean truncated) {

        /** 没有预览时的空摘要。 */
        public static final Header EMPTY = new Header(0, 0, 0, 0, 0, false);
    }

    /** 是否为“清除预览”的空包。 */
    private final boolean clear;

    /** 预览的锚点（星核坐标）；清除包时为 {@link BlockPos#ZERO}。 */
    private final BlockPos corePos;

    /** 缺失部件列表（相对锚点的偏移已按朝向变换过）。 */
    private final List<Entry> entries;

    /** 预览持续时长（tick），由服务端决定。 */
    private final int durationTicks;

    /** 这一份候选的身份与进度摘要。 */
    private final Header header;

    /**
     * 构造“清除预览”空包。
     */
    public StructurePreviewMessage() {
        this.clear = true;
        this.corePos = BlockPos.ZERO;
        this.entries = List.of();
        this.durationTicks = 0;
        this.header = Header.EMPTY;
    }

    /**
     * 构造一份预览。
     *
     * @param corePos       锚点（星核坐标）
     * @param entries       缺失部件
     * @param durationTicks 持续时长（tick）
     * @param header        身份 / 进度摘要
     */
    public StructurePreviewMessage(BlockPos corePos, List<Entry> entries, int durationTicks, Header header) {
        this.clear = false;
        this.corePos = corePos.immutable();
        this.entries = List.copyOf(entries);
        this.durationTicks = durationTicks;
        this.header = header;
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public StructurePreviewMessage(FriendlyByteBuf buffer) {
        this.clear = buffer.readBoolean();
        if (this.clear) {
            this.corePos = BlockPos.ZERO;
            this.entries = List.of();
            this.durationTicks = 0;
            this.header = Header.EMPTY;
            return;
        }
        this.corePos = buffer.readBlockPos();
        this.header = new Header(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean());
        int count = buffer.readVarInt();
        if (count < 0 || count > MAX_ENTRIES) {
            throw new IllegalArgumentException("结构预览条目数越界：" + count + "（上限 " + MAX_ENTRIES + "）");
        }
        List<Entry> decoded = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            BlockPos offset = new BlockPos(buffer.readShort(), buffer.readShort(), buffer.readShort());
            int candidateCount = buffer.readVarInt();
            if (candidateCount < 0 || candidateCount > MAX_CANDIDATES) {
                throw new IllegalArgumentException("结构预览候选数越界：" + candidateCount
                        + "（上限 " + MAX_CANDIDATES + "）");
            }
            List<ResourceLocation> blockIds = new ArrayList<>(candidateCount);
            for (int j = 0; j < candidateCount; j++) {
                blockIds.add(buffer.readResourceLocation());
            }
            // 标签是可选的：只有按标签匹配的部件才有
            ResourceLocation tag = buffer.readBoolean() ? buffer.readResourceLocation() : null;
            decoded.add(new Entry(offset, blockIds, tag));
        }
        this.entries = Collections.unmodifiableList(decoded);
        this.durationTicks = buffer.readVarInt();
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeBoolean(clear);
        if (clear) {
            return;
        }
        buffer.writeBlockPos(corePos);
        buffer.writeVarInt(header.index());
        buffer.writeVarInt(header.total());
        buffer.writeVarInt(header.level());
        buffer.writeVarInt(header.matched());
        buffer.writeVarInt(header.parts());
        buffer.writeBoolean(header.truncated());
        buffer.writeVarInt(entries.size());
        for (Entry entry : entries) {
            // 结构偏移一般落在几格之内，short 足够，也比 varint 更省
            buffer.writeShort(entry.offset().getX());
            buffer.writeShort(entry.offset().getY());
            buffer.writeShort(entry.offset().getZ());
            // 候选方块：至少 1 个，服务端已按每格上限截断 / 采样
            buffer.writeVarInt(entry.blockIds().size());
            for (ResourceLocation blockId : entry.blockIds()) {
                buffer.writeResourceLocation(blockId);
            }
            boolean hasTag = entry.tag() != null;
            buffer.writeBoolean(hasTag);
            if (hasTag) {
                buffer.writeResourceLocation(entry.tag());
            }
        }
        buffer.writeVarInt(durationTicks);
    }

    /**
     * 在客户端主线程处理：写入 / 清空本地预览缓存。
     *
     * <p>用 {@link DistExecutor} 隔离客户端类，专用服务器不会加载 {@code ClientStructurePreview}。</p>
     *
     * @param message 预览消息
     */
    public static void handle(StructurePreviewMessage message) {
        if (message.clear) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientStructurePreview.clear());
            return;
        }
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientStructurePreview.accept(message.corePos, message.entries,
                        message.durationTicks, message.header));
    }

    /** @return 是否为清除包 */
    public boolean isClear() {
        return clear;
    }

    /** @return 锚点坐标 */
    public BlockPos corePos() {
        return corePos;
    }

    /** @return 缺失部件列表 */
    public List<Entry> entries() {
        return entries;
    }

    /** @return 持续时长（tick） */
    public int durationTicks() {
        return durationTicks;
    }

    /** @return 身份 / 进度摘要 */
    public Header header() {
        return header;
    }
}
