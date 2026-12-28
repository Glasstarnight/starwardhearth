package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.search.AstrolabeSearchService;
import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.teleport.LandingMode;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：把占星仪右栏选中的一条已发现坐标**设为引路星**。
 *
 * <p>客户端只提供“哪台占星仪 + 哪种类型 + 哪个目标 + 哪个维度 + 哪个坐标 + 哪种落点方式”；
 * 坐标是否真的在这位玩家的已发现记录里、占星仪是否还在、附近有没有可见星引，全部由服务端
 * {@link AstrolabeSearchService#setGuidingStar} 重新校验。生成后服务端会立刻回一条
 * {@link SyncGuidingStarMessage}，客户端不需要自己猜结果。</p>
 */
public class SetGuidingStarMessage {

    /** 占星仪坐标（用于“必须站在占星仪旁边”的距离校验）。 */
    private final BlockPos astrolabePos;

    /** 目标类型（结构 / 群系）。 */
    private final SearchKind kind;

    /** 搜索目标 ID（结构集合 / 群系）。 */
    private final ResourceLocation targetId;

    /** 记录所在维度。 */
    private final ResourceLocation dimension;

    /** 命中坐标。 */
    private final BlockPos pos;

    /** 落点方式（触地 / 高空）。 */
    private final LandingMode mode;

    /**
     * 构造“设为引路星”请求。
     *
     * @param astrolabePos 占星仪坐标
     * @param kind         目标类型
     * @param targetId     搜索目标 ID
     * @param dimension    记录所在维度
     * @param pos          命中坐标
     * @param mode         落点方式
     */
    public SetGuidingStarMessage(BlockPos astrolabePos, SearchKind kind, ResourceLocation targetId,
                                 ResourceLocation dimension, BlockPos pos, LandingMode mode) {
        this.astrolabePos = astrolabePos.immutable();
        this.kind = SearchKind.orDefault(kind);
        this.targetId = targetId;
        this.dimension = dimension;
        this.pos = pos.immutable();
        this.mode = LandingMode.orDefault(mode);
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public SetGuidingStarMessage(FriendlyByteBuf buffer) {
        this(buffer.readBlockPos(), SearchKind.byId(buffer.readByte()), buffer.readResourceLocation(),
                buffer.readResourceLocation(), buffer.readBlockPos(), LandingMode.byId(buffer.readByte()));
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
        buffer.writeResourceLocation(dimension);
        buffer.writeBlockPos(pos);
        buffer.writeByte(mode.id());
    }

    /**
     * 服务端主线程处理：转给搜索服务做权威校验并写入引路星记录。
     *
     * @param message         请求
     * @param contextSupplier 网络上下文
     */
    public static void handle(SetGuidingStarMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            AstrolabeSearchService.setGuidingStar(player, message.astrolabePos, message.kind,
                    message.targetId, message.dimension, message.pos, message.mode);
        }
        context.setPacketHandled(true);
    }
}
