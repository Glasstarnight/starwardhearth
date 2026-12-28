package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.client.AstrolabeScreen;
import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.star.DiscoveryEntry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import java.util.List;

/**
 * 服务端 → 客户端：某个目标的一段历史记录。
 *
 * <p>{@code entries} 按发现时间倒序，客户端按去重键合并到本地历史；
 * {@code hasMore} 表示服务端还有更早的记录（失败时也会回空页并把 hasMore 置 true，
 * 让客户端的“加载更早记录”按钮保持可重试）。</p>
 */
public class AstrolabeHistoryPageMessage {

    /** 目标类型（结构 / 群系）。 */
    private final SearchKind kind;

    /** 目标 ID（结构集合 ID / 群系 ID）。 */
    private final ResourceLocation targetId;

    /** 本页记录（按时间倒序）。 */
    private final List<DiscoveryEntry> entries;

    /** 服务端是否还有更早的记录。 */
    private final boolean hasMore;

    /**
     * 构造历史分页应答。
     *
     * @param kind     目标类型
     * @param targetId 目标 ID
     * @param entries  本页记录
     * @param hasMore  是否还有更早的记录（失败时置 true 供客户端重试）
     */
    public AstrolabeHistoryPageMessage(SearchKind kind, ResourceLocation targetId,
                                      List<DiscoveryEntry> entries, boolean hasMore) {
        this.kind = SearchKind.orDefault(kind);
        this.targetId = targetId;
        this.entries = List.copyOf(entries);
        this.hasMore = hasMore;
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public AstrolabeHistoryPageMessage(FriendlyByteBuf buffer) {
        this(SearchKind.byId(buffer.readByte()), buffer.readResourceLocation(),
                buffer.readList(OpenAstrolabeMessage::readEntry), buffer.readBoolean());
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeByte(kind.id());
        buffer.writeResourceLocation(targetId);
        buffer.writeCollection(entries, OpenAstrolabeMessage::writeEntry);
        buffer.writeBoolean(hasMore);
    }

    /**
     * 客户端处理：把本页合并到打开的占星仪界面。
     *
     * @param message 历史分页应答
     */
    public static void handle(AstrolabeHistoryPageMessage message) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> AstrolabeScreen.updateHistoryPage(message));
    }

    /** @return 目标类型 */
    public SearchKind kind() {
        return kind;
    }

    /** @return 目标 ID */
    public ResourceLocation targetId() {
        return targetId;
    }

    /** @return 本页记录 */
    public List<DiscoveryEntry> entries() {
        return entries;
    }

    /** @return 是否还有更早的记录 */
    public boolean hasMore() {
        return hasMore;
    }
}
