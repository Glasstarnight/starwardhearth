package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.multiblock.StructurePreviewService;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：**切换建造预览的候选配方**（蹲下 + 滚轮）。
 *
 * <p>滚轮是纯客户端输入，服务端读不到按键，所以由客户端在“蹲下 + 手持星引之钥”时拦截滚轮并
 * 发这一条。<b>预览已经打开时，客户端传的是预览锚点而不是准星目标</b>——玩家一边摆方块一边
 * 切配方，视线常常不在星核上（见 {@code StructurePreviewInput}）。服务端只做权威处理：
 * 校验目标仍是星核、玩家没走远，然后把该玩家的预览会话序号 +1 或 -1，重新下发预览。</p>
 *
 * <p>重复发送是安全的：没有会话时服务端会先新建（从第 1 份开始），方向只影响已有会话。</p>
 */
public class CycleStructurePreviewMessage {

    /**
     * 允许切换的最大距离（格，按平方比较）。
     *
     * <p>与客户端预览缓存的 32 格存活半径对齐：客户端在这段距离内都算“预览有效”，若服务端
     * 卡在更小的距离（旧值是 8 格），玩家稍微退开一点就会“看得见线框、滚轮却没反应”。</p>
     */
    private static final double MAX_DISTANCE = 32.0D;

    /** 星核坐标（客户端拦截滚轮时的准星目标）。 */
    private final BlockPos pos;

    /** 是否朝下一份切换（{@code false} 表示上一份）。 */
    private final boolean forward;

    /**
     * @param pos     星核坐标
     * @param forward 是否朝下一份切换
     */
    public CycleStructurePreviewMessage(BlockPos pos, boolean forward) {
        this.pos = pos.immutable();
        this.forward = forward;
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public CycleStructurePreviewMessage(FriendlyByteBuf buffer) {
        this.pos = buffer.readBlockPos();
        this.forward = buffer.readBoolean();
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeBlockPos(pos);
        buffer.writeBoolean(forward);
    }

    /**
     * 服务端主线程处理：校验后切换预览会话。
     *
     * @param message         消息
     * @param contextSupplier 网络上下文
     */
    public static void handle(CycleStructurePreviewMessage message,
                              Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            Level level = player.level();
            BlockPos pos = message.pos;
            // 服务端复核：目标必须仍是星核、且玩家没跑远（客户端可能延迟 / 被改包）。
            // 距离与客户端预览 32 格存活半径对齐，避免“线框还在、滚轮却静默失败”。
            boolean valid = level.getBlockState(pos).is(ModBlocks.STAR_CORE.get())
                    && player.distanceToSqr(Vec3.atCenterOf(pos)) <= MAX_DISTANCE * MAX_DISTANCE;
            if (valid) {
                StructurePreviewService.cycle(player, level, pos, message.forward ? 1 : -1);
            }
        }
        context.setPacketHandled(true);
    }
}
