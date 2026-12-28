package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlock;
import com.glasstarnight.starwardhearth.guide.GuideService;
import com.glasstarnight.starwardhearth.guide.GuideStep;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.glasstarnight.starwardhearth.stat.ModStats;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.NetworkEvent;
import org.slf4j.Logger;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * 客户端 → 服务端：请求记录（发现）一台非公有的星引。
 *
 * <p>触发条件在客户端 {@code StarCoreBlock#use} 里判定：玩家右键了一台「已激活但本地缓存里
 * 没有」的星核——那说明它是一台私有且自己尚未记录的星引，于是发本包让服务端权威记录。</p>
 *
 * <p>服务端校验：距离、星核仍激活、星星在注册表、星星确为非公有、玩家不是所有者、尚未记录。
 * 全部通过才写入“已记录”集合并广播同步；记录是永久单向的，之后无论星引公有 / 私有如何变化，
 * 该玩家都始终看得见、用得上它（与 Waystones 的“已发现”路径点一致）。</p>
 *
 * <p>为什么“记录”要单独走一个包而不是在 {@code StarCoreBlock#use} 的服务端分支里就地做：
 * “是否已记录 / 是否所有者 / 是否公有”这些判断客户端拿不到（私有星不在它的缓存里），
 * 且右键交互在客户端先执行、可能短路服务端，因此把记录做成“客户端发请求、服务端权威处理”
 * 的独立链路最干净。</p>
 */
public class DiscoverStarRequestMessage {

    /**
     * 日志记录器：记录请求是低频的用户动作，但“为什么回了这句话”只靠动作栏看不出来，
     * 因此每次请求都把判断依据与最终分支写成一行 {@code debug}（见项目日志约定：
     * 事件级、可能刷屏的排查信息一律 debug）。
     */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 允许记录的最大距离平方（8 格）：与改名保持一致，挡住伪造坐标的远程记录。 */
    private static final double MAX_DISTANCE_SQUARED = 64.0D;

    /** 待记录的星核坐标（玩家当前维度）。 */
    private final BlockPos corePos;

    /**
     * 构造记录请求。
     *
     * @param corePos 星核坐标
     */
    public DiscoverStarRequestMessage(BlockPos corePos) {
        this.corePos = corePos.immutable();
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public DiscoverStarRequestMessage(FriendlyByteBuf buffer) {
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
     * 服务端主线程处理：校验并记录。
     *
     * @param message         记录请求
     * @param contextSupplier 网络上下文
     */
    public static void handle(DiscoverStarRequestMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            apply(player, message.corePos);
        }
        context.setPacketHandled(true);
    }

    /**
     * 权威校验并记录：距离 → 星核状态 → 星星存在 → 非公有 → 非所有者 → 未记录。
     *
     * @param player  发起请求的服务端玩家
     * @param corePos 星核坐标
     */
    private static void apply(ServerPlayer player, BlockPos corePos) {
        // 记录必须发生在星核旁边：正常流程是右键星核，这里挡住伪造坐标的远程记录
        if (player.blockPosition().distSqr(corePos) > MAX_DISTANCE_SQUARED) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.discover.too_far"), true);
            return;
        }

        ServerLevel level = player.serverLevel();
        BlockState state = level.getBlockState(corePos);
        // 星核被拆 / 结构被解除后无法记录
        if (!state.is(ModBlocks.STAR_CORE.get()) || !state.getValue(StarCoreBlock.ACTIVATED)) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.discover.unavailable"), true);
            return;
        }

        StarRegistryData data = StarRegistryData.get(level);
        StarEntry entry = data.star(level, corePos);
        if (entry == null) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.discover.no_star"), true);
            return;
        }

        // 这颗星被**你自己**忽略（灰显）或从星空移除过：右键星核本身就是“让它回来”的意图，
        // 直接恢复显示并说明，而不是回一句与本状态无关的“无需记录”。
        // 移除的星不下发，客户端缓存里没有它，所以会走到这里；灰显的星仍下发，一般走不到，
        // 但保留判断防止缓存未同步时出现同样的误会。
        UUID playerId = player.getGameProfile().getId();
        String playerUuid = playerId.toString();
        String playerName = player.getGameProfile().getName();
        boolean owned = entry.isOwnedBy(playerUuid, playerName);
        boolean discovered = data.hasDiscovered(playerId, entry.id());
        boolean ignored = data.isIgnored(playerId, entry.id());
        boolean hidden = data.isHidden(playerId, entry.id());
        // 把“服务端此刻怎么看待这颗星”一次性写清楚：下一次再出现“提示不对”时，
        // 这一行就能直接判断是客户端没发包、还是服务端分支走错（忽略与隐藏分开打，
        // 因为 isIgnored 对隐藏在表里的星也会返回 true，只看它分不清两种状态）。
        LOGGER.debug("[StarwardHearth] 记录请求：{} 右键星核 {}（身份 {}，公有 {}，本人 {}，已记录 {}，灰显 {}，隐藏 {}）",
                playerName, corePos.toShortString(), entry.id(),
                entry.publicFlag(), owned, discovered, ignored, hidden);
        if (ignored) {
            data.setIgnored(playerId, entry.id(), false);
            data.setHidden(playerId, entry.id(), false);
            // 忽略 / 隐藏位进了快照指纹，这次同步只会重发本人的星空
            ModNetwork.sync(level);
            LOGGER.debug("[StarwardHearth] 记录请求命中恢复分支：清掉 {} 对星核 {} 的灰显与隐藏",
                    playerName, entry.id());
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.discover.restored_from_ignore"), true);
            return;
        }

        // 已经公有的星引无需记录（所有玩家本来就看得到）
        if (entry.publicFlag()) {
            LOGGER.debug("[StarwardHearth] 记录请求落到公有分支：星核 {} 已是公有", entry.id());
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.discover.already_public"), true);
            return;
        }

        // 所有者天然看得见自己的星引，不需要“记录”自己
        if (owned) {
            // 走到这里说明：服务端认为这颗星对自己可见（本人拥有），但个人视图里没有忽略 / 隐藏记录。
            // 正常情况下自己的星一定在客户端快照里，不该触发记录请求——这条日志专门抓这种不一致。
            LOGGER.debug("[StarwardHearth] 记录请求落到本人分支：{} 拥有星核 {}，但个人视图里没有它的忽略 / 隐藏记录",
                    playerName, entry.id());
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.discover.own_star"), true);
            return;
        }

        // 按**星核身份**记录（不是坐标）：星核被拆掉重建会换新身份，旧记录自然失效
        if (data.discover(playerId, entry.id())) {
            // 记录成功：重新按可见性广播，该玩家现在能看到这颗星。
            // 动作栏不播报成功——星空里当场多出这颗星就是反馈
            ModNetwork.sync(level);
            LOGGER.debug("[StarwardHearth] 记录请求记录成功：{} 记下了星核 {}", playerName, entry.id());
            // 引导：第一次记录别人的星引（私有星引从"看不见"变成"永远看得见"的关键规则）
            GuideService.award(player, GuideStep.DISCOVER);
            // 统计：只数真正新增的记录；恢复灰显 / 重复记录 / 公有 / 自己的星都在前面的分支返回了
            ModStats.award(player, ModStats.STAR_DISCOVERED);
        } else {
            LOGGER.debug("[StarwardHearth] 记录请求落到重复记录分支：{} 早已记录星核 {}", playerName, entry.id());
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.discover.already_discovered"), true);
        }
    }
}
