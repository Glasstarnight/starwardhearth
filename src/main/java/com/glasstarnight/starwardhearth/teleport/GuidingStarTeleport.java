package com.glasstarnight.starwardhearth.teleport;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.api.StarwardHearthEvents;
import com.glasstarnight.starwardhearth.event.MeteorFormHandler;
import com.glasstarnight.starwardhearth.star.GuidingStarEntry;
import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import javax.annotation.Nullable;

/**
 * 引路星传送的服务端权威逻辑。
 *
 * <p>与 {@link StarTeleportHandler}（传送到星核）的区别：引路星指向的是**占星仪搜到的
 * 世界结构坐标**，那里没有星核可以“站在上面”，也没有星引注册表记录，因此校验链与落点搜索
 * 都不一样。两条链路共用移动玩家 / 预热区块 / 广播音效粒子等底层动作。</p>
 *
 * <p>流程：</p>
 * <ol>
 *     <li>校验引路星总开关、目标维度可解析、跨维度开关、是否仍站在星核上；</li>
 *     <li>预热目标坐标所在区块（落点搜索要读高度图）；</li>
 *     <li>按引路星记录里的 {@link LandingMode} 找落点：
 *         <b>触地</b> {@link LandingSite#findFromAbove} /
 *         <b>高空</b> {@link LandingSite#findSkyDrop}；</li>
 *     <li>移动玩家；高空模式额外施加「星云滑行」（流星形态），触地模式直接站在地面上；</li>
 *     <li><b>不结算任何代价</b>：引路星不是星核，没有“规范 / 不规范”之分——引星失谐只属于
 *         星核传送（{@code StarTeleportHandler}），引路星是占星仪的奖励功能，落地不扣血、
 *         不给虚弱、也不给「重力絮乱」；</li>
 *     <li>起点 / 落点音效与粒子广播，与普通传送完全一致。</li>
 * </ol>
 */
public final class GuidingStarTeleport {

    /** 日志记录器：出问题时确认是“哪个模式、哪个落点、哪一步拒绝的”。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 工具类，禁止实例化。 */
    private GuidingStarTeleport() {
    }

    /**
     * 处理一次“传送到引路星”的请求。
     *
     * @param player  发起请求的服务端玩家
     * @param guiding 服务端保存的引路星记录（已确认是该玩家的、且身份与请求一致）
     */
    public static void attempt(ServerPlayer player, GuidingStarEntry guiding) {
        TeleportFailure failure = TeleportGate.checkEnabled(
                Config.guidingStarEnabled, TeleportFailure.GUIDING_DISABLED);
        if (failure != null) {
            failure.send(player);
            return;
        }
        ServerLevel originLevel = player.serverLevel();
        MinecraftServer server = player.getServer();
        ServerLevel targetLevel = server == null ? null : StarTeleportHandler.resolveLevel(server, guiding.dimension());
        if (targetLevel == null) {
            TeleportFailure.GUIDING_DIMENSION_UNREACHABLE.send(player);
            return;
        }

        boolean crossDimension = targetLevel != originLevel;
        failure = TeleportGate.checkCrossDimension(crossDimension, Config.teleportCrossDimensionEnabled,
                TeleportFailure.CROSS_DIMENSION_DENIED);
        if (failure != null) {
            failure.send(player);
            return;
        }

        // 与普通传送同一套“必须站在已激活星核上”规则：引路星也是观星中点出来的，
        // 玩家应当仍站在自己那台星引上，否则等于凭空传送
        failure = TeleportGate.checkStandingCore(Config.teleportRequireStandingOnCore,
                StarTeleportHandler.findStandingCore(player) != null, TeleportFailure.NEED_STANDING_CORE);
        if (failure != null) {
            failure.send(player);
            return;
        }

        // 先让目标坐标所在区块在内存里：触地搜索要读高度图，高空搜索也要读地形
        StarTeleportHandler.warmUpTargetChunk(targetLevel, guiding.pos());

        Vec3 site = findLandingSite(targetLevel, guiding);
        if (site == null) {
            (guiding.mode() == LandingMode.SKY
                    ? TeleportFailure.GUIDING_NO_SKY_SPACE
                    : TeleportFailure.GUIDING_NO_SAFE_LANDING).send(player);
            return;
        }

        // 记下出发位置：传送后要在起点也留一份音效与粒子
        Vec3 origin = player.position();
        BlockPos fromPos = player.blockPosition();
        if (!StarTeleportHandler.moveTo(player, targetLevel, site)) {
            TeleportFailure.WORLD_RULE_DENIED.send(player);
            return;
        }

        // 落地处理：触地模式按“已经站在地上”处理；高空模式交给流星形态接管下落
        Vec3 arrival = player.position();
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        if (guiding.mode() == LandingMode.SKY) {
            player.setOnGround(false);
            MeteorFormHandler.applyForm(player);
        } else {
            player.setOnGround(true);
        }

        // 引路星落地不结算任何代价：它不是星核，没有“规范 / 不规范”之分（见类注释）

        // 音效 / 粒子广播 / 首次传送进度：与普通传送共用同一套收尾（见 TeleportCompletion）
        int notified = TeleportCompletion.announceAndAward(player, originLevel, origin, targetLevel, site);
        // 对外只读通知：移动 / 落地形态 / 表现都结算完之后发（引路星不是星核，无星核费用）
        TeleportCompletion.postCompleted(player,
                StarwardHearthEvents.StarTeleportCompleted.Kind.GUIDING_STAR,
                originLevel, fromPos, targetLevel, guiding.id());
        LOGGER.debug("[StarwardHearth] 引路星传送：{} → {}（{}，维度 {}，落点 {} → {}，跨维度 {}，"
                        + "已向 {} 名玩家广播传送特效）",
                player.getGameProfile().getName(), guiding.displayName().getString(),
                guiding.targetId(), guiding.dimension(), site, arrival,
                crossDimension ? "是" : "否", notified);
    }

    /**
     * 按引路星的落点方式找投放位置。
     *
     * <p>触地模式在目标周围自上而下找第一个安全落点；高空模式在目标周围取随机点、
     * 送到地表上方配置高度处，之后由玩家竖直坠落。找不到时返回 {@code null}，
     * 由调用方拒绝传送（宁可失败，也不把玩家丢进虚空 / 岩浆）。</p>
     *
     * @param targetLevel 目标维度
     * @param guiding     引路星记录
     * @return 落点；没有可用位置时为 {@code null}
     */
    @Nullable
    private static Vec3 findLandingSite(ServerLevel targetLevel, GuidingStarEntry guiding) {
        if (guiding.mode() == LandingMode.SKY) {
            return LandingSite.findSkyDrop(targetLevel, guiding.pos(), Config.guidingHorizontalSpread,
                    Config.guidingSkyHeight, targetLevel.random);
        }
        return LandingSite.findFromAbove(targetLevel, guiding.pos(), Config.guidingGroundScanRadius);
    }
}
