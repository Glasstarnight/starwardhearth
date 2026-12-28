package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.Config;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import javax.annotation.Nullable;

/**
 * 传送暖金粒子（纯客户端生成）。
 *
 * <p>由 {@code StarTeleportEffectMessage} 在收到“起点 + 落点”坐标后调用，
 * 在本地世界的这两处各撒一圈暖金色粒子。**服务端不生成任何粒子**，
 * 所以粒子数量、是否生成完全取决于本机配置（{@code Config.teleportArrivalParticleCount} /
 * {@code teleportDepartureParticleCount} / {@code teleportParticlesEnabled}）——
 * 同一个服务器里每个玩家看到的效果可以各不相同。</p>
 *
 * <p><b>为什么直接调 {@code ParticleEngine#createParticle}，而不用 {@code Level#addParticle}
 * 或 {@code Level#addAlwaysVisibleParticle}：</b></p>
 * <p>1.20.1 在 {@code ClientLevel#addParticleInternal} 里有一道**相机距离闸门**：
 * {@code camera.getPosition().distanceToSqr(x, y, z) > 1024.0}（32 格）就直接丢弃，
 * 粒子连创建都不会发生。相机位置只在每帧渲染时更新，收到传送特效包时它还停在**出发点**，
 * 落点动辄上百格，于是 128 颗全被丢掉——这就是“落点看不到粒子”反复出现的根因。</p>
 * <p>实测两条上层路径都不管用：服务端 {@code sendParticles(overrideLimiter = true)} 与客户端
 * {@code addAlwaysVisibleParticle} 最终都走同一道闸门（1.20.1 的该方法并没有真正跳过距离判断）。
 * {@code ParticleEngine#createParticle} 位于 {@code ClientLevel} **之下**，闸门在它上面，
 * 因此不受距离、也不受“粒子特效：最少”画质设置影响，是唯一可靠的方式。</p>
 */
public final class StarTeleportEffect {

    /**
     * 暖金色：与领域边界星尘、流星尾迹、星影球星尘同一套色值。
     *
     * <p><b>为什么仍用 {@code ParticleTypes.PORTAL} 而不是尘埃粒子：</b>
     * 原版传送粒子的动效（短寿命、无重力、沿初速移动、随寿命淡出）与尺寸都由
     * {@code PortalParticle} 决定；它的 {@code generic_*} 贴图本身是白色符纹，
     * 紫色只是粒子顶点色乘出来的，所以创建后 {@link Particle#setColor} 一次就能换成暖金，
     * 动效与体量和原先完全一致（此前试过换成 {@code DustParticleOptions}：粒子会受重力下落、
     * 寿命与尺寸也不同，观感偏离原版）。</p>
     */
    private static final float WARM_GOLD_RED = 1.0F;

    /** 暖金色绿通道（见 {@link #WARM_GOLD_RED}）。 */
    private static final float WARM_GOLD_GREEN = 0.85F;

    /** 暖金色蓝通道（见 {@link #WARM_GOLD_RED}）。 */
    private static final float WARM_GOLD_BLUE = 0.35F;

    /** 水平散布半径（格）。 */
    private static final double SPREAD_HORIZONTAL = 0.5D;

    /** 竖直散布半径（格）。 */
    private static final double SPREAD_VERTICAL = 1.0D;

    /** 初速范围（格/tick）。 */
    private static final double SPEED = 0.1D;

    /** 粒子中心相对脚部位置的抬升（取身体中心）。 */
    private static final double BODY_OFFSET = 1.0D;

    /** 日志记录器：排查“粒子没出现”时确认收包、本机开关与实际创建数量。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 工具类，禁止实例化。 */
    private StarTeleportEffect() {
    }

    /**
     * 在收到的位置上各生成一圈暖金粒子（数量取自本机配置）。
     *
     * <p>两个参数都可能为 {@code null}：跨维度传送时服务端把“起点”只发给出发维度、
     * “落点”只发给到达维度，因此本客户端永远只会收到自己所在世界的那一半
     * （同维度传送则两半都收到）。为空即表示“这一半不在你的世界”，跳过即可。</p>
     *
     * @param origin      起点（玩家脚部坐标）；没有这一半时为 {@code null}
     * @param destination 落点（玩家脚部坐标）；没有这一半时为 {@code null}
     */
    public static void spawn(@Nullable Vec3 origin, @Nullable Vec3 destination) {
        // 本机配置关掉粒子就什么都不做（服务端不再有这个开关，纯看客户端）
        if (!Config.teleportParticlesEnabled) {
            LOGGER.debug("[StarwardHearth] 收到传送特效，但本机配置已关闭粒子（particlesEnabled = false）");
            return;
        }
        int departure = spawnBurst(origin, Config.teleportDepartureParticleCount);
        int arrival = spawnBurst(destination, Config.teleportArrivalParticleCount);
        LOGGER.debug("[StarwardHearth] 传送粒子：起点 {} 颗 / 落点 {} 颗（配置 {}/{}），落点 {}",
                departure, arrival,
                Config.teleportDepartureParticleCount, Config.teleportArrivalParticleCount,
                destination == null ? "不在本维度" : String.format("%.1f, %.1f, %.1f",
                        destination.x, destination.y, destination.z));
    }

    /**
     * 在单个位置撒一圈暖金粒子。
     *
     * @param center 中心（玩家脚部坐标）；为 {@code null} 表示这一半不在本维度
     * @param count  粒子数量（配置值，0 表示不生成）
     * @return 实际创建成功的粒子数，便于日志排查
     */
    private static int spawnBurst(@Nullable Vec3 center, int count) {
        // 这一半不在本维度 / 数量为 0：直接跳过。
        // 注意 0 不能交给原版粒子接口当“关闭”，必须在客户端自己判掉
        if (center == null || count <= 0) {
            return 0;
        }
        double x = center.x;
        double y = center.y;
        double z = center.z;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        ParticleEngine engine = minecraft.particleEngine;
        if (level == null || engine == null) {
            return 0;
        }
        RandomSource random = level.random;
        int created = 0;
        for (int i = 0; i < count; i++) {
            // 位置：在“身体中心”周围的扁球形范围内均匀撒点
            double offsetX = (random.nextDouble() - 0.5D) * 2.0D * SPREAD_HORIZONTAL;
            double offsetY = (random.nextDouble() - 0.5D) * 2.0D * SPREAD_VERTICAL;
            double offsetZ = (random.nextDouble() - 0.5D) * 2.0D * SPREAD_HORIZONTAL;
            // 速度：轻微四散，避免一坨粒子原地不动
            double speedX = (random.nextDouble() - 0.5D) * 2.0D * SPEED;
            double speedY = (random.nextDouble() - 0.5D) * 2.0D * SPEED;
            double speedZ = (random.nextDouble() - 0.5D) * 2.0D * SPEED;
            // 直接交给粒子引擎：createParticle 内部会 makeParticle + add，
            // 绕开 ClientLevel 那道“距相机 32 格即丢弃”的闸门（闸门在引擎之上）
            Particle particle = engine.createParticle(ParticleTypes.PORTAL,
                    x + offsetX, y + BODY_OFFSET + offsetY, z + offsetZ,
                    speedX, speedY, speedZ);
            if (particle != null) {
                // 贴图是白色符纹，紫色全来自顶点色——覆写为暖金即保留原动效只换颜色
                particle.setColor(WARM_GOLD_RED, WARM_GOLD_GREEN, WARM_GOLD_BLUE);
                created++;
            }
        }
        return created;
    }
}
