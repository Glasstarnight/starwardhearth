package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.meteor.MeteorEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 流星的金色粒子（纯客户端生成）。
 *
 * <p><b>为什么必须放 client 包且由 {@code if (level.isClientSide)} 守护调用：</b>
 * 本类引用了 {@link Minecraft} / {@link ParticleEngine} 等客户端专属类，专用服务器上
 * 根本没有这些类；调用方（{@code MeteorEntity#tick}）只在 {@code isClientSide} 分支里
 * 进入本类的方法，服务端永远执行不到对客户端类的解析，因此不会在服务器上崩。</p>
 *
 * <p><b>为什么走 {@code ParticleEngine#createParticle} 而不是 {@code Level#addParticle}：</b>
 * 1.20.1 的 {@code ClientLevel} 在内部有一道“距相机 32 格即丢弃”的闸门，而流星经常在
 * 玩家 32 格以外划过——走 {@code addParticle} 会让高空尾迹整段消失。
 * {@code createParticle} 位于闸门之下，不受距离限制（与 {@link StarTeleportEffect}
 * 同一条结论，详见该类的完整注释）。</p>
 *
 * <p>粒子颜色：萤石主色（暖金），主体用可自定义颜色的尘埃粒子（{@link DustParticleOptions}），
 * 随机混入少量末地烛提亮，让尾迹更接近“萤石被拖碎”的感觉。数量与开关都读本机配置。</p>
 */
public final class MeteorClientEffects {

    /**
     * 萤石色尘埃粒子：暖金（#FFD959 附近）。
     *
     * <p><b>scale 0.55</b>：原来是 1.2，一颗就有半米大，糊成一团雾——那读起来是
     * "烟"，不是"擦出来的火星"。现在是小而碎的星屑，才配得上光带的柔。</p>
     */
    private static final DustParticleOptions GLOWSTONE_DUST =
            new DustParticleOptions(new Vector3f(1.0F, 0.85F, 0.35F), 0.55F);

    /** 尾迹散布半径（格）：流星本体周围多大范围内撒粒子。 */
    private static final double TRAIL_SPREAD = 0.35D;

    /** 迸发散布半径（格）：落地一瞬粒子从命中点炸开的范围。 */
    private static final double IMPACT_SPREAD = 0.8D;

    /** 工具类，禁止实例化。 */
    private MeteorClientEffects() {
    }

    /**
     * 每 tick 的金色尾迹（随流星本体移动持续生成）。
     *
     * <p>仅在客户端调用（调用方已保证 {@code isClientSide}）；数量取配置
     * {@code meteor.trailParticleCount}，0 或总开关关闭时不生成。</p>
     *
     * @param meteor 流星本体（用于取位置与速度）
     */
    public static void spawnTrailParticles(MeteorEntity meteor) {
        int count = Config.meteorTrailParticleCount;
        if (!Config.meteorTrailParticlesEnabled || count <= 0) {
            return;
        }
        ParticleEngine engine = Minecraft.getInstance().particleEngine;
        ClientLevel level = Minecraft.getInstance().level;
        if (engine == null || level == null) {
            return;
        }
        RandomSource random = level.random;
        Vec3 motion = meteor.getDeltaMovement();
        Vec3 pos = meteor.position();
        // 本刻走过的这一段：上一刻的位置 → 此刻的位置。
        // 粒子撒在**这段路上**而不是撒在头上，于是天上留下一串原地悬停、慢慢淡去
        // 的火星（余韵）；撒在头上 + 向后飘只会得到一团跟着流星跑的雾。
        Vec3 from = pos.subtract(motion);
        for (int i = 0; i < count; i++) {
            double along = random.nextDouble();
            double ox = (random.nextDouble() - 0.5D) * 2.0D * TRAIL_SPREAD;
            double oy = (random.nextDouble() - 0.5D) * 2.0D * TRAIL_SPREAD;
            double oz = (random.nextDouble() - 0.5D) * 2.0D * TRAIL_SPREAD;
            // 初速几乎为零：留在原地，靠重力与寿命自然落下、淡出
            double vx = (random.nextDouble() - 0.5D) * 0.02D;
            double vy = (random.nextDouble() - 0.5D) * 0.02D;
            double vz = (random.nextDouble() - 0.5D) * 0.02D;
            engine.createParticle(GLOWSTONE_DUST,
                    from.x + motion.x * along + ox,
                    from.y + motion.y * along + oy,
                    from.z + motion.z * along + oz,
                    vx, vy, vz);
        }
        // 随机混一颗末地烛：亮白色的点缀，避免尾迹颜色过于单调
        if (random.nextInt(8) == 0) {
            engine.createParticle(ParticleTypes.END_ROD, pos.x, pos.y, pos.z, 0.0D, 0.0D, 0.0D);
        }
    }

    /**
     * 命中帧的金色迸发（落地或击中玩家的一瞬）。
     *
     * <p>仅在客户端调用；数量取配置 {@code meteor.impactParticleCount}，
     * 0 或总开关关闭时不生成。</p>
     *
     * @param hitPos 命中点（世界坐标）
     */
    public static void spawnImpactBurst(Vec3 hitPos) {
        int count = Config.meteorImpactParticleCount;
        if (!Config.meteorTrailParticlesEnabled || count <= 0) {
            return;
        }
        ParticleEngine engine = Minecraft.getInstance().particleEngine;
        ClientLevel level = Minecraft.getInstance().level;
        if (engine == null || level == null) {
            return;
        }
        RandomSource random = level.random;
        for (int i = 0; i < count; i++) {
            double ox = (random.nextDouble() - 0.5D) * 2.0D * IMPACT_SPREAD;
            double oy = (random.nextDouble() - 0.5D) * 2.0D * IMPACT_SPREAD;
            double oz = (random.nextDouble() - 0.5D) * 2.0D * IMPACT_SPREAD;
            // 四散：速度方向随机、幅度压低——是"星屑簌簌落下"，不是"炸开"
            double vx = (random.nextDouble() - 0.5D) * 0.22D;
            double vy = random.nextDouble() * 0.18D;
            double vz = (random.nextDouble() - 0.5D) * 0.22D;
            engine.createParticle(GLOWSTONE_DUST,
                    hitPos.x + ox, hitPos.y + oy, hitPos.z + oz, vx, vy, vz);
        }
        if (count > 0) {
            // 迸发中心加一小撮末地烛，让“闪光”更醒目
            engine.createParticle(ParticleTypes.END_ROD, hitPos.x, hitPos.y, hitPos.z, 0.0D, 0.05D, 0.0D);
        }
    }
}
