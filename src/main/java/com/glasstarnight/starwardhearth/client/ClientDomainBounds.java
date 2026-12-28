package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.domain.DomainGeometry;
import com.glasstarnight.starwardhearth.star.StarKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

/**
 * 客户端「星引领域边界」的几何查询：**我现在离最近的一层庇护边缘还有多远**。
 *
 * <p><b>数据来源</b>：每颗星核的水平半径 / 垂直半高来自服务端的星空快照
 * （{@code SyncStarsMessage} 里每颗星带的两个格数，见 {@link ClientStarCache#boundsOf}），
 * 客户端**不自己乘等级与配置**——风味会把几何按倍率放大 / 缩小，而那个倍率只存在于
 * 服务端与数据包里；直接用服务端算好的格数，整合包怎么改风味都不会漂移，
 * 也不依赖星核所在区块是否加载。</p>
 *
 * <p><b>只对“看得见的星引”提示</b>：快照本来就按玩家可见性过滤（自己 + 公有 + 已记录），
 * 别人的私有领域不会出现在这里，也不会泄露它的坐标——这与“星空里看不见那颗星”一致。</p>
 *
 * <p><b>多领域重叠时取“最近的一层边界”</b>：不做并集几何（精确解既复杂、收益也低）。
 * 走出 A 但仍在 B 里时，提示会换到 B——语义是“这颗星的庇护结束了”，
 * 对星引这种“每颗星都有自己的名字”的东西比“你彻底没庇护了”更贴切。</p>
 *
 * <p>本类只负责算与缓存，不画任何东西；渲染交给 {@link DomainEdgeParticles}。</p>
 */
public final class ClientDomainBounds {

    /** 本 tick 算出来的最近边界；没有可提示的领域时为 {@code null}。 */
    @Nullable
    private static Result result;

    /** 工具类，禁止实例化。 */
    private ClientDomainBounds() {
    }

    /**
     * 一个“最近边界”快照（不可变）。
     *
     * @param center        领域中心（星核方块坐标）
     * @param radius        水平半径（格）
     * @param verticalHalf  垂直半高（格）
     * @param remaining     到最近边界的余量（格，&gt; 0 表示还在庇护里）
     * @param progress      提示强度（0~1，已做平滑；0 = 离边界还远）
     * @param outwardX      从星核指向玩家的水平单位向量 X（水平边界的最近点方向）
     * @param outwardZ      从星核指向玩家的水平单位向量 Z
     * @param verticalShare 竖直形态的占比（0 = 全画水平弧线，1 = 全画竖直形态）——玩家在
     *                      水平的“棱角”上时两个余量都很紧，按谁更近连续分配，避免逐 tick
     *                      在两种形态之间来回跳、每种都只剩一半
     * @param color         边界星尘的颜色（0xRRGGBB）；{@code -1} = 用默认暖金
     */
    public record Result(BlockPos center, int radius, int verticalHalf, double remaining,
                         double progress, double outwardX, double outwardZ, double verticalShare,
                         int color) {
    }

    /**
     * 每 tick 重算一次（由 {@link DomainEdgeParticles} 在客户端 tick 里调用）。
     *
     * <p>只读客户端缓存、不做区块访问：星核区块没加载、玩家在几百格外，
     * 边界几何照样有效。</p>
     *
     * @param player 客户端玩家；{@code null} 表示已离开世界
     */
    public static void tick(@Nullable LocalPlayer player) {
        result = null;
        if (!Config.domainHintEnabled || player == null) {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || StargazingClient.isActive()) {
            // 观星时玩家在天上看星空，边界星尘会干扰画面
            return;
        }
        ResourceLocation dimension = level.dimension().location();
        double px = player.getX();
        double py = player.getY();
        double pz = player.getZ();
        Result best = null;
        for (StarKey key : ClientStarCache.keysIn(dimension)) {
            DomainGeometry geometry = ClientStarCache.boundsOf(key.id());
            if (geometry == null || !geometry.hasDomain()) {
                continue;
            }
            BlockPos center = key.pos();
            // 星核占一格，几何中心取方块中心；与渲染端在圆周上取点用的是同一套坐标
            // 柱状领域：水平与垂直两个方向都要在范围内，余量取更紧的那个
            DomainBoundsMath.Measure measure = DomainBoundsMath.measure(px, py, pz,
                    center.getX(), center.getY(), center.getZ(),
                    geometry.radius(), geometry.verticalHalf());
            double remaining = measure.remaining();
            if (remaining <= 0.0D) {
                // 不在这颗星的领域里：没有“即将失去”可言
                continue;
            }
            double threshold = DomainBoundsMath.threshold(geometry.radius(), geometry.verticalHalf());
            double progress = DomainBoundsMath.progress(remaining, threshold);
            if (progress <= 0.0D) {
                continue;
            }
            if (best == null || remaining < best.remaining()) {
                // 玩家正好在星核正上方时方向会退化：随便给一个，粒子撒在圆周上也不会打结
                DomainBoundsMath.Outward outward = DomainBoundsMath.outward(
                        px - (center.getX() + 0.5D), pz - (center.getZ() + 0.5D));
                best = new Result(center, geometry.radius(), geometry.verticalHalf(),
                        remaining, progress, outward.x(), outward.z(),
                        DomainBoundsMath.verticalShare(measure.horizontal(), measure.vertical(), threshold),
                        ClientStarCache.colorOf(key.id()));
            }
        }
        result = best;
    }

    /**
     * 取本 tick 算出的最近边界。
     *
     * @return 最近边界；玩家不在任何领域内、或离边界还远时返回 {@code null}
     */
    @Nullable
    public static Result current() {
        return result;
    }

    /**
     * 清空结果（退出世界 / 关闭总开关后由粒子端复位用）。
     */
    public static void clear() {
        result = null;
    }

}
