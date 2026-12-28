package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：提交星星的新名字与新公有标志。
 *
 * <p>客户端只负责“把输入框里的文本与公有开关状态送上来”，名字的清洗（长度、控制字符）、
 * 星星是否还存在、玩家是否还在星核旁边、是否有改名 / 切公有的权限，全部由服务端判定；
 * 成功后服务端广播新的星空数据，所有在场玩家的缓存与标签同步更新。</p>
 *
 * <p>改名与切公有是两个可分别配置的权限（{@code Config.renameOwnerOnly} / {@code shareOwnerOnly}）：
 * 服务端分别校验——改名被禁止但允许切公有，或反之，都按对应配置放行或拒绝。领域开关沿用
 * 改名权限（{@code renameOwnerOnly}），不单独设配置项。</p>
 *
 * <p>清洗后为空的提交一律视为“保持原名”，直接忽略（客户端界面本身也不会为空名发包），
 * 因此不存在“把名字清空、变成无名星引”的路径。</p>
 */
public class RenameStarMessage {

    /** 网络包中名字字段的最大字符数（比保存上限宽松，超出部分在清洗时截断）。 */
    private static final int MAX_FIELD_LENGTH = 128;

    /** 允许改名的最大距离平方（8 格）：防止伪造坐标远程改别人的星星名字。 */
    private static final double MAX_DISTANCE_SQUARED = 64.0D;

    /** 被重命名的星星绑定的星核坐标。 */
    private final BlockPos corePos;

    /** 玩家输入的新名字；清洗后为空表示“保持原名”。 */
    private final String name;

    /** 玩家提交的新公有标志。 */
    private final boolean publicFlag;

    /** 玩家提交的新领域开关（true = 开启）。 */
    private final boolean domainEnabled;

    /**
     * 构造改名请求。
     *
     * @param corePos       星核坐标
     * @param name          新名字（空串表示保持原名）
     * @param publicFlag    新公有标志
     * @param domainEnabled 新领域开关
     */
    public RenameStarMessage(BlockPos corePos, String name, boolean publicFlag, boolean domainEnabled) {
        this.corePos = corePos.immutable();
        this.name = name == null ? "" : name;
        this.publicFlag = publicFlag;
        this.domainEnabled = domainEnabled;
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public RenameStarMessage(FriendlyByteBuf buffer) {
        this(buffer.readBlockPos(), buffer.readUtf(MAX_FIELD_LENGTH), buffer.readBoolean(),
                buffer.readBoolean());
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeBlockPos(corePos);
        buffer.writeUtf(name, MAX_FIELD_LENGTH);
        buffer.writeBoolean(publicFlag);
        buffer.writeBoolean(domainEnabled);
    }

    /**
     * 服务端主线程处理：校验并写入新名字与新公有标志。
     *
     * @param message         改名请求
     * @param contextSupplier 网络上下文
     */
    public static void handle(RenameStarMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            apply(player, message.corePos, message.name, message.publicFlag, message.domainEnabled);
        }
        context.setPacketHandled(true);
    }

    /**
     * 执行改名 / 切公有 / 开关领域：距离校验 → 权限校验 → 清洗名字 → 写入注册表 → 广播。
     *
     * @param player        发起请求的服务端玩家
     * @param corePos       星核坐标
     * @param rawName       玩家输入的名字
     * @param publicFlag    玩家提交的新公有标志
     * @param domainEnabled 玩家提交的新领域开关
     */
    private static void apply(ServerPlayer player, BlockPos corePos, String rawName, boolean publicFlag,
                              boolean domainEnabled) {
        // 改名必须发生在星核旁边：正常流程是蹲下右键，这里挡住伪造坐标的远程改名
        if (player.blockPosition().distSqr(corePos) > MAX_DISTANCE_SQUARED) {
            player.displayClientMessage(Component.translatable("message.starwardhearth.rename.too_far"), true);
            return;
        }

        ServerLevel level = player.serverLevel();
        StarRegistryData data = StarRegistryData.get(level);
        StarEntry current = data.star(level, corePos);
        if (current == null) {
            player.displayClientMessage(Component.translatable("message.starwardhearth.rename.failed"), true);
            return;
        }

        String uuid = player.getGameProfile().getId().toString();
        String name = player.getGameProfile().getName();
        boolean isOwner = current.isOwnedBy(uuid, name);

        // 权限分别校验：改名与切公有各有一个独立开关（与 Waystones 的 owner 权限一致），
        // 领域开关沿用改名权限
        String sanitized = StarEntry.sanitize(rawName);
        // 名字“变了”= 提交了非空、且与当前自定义名不同的名字。界面已挡住“输入 == 当前显示名”，
        // 这里再用自定义名兜底一次：防御伪造包，也避免把空名固化成无名星引。
        boolean nameChanged = !sanitized.isEmpty() && !sanitized.equals(current.customName());
        boolean publicChanged = publicFlag != current.publicFlag();
        // 领域开关：注册表里记为“关闭”的星星，界面复选框是空着的
        boolean currentDomainEnabled = !data.isDomainDisabled(current.id());
        boolean domainChanged = domainEnabled != currentDomainEnabled;

        if (nameChanged && Config.renameOwnerOnly && !isOwner) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.rename.not_owner"), true);
            return;
        }
        if (publicChanged && Config.shareOwnerOnly && !isOwner) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.share.not_owner"), true);
            return;
        }
        // 领域开关沿用“仅所有者可改名”的权限（作者确认不新增独立配置项）
        if (domainChanged && Config.renameOwnerOnly && !isOwner) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.rename.not_owner"), true);
            return;
        }

        // 执行实际修改：名字与公有标志分别处理，互不干扰。
        // 注意写两份：星核方块实体是权威（星星信息随方块走），活跃索引是它的镜像。
        boolean applied = false;
        StarCoreBlockEntity core = level.getBlockEntity(corePos) instanceof StarCoreBlockEntity be ? be : null;
        if (nameChanged) {
            if (core != null) {
                core.setStarName(sanitized);
            }
            applied |= data.rename(level, corePos, sanitized);
        }
        if (publicChanged) {
            if (core != null) {
                core.setStarPublic(publicFlag);
            }
            applied |= data.setPublic(level, corePos, publicFlag);
        }
        if (domainChanged) {
            // 领域开关只存在注册表里（不依赖区块），方块实体不需要同步；每次激活都会被重置为开
            applied |= data.setDomainEnabled(current.id(), domainEnabled);
            // 但悬停框的净结果里有“有没有领域”这一层：注册表改完必须刷新一次显示数据，
            // 否则切了领域开关后，蹲下的「最终效果」还是旧的
            if (core != null) {
                core.refreshDisplay();
            }
        }

        if (!applied) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.rename.unchanged"), true);
            return;
        }

        // 名字 / 公有标志变了：重新按可见性广播星空数据，客户端标签与可见性立刻更新。
        // 动作栏不再播报改名 / 公有化的成功文案——名字标签与星空可见性本身就是反馈
        ModNetwork.sync(level);
    }
}
