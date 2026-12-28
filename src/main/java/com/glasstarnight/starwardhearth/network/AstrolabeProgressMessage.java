package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.client.AstrolabeScreen;
import com.glasstarnight.starwardhearth.api.SearchKind;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * 服务端 → 客户端：搜索进度与预计剩余时间。
 *
 * <p>每隔 {@code search.etaUpdateTicks} 个 tick 发一次，避免逐 tick 刷包。客户端只在
 * 占星仪界面打开时显示；界面关掉后忽略，不缓存进度（服务端仍在跑，重新打开时由
 * {@link OpenAstrolabeMessage} 带最新摘要）。</p>
 *
 * <p>带上类型是为了让底栏在“界面已切到另一种模式、但后台任务还在跑旧模式”时，
 * 仍能用正确的翻译键显示目标名（结构集合 vs 群系）。</p>
 */
public class AstrolabeProgressMessage {

    /** 正在搜索的目标类型。 */
    private final SearchKind kind;

    /** 正在搜索的目标 ID（结构集合 / 群系）。 */
    private final ResourceLocation targetId;

    /** 已扫描百分比（0~100）。 */
    private final int percent;

    /** 预计剩余秒数。 */
    private final int etaSeconds;

    /**
     * 构造进度消息。
     *
     * @param kind       搜索目标类型
     * @param targetId   搜索目标 ID
     * @param percent    已扫描百分比
     * @param etaSeconds 预计剩余秒数
     */
    public AstrolabeProgressMessage(SearchKind kind, ResourceLocation targetId,
                                    int percent, int etaSeconds) {
        this.kind = SearchKind.orDefault(kind);
        this.targetId = targetId;
        this.percent = percent;
        this.etaSeconds = Math.max(0, etaSeconds);
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public AstrolabeProgressMessage(FriendlyByteBuf buffer) {
        this(SearchKind.byId(buffer.readByte()), buffer.readResourceLocation(),
                buffer.readVarInt(), buffer.readVarInt());
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeByte(kind.id());
        buffer.writeResourceLocation(targetId);
        buffer.writeVarInt(percent);
        buffer.writeVarInt(etaSeconds);
    }

    /**
     * 客户端处理：更新界面上的进度条与预计时间。
     *
     * @param message 进度消息
     */
    public static void handle(AstrolabeProgressMessage message) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> AstrolabeScreen.updateProgress(message));
    }

    /** @return 搜索目标类型 */
    public SearchKind kind() {
        return kind;
    }

    /** @return 搜索目标 ID */
    public ResourceLocation targetId() {
        return targetId;
    }

    /** @return 已扫描百分比 */
    public int percent() {
        return percent;
    }

    /** @return 预计剩余秒数 */
    public int etaSeconds() {
        return etaSeconds;
    }
}
