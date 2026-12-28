package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.search.AstrolabeSearchService;
import com.glasstarnight.starwardhearth.api.SearchKind;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：请求占星仪右栏某个目标的下一段历史记录。
 *
 * <p>只带“哪台占星仪 + 哪种目标 + 从第几条之后继续”；校验和实际可见范围
 * （个人 / 共享）全部由服务端决定，客户端无法借此读取别人的记录。</p>
 */
public class AstrolabeHistoryRequestMessage {

    /** 占星仪坐标。 */
    private final BlockPos astrolabePos;

    /** 目标类型（结构 / 群系）。 */
    private final SearchKind kind;

    /** 目标 ID（结构集合 ID / 群系 ID）。 */
    private final ResourceLocation targetId;

    /** 已加载该目标的记录条数（下一页从这里开始）。 */
    private final int offset;

    /**
     * 构造历史分页请求。
     *
     * @param astrolabePos 占星仪坐标
     * @param kind         目标类型
     * @param targetId     目标 ID
     * @param offset       已加载条数（负值按 0）
     */
    public AstrolabeHistoryRequestMessage(BlockPos astrolabePos, SearchKind kind,
                                         ResourceLocation targetId, int offset) {
        this.astrolabePos = astrolabePos.immutable();
        this.kind = SearchKind.orDefault(kind);
        this.targetId = targetId;
        this.offset = Math.max(0, offset);
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public AstrolabeHistoryRequestMessage(FriendlyByteBuf buffer) {
        this(buffer.readBlockPos(), SearchKind.byId(buffer.readByte()),
                buffer.readResourceLocation(), buffer.readVarInt());
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeBlockPos(astrolabePos);
        buffer.writeByte(kind.id());
        buffer.writeResourceLocation(targetId);
        buffer.writeVarInt(offset);
    }

    /**
     * 服务端主线程处理：转给搜索服务做校验与分页查询。
     *
     * @param message         历史请求
     * @param contextSupplier 网络上下文
     */
    public static void handle(AstrolabeHistoryRequestMessage message,
                              Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            AstrolabeSearchService.requestHistory(player, message.astrolabePos, message.kind,
                    message.targetId, message.offset);
        }
        context.setPacketHandled(true);
    }

    /** @return 占星仪坐标 */
    public BlockPos astrolabePos() {
        return astrolabePos;
    }

    /** @return 目标类型 */
    public SearchKind kind() {
        return kind;
    }

    /** @return 目标 ID */
    public ResourceLocation targetId() {
        return targetId;
    }

    /** @return 已加载条数 */
    public int offset() {
        return offset;
    }
}
