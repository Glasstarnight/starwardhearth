package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlock;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：请求打开某台星核的改名界面。
 *
 * <p>为什么“打开界面”要由客户端先发起：改名只允许“空手 + 蹲下 + 右键”，
 * 而“是否正在观星”是纯客户端状态（服务端不保存观星模式），服务端无从判断。
 * 因此由客户端在通过本地条件（空手蹲下、未在观星）后发这个请求，服务端
 * 再做一次权威校验（空手、距离、星核已激活、星星存在），两者都满足才下发
 * {@link OpenStarRenameMessage} 让客户端弹出输入框。</p>
 *
 * <p>客户端“未在观星”这个条件不构成作弊面：它最多让玩家自己多弹一个输入框，
 * 真正会改变存档内容的是随后的 {@link RenameStarMessage}，那一步仍是服务端权威。</p>
 */
public class OpenStarRenameRequestMessage {

    /** 允许改名的最大距离平方（8 格）：与提交改名时保持同一限制。 */
    private static final double MAX_DISTANCE_SQUARED = 64.0D;

    /** 请求改名的星核坐标。 */
    private final BlockPos corePos;

    /**
     * 构造改名请求。
     *
     * @param corePos 星核坐标
     */
    public OpenStarRenameRequestMessage(BlockPos corePos) {
        this.corePos = corePos.immutable();
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public OpenStarRenameRequestMessage(FriendlyByteBuf buffer) {
        this(buffer.readBlockPos());
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeBlockPos(corePos);
    }

    /**
     * 服务端主线程处理：校验通过后下发打开改名界面的消息。
     *
     * @param message         改名请求
     * @param contextSupplier 网络上下文
     */
    public static void handle(OpenStarRenameRequestMessage message,
                              Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            apply(player, message.corePos);
        }
        context.setPacketHandled(true);
    }

    /**
     * 权威校验：空手、距离、星核状态、星星是否登记，全部通过才打开界面。
     *
     * @param player  发起请求的服务端玩家
     * @param corePos 星核坐标
     */
    private static void apply(ServerPlayer player, BlockPos corePos) {
        // 命名台只在空手时可用：手里拿着东西的右键属于物品逻辑，不是改名
        if (!player.getMainHandItem().isEmpty()) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.rename.empty_hand"), true);
            return;
        }

        // 改名必须发生在星核旁边，挡住伪造坐标的远程改界面
        if (player.blockPosition().distSqr(corePos) > MAX_DISTANCE_SQUARED) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.rename.too_far"), true);
            return;
        }

        ServerLevel level = player.serverLevel();
        BlockState state = level.getBlockState(corePos);
        // 星核被拆 / 结构被解除后不再允许改名
        if (!state.is(ModBlocks.STAR_CORE.get()) || !state.getValue(StarCoreBlock.ACTIVATED)) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.rename.unavailable"), true);
            return;
        }

        StarRegistryData data = StarRegistryData.get(level);
        StarEntry entry = data.star(level, corePos);
        if (entry == null) {
            // 兼容旧存档：星核已激活但活跃索引里没有它，补登记一次。
            // 复用 StarCoreBlock#registerStar，与激活路径完全一致（含兜底认领 + 激活者视同记录者）
            if (level.getBlockEntity(corePos) instanceof StarCoreBlockEntity core) {
                // 旧存档的星核可能没有拥有者：兜底认领，否则它会变成谁都改不了名的无主星核
                core.claimBy(player.getGameProfile().getName(),
                        player.getGameProfile().getId().toString());
                StarCoreBlock.registerStar(level, corePos, core, player);
            }
            entry = data.star(level, corePos);
        }
        if (entry == null) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.rename.no_star"), true);
            return;
        }

        // 领域开关：注册表里被显式关掉的星星，界面复选框预置为不勾
        boolean domainEnabled = !data.isDomainDisabled(entry.id());
        ModNetwork.sendToPlayer(player,
                new OpenStarRenameMessage(corePos, entry.owner(), entry.customName(),
                        entry.publicFlag(), domainEnabled));
    }
}
