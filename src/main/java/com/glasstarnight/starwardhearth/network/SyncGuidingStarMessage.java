package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.client.ClientGuidingStar;
import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.teleport.LandingMode;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 服务端 → 客户端：这位玩家当前的**引路星**（每人最多一颗）。
 *
 * <p>引路星既不是星核也不是星星方块，因此不混进 {@code SyncStarsMessage} 的星引快照里——
 * 那份快照是“正在工作的星核”的镜像，后台还有可见性过滤等一整套语义。引路星单独走一条包：</p>
 * <ul>
 *     <li>玩家登录 / 换维度 / 生成或顶替引路星时下发；</li>
 *     <li>{@code has = false} 表示“现在没有引路星”，客户端据此清空缓存
 *         （被顶替时旧引路星会立刻从星空里消失）；</li>
 *     <li>客户端把它渲染成一颗青色的星，选中后照常发传送请求（身份用引路星自己的 UUID）。</li>
 * </ul>
 */
public class SyncGuidingStarMessage {

    /** 是否有一颗引路星。 */
    private final boolean hasStar;

    /** 引路星身份（没有时为 {@code null}）。 */
    @Nullable
    private final UUID id;

    /** 目标维度（没有时为 {@code null}）。 */
    @Nullable
    private final ResourceLocation dimension;

    /** 目标坐标（没有时为 {@code null}）。 */
    @Nullable
    private final BlockPos pos;

    /** 搜索目标类型（结构 / 群系）。 */
    private final SearchKind kind;

    /** 搜索目标 ID（结构集合 / 群系）。 */
    @Nullable
    private final ResourceLocation targetId;

    /** 落点方式（触地 / 高空）。 */
    private final LandingMode mode;

    /**
     * 构造“有一顆引路星”的同步包。
     *
     * @param id        引路星身份
     * @param dimension 目标维度
     * @param pos       目标坐标
     * @param kind      搜索目标类型
     * @param targetId  搜索目标 ID
     * @param mode      落点方式
     */
    public SyncGuidingStarMessage(UUID id, ResourceLocation dimension, BlockPos pos,
                                  SearchKind kind, ResourceLocation targetId, LandingMode mode) {
        this.hasStar = true;
        this.id = id;
        this.dimension = dimension;
        this.pos = pos.immutable();
        this.kind = SearchKind.orDefault(kind);
        this.targetId = targetId;
        this.mode = LandingMode.orDefault(mode);
    }

    /** 构造“没有引路星”的同步包（客户端据此清空）。 */
    public SyncGuidingStarMessage() {
        this.hasStar = false;
        this.id = null;
        this.dimension = null;
        this.pos = null;
        this.kind = SearchKind.STRUCTURE;
        this.targetId = null;
        this.mode = LandingMode.GROUND;
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public SyncGuidingStarMessage(FriendlyByteBuf buffer) {
        this.hasStar = buffer.readBoolean();
        if (this.hasStar) {
            this.id = UUID.fromString(buffer.readUtf(64));
            this.dimension = buffer.readResourceLocation();
            this.pos = buffer.readBlockPos();
            this.kind = SearchKind.byId(buffer.readByte());
            this.targetId = buffer.readResourceLocation();
            this.mode = LandingMode.byId(buffer.readByte());
            return;
        }
        this.id = null;
        this.dimension = null;
        this.pos = null;
        this.kind = SearchKind.STRUCTURE;
        this.targetId = null;
        this.mode = LandingMode.GROUND;
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeBoolean(this.hasStar);
        if (!this.hasStar) {
            return;
        }
        buffer.writeUtf(this.id.toString(), 64);
        buffer.writeResourceLocation(this.dimension);
        buffer.writeBlockPos(this.pos);
        buffer.writeByte(this.kind.id());
        buffer.writeResourceLocation(this.targetId);
        buffer.writeByte(this.mode.id());
    }

    /**
     * 客户端主线程处理：整份替换本机缓存。
     *
     * <p>用 {@link DistExecutor} 隔离客户端类，专用服务器上不会加载 {@code ClientGuidingStar}。</p>
     *
     * @param message 同步消息
     */
    public static void handle(SyncGuidingStarMessage message) {
        if (!message.hasStar) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientGuidingStar.clear());
            return;
        }
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientGuidingStar.accept(
                message.id, message.dimension, message.pos, message.kind, message.targetId, message.mode));
    }
}
