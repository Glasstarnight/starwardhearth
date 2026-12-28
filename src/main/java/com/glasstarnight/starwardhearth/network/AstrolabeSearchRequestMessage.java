package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.search.AstrolabeSearchService;
import com.glasstarnight.starwardhearth.search.SearchReplies;
import com.glasstarnight.starwardhearth.api.SearchDepth;
import com.glasstarnight.starwardhearth.api.SearchKind;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * 客户端 → 服务端：在占星仪上搜索一个目标（结构集合或群系）。
 *
 * <p>客户端只发“哪台占星仪 + 哪种模式 + 哪个目标”，不附等级、半径、坐标原点、采样步长——
 * 这些全部由服务端重新校验后决定，客户端无法借此放大搜索范围或抬高采样精度。</p>
 */
public class AstrolabeSearchRequestMessage {

    /** 占星仪坐标。 */
    private final BlockPos astrolabePos;

    /** 搜索目标类型（结构 / 群系）。 */
    private final SearchKind kind;

    /** 搜索目标 ID（结构集合 ID / 群系 ID）。 */
    private final ResourceLocation targetId;

    /** 群系采样高度档位（结构模式忽略；服务端只认档位，不认自定义层）。 */
    private final SearchDepth depth;

    /** 玩家在界面上选择的搜索算法 ID；{@code null} = 用服务端默认。 */
    @Nullable
    private final ResourceLocation algorithmId;

    /**
     * 构造搜索请求。
     *
     * @param astrolabePos 占星仪坐标
     * @param kind         搜索目标类型
     * @param targetId     搜索目标 ID
     * @param depth        群系采样高度档位（结构模式忽略）
     * @param algorithmId  玩家选择的算法 ID；{@code null} = 用服务端默认
     */
    public AstrolabeSearchRequestMessage(BlockPos astrolabePos, SearchKind kind,
                                         ResourceLocation targetId, SearchDepth depth,
                                         @Nullable ResourceLocation algorithmId) {
        this.astrolabePos = astrolabePos.immutable();
        this.kind = SearchKind.orDefault(kind);
        this.targetId = targetId;
        this.depth = SearchDepth.orDefault(depth);
        this.algorithmId = algorithmId;
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public AstrolabeSearchRequestMessage(FriendlyByteBuf buffer) {
        this(buffer.readBlockPos(), SearchKind.byId(buffer.readByte()),
                buffer.readResourceLocation(), SearchDepth.byId(buffer.readByte()),
                buffer.readNullable(FriendlyByteBuf::readResourceLocation));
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
        buffer.writeByte(depth.id());
        buffer.writeNullable(algorithmId, FriendlyByteBuf::writeResourceLocation);
    }

    /**
     * 服务端主线程处理：转给搜索服务做权威校验与任务创建。
     *
     * @param message         搜索请求
     * @param contextSupplier 网络上下文
     */
    public static void handle(AstrolabeSearchRequestMessage message,
                              Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            AstrolabeSearchService.requestSearch(player, message.astrolabePos, message.kind,
                    message.targetId, message.depth, message.algorithmId, SearchReplies.LIVE);
        }
        context.setPacketHandled(true);
    }

    /** @return 占星仪坐标 */
    public BlockPos astrolabePos() {
        return astrolabePos;
    }

    /** @return 搜索目标类型 */
    public SearchKind kind() {
        return kind;
    }

    /** @return 搜索目标 ID */
    public ResourceLocation targetId() {
        return targetId;
    }

    /** @return 群系采样高度档位 */
    public SearchDepth depth() {
        return depth;
    }

    /** @return 玩家选择的算法 ID；{@code null} = 用服务端默认 */
    @Nullable
    public ResourceLocation algorithmId() {
        return algorithmId;
    }
}
