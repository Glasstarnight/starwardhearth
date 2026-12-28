package com.glasstarnight.starwardhearth.stargazing;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.guide.GuideService;
import com.glasstarnight.starwardhearth.guide.GuideStep;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.glasstarnight.starwardhearth.stat.ModStats;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

/**
 * 服务端侧的观星入口校验。
 *
 * <p>观星模式是纯客户端状态，服务端本来不需要知道；这里的职责是**补授「首次观星」进度，
 * 并按夜空可传送星核数判定「开妆镜也」**——抬头右键这类客户端输入服务端读不到，只能由客户端发一条
 * {@code StargazeEnterMessage} 告知。服务端收到后按 {@link StargazeEntryRules} 重新校验一遍
 * （站在已激活星核上 + 抬头过阈值 + 不蹲下），通过才授予，避免被随意发包刷进度。</p>
 *
 * <p>校验失败一律静默：观星本身已经在客户端开始了，服务端没有任何东西需要回滚或拒绝。</p>
 */
public final class StargazeEntryHandler {

    /** 「开妆镜也」的门槛：夜空里可传送的星星数量（不含引路星）。 */
    private static final int MAKEUP_MIRROR_STARS = 20;

    /** 日志记录器：观星进入是事件级，按项目约定用 debug。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 工具类，禁止实例化。 */
    private StargazeEntryHandler() {
    }

    /**
     * 处理客户端发来的「我进入观星了」请求。
     *
     * @param player 发来请求的服务端玩家
     */
    public static void handle(ServerPlayer player) {
        BlockPos corePos = StargazeEntryRules.coreUnderFoot(player);
        if (corePos == null) {
            return;
        }
        // 与客户端入口同一份规则：位置 / 姿态任何一条不满足都不授予
        if (!StargazeEntryRules.canEnter(player, player.serverLevel(), corePos)) {
            return;
        }
        LOGGER.debug("[StarwardHearth] 观星入口进度校验通过：玩家 {}，星核 {}",
                player.getGameProfile().getName(), corePos.toShortString());
        // 进入观星按“服务端校验通过”的次数计：与首次观星进度不同，重复进入也要累加，且不受 guide 开关影响
        ModStats.award(player, ModStats.STARGAZING_ENTERED);
        GuideService.award(player, GuideStep.STARGAZE);
        StarRegistryData stars = StarRegistryData.get(player.serverLevel());
        int teleportable = stars.teleportableStarCount(
                player.getUUID(), player.getGameProfile().getName(),
                player.level().dimension().location(),
                Config.teleportCrossDimensionEnabled, corePos);
        if (teleportable >= MAKEUP_MIRROR_STARS) {
            GuideService.award(player, GuideStep.MAKEUP_MIRROR);
        }
    }
}
