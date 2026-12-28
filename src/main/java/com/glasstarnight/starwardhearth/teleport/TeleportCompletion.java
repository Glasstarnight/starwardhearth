package com.glasstarnight.starwardhearth.teleport;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.api.StarwardHearthEvents;
import com.glasstarnight.starwardhearth.guide.GuideService;
import com.glasstarnight.starwardhearth.guide.GuideStep;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;

import java.util.UUID;

/**
 * 传送成功后的公共收尾：音效 + 粒子广播 + 首次传送进度 + 只读完成事件。
 *
 * <p><b>为什么单独收拢</b>：普通星核、引路星、观星镜三条入口以前各自复制音效 / 粒子 / 进度与
 * 完成事件的发送，新增一种表现或调整广播范围时容易只改一处。这里把公共部分收成两个方法；
 * 各入口仍负责自己的差异（星核风味的离 / 到表现、镜子扣充能与冷却、引路星落点形态与流星形态），
 * 并必须在额外结算完成后才调用 {@link #postCompleted}。</p>
 */
public final class TeleportCompletion {

    /** 工具类，禁止实例化。 */
    private TeleportCompletion() {
    }

    /**
     * 播起点 / 落点音效、广播传送粒子，并授予「第一次传送」进度。
     *
     * @param player      传送成功的玩家
     * @param originLevel 出发维度
     * @param origin      出发坐标
     * @param targetLevel 到达维度
     * @param site        到达坐标
     * @return 收到传送特效广播的玩家数（入口写日志用）
     */
    public static int announceAndAward(ServerPlayer player, ServerLevel originLevel, Vec3 origin,
                                       ServerLevel targetLevel, Vec3 site) {
        if (Config.teleportSoundEnabled) {
            playTravelSound(originLevel, origin);
            playTravelSound(targetLevel, site);
        }
        int notified = ModNetwork.broadcastTeleportEffect(player, originLevel, origin, targetLevel, site);
        // 三条入口共用同一个进度：不论从长按、镜子还是引路星成功传送，都算完成了第一次传送
        GuideService.award(player, GuideStep.TELEPORT);
        return notified;
    }

    /**
     * 发出「传送真正成功」的只读通知。
     *
     * <p>调用方必须在本条入口的所有额外结算（例如观星镜扣充能 / 销毁 / 冷却）完成后再调用，
     * 监听者才看到这与对外承诺的“结算完成后”状态。</p>
     *
     * @param player      传送的玩家
     * @param kind        传送来源
     * @param originLevel 出发维度
     * @param fromPos     出发坐标（传送前的方块位置）
     * @param targetLevel 到达维度
     * @param targetId    目标身份（星核 / 引路星记录 UUID）
     */
    public static void postCompleted(ServerPlayer player, StarwardHearthEvents.StarTeleportCompleted.Kind kind,
                                     ServerLevel originLevel, BlockPos fromPos, ServerLevel targetLevel,
                                     UUID targetId) {
        MinecraftForge.EVENT_BUS.post(new StarwardHearthEvents.StarTeleportCompleted(
                player, kind, originLevel.dimension().location(), fromPos,
                targetLevel.dimension().location(), player.blockPosition(), targetId));
    }

    /**
     * 播放下界传送门“穿越”音效。
     *
     * <p>音量 0.25、只有原版穿门时的一半：起点与落点各播一次，两次叠加已经很显眼，再响就容易盖住
     * 周围环境音；音调保持 1.0 不变。</p>
     *
     * @param level 播放音效所在的服务端维度
     * @param pos   播放位置（玩家脚部坐标）
     */
    private static void playTravelSound(ServerLevel level, Vec3 pos) {
        level.playSound(null, pos.x, pos.y + 1.0D, pos.z, SoundEvents.PORTAL_TRAVEL,
                SoundSource.PLAYERS, 0.25F, 1.0F);
    }
}
