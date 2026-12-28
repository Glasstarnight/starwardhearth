package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.client.AstrolabeScreen;
import com.glasstarnight.starwardhearth.api.SearchKind;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;

/**
 * 服务端 → 客户端：一次搜索的最终结果。
 *
 * <p>只回“目标 + 坐标 + 距离”，不传送、不加载区块；客户端把结果画在界面上即可。
 * 失败原因用状态码区分，界面据此显示不同提示（没有星引 / 没开放 / 半径过大等）。</p>
 */
public class AstrolabeSearchResultMessage {

    /** 找到并已记录。 */
    public static final byte STATUS_FOUND = 0;

    /** 视距内没有未记录的目标。 */
    public static final byte STATUS_NOT_FOUND = 1;

    /** 附近没有可借等级的已激活星引。 */
    public static final byte STATUS_NO_STAR = 2;

    /** 附近星引对该玩家不可见。 */
    public static final byte STATUS_NOT_VISIBLE = 3;

    /** 离占星仪太远。 */
    public static final byte STATUS_TOO_FAR = 4;

    /** 该玩家已有一个任务在跑（同占星仪重复请求时）。 */
    public static final byte STATUS_BUSY = 5;

    /** 任务被取消（超时 / 占星仪被拆 / 玩家离线等）。 */
    public static final byte STATUS_CANCELLED = 6;

    /** 定位本身出错（第三方实现异常）。 */
    public static final byte STATUS_ERROR = 7;

    /** 总开关关闭。 */
    public static final byte STATUS_DISABLED = 8;

    /** 目标在本维度不存在 / 为空（结构集合不存在、群系不属于该维度）。 */
    public static final byte STATUS_INVALID_SET = 9;

    /** 半径过大，圆心数量超过上限。 */
    public static final byte STATUS_RADIUS_TOO_LARGE = 10;

    /** 星图冷却中（{@code search.cooldownSeconds} 大于 0 时）。 */
    public static final byte STATUS_COOLDOWN = 11;

    /** 占星仪方块不在原处（被拆 / 被搬走）。 */
    public static final byte STATUS_UNAVAILABLE = 12;

    /** 风味「占星仪搜索收费」下经验不足（{@code discovery_toll}）。 */
    public static final byte STATUS_NO_EXPERIENCE = 13;

    /** 搜索目标类型（结构 / 群系）。 */
    private final SearchKind kind;

    /** 搜索目标 ID（结构集合 / 群系）。 */
    private final ResourceLocation targetId;

    /** 状态码。 */
    private final byte status;

    /** 命中的坐标（仅 {@link #STATUS_FOUND} 时非空）。 */
    @Nullable
    private final BlockPos pos;

    /** 距占星仪的直线距离（格，仅命中时有意义）。 */
    private final int distanceBlocks;

    /** 实际命中的结构 ID（仅结构模式命中时非空）。 */
    @Nullable
    private final ResourceLocation structureId;

    /** 搜索所在维度（客户端据此把新记录标到正确的维度历史里，可为空）。 */
    @Nullable
    private final ResourceLocation dimension;

    /**
     * 构造搜索结果。
     *
     * @param kind           搜索目标类型
     * @param targetId       搜索目标 ID
     * @param status         状态码
     * @param pos            命中坐标，可为 {@code null}
     * @param distanceBlocks 距离（格）
     * @param structureId    实际命中的结构 ID，可为 {@code null}
     * @param dimension      搜索所在维度，可为 {@code null}
     */
    public AstrolabeSearchResultMessage(SearchKind kind, ResourceLocation targetId, byte status,
                                        @Nullable BlockPos pos, int distanceBlocks,
                                        @Nullable ResourceLocation structureId,
                                        @Nullable ResourceLocation dimension) {
        this.kind = SearchKind.orDefault(kind);
        this.targetId = targetId;
        this.status = status;
        this.pos = pos == null ? null : pos.immutable();
        this.distanceBlocks = Math.max(0, distanceBlocks);
        this.structureId = structureId;
        this.dimension = dimension;
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public AstrolabeSearchResultMessage(FriendlyByteBuf buffer) {
        this.kind = SearchKind.byId(buffer.readByte());
        this.targetId = buffer.readResourceLocation();
        this.status = buffer.readByte();
        this.pos = buffer.readBoolean() ? buffer.readBlockPos() : null;
        this.distanceBlocks = buffer.readVarInt();
        this.structureId = buffer.readBoolean() ? buffer.readResourceLocation() : null;
        this.dimension = buffer.readBoolean() ? buffer.readResourceLocation() : null;
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeByte(kind.id());
        buffer.writeResourceLocation(targetId);
        buffer.writeByte(status);
        buffer.writeBoolean(pos != null);
        if (pos != null) {
            buffer.writeBlockPos(pos);
        }
        buffer.writeVarInt(distanceBlocks);
        buffer.writeBoolean(structureId != null);
        if (structureId != null) {
            buffer.writeResourceLocation(structureId);
        }
        buffer.writeBoolean(dimension != null);
        if (dimension != null) {
            buffer.writeResourceLocation(dimension);
        }
    }

    /**
     * 客户端处理：更新界面上的结果行。
     *
     * @param message 结果消息
     */
    public static void handle(AstrolabeSearchResultMessage message) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> AstrolabeScreen.updateResult(message));
    }

    /** @return 搜索目标类型 */
    public SearchKind kind() {
        return kind;
    }

    /** @return 搜索目标 ID */
    public ResourceLocation targetId() {
        return targetId;
    }

    /** @return 状态码 */
    public byte status() {
        return status;
    }

    /** @return 命中坐标；未命中时为 {@code null} */
    @Nullable
    public BlockPos pos() {
        return pos;
    }

    /** @return 距占星仪的距离（格） */
    public int distanceBlocks() {
        return distanceBlocks;
    }

    /** @return 实际命中的结构 ID；未命中时为 {@code null} */
    @Nullable
    public ResourceLocation structureId() {
        return structureId;
    }

    /** @return 搜索所在维度；未提供时为 {@code null} */
    @Nullable
    public ResourceLocation dimension() {
        return dimension;
    }
}
