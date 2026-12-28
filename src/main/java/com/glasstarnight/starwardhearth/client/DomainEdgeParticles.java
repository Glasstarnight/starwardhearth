package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.StarwardHearth;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

/**
 * 客户端「星引领域边界」的星尘提示（纯视觉，零服务端规则）。
 *
 * <p><b>为什么只做世界粒子、不做 HUD</b>：领域是温和区，提示不该像低血量那样占着屏幕；
 * 用空气里多出来的金色微尘表达“星光正在变薄”。而且它天然不受界面 / F1 / 观察者模式影响，
 * 也不和现有的星核悬停框、建造预览抢位置。</p>
 *
 * <p><b>三种形态，按边界方向与是否飞行切换</b>：</p>
 * <ul>
 *     <li><b>水平边界（走路 / 游泳 / 飞行都算）</b>：在“离玩家最近的那一点”两侧画**一小段**
 *         星尘弧（固定约 14 格弧长），不画整圈——整圈读起来像一条引导线，反而喧宾夺主；</li>
 *     <li><b>竖直边界 + 没在飞</b>（缩域风味把半高压小、或玩家正往上爬）：改画星核上方 /
 *         下方那个水平截面上的一圈点，越过它才是出界；</li>
 *     <li><b>竖直边界 + 飞行</b>：只认 {@code getAbilities().flying}（不把鞘翅 / 骑乘算进来），
 *         改成玩家周围的体积尘埃——飞行时朝哪看都不确定，只有“包围感”靠得住。水平边界
 *         飞行时不做体积尘埃（太散、没有指向性），仍用那段短弧。</li>
 * </ul>
 *
 * <p><b>棱角上怎么做</b>：玩家飞到“水平圆周 + 上下盖”同时贴边的角落时，两种形态按
 * {@code ClientDomainBounds.Result#verticalShare()} 的占比混合（余量越小占比越高），
 * 而不是逐 tick 比大小二选一——后者会让两种粒子各占一半，看起来像两种都没生成。</p>
 *
 * <p>飞行与非飞行之间用 {@link #flyingWeight} 在约 0.6 秒内平滑切换，起降瞬间不会突然换
 * 一套粒子；颜色沿用流星尾迹的暖金，与“星引 / 落星簇 / 流星形态”同源。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DomainEdgeParticles {

    /** 边界星尘的暖金色（与 {@code MeteorFormClient} 的尾迹同色）。 */
    private static final DustParticleOptions STAR_DUST =
            new DustParticleOptions(new Vector3f(1.0F, 0.85F, 0.35F), 1.1F);

    /** 水平边界的星尘弧只画玩家附近这一小段（弧长，格）。 */
    private static final double EDGE_ARC_LENGTH = 14.0D;

    /** 弧线张角上限（弧度）：领域被缩得很小时别画成半圈。 */
    private static final double EDGE_ARC_MAX = Math.toRadians(90.0D);

    /** 弧线在竖直方向上的散布（相对玩家身体中心，格）。 */
    private static final double EDGE_VERTICAL = 1.5D;

    /** 飞行尘埃的水平散布半径（格）。 */
    private static final double FLY_SPREAD_HORIZONTAL = 9.0D;

    /** 飞行尘埃的竖直散布半径（格）。 */
    private static final double FLY_SPREAD_VERTICAL = 6.0D;

    /** 当前“飞行形态”的权重：0 = 全程非飞行形态，1 = 全是体积尘埃。 */
    private static double flyingWeight;

    /** 工具类，禁止实例化。 */
    private DomainEdgeParticles() {
    }

    /**
     * 客户端 tick：先算最近边界，再按形态撒星尘。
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
            flyingWeight = 0.0D;
            ClientDomainBounds.clear();
            return;
        }
        // 边界几何只在有提示可给时才算；关掉总开关时它自己会返回 null
        ClientDomainBounds.tick(player);
        ClientDomainBounds.Result bounds = ClientDomainBounds.current();
        if (bounds == null) {
            flyingWeight = 0.0D;
            return;
        }
        ClientLevel level = minecraft.level;
        ParticleEngine engine = minecraft.particleEngine;
        if (level == null || engine == null) {
            return;
        }
        // 只认创造飞行（以及领域授予飞行后的飞行状态）：鞘翅滑翔 / 骑乘不算
        double target = player.getAbilities().flying ? 1.0D : 0.0D;
        flyingWeight = DomainBoundsMath.flyingWeightStep(flyingWeight, target);
        RandomSource random = level.random;
        // 飞行时移动快：弧线 / 体积尘埃都加密一点，避免“看到了但一瞬间就过去”
        int count = DomainBoundsMath.particleCount(bounds.progress(), flyingWeight);
        // 颜色按风味给的 color 现算一次：同一颗星的整段星尘用同一个颜色
        DustParticleOptions dust = dustOf(bounds.color());
        for (int i = 0; i < count; i++) {
            // 棱角上按占比混合两种形态，而不是逐 tick 二选一——
            // 否则水平与竖直余量只差零点几格时，两种粒子各自只剩一半，像“都没生成”
            if (random.nextDouble() < bounds.verticalShare()) {
                if (flyingWeight > 0.0D && random.nextDouble() < flyingWeight) {
                    // 飞行 + 竖直边界：体积尘埃（水平边界时它太散，不用）
                    spawnFlyingDust(engine, random, player, dust);
                } else {
                    // 竖直边界 + 没在飞：上下盖的水平截面
                    spawnVerticalEdge(engine, random, player, bounds, dust);
                }
            } else {
                // 水平边界（走路 / 游泳 / 飞行都算）：玩家附近的短弧
                spawnEdgeArc(engine, random, player, bounds, dust);
            }
        }
    }

    /**
     * 在水平边界上画一小段星尘弧（以“从星核指向玩家”的方位为中心）。
     *
     * <p>弧长固定（约 {@link #EDGE_ARC_LENGTH} 格）而不是固定角度：半径 64 与 128 的领域，
     * 玩家眼前那一段看起来一样长，不会因为领域大就变成一条绕远路的光带。</p>
     *
     * @param engine 粒子引擎
     * @param random 随机源
     * @param player 客户端玩家
     * @param bounds 最近边界
     * @param dust   这一轮使用的星尘颜色
     */
    private static void spawnEdgeArc(ParticleEngine engine, RandomSource random, LocalPlayer player,
                                     ClientDomainBounds.Result bounds, DustParticleOptions dust) {
        double radius = bounds.radius();
        double arc = Math.min(EDGE_ARC_MAX, EDGE_ARC_LENGTH / radius);
        double baseAngle = Math.atan2(bounds.outwardZ(), bounds.outwardX());
        double angle = baseAngle + (random.nextDouble() - 0.5D) * arc;
        double x = bounds.center().getX() + 0.5D + Math.cos(angle) * radius;
        double z = bounds.center().getZ() + 0.5D + Math.sin(angle) * radius;
        // 悬在玩家身体高度附近：走路时视平线扫过去就能看到，不必低头找地面
        double y = player.getY() + player.getBbHeight() * 0.5D
                + (random.nextDouble() - 0.5D) * 2.0D * EDGE_VERTICAL;
        createDust(engine, random, x, y, z, true, dust);
    }

    /**
     * 在竖直边界（星核上方 / 下方的水平截面）上撒一粒星尘。
     *
     * @param engine 粒子引擎
     * @param random 随机源
     * @param player 客户端玩家
     * @param bounds 最近边界
     * @param dust   这一轮使用的星尘颜色
     */
    private static void spawnVerticalEdge(ParticleEngine engine, RandomSource random, LocalPlayer player,
                                          ClientDomainBounds.Result bounds, DustParticleOptions dust) {
        // 玩家在星核上方就画上盖，否则画下盖——越过它才是出界
        double planeY = bounds.center().getY()
                + (player.getY() >= bounds.center().getY()
                ? bounds.verticalHalf() : -bounds.verticalHalf());
        // 圆盘内均匀取点：距离用 sqrt，否则粒子会往圆心堆
        double distance = bounds.radius() * Math.sqrt(random.nextDouble());
        double angle = random.nextDouble() * Math.PI * 2.0D;
        double x = bounds.center().getX() + 0.5D + Math.cos(angle) * distance;
        double z = bounds.center().getZ() + 0.5D + Math.sin(angle) * distance;
        double y = planeY + (random.nextDouble() - 0.5D);
        createDust(engine, random, x, y, z, true, dust);
    }

    /**
     * 在玩家周围的体积里撒一粒星尘（飞行 + 竖直边界）。
     *
     * @param engine 粒子引擎
     * @param random 随机源
     * @param player 客户端玩家
     * @param dust   这一轮使用的星尘颜色
     */
    private static void spawnFlyingDust(ParticleEngine engine, RandomSource random, LocalPlayer player,
                                        DustParticleOptions dust) {
        double x = player.getX() + (random.nextDouble() * 2.0D - 1.0D) * FLY_SPREAD_HORIZONTAL;
        double y = player.getY() + player.getBbHeight() * 0.5D
                + (random.nextDouble() * 2.0D - 1.0D) * FLY_SPREAD_VERTICAL;
        double z = player.getZ() + (random.nextDouble() * 2.0D - 1.0D) * FLY_SPREAD_HORIZONTAL;
        createDust(engine, random, x, y, z, false, dust);
    }

    /**
     * 生成一粒星尘，偶尔混一颗末地烛提亮。
     *
     * @param engine      粒子引擎
     * @param random      随机源
     * @param x           位置 X
     * @param y           位置 Y
     * @param z           位置 Z
     * @param driftingUp  是否带一点上飘速度（体积尘埃不需要，读数才稳定）
     * @param dust        星尘颜色（风味 color 或默认暖金）
     */
    private static void createDust(ParticleEngine engine, RandomSource random, double x, double y, double z,
                                   boolean driftingUp, DustParticleOptions dust) {
        // 几乎静止：星尘“挂在”边界上，不会立刻散开成雾
        double vy = driftingUp ? 0.006D + random.nextDouble() * 0.012D : 0.004D;
        engine.createParticle(dust, x, y, z,
                (random.nextDouble() - 0.5D) * 0.01D, vy, (random.nextDouble() - 0.5D) * 0.01D);
        // 偶尔混一颗末地烛提亮，避免一条纯色微尘线发闷
        if (random.nextInt(6) == 0) {
            engine.createParticle(ParticleTypes.END_ROD, x, y, z, 0.0D, 0.0D, 0.0D);
        }
    }

    /**
     * 把风味的颜色转成星尘粒子选项；没有颜色时用默认暖金。
     *
     * <p>颜色在客户端现算：服务端只下发 0xRRGGBB 一个整数，不需要在协议里再定义一套
     * 粒子参数。每 tick 新建一次即可（最多 10 粒），不做缓存。</p>
     *
     * @param color 0xRRGGBB；{@code -1} = 默认暖金
     * @return 星尘粒子选项
     */
    private static DustParticleOptions dustOf(int color) {
        if (color < 0) {
            return STAR_DUST;
        }
        DomainBoundsMath.Rgb rgb = DomainBoundsMath.rgbOf(color);
        return new DustParticleOptions(new Vector3f(rgb.r(), rgb.g(), rgb.b()), 1.1F);
    }
}
