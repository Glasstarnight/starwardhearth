package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.network.GuideRulesPayload;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

/**
 * 客户端缓存：**服务端下发的那一份规则快照**（星引手记的数值来源）。
 *
 * <p>手记界面是纯客户端 GUI，但它印的数值必须是**服务器实际生效的值**：多人服务器上
 * 客户端读自己的 {@code config/starwardhearth-common.toml} 只会得到自己那份配置。
 * 所以服务端在登录 / 换维度 / 重生时下发 {@link GuideRulesPayload}，由本类接收并保存。</p>
 *
 * <p><b>未收到时用本地 Config 兜底</b>：单人游戏、或刚进世界还没收到包的那几帧，
 * 本类的各个 getter 会退回读 {@link Config} 的静态字段——单人游戏里两者完全等价，
 * 不会出现"书里什么都没有"的空白书。</p>
 *
 * <p>本类只被客户端类调用（{@code network/GuideRulesPayload#handle} 用
 * {@code DistExecutor} 隔开），专用服务器不会加载它。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientGuideRules {

    /** 最后一次收到的服务端快照；未收到时为 {@code null}（此时各 getter 回退到本地配置）。 */
    @Nullable
    private static GuideRulesPayload snapshot;

    /** 工具类，禁止实例化。 */
    private ClientGuideRules() {
    }

    /**
     * 退出世界 / 断开连接：丢掉旧快照。
     *
     * <p>换存档或换服务器后，上一台服务器印在书里的数值不该继续显示；新世界登录时
     * {@code ModNetwork#sendTo} 会立刻重新下发。单人游戏丢掉后回到本地配置兜底，同样正确。</p>
     *
     * @param event 客户端断连事件
     */
    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    /**
     * 接收一份新的规则快照（整份替换）。
     *
     * @param payload 服务端下发的最新规则快照
     */
    public static void accept(GuideRulesPayload payload) {
        snapshot = payload;
    }

    /**
     * 清空快照（回到"读本地配置"的兜底状态）。
     *
     * <p>退出世界 / 断开连接时调用：换存档或换服务器后旧的规则值不应继续显示在书里，
     * 新世界登录时会重新下发。</p>
     */
    public static void clear() {
        snapshot = null;
    }

    /** @return 是否已经收到过服务端快照 */
    public static boolean hasSnapshot() {
        return snapshot != null;
    }

    /** @return 长按传送秒数 */
    public static double holdSeconds() {
        // 长按判定实际发生在客户端（读本机配置），所以这里**始终**用本地值：
        // 书里要印的是"你按多久会传送"，而不是服务器那份不参与判定的数字。
        // 快照里仍然带着这个字段，是为了协议字段完整、将来若改成服务端权威可直接切换。
        return Config.teleportHoldSeconds;
    }

    /** @return 引星失谐总开关 */
    public static boolean dissonanceEnabled() {
        return snapshot == null ? Config.teleportDissonanceEnabled : snapshot.dissonanceEnabled();
    }

    /** @return 「重力絮乱」持续秒数 */
    public static int gravitySeconds() {
        return snapshot == null ? Config.teleportGravityDisorderSeconds : snapshot.gravitySeconds();
    }

    /** @return 引星失谐扣血比例 */
    public static double healthCostPercent() {
        return snapshot == null ? Config.teleportHealthCostPercent : snapshot.healthCostPercent();
    }

    /** @return 引星失谐虚弱秒数 */
    public static int weaknessSeconds() {
        return snapshot == null ? Config.teleportWeaknessSeconds : snapshot.weaknessSeconds();
    }

    /** @return 落星簇星尘下限 */
    public static int clusterDustMin() {
        return snapshot == null ? Config.meteorClusterDustMin : snapshot.clusterDustMin();
    }

    /** @return 落星簇星尘上限 */
    public static int clusterDustMax() {
        return snapshot == null ? Config.meteorClusterDustMax : snapshot.clusterDustMax();
    }

    /** @return 落星簇概率（百分比） */
    public static double clusterChance() {
        return snapshot == null ? Config.meteorClusterChance : snapshot.clusterChance();
    }

    /** @return 落星簇掉钥匙概率（百分比） */
    public static double keyFromClusterChance() {
        return snapshot == null ? Config.meteorKeyFromClusterChance : snapshot.keyFromClusterChance();
    }

    /** @return 击中玩家掉钥匙概率（百分比） */
    public static double keyFromImpactChance() {
        return snapshot == null ? Config.meteorKeyFromImpactChance : snapshot.keyFromImpactChance();
    }

    /** @return 流星总开关 */
    public static boolean meteorEnabled() {
        return snapshot == null ? Config.meteorEnabled : snapshot.meteorEnabled();
    }

    /** @return 时间窗起点（dayTime） */
    public static int windowStartTicks() {
        return snapshot == null ? Config.meteorWindowStartTicks : snapshot.windowStartTicks();
    }

    /** @return 时间窗终点（不含，dayTime） */
    public static int windowEndTicks() {
        return snapshot == null ? Config.meteorWindowEndTicks : snapshot.windowEndTicks();
    }

    /** @return 流星最小间隔（秒） */
    public static int cooldownSeconds() {
        return snapshot == null ? Config.meteorCooldownSeconds : snapshot.cooldownSeconds();
    }

    /** @return 占星仪搜索总开关 */
    public static boolean searchEnabled() {
        return snapshot == null ? Config.searchEnabled : snapshot.searchEnabled();
    }

    /** @return 1 级星引搜索半径 */
    public static int radius1() {
        return snapshot == null ? Config.searchRadiusLevel1 : snapshot.radius1();
    }

    /** @return 2 级星引搜索半径 */
    public static int radius2() {
        return snapshot == null ? Config.searchRadiusLevel2 : snapshot.radius2();
    }

    /** @return 3 级星引搜索半径 */
    public static int radius3() {
        return snapshot == null ? Config.searchRadiusLevel3 : snapshot.radius3();
    }

    /** @return 占星仪借等级的范围（格） */
    public static int astrolabeRange() {
        return snapshot == null ? Config.searchAstrolabeRange : snapshot.astrolabeRange();
    }

    /** @return 已发现记录是否全服共享 */
    public static boolean sharedDiscoveries() {
        return snapshot == null ? Config.searchSharedDiscoveries : snapshot.sharedDiscoveries();
    }

    /** @return 群系采样步长（格） */
    public static int biomeSamplingInterval() {
        return snapshot == null ? Config.searchBiomeSamplingInterval : snapshot.biomeSamplingInterval();
    }

    /** @return 引路星总开关 */
    public static boolean guidingEnabled() {
        return snapshot == null ? Config.guidingStarEnabled : snapshot.guidingEnabled();
    }

    /** @return 高空投放高度（格） */
    public static int skyHeight() {
        return snapshot == null ? Config.guidingSkyHeight : snapshot.skyHeight();
    }

    /** @return 高空水平散布（格） */
    public static int horizontalSpread() {
        return snapshot == null ? Config.guidingHorizontalSpread : snapshot.horizontalSpread();
    }

    /** @return 星云滑行下坠速度上限（格/tick） */
    public static double glideFallSpeed() {
        return snapshot == null ? Config.guidingGlideFallSpeed : snapshot.glideFallSpeed();
    }

    /** @return 星云滑行最长秒数 */
    public static int glideSeconds() {
        return snapshot == null ? Config.guidingGlideSeconds : snapshot.glideSeconds();
    }

    /** @return 星引领域总开关 */
    public static boolean domainEnabled() {
        return snapshot == null ? Config.domainEnabled : snapshot.domainEnabled();
    }

    /** @return 领域起始等级 */
    public static int domainMinLevel() {
        return snapshot == null ? Config.domainMinLevel : snapshot.domainMinLevel();
    }

    /** @return 2 级领域的水平半径（格） */
    public static int domainRadius2() {
        return snapshot == null ? Config.domainRadiusLevel2 : snapshot.domainRadius2();
    }

    /** @return 3 级领域的水平半径（格） */
    public static int domainRadius3() {
        return snapshot == null ? Config.domainRadiusLevel3 : snapshot.domainRadius3();
    }

    /** @return 领域的垂直半高（格） */
    public static int domainVerticalRadius() {
        return snapshot == null ? Config.domainVerticalRadius : snapshot.domainVerticalRadius();
    }

    /** @return 领域内是否落地免摔 */
    public static boolean domainFallDamage() {
        return snapshot == null ? Config.domainFallDamageProtection : snapshot.domainFallDamage();
    }

    /** @return 领域内是否抑制自然刷怪 */
    public static boolean domainSpawn() {
        return snapshot == null ? Config.domainSpawnProtection : snapshot.domainSpawn();
    }

    /** @return 领域内方块是否免疫爆炸 */
    public static boolean domainExplosion() {
        return snapshot == null ? Config.domainExplosionProtection : snapshot.domainExplosion();
    }

    /**
     * 空中挖掘是否不受惩罚（全局，与领域无关）。
     *
     * <p><b>单人 / 局域网主机优先读本地配置</b>：配置界面改完立即写 {@link Config} 静态字段，
     * 而服务端规则快照只在登录 / 换维度 / 重生时下发、改配置后不会重发；若继续读快照，
     * 客户端会拿到旧值，和服务端的挖掘进度不一致（客户端先挖完 → 服务端恢复 → 闪回）。
     * 专用服务器（联机）才以服务端下发的快照为准。</p>
     *
     * @return 开启返回 {@code true}
     */
    public static boolean mineAirPenalty()
    {
        if (Minecraft.getInstance().hasSingleplayerServer())
        {
            return Config.mineAirPenalty;
        }
        return snapshot == null ? Config.mineAirPenalty : snapshot.mineAirPenalty();
    }

    /** @return 风味玩法总开关 */
    public static boolean flavorEnabled() {
        return snapshot == null ? Config.flavorEnabled : snapshot.flavorEnabled();
    }

    /** @return 单颗星核的风味种类上限（0 = 无上限） */
    public static int flavorMaxKinds() {
        return snapshot == null ? Config.flavorMaxKindsPerCore : snapshot.flavorMaxKinds();
    }

    /** @return 风味操作是否仅限拥有者 */
    public static boolean flavorOwnerOnly() {
        return snapshot == null ? Config.flavorOwnerOnly : snapshot.flavorOwnerOnly();
    }

    /**
     * 是否允许跨维度传送（服务端权威值）。
     *
     * <p><b>单人 / 局域网主机优先读本地配置</b>：配置界面改完立即写 {@link Config} 静态字段，
     * 而规则快照要等下一次下发才更新；专用服务器才以服务端下发的快照为准。
     * 单星维度据此决定是否显示其它维度的星星（关了就不显示，避免看得到却传不过去）。</p>
     *
     * @return 允许跨维度传送返回 {@code true}
     */
    public static boolean crossDimensionEnabled() {
        if (Minecraft.getInstance().hasSingleplayerServer()) {
            return Config.teleportCrossDimensionEnabled;
        }
        return snapshot == null ? Config.teleportCrossDimensionEnabled : snapshot.crossDimensionEnabled();
    }
}
