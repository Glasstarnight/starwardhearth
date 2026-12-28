package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.network.DiscoverStarRequestMessage;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.glasstarnight.starwardhearth.network.OpenStarRenameRequestMessage;
import com.glasstarnight.starwardhearth.network.SetStarIgnoredMessage;
import com.glasstarnight.starwardhearth.star.StarKey;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import javax.annotation.Nullable;

/**
 * 改名与记录的客户端闸门。
 *
 * <p>两条本地规则在发给服务端之前先挡住，省一次往返、也避免玩家点了没反应：</p>
 * <ol>
 *     <li>观星模式下不允许改名——观星是纯客户端视觉状态，必须退出观星（离开星核）后再改；</li>
 *     <li>其它情况统一发 {@link OpenStarRenameRequestMessage}，由服务端再校验
 *         空手、距离、星核状态与星星是否登记。</li>
 * </ol>
 *
 * <p>另承担“记录（发现）”的客户端判定：右键一台「已激活但本地缓存里没有」的星核，
 * 说明它是私有且自己尚未记录的星引，发 {@link DiscoverStarRequestMessage} 让服务端权威记录。
 * 该判定基于 {@link ClientStarCache}——服务端只下发“可见”的星星，缓存里没有 = 不可见。</p>
 *
 * <p><b>同一次右键不要发两条请求</b>：{@link #recordIfHidden} 对同一台星核的重复判定会吞掉
 * 第二次——同一游戏刻内精确拦、隔一两个 tick 的快速重复用 500ms 时间窗兜底。两下都发时，
 * 后一条会把「已恢复显示」盖成「这是你自己的星引」。</p>
 */
public final class StarRenameClient {

    /** 日志记录器：每次右键星核都会走“是否要记录”的判定，debug 级记录缓存状态与是否发包。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * 上一次处理「记录请求」判定时的客户端游戏刻。
     *
     * <p>用来识别“同一刻内被调用两次”的情况：右键偶尔会让 {@code StarCoreBlock#use} 在同一 tick
     * 里进来两次（两下都在客户端拿到新快照之前），第一下已经发出记录请求、服务端已经恢复，
     * 第二下再发就会在“已恢复”的状态下回一句“这是你自己的星引”，把恢复提示盖掉。
     * 同一刻、同一台星核只处理一次。</p>
     */
    private static long lastDiscoverTick = Long.MIN_VALUE;

    /** 上一次处理判定时的星核坐标（与游戏刻一起判断是不是同一台）。 */
    @Nullable
    private static BlockPos lastDiscoverPos;

    /** 上一次处理判定时的维度 ID：坐标相同、世界不同的两台星核要分开算。 */
    @Nullable
    private static ResourceLocation lastDiscoverDimension;

    /** 上一次发出记录请求的墙钟时间（毫秒）：与游戏刻一起做重复保护。 */
    private static long lastDiscoverAt;

    /**
     * 同一台星核重复记录请求的保护窗口（毫秒）。
     *
     * <p>同一刻内的重复由 {@link #lastDiscoverTick} 精确拦住；这一层兜“隔了一两个 tick 的快速
     * 双击”——那种情况两下都还在客户端收到新快照之前，同样会让第二下回“这是你自己的星引”。</p>
     */
    private static final long DISCOVER_REPEAT_GUARD_MS = 500L;

    /** 工具类，禁止实例化。 */
    private StarRenameClient() {
    }

    /**
     * 客户端请求改名（由 {@code StarCoreBlock#use} 在“空手 + 蹲下 + 右键”时调用）。
     *
     * @param corePos 星核坐标
     */
    public static void request(BlockPos corePos) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (StargazingClient.isActive()) {
            // 观星中右键星核本来就不该被解释成改名，这里只说清原因
            if (player != null) {
                player.displayClientMessage(
                        Component.translatable("message.starwardhearth.rename.in_stargazing"), true);
            }
            return;
        }
        ModNetwork.sendToServer(new OpenStarRenameRequestMessage(corePos));
    }

    /**
     * 客户端判定是否该“记录”这台星核，需要记录时发请求并返回 {@code true}。
     *
     * <p>判定依据：这台星核在本地星空缓存里找不到（服务端只下发可见的星星），
     * 意味着它是私有且自己尚未记录的星引。此判定对“是否空手、是否蹲下、是否站在星核上”
     * 一视同仁——符合“右键（无论是否空手）其星核来记录它”。</p>
     *
     * @param pos 星核坐标
     * @return 已发出记录请求返回 {@code true}；否则 {@code false}
     */
    public static boolean recordIfHidden(BlockPos pos) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return false;
        }
        ResourceLocation dimension = player.level().dimension().location();
        // 缓存里有 = 可见（公有 / 自己的 / 已记录），无需记录。
        // 但如果它被**自己灰显**过，右键顺手恢复显示：不占用这次右键，观星 / 改名照常继续，
        // 玩家不需要额外记一个按键才能把它变回来。
        // 这里只按坐标反查一次（contains + keyAt 各遍历一遍是多余的）。
        StarKey key = ClientStarCache.keyAt(dimension, pos);
        boolean visible = key != null;
        boolean gazing = StargazingClient.isActive();
        // 客户端游戏刻：同一刻内被调两次时，两次的值相同（日志里也带着它，便于对照）。
        long tick = player.level().getGameTime();
        // 每次右键星核都留一条 debug：能区分“客户端根本没发包”与“服务端走错分支”，
        // 后者才是真的提示不对。
        LOGGER.debug("[StarwardHearth] 右键星核 {}：客户端缓存可见 {}，灰显 {}，观星中 {}，tick {}，{}",
                pos.toShortString(), visible, visible && ClientStarCache.isIgnored(key), gazing, tick,
                visible ? "不发记录请求" : (gazing ? "不发记录请求（观星中）" : "进入记录判定（发请求前先查重）"));
        if (visible) {
            if (ClientStarCache.isIgnored(key)) {
                ModNetwork.sendToServer(new SetStarIgnoredMessage(key.id(),
                        SetStarIgnoredMessage.Action.UNIGNORE));
            }
            return false;
        }
        // 观星模式下右键星核属于“切换星维度”，不该被解释成记录
        if (gazing) {
            return false;
        }
        // 同一台星核的重复记录判定只处理一次：第一下发出后服务端会恢复并重发快照，
        // 第二下若还发，服务端此时已看不到忽略 / 隐藏记录，会回“这是你自己的星引”，
        // 把“已恢复显示”盖掉。同一刻内的重复直接拦，隔一两个 tick 的快速重复用时间窗兜。
        long now = System.currentTimeMillis();
        if (pos.equals(lastDiscoverPos) && dimension.equals(lastDiscoverDimension)
                && (tick == lastDiscoverTick || now - lastDiscoverAt < DISCOVER_REPEAT_GUARD_MS)) {
            LOGGER.debug("[StarwardHearth] 右键星核 {}：重复的记录判定，吞掉（tick {}，距上次 {}ms）",
                    pos.toShortString(), tick, now - lastDiscoverAt);
            // 返回 true 让这次右键到此为止，不再被当成改名 / 观星
            return true;
        }
        ModNetwork.sendToServer(new DiscoverStarRequestMessage(pos));
        lastDiscoverTick = tick;
        lastDiscoverPos = pos.immutable();
        lastDiscoverDimension = dimension;
        lastDiscoverAt = now;
        return true;
    }
}
