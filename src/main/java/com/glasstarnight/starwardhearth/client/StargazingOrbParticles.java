package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.StarwardHearth;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.List;

/**
 * 客户端「星影球」的星尘漩涡粒子（纯视觉，零服务端规则）。
 *
 * <p><b>当前渲染已关闭（暂不对外开放）</b>：{@link ClientStargazingOrb#RENDERING_ENABLED} 为
 * {@code false}，本类 tick 直接早退，不再撒任何粒子。</p>
 *
 * <p><b>为什么加粒子</b>：星影球改成潮涌核心激活态式后，笼子 + 核心的几何已经能表达「激活」，
 * 但潮涌核心原版还有向上飘的能量粒子。这里给每颗星影球撒少量向上飘的暖金星尘，让球体周围
 * 多一层「能量在流转」的氛围，不至于只是一个静止旋转的笼子。粒子天然不占界面、不影响玩法，
 * 与星引领域边界粒子（{@link DomainEdgeParticles}）同源同色。</p>
 *
 * <p><b>生成节奏</b>：每颗球每 tick 以 0.1 概率撒一粒（约 2 粒/秒），位置在球心
 * ±0.3 格的立方体内随机；向上飘 0.02~0.03 格/tick，横向略漂移 0.01 格/tick，
 * 寿命由原版粒子引擎控制（{@code END_ROD} 默认约 40 tick，{@code Dust} 约 20 tick）。
 * 偶尔（1/6）混一颗末地烛提亮，避免一条纯色微尘线发闷——直接复用
 * {@link DomainEdgeParticles} 已验证的配色与混搭模式。</p>
 *
 * <p><b>过滤与渲染器一致</b>：距离超过 48 格的球不撒（{@link StargazingOrbRenderer#RENDER_DISTANCE}）；
 * 观星中只跳过「自己正在用的那台星核」上方那颗球，其他玩家 / 其他星核照常撒。</p>
 *
 * <p><b>纯客户端</b>：只读 {@link ClientStargazingOrb#orbs()} 的本地索引，不发网络包、
 * 不碰方块状态。多个客户端各撒各的，互不影响。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StargazingOrbParticles {

    /** 星尘暖金色（与 {@code DomainEdgeParticles} / 流星尾迹同色，尺寸略小让球周围不喧宾夺主）。 */
    private static final DustParticleOptions STAR_DUST =
            new DustParticleOptions(new Vector3f(1.0F, 0.85F, 0.35F), 0.8F);

    /** 每颗球每 tick 撒一粒星尘的概率：0.1 ≈ 每秒 2 粒。 */
    private static final double SPAWN_CHANCE = 0.1D;

    /** 粒子生成位置相对球心的水平散布半径（格）。 */
    private static final double SPREAD_HORIZONTAL = 0.3D;

    /** 粒子生成位置相对球心的竖直散布半径（格）。 */
    private static final double SPREAD_VERTICAL = 0.4D;

    /** 粒子向上飘的基础速度（格/tick）。 */
    private static final double RISE_BASE = 0.02D;

    /** 粒子向上飘的随机附加速度上限（格/tick）。 */
    private static final double RISE_JITTER = 0.01D;

    /** 粒子横向漂移的速度幅度（格/tick）。 */
    private static final double DRIFT = 0.01D;

    /** 偶尔混一颗末地烛提亮的概率（1/6，与 {@code DomainEdgeParticles#createDust} 一致）。 */
    private static final int END_ROD_CHANCE = 6;

    /** 渲染距离（格）：与 {@link StargazingOrbRenderer} 保持一致，远处球不撒粒子。 */
    private static final double RENDER_DISTANCE = 48.0D;

    /** 渲染距离的平方，避免每帧开方。 */
    private static final double RENDER_DISTANCE_SQ = RENDER_DISTANCE * RENDER_DISTANCE;

    /** 工具类，禁止实例化。 */
    private StargazingOrbParticles() {
    }

    /**
     * 客户端 tick：为附近每颗星影球以低概率撒一粒向上飘的暖金星尘。
     *
     * @param event 客户端 tick 事件
     */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        // 星影球暂不对外开放：渲染关闭时不撒任何星尘粒子
        if (!ClientStargazingOrb.RENDERING_ENABLED) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return;
        }
        List<ClientStargazingOrb.Orb> orbs = ClientStargazingOrb.orbs();
        if (orbs.isEmpty()) {
            return;
        }
        ClientLevel level = minecraft.level;
        ParticleEngine engine = minecraft.particleEngine;
        if (level == null || engine == null) {
            return;
        }
        RandomSource random = level.random;
        // 观星中只跳过「自己正在用的那台星核」上方那颗球，与渲染器一致
        BlockPos activeCore = StargazingClient.isActive() ? StargazingClient.corePos() : null;
        for (ClientStargazingOrb.Orb orb : orbs) {
            if (activeCore != null && activeCore.equals(orb.corePos())) {
                continue;
            }
            // 距离裁剪：远处球不撒粒子，省引擎开销
            double dx = orb.centerX() - player.getX();
            double dy = orb.centerY() - player.getY();
            double dz = orb.centerZ() - player.getZ();
            if (dx * dx + dy * dy + dz * dz > RENDER_DISTANCE_SQ) {
                continue;
            }
            if (random.nextDouble() >= SPAWN_CHANCE) {
                continue;
            }
            spawnDust(engine, random, orb.centerX(), orb.centerY(), orb.centerZ());
        }
    }

    /**
     * 在球心附近撒一粒向上飘的暖金星尘，偶尔混一颗末地烛提亮。
     *
     * @param engine 粒子引擎
     * @param random 随机源
     * @param cx     球心世界 X
     * @param cy     球心世界 Y
     * @param cz     球心世界 Z
     */
    private static void spawnDust(ParticleEngine engine, RandomSource random,
                                  double cx, double cy, double cz) {
        double x = cx + (random.nextDouble() * 2.0D - 1.0D) * SPREAD_HORIZONTAL;
        double y = cy + (random.nextDouble() * 2.0D - 1.0D) * SPREAD_VERTICAL;
        double z = cz + (random.nextDouble() * 2.0D - 1.0D) * SPREAD_HORIZONTAL;
        double vy = RISE_BASE + random.nextDouble() * RISE_JITTER;
        double vx = (random.nextDouble() - 0.5D) * DRIFT;
        double vz = (random.nextDouble() - 0.5D) * DRIFT;
        engine.createParticle(STAR_DUST, x, y, z, vx, vy, vz);
        // 偶尔混一颗末地烛提亮，避免一条纯色微尘线发闷（与 DomainEdgeParticles 同款）
        if (random.nextInt(END_ROD_CHANCE) == 0) {
            engine.createParticle(ParticleTypes.END_ROD, x, y, z, 0.0D, 0.0D, 0.0D);
        }
    }
}
