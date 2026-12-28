package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.client.RenameStarScreen;
import com.glasstarnight.starwardhearth.star.StarEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * 服务端 → 客户端：请玩家为某颗星星改名（打开重命名界面）。
 *
 * <p>由“蹲下 + 右键已激活星核”触发。服务端先确认那颗星确实存在，再把
 * “创建者 + 自定义名 + 公有标志 + 领域开关”原样下发；界面上的“当前名字”由客户端按自己的
 * 语言拼装，因此不同语言的客户端看到的是各自语言的默认名。公有标志用于预置界面上
 * “公有 / 私有”开关，领域开关用于预置“星引领域”复选框。</p>
 */
public class OpenStarRenameMessage {

    /** 网络包中名字字段的最大字符数。 */
    private static final int MAX_FIELD_LENGTH = 64;

    /** 被重命名的星星绑定的星核坐标。 */
    private final BlockPos corePos;

    /** 星星创建者名字（用于拼“XX的星引”）。 */
    private final String owner;

    /** 玩家自定义名字；空串表示尚未自定义。 */
    private final String customName;

    /** 星星当前的公有标志（true = 公有）。 */
    private final boolean publicFlag;

    /** 星星当前的领域开关（true = 开着）。 */
    private final boolean domainEnabled;

    /**
     * 构造打开重命名界面的消息。
     *
     * @param corePos       星核坐标
     * @param owner         创建者名字
     * @param customName    自定义名字（可为空串）
     * @param publicFlag    当前公有标志
     * @param domainEnabled 当前领域开关
     */
    public OpenStarRenameMessage(BlockPos corePos, String owner, String customName, boolean publicFlag,
                                 boolean domainEnabled) {
        this.corePos = corePos.immutable();
        this.owner = owner == null ? "" : owner;
        this.customName = customName == null ? "" : customName;
        this.publicFlag = publicFlag;
        this.domainEnabled = domainEnabled;
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public OpenStarRenameMessage(FriendlyByteBuf buffer) {
        this(buffer.readBlockPos(), buffer.readUtf(MAX_FIELD_LENGTH),
                buffer.readUtf(MAX_FIELD_LENGTH), buffer.readBoolean(), buffer.readBoolean());
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeBlockPos(corePos);
        buffer.writeUtf(owner, MAX_FIELD_LENGTH);
        buffer.writeUtf(customName, MAX_FIELD_LENGTH);
        buffer.writeBoolean(publicFlag);
        buffer.writeBoolean(domainEnabled);
    }

    /**
     * 在客户端主线程处理：打开重命名界面。
     *
     * <p>用 {@link DistExecutor} 隔离客户端类，专用服务器上不会加载界面与按键相关代码。</p>
     *
     * @param message 打开界面的消息
     */
    public static void handle(OpenStarRenameMessage message) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> RenameStarScreen.open(
                message.corePos,
                new StarEntry(message.corePos, message.owner, message.customName, 1).displayName(),
                message.publicFlag,
                message.domainEnabled));
    }

    /**
     * 获取星核坐标（测试或调试用）。
     *
     * @return 星核坐标
     */
    public BlockPos corePos() {
        return corePos;
    }
}
