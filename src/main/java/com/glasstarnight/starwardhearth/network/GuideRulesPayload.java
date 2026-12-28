package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.client.ClientGuideRules;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * 服务端 → 客户端：**星引手记要印在书上的规则数值**（规则快照）。
 *
 * <p><b>为什么必须单独下发</b>：手记是纯客户端界面，读的是客户端自己的
 * {@code config/starwardhearth-common.toml}。多人服务器的客户端只能读到自己那份文件，
 * 服务器改过的掉落率、搜索半径、效果时长它一概不知道——书里印错数字比不印数字更糟。
 * 因此由服务端把**权威值**打包发下来，客户端缓存后只读这份快照。</p>
 *
 * <p><b>时机</b>：只在登录 / 换维度 / 重生时随其它同步包一起发一次（见
 * {@link ModNetwork#sendTo}），不随世界变化重发。玩家改自己本地配置不会影响快照，
 * 这正是不用 "客户端直接读 Config" 的原因。</p>
 *
 * <p><b>兜底</b>：客户端还没收到本包时（例如单人游戏刚进世界的第一帧），
 * {@link ClientGuideRules} 会退回读本地 {@link Config} 的静态字段——单人游戏里两者等价。</p>
 *
 * <p>本包是纯数据载体，没有客户端回包；字段全部是数字 / 布尔，编解码不涉及任何注册表对象。</p>
 */
public final class GuideRulesPayload {

    /** 长按星星直到触发传送所需的秒数（{@code stargazing.teleport.holdSeconds}）。 */
    private final double holdSeconds;

    /** 引星失谐总开关（{@code stargazing.teleport.dissonanceEnabled}）。 */
    private final boolean dissonanceEnabled;

    /** 引星失谐时「重力絮乱」的持续秒数（{@code stargazing.teleport.gravityDisorderSeconds}）。 */
    private final int gravitySeconds;

    /** 引星失谐的可选扣血比例（{@code stargazing.teleport.healthCostPercent}）。 */
    private final double healthCostPercent;

    /** 引星失谐的可选虚弱秒数（{@code stargazing.teleport.weaknessSeconds}）。 */
    private final int weaknessSeconds;

    /** 落星簇破坏时的星尘数量下限（{@code meteor.clusterDustMin}）。 */
    private final int clusterDustMin;

    /** 落星簇破坏时的星尘数量上限（{@code meteor.clusterDustMax}）。 */
    private final int clusterDustMax;

    /** 流星落地结成落星簇的概率（百分比，{@code meteor.clusterChance}）。 */
    private final double clusterChance;

    /** 落星簇额外掉星引之钥的概率（百分比，{@code meteor.keyFromClusterChance}）。 */
    private final double keyFromClusterChance;

    /** 流星击中玩家时掉星引之钥的概率（百分比，{@code meteor.keyFromImpactChance}）。 */
    private final double keyFromImpactChance;

    /** 流星坠落总开关（{@code meteor.enabled}）。 */
    private final boolean meteorEnabled;

    /** 流星触发时间窗起点（dayTime，{@code meteor.windowStartTicks}）。 */
    private final int windowStartTicks;

    /** 流星触发时间窗终点（不含，{@code meteor.windowEndTicks}）。 */
    private final int windowEndTicks;

    /** 同一维度两次流星的最小间隔秒数（{@code meteor.cooldownSeconds}）。 */
    private final int cooldownSeconds;

    /** 占星仪搜索总开关（{@code search.enabled}）。 */
    private final boolean searchEnabled;

    /** 1 级星引借给占星仪的搜索半径（格，{@code search.radiusLevel1}）。 */
    private final int radius1;

    /** 2 级星引借给占星仪的搜索半径（格，{@code search.radiusLevel2}）。 */
    private final int radius2;

    /** 3 级星引借给占星仪的搜索半径（格，{@code search.radiusLevel3}）。 */
    private final int radius3;

    /** 占星仪借等级的最大距离（格，{@code search.astrolabeRange}）。 */
    private final int astrolabeRange;

    /** 已发现记录是否全服共享（{@code search.sharedDiscoveries}）。 */
    private final boolean sharedDiscoveries;

    /** 群系模式的采样步长（格，{@code search.biomeSamplingInterval}）。 */
    private final int biomeSamplingInterval;

    /** 引路星总开关（{@code guidingStar.enabled}）。 */
    private final boolean guidingEnabled;

    /** 高空落点的投放高度（格，{@code guidingStar.skyHeight}）。 */
    private final int skyHeight;

    /** 高空落点的水平散布半径（格，{@code guidingStar.horizontalSpread}）。 */
    private final int horizontalSpread;

    /** 「星云滑行」期间的下坠速度上限（格/tick，{@code guidingStar.glideFallSpeed}）。 */
    private final double glideFallSpeed;

    /** 「星云滑行」的最长持续秒数（{@code guidingStar.glideSeconds}）。 */
    private final int glideSeconds;

    /** 星引领域总开关（{@code stargazing.domain.enabled}）。 */
    private final boolean domainEnabled;

    /** 撑起星引领域所需的最低星引等级（{@code stargazing.domain.minLevel}）。 */
    private final int domainMinLevel;

    /** 2 级星引的领域水平半径（格，{@code stargazing.domain.radiusLevel2}）。 */
    private final int domainRadius2;

    /** 3 级星引的领域水平半径（格，{@code stargazing.domain.radiusLevel3}）。 */
    private final int domainRadius3;

    /** 领域的垂直半高（格，{@code stargazing.domain.verticalRadius}）。 */
    private final int domainVerticalRadius;

    /** 领域内落地免摔总开关（{@code stargazing.domain.fallDamageProtection}）。 */
    private final boolean domainFallDamage;

    /** 领域内抑制自然刷怪总开关（{@code stargazing.domain.spawnProtection}）。 */
    private final boolean domainSpawn;

    /** 领域内方块免疫爆炸总开关（{@code stargazing.domain.explosionProtection}）。 */
    private final boolean domainExplosion;

    /** 空中挖掘不受惩罚（全局，与领域无关；{@code stargazing.mineAirPenalty}）。 */
    private final boolean mineAirPenalty;

    /** 风味星核玩法总开关（{@code flavor.enabled}）。 */
    private final boolean flavorEnabled;

    /** 单颗星核的风味种类上限（{@code flavor.maxKindsPerCore}，0 = 无上限）。 */
    private final int flavorMaxKinds;

    /** 风味操作是否仅限拥有者（{@code flavor.ownerOnly}）。 */
    private final boolean flavorOwnerOnly;

    /** 是否允许跨维度传送（{@code stargazing.teleport.crossDimensionEnabled}）。 */
    private final boolean crossDimensionEnabled;

    /**
     * 完整构造（服务端取配置、客户端解码都走这里）。
     *
     * <p>参数较多且全部是基本类型：手写构造是为了让"哪个字段对应哪条配置"一眼可读，
     * 也避免反射带来的启动开销。</p>
     *
     * @param holdSeconds           长按传送秒数
     * @param dissonanceEnabled     引星失谐总开关
     * @param gravitySeconds        「重力絮乱」持续秒数
     * @param healthCostPercent     引星失谐扣血比例
     * @param weaknessSeconds       引星失谐虚弱秒数
     * @param clusterDustMin        落星簇星尘下限
     * @param clusterDustMax        落星簇星尘上限
     * @param clusterChance         落星簇概率（百分比）
     * @param keyFromClusterChance  落星簇掉钥匙概率（百分比）
     * @param keyFromImpactChance   击中玩家掉钥匙概率（百分比）
     * @param meteorEnabled         流星总开关
     * @param windowStartTicks      时间窗起点
     * @param windowEndTicks        时间窗终点（不含）
     * @param cooldownSeconds       流星最小间隔（秒）
     * @param searchEnabled         占星仪搜索总开关
     * @param radius1               1 级星引搜索半径
     * @param radius2               2 级星引搜索半径
     * @param radius3               3 级星引搜索半径
     * @param astrolabeRange        占星仪借等级的范围（格）
     * @param sharedDiscoveries     已发现记录是否全服共享
     * @param biomeSamplingInterval 群系采样步长（格）
     * @param guidingEnabled        引路星总开关
     * @param skyHeight             高空投放高度
     * @param horizontalSpread      高空水平散布
     * @param glideFallSpeed        星云滑行下坠速度上限
     * @param glideSeconds          星云滑行最长秒数
     * @param domainEnabled         星引领域总开关
     * @param domainMinLevel        领域起始等级
     * @param domainRadius2         2 级领域的水平半径（格）
     * @param domainRadius3         3 级领域的水平半径（格）
     * @param domainVerticalRadius  领域的垂直半高（格）
     * @param domainFallDamage      领域内落地免摔
     * @param domainSpawn           领域内抑制自然刷怪
     * @param domainExplosion       领域内方块免疫爆炸
     * @param mineAirPenalty        空中挖掘不受惩罚（全局）
     * @param flavorEnabled         风味玩法总开关
     * @param flavorMaxKinds        单颗星核的风味种类上限（0 = 无上限）
     * @param flavorOwnerOnly       风味操作是否仅限拥有者
     * @param crossDimensionEnabled 是否允许跨维度传送
     */
    public GuideRulesPayload(double holdSeconds, boolean dissonanceEnabled, int gravitySeconds,
                             double healthCostPercent, int weaknessSeconds,
                             int clusterDustMin, int clusterDustMax, double clusterChance,
                             double keyFromClusterChance, double keyFromImpactChance,
                             boolean meteorEnabled, int windowStartTicks, int windowEndTicks,
                             int cooldownSeconds,
                             boolean searchEnabled, int radius1, int radius2, int radius3,
                             int astrolabeRange, boolean sharedDiscoveries,
                             int biomeSamplingInterval,
                             boolean guidingEnabled, int skyHeight, int horizontalSpread,
                             double glideFallSpeed, int glideSeconds,
                             boolean domainEnabled, int domainMinLevel,
                             int domainRadius2, int domainRadius3, int domainVerticalRadius,
                             boolean domainFallDamage, boolean domainSpawn, boolean domainExplosion,
                             boolean mineAirPenalty,
                             boolean flavorEnabled, int flavorMaxKinds, boolean flavorOwnerOnly,
                             boolean crossDimensionEnabled) {
        this.holdSeconds = holdSeconds;
        this.dissonanceEnabled = dissonanceEnabled;
        this.gravitySeconds = gravitySeconds;
        this.healthCostPercent = healthCostPercent;
        this.weaknessSeconds = weaknessSeconds;
        this.clusterDustMin = clusterDustMin;
        this.clusterDustMax = clusterDustMax;
        this.clusterChance = clusterChance;
        this.keyFromClusterChance = keyFromClusterChance;
        this.keyFromImpactChance = keyFromImpactChance;
        this.meteorEnabled = meteorEnabled;
        this.windowStartTicks = windowStartTicks;
        this.windowEndTicks = windowEndTicks;
        this.cooldownSeconds = cooldownSeconds;
        this.searchEnabled = searchEnabled;
        this.radius1 = radius1;
        this.radius2 = radius2;
        this.radius3 = radius3;
        this.astrolabeRange = astrolabeRange;
        this.sharedDiscoveries = sharedDiscoveries;
        this.biomeSamplingInterval = biomeSamplingInterval;
        this.guidingEnabled = guidingEnabled;
        this.skyHeight = skyHeight;
        this.horizontalSpread = horizontalSpread;
        this.glideFallSpeed = glideFallSpeed;
        this.glideSeconds = glideSeconds;
        this.domainEnabled = domainEnabled;
        this.domainMinLevel = domainMinLevel;
        this.domainRadius2 = domainRadius2;
        this.domainRadius3 = domainRadius3;
        this.domainVerticalRadius = domainVerticalRadius;
        this.domainFallDamage = domainFallDamage;
        this.domainSpawn = domainSpawn;
        this.domainExplosion = domainExplosion;
        this.mineAirPenalty = mineAirPenalty;
        this.flavorEnabled = flavorEnabled;
        this.flavorMaxKinds = flavorMaxKinds;
        this.flavorOwnerOnly = flavorOwnerOnly;
        this.crossDimensionEnabled = crossDimensionEnabled;
    }

    /**
     * 从网络缓冲区解码。
     *
     * <p>字段顺序必须与 {@link #encode(FriendlyByteBuf)} 严格一致——这是手工编解码的
     * 协议，顺序错了不会报错，只会让客户端读到一堆错位的数字。</p>
     *
     * @param buffer 网络缓冲区
     */
    public GuideRulesPayload(FriendlyByteBuf buffer) {
        this.holdSeconds = buffer.readDouble();
        this.dissonanceEnabled = buffer.readBoolean();
        this.gravitySeconds = buffer.readVarInt();
        this.healthCostPercent = buffer.readDouble();
        this.weaknessSeconds = buffer.readVarInt();
        this.clusterDustMin = buffer.readVarInt();
        this.clusterDustMax = buffer.readVarInt();
        this.clusterChance = buffer.readDouble();
        this.keyFromClusterChance = buffer.readDouble();
        this.keyFromImpactChance = buffer.readDouble();
        this.meteorEnabled = buffer.readBoolean();
        this.windowStartTicks = buffer.readVarInt();
        this.windowEndTicks = buffer.readVarInt();
        this.cooldownSeconds = buffer.readVarInt();
        this.searchEnabled = buffer.readBoolean();
        this.radius1 = buffer.readVarInt();
        this.radius2 = buffer.readVarInt();
        this.radius3 = buffer.readVarInt();
        this.astrolabeRange = buffer.readVarInt();
        this.sharedDiscoveries = buffer.readBoolean();
        this.biomeSamplingInterval = buffer.readVarInt();
        this.guidingEnabled = buffer.readBoolean();
        this.skyHeight = buffer.readVarInt();
        this.horizontalSpread = buffer.readVarInt();
        this.glideFallSpeed = buffer.readDouble();
        this.glideSeconds = buffer.readVarInt();
        this.domainEnabled = buffer.readBoolean();
        this.domainMinLevel = buffer.readVarInt();
        this.domainRadius2 = buffer.readVarInt();
        this.domainRadius3 = buffer.readVarInt();
        this.domainVerticalRadius = buffer.readVarInt();
        this.domainFallDamage = buffer.readBoolean();
        this.domainSpawn = buffer.readBoolean();
        this.domainExplosion = buffer.readBoolean();
        this.mineAirPenalty = buffer.readBoolean();
        this.flavorEnabled = buffer.readBoolean();
        this.flavorMaxKinds = buffer.readVarInt();
        this.flavorOwnerOnly = buffer.readBoolean();
        this.crossDimensionEnabled = buffer.readBoolean();
    }

    /**
     * 按服务端当前配置构造一份快照（仅在服务端调用）。
     *
     * <p>读取的是 {@link Config} 的静态字段——它们在配置加载时已同步为服务端权威值，
     * 不要在这里再读 {@code ForgeConfigSpec}。</p>
     *
     * @return 服务端规则快照
     */
    public static GuideRulesPayload fromServer() {
        return new GuideRulesPayload(
                Config.teleportHoldSeconds,
                Config.teleportDissonanceEnabled,
                Config.teleportGravityDisorderSeconds,
                Config.teleportHealthCostPercent,
                Config.teleportWeaknessSeconds,
                Config.meteorClusterDustMin,
                Config.meteorClusterDustMax,
                Config.meteorClusterChance,
                Config.meteorKeyFromClusterChance,
                Config.meteorKeyFromImpactChance,
                Config.meteorEnabled,
                Config.meteorWindowStartTicks,
                Config.meteorWindowEndTicks,
                Config.meteorCooldownSeconds,
                Config.searchEnabled,
                Config.searchRadiusLevel1,
                Config.searchRadiusLevel2,
                Config.searchRadiusLevel3,
                Config.searchAstrolabeRange,
                Config.searchSharedDiscoveries,
                Config.searchBiomeSamplingInterval,
                Config.guidingStarEnabled,
                Config.guidingSkyHeight,
                Config.guidingHorizontalSpread,
                Config.guidingGlideFallSpeed,
                Config.guidingGlideSeconds,
                Config.domainEnabled,
                Config.domainMinLevel,
                Config.domainRadiusLevel2,
                Config.domainRadiusLevel3,
                Config.domainVerticalRadius,
                Config.domainFallDamageProtection,
                Config.domainSpawnProtection,
                Config.domainExplosionProtection,
                Config.mineAirPenalty,
                Config.flavorEnabled,
                Config.flavorMaxKindsPerCore,
                Config.flavorOwnerOnly,
                Config.teleportCrossDimensionEnabled);
    }

    /**
     * 编码到网络缓冲区（字段顺序见解码构造）。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeDouble(this.holdSeconds);
        buffer.writeBoolean(this.dissonanceEnabled);
        buffer.writeVarInt(this.gravitySeconds);
        buffer.writeDouble(this.healthCostPercent);
        buffer.writeVarInt(this.weaknessSeconds);
        buffer.writeVarInt(this.clusterDustMin);
        buffer.writeVarInt(this.clusterDustMax);
        buffer.writeDouble(this.clusterChance);
        buffer.writeDouble(this.keyFromClusterChance);
        buffer.writeDouble(this.keyFromImpactChance);
        buffer.writeBoolean(this.meteorEnabled);
        buffer.writeVarInt(this.windowStartTicks);
        buffer.writeVarInt(this.windowEndTicks);
        buffer.writeVarInt(this.cooldownSeconds);
        buffer.writeBoolean(this.searchEnabled);
        buffer.writeVarInt(this.radius1);
        buffer.writeVarInt(this.radius2);
        buffer.writeVarInt(this.radius3);
        buffer.writeVarInt(this.astrolabeRange);
        buffer.writeBoolean(this.sharedDiscoveries);
        buffer.writeVarInt(this.biomeSamplingInterval);
        buffer.writeBoolean(this.guidingEnabled);
        buffer.writeVarInt(this.skyHeight);
        buffer.writeVarInt(this.horizontalSpread);
        buffer.writeDouble(this.glideFallSpeed);
        buffer.writeVarInt(this.glideSeconds);
        buffer.writeBoolean(this.domainEnabled);
        buffer.writeVarInt(this.domainMinLevel);
        buffer.writeVarInt(this.domainRadius2);
        buffer.writeVarInt(this.domainRadius3);
        buffer.writeVarInt(this.domainVerticalRadius);
        buffer.writeBoolean(this.domainFallDamage);
        buffer.writeBoolean(this.domainSpawn);
        buffer.writeBoolean(this.domainExplosion);
        buffer.writeBoolean(this.mineAirPenalty);
        buffer.writeBoolean(this.flavorEnabled);
        buffer.writeVarInt(this.flavorMaxKinds);
        buffer.writeBoolean(this.flavorOwnerOnly);
        buffer.writeBoolean(this.crossDimensionEnabled);
    }

    /**
     * 客户端主线程处理：写入本机快照缓存。
     *
     * <p>用 {@link DistExecutor} 隔离客户端类，专用服务器上不会加载 {@link ClientGuideRules}。</p>
     *
     * @param message 规则快照
     */
    public static void handle(GuideRulesPayload message) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientGuideRules.accept(message));
    }

    /** @return 长按传送秒数 */
    public double holdSeconds() {
        return this.holdSeconds;
    }

    /** @return 引星失谐总开关 */
    public boolean dissonanceEnabled() {
        return this.dissonanceEnabled;
    }

    /** @return 「重力絮乱」持续秒数 */
    public int gravitySeconds() {
        return this.gravitySeconds;
    }

    /** @return 引星失谐扣血比例 */
    public double healthCostPercent() {
        return this.healthCostPercent;
    }

    /** @return 引星失谐虚弱秒数 */
    public int weaknessSeconds() {
        return this.weaknessSeconds;
    }

    /** @return 落星簇星尘下限 */
    public int clusterDustMin() {
        return this.clusterDustMin;
    }

    /** @return 落星簇星尘上限 */
    public int clusterDustMax() {
        return this.clusterDustMax;
    }

    /** @return 落星簇概率（百分比） */
    public double clusterChance() {
        return this.clusterChance;
    }

    /** @return 落星簇掉钥匙概率（百分比） */
    public double keyFromClusterChance() {
        return this.keyFromClusterChance;
    }

    /** @return 击中玩家掉钥匙概率（百分比） */
    public double keyFromImpactChance() {
        return this.keyFromImpactChance;
    }

    /** @return 流星总开关 */
    public boolean meteorEnabled() {
        return this.meteorEnabled;
    }

    /** @return 时间窗起点 */
    public int windowStartTicks() {
        return this.windowStartTicks;
    }

    /** @return 时间窗终点（不含） */
    public int windowEndTicks() {
        return this.windowEndTicks;
    }

    /** @return 流星最小间隔（秒） */
    public int cooldownSeconds() {
        return this.cooldownSeconds;
    }

    /** @return 占星仪搜索总开关 */
    public boolean searchEnabled() {
        return this.searchEnabled;
    }

    /** @return 1 级星引搜索半径 */
    public int radius1() {
        return this.radius1;
    }

    /** @return 2 级星引搜索半径 */
    public int radius2() {
        return this.radius2;
    }

    /** @return 3 级星引搜索半径 */
    public int radius3() {
        return this.radius3;
    }

    /** @return 占星仪借等级的范围（格） */
    public int astrolabeRange() {
        return this.astrolabeRange;
    }

    /** @return 已发现记录是否全服共享 */
    public boolean sharedDiscoveries() {
        return this.sharedDiscoveries;
    }

    /** @return 群系采样步长（格） */
    public int biomeSamplingInterval() {
        return this.biomeSamplingInterval;
    }

    /** @return 引路星总开关 */
    public boolean guidingEnabled() {
        return this.guidingEnabled;
    }

    /** @return 高空投放高度（格） */
    public int skyHeight() {
        return this.skyHeight;
    }

    /** @return 高空水平散布（格） */
    public int horizontalSpread() {
        return this.horizontalSpread;
    }

    /** @return 星云滑行下坠速度上限（格/tick） */
    public double glideFallSpeed() {
        return this.glideFallSpeed;
    }

    /** @return 星云滑行最长秒数 */
    public int glideSeconds() {
        return this.glideSeconds;
    }

    /** @return 星引领域总开关 */
    public boolean domainEnabled() {
        return this.domainEnabled;
    }

    /** @return 领域起始等级 */
    public int domainMinLevel() {
        return this.domainMinLevel;
    }

    /** @return 2 级领域的水平半径（格） */
    public int domainRadius2() {
        return this.domainRadius2;
    }

    /** @return 3 级领域的水平半径（格） */
    public int domainRadius3() {
        return this.domainRadius3;
    }

    /** @return 领域的垂直半高（格） */
    public int domainVerticalRadius() {
        return this.domainVerticalRadius;
    }

    /** @return 领域内是否落地免摔 */
    public boolean domainFallDamage() {
        return this.domainFallDamage;
    }

    /** @return 领域内是否抑制自然刷怪 */
    public boolean domainSpawn() {
        return this.domainSpawn;
    }

    /** @return 领域内方块是否免疫爆炸 */
    public boolean domainExplosion() {
        return this.domainExplosion;
    }

    /** @return 空中挖掘是否不受惩罚（全局） */
    public boolean mineAirPenalty() {
        return this.mineAirPenalty;
    }

    /** @return 风味玩法总开关 */
    public boolean flavorEnabled() {
        return this.flavorEnabled;
    }

    /** @return 单颗星核的风味种类上限（0 = 无上限） */
    public int flavorMaxKinds() {
        return this.flavorMaxKinds;
    }

    /** @return 风味操作是否仅限拥有者 */
    public boolean flavorOwnerOnly() {
        return this.flavorOwnerOnly;
    }

    /** @return 是否允许跨维度传送 */
    public boolean crossDimensionEnabled() {
        return this.crossDimensionEnabled;
    }
}
