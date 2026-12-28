package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.effect.ModEffects;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.glasstarnight.starwardhearth.network.ReleaseMeteorFormMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

/**
 * 客户端「流星形态」：金色尾迹 + 蹲键解除。
 *
 * <p>服务端只负责速度与伤害结算（{@code event/MeteorFormHandler}），客户端负责两件
 * 纯表现 / 纯输入的事：</p>
 * <ol>
 *     <li><b>尾迹粒子</b>：处于「星云滑行」且还在空中时，每 tick 在玩家身上撒一小撮暖金尘埃
 *         （与流星事件同一套配色），让人一眼看出“我正在以流星形态坠落”；开关与数量读本机配置，
 *         多人游戏里各看各的。**不再混入末地烛**：它的白色大粒子在玩家眼前频繁刷新非常晃眼，
 *         且玩家自己正贴着粒子源，比远处的流星更容易触发不适。</li>
 *     <li><b>蹲键解除</b>：检测物理蹲键的**按下沿**并发 {@link ReleaseMeteorFormMessage}。
 *         刚获得效果的前 {@link #GRACE_TICKS} 个 tick 不响应——玩家可能还按着用来退出观星的
 *         那一下蹲键，立刻解除会让“高空投放”变成一个陷阱。</li>
 * </ol>
 *
 * <p>粒子必须走 {@code ParticleEngine#createParticle}：{@code ClientLevel#addParticle} 有
 * “距相机 32 格即丢弃”的闸门，而这是本地玩家、本来就在相机附近，但两者统一按同一条路走，
 * 以后调整相机距离时不会突然失效。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MeteorFormClient {

    /** 获得效果后的保护期（tick）：这段时间内不响应蹲键，避免“退出观星那一蹲”把形态解掉。 */
    private static final int GRACE_TICKS = 10;

    /** 尾迹粒子相对玩家身体中心的散布半径（格）。 */
    private static final double TRAIL_SPREAD = 0.35D;

    /** 萤石色尘埃粒子：与流星事件同色（暖金），让“流星形态”在视觉上同源。 */
    private static final DustParticleOptions GLOWSTONE_DUST =
            new DustParticleOptions(new Vector3f(1.0F, 0.85F, 0.35F), 1.2F);

    /** 是否已经发过解除请求（效果消失后复位），防止一帧内重复发包。 */
    private static boolean releaseSent;

    /** 上一 tick 蹲键是否按住（用于取“按下沿”）。 */
    private static boolean shiftHeld;

    /** 已持有流星形态的 tick 数（用于跳过刚获得效果的保护期）。 */
    private static int formTicks;

    /** 工具类，禁止实例化。 */
    private MeteorFormClient() {
    }

    /**
     * 客户端 tick：尾迹粒子 + 蹲键解除。
     *
     * @param event 客户端 tick 事件
     */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            reset();
            return;
        }
        if (!player.hasEffect(ModEffects.NEBULA_GLIDE.get())) {
            // 效果结束（落地 / 解除 / 超时）：复位所有一次性状态
            reset();
            return;
        }
        formTicks++;

        boolean shift = minecraft.options != null && minecraft.options.keyShift.isDown();
        if (shift && !shiftHeld && !releaseSent && formTicks > GRACE_TICKS) {
            // 只认按下沿：按住不放不会连续发包；服务端重复处理也无害
            releaseSent = true;
            ModNetwork.sendToServer(new ReleaseMeteorFormMessage());
        }
        shiftHeld = shift;

        if (!player.onGround() && Config.guidingTrailParticlesEnabled) {
            spawnTrailParticles(player);
        }
    }

    /**
     * 在玩家身上撒金色尾迹粒子（纯客户端，数量读本机配置）。
     *
     * @param player 客户端玩家
     */
    private static void spawnTrailParticles(LocalPlayer player) {
        int count = Config.guidingTrailParticleCount;
        if (count <= 0) {
            return;
        }
        ParticleEngine engine = Minecraft.getInstance().particleEngine;
        ClientLevel level = Minecraft.getInstance().level;
        if (engine == null || level == null) {
            return;
        }
        RandomSource random = level.random;
        Vec3 motion = player.getDeltaMovement();
        // 身体中心略高于脚：粒子在腰部附近散开，看起来像“整个人在燃烧”
        double centerY = player.getY() + player.getBbHeight() * 0.5D;
        for (int i = 0; i < count; i++) {
            double ox = (random.nextDouble() - 0.5D) * 2.0D * TRAIL_SPREAD;
            double oy = (random.nextDouble() - 0.5D) * 2.0D * TRAIL_SPREAD;
            double oz = (random.nextDouble() - 0.5D) * 2.0D * TRAIL_SPREAD;
            // 尾迹向上飘：与下落方向相反，形成“被自己拖在身后”的观感
            double vx = -motion.x * 0.12D + (random.nextDouble() - 0.5D) * 0.03D;
            double vy = -motion.y * 0.12D + (random.nextDouble() - 0.5D) * 0.03D;
            double vz = -motion.z * 0.12D + (random.nextDouble() - 0.5D) * 0.03D;
            engine.createParticle(GLOWSTONE_DUST,
                    player.getX() + ox, centerY + oy, player.getZ() + oz, vx, vy, vz);
        }
    }

    /**
     * 复位一次性状态（玩家离开世界 / 效果结束时）。
     */
    private static void reset() {
        releaseSent = false;
        shiftHeld = false;
        formTicks = 0;
    }
}
