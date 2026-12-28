package com.glasstarnight.starwardhearth.block;

import com.glasstarnight.starwardhearth.api.FlavorDescribeContext;
import com.glasstarnight.starwardhearth.api.FlavorSummaryRow;
import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.domain.DomainGeometry;
import com.glasstarnight.starwardhearth.flavor.AppliedFlavors;
import com.glasstarnight.starwardhearth.flavor.DomainGeometryRules;
import com.glasstarnight.starwardhearth.flavor.FlavorRegistry;
import com.glasstarnight.starwardhearth.flavor.DomainRules;
import com.glasstarnight.starwardhearth.flavor.StarStats;
import com.glasstarnight.starwardhearth.flavor.FlavorType;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorEffect;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorEffectKind;
import com.glasstarnight.starwardhearth.network.NetFlavorSummary;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.glasstarnight.starwardhearth.star.StabilityRepairRules;
import com.glasstarnight.starwardhearth.star.StabilitySettings;
import com.glasstarnight.starwardhearth.star.StabilityState;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 星核方块实体：**星星（路径点）信息的权威载体**，同时保存结构激活状态与成员清单。
 *
 * <p><b>职责划分</b>（与 Waystones 路径点对齐）：</p>
 * <ul>
 *     <li><b>星核</b>（本方块）才是携带星星信息的那一个——唯一身份 {@link #starId}、创建者、
 *         自定义名、公有 / 私有，全部存在这里，随方块实体一起落盘；<b>星引等级</b>也暂存
 *         在这里，但它只与星引结构有关（被 json 定义），激活时由匹配到的配方写入
 *         （见 {@link #setStarLevel(int)}）；</li>
 *     <li><b>星引</b>是「星核 + 成员方块」构成的多方块结构；<b>只有星引激活，星核才工作</b>
 *         （才会被登记进活跃注册表，从而出现在星空里、可被传送）。</li>
 * </ul>
 *
 * <p><b>为什么身份必须存在方块实体里、而不是按坐标记账</b>：坐标不是身份。同一地点先后
 * 放下两台星核是完全不同的两台星核（新方块 = 新方块实体 = 新 {@link #starId}），
 * 不能因为它们坐标相同就被认成同一台；反过来，星核被精准采集搬走时也该带着自己的身份走
 * （见 {@link #saveStarTag()}）。用 UUID 才是真正的“唯一”。</p>
 *
 * <p><b>生命周期的三条线</b>：</p>
 * <ul>
 *     <li>星引解除 → {@link #activated} 置 false，星核<b>停止工作</b>（从活跃注册表注销，
 *         星空里看不到、不能传送），但<b>星星信息原样保留在这里</b>，重新激活即恢复；</li>
 *     <li>星核被精准采集破坏 → 掉落物带走星星信息，搬到别处重新激活仍是同一颗星星
 *         （身份不变 ⇒ 别人的“记录”自动继续有效）；</li>
 *     <li>星核被普通破坏 → 方块实体销毁，星星信息随之消失。</li>
 * </ul>
 */
public class StarCoreBlockEntity extends BlockEntity {

    /**
     * 物品 NBT 键：方块实体数据段。
     *
     * <p>值与原版 {@code BlockItem} 使用的键**完全相同**（{@code "BlockEntityTag"}），
     * 因此精准采集掉落的星核物品被重新放置时，原版 {@code BlockItem#updateCustomBlockEntityTag}
     * 会自动把这段数据灌回新的方块实体——搬家不需要我们插手。这里自己声明一份，
     * 是为了读 NBT 时不必依赖原版常量的可见性。</p>
     */
    public static final String ITEM_BLOCK_ENTITY_TAG = "BlockEntityTag";

    /** NBT 键：结构是否已激活。 */
    private static final String KEY_ACTIVATED = "activated";

    /** NBT 键：成员方块坐标清单（ListTag&lt;Long&gt;，每个元素是 {@link BlockPos#asLong()}）。 */
    private static final String KEY_MEMBERS = "members";

    /** NBT 键：星核唯一身份（UUID 字符串，缺失时首次使用时生成）。 */
    private static final String KEY_STAR_ID = "starId";

    /** NBT 键：创建者名字（用于拼默认名“XX的星引”）。 */
    private static final String KEY_OWNER = "owner";

    /** NBT 键：创建者 UUID 字符串。 */
    private static final String KEY_OWNER_UUID = "ownerUuid";

    /** NBT 键：玩家自定义名字（空串表示用默认名）。 */
    private static final String KEY_CUSTOM_NAME = "customName";

    /** NBT 键：星引等级。 */
    private static final String KEY_LEVEL = "level";

    /** NBT 键：星核是否公有。 */
    private static final String KEY_PUBLIC = "public";

    /** NBT 键：星核身上挂着的风味（风味 ID → 等级）。 */
    private static final String KEY_FLAVORS = "flavors";

    /** NBT 键：稳定度状态（值 / 下次变化刻 / 关闭锁存）；随身份落盘与精准采集搬家。 */
    private static final String KEY_STABILITY = "stability";

    /** NBT 键（仅同步包）：当前是否应该显示稳定度（服务端按自己的配置算好，客户端不猜）。 */
    private static final String KEY_STABILITY_SHOWN = "stabilityShown";

    /** NBT 键（仅同步包）：显示用的分母（非负取上限、负值取下限）。 */
    private static final String KEY_STABILITY_BOUND = "stabilityBound";

    /**
     * NBT 键（仅同步包）：服务端正在使用稳定度修复材料表（原始条目）。
     *
     * <p>客户端预测修复交互时必须用服务器的表：本地 COMMON 配置在联机服上与服务器无关。
     * 只在显示稳定度时写入；旧服务端不带该键时客户端退回本地表（见 {@link #matchesRepairMaterial}）。</p>
     */
    private static final String KEY_STABILITY_REPAIR_RULES = "stabilityRepairRules";

    /**
     * NBT 键：同步包里的净结果（**只在 {@link #writeDisplayTag} 写、不进存档**）。
     *
     * <p>它是派生数据：风味等级 + 服务端配置合并出来的结论。写进存档只会在规则改动后
     * 变成过期结论，所以只在 {@link #getUpdateTag()} 里带上。</p>
     */
    private static final String KEY_SUMMARY = "summary";

    /** 结构是否已经激活（激活 = 星核正在工作）。 */
    private boolean activated;

    /** 激活时锁定的成员方块绝对坐标清单（含星核自身），不可变；未激活时为空列表。 */
    private List<BlockPos> members = List.of();

    /**
     * 星核的唯一身份。
     *
     * <p>为 {@code null} 表示「还没被赋予身份」——首次激活时生成并持久化。之所以允许为空：
     * 方块实体刚被放置、还没激活过时，它只是一块方块，还不是一台“工作中的星核”。</p>
     */
    @Nullable
    private UUID starId;

    /** 激活这台星核（星引）的玩家名，用于拼默认名字。 */
    private String owner = "";

    /** 激活这台星核的玩家 UUID 字符串（所有权判定用；旧存档缺省时为空串）。 */
    private String ownerUuid = "";

    /** 玩家自定义名字；空串表示使用默认名。 */
    private String customName = "";

    /** 星引等级（由激活时匹配到的结构配方决定）。 */
    private int level = 1;

    /** 是否公有（激活时默认私有）。 */
    private boolean publicFlag;

    /**
     * 星核身上挂着的风味（风味 ID → 等级）。
     *
     * <p>与名字 / 公有位同一层级：随精准采集搬家（见 {@link #writeCarriedStarTag}），
     * 并同步进活跃注册表供领域索引使用。未激活的星核同样可以有风味——
     * 玩家可以先贴风味再组结构激活。</p>
     */
    private AppliedFlavors flavors = AppliedFlavors.EMPTY;

    /**
     * 这颗星星的稳定度状态（身份携带的那一份）。
     *
     * <p>星引激活（登记进活跃注册表）期间以注册表里的镜像为权威，本字段只是可携带的副本；
     * 解除结构 / 精准采集后注册表条目消失，本字段就是唯一保留下来的一份。字段为
     * {@code null} 表示尚未启用过机制 / 旧存档没有记录。</p>
     */
    @Nullable
    private StabilityState stability;

    /**
     * 服务端 / 客户端最近一次同步的稳定度显示数据（不落盘）。
     *
     * <p>服务端用它比较“值没变就不推送方块实体包”；客户端从同步标签读回来供悬停框使用。
     * 与 {@link #displaySummary} 一样属于派生显示数据。</p>
     */
    private boolean displayStabilityShown;

    /** 显示中的稳定值。 */
    private double displayStabilityValue;

    /** 显示中的分母（上限或下限，按值的正负由服务端选好）。 */
    private double displayStabilityBound;

    /** 显示中的“因稳定度关闭”标志（供悬停框区分关闭原因）。 */
    private boolean displayStabilityClosed;

    /** 与服务端同步的修复材料表原始条目（服务端 = 当前配置，客户端 = 上次同步值）。 */
    private List<String> displayRepairEntries = List.of();

    /** {@link #displayRepairEntries} 的解析结果（客户端从同步表解析；服务端执行不经过这里）。 */
    private List<StabilityRepairRules.Rule> displayRepairRules = List.of();

    /** 是否收到了服务端下发的修复材料表；false = 旧服务端 / 尚未同步，客户端退回本地表。 */
    private boolean displayRepairRulesSynced;

    /**
     * 服务端算好的**净结果**（悬停框“最终效果”段的数据源）。
     *
     * <p><b>派生数据，不落盘</b>：它由风味等级 + 服务端配置合并出来，写进存档只会在规则
     * 改动后变成过期结论。服务端在 {@link #getUpdateTag()} 里现算，客户端从同步包读回来。</p>
     */
    @Nullable
    private NetFlavorSummary displaySummary;

    /** {@link #displaySummary} 是否已经算过（读档后为 {@code false}，首次同步时现算）。 */
    private boolean summaryComputed;

    /** 显示数据版本：每次 {@link #load(CompoundTag)} 自增，悬停框据此判断要不要重建行列表。 */
    private int displayRevision;

    /**
     * 构造方块实体。
     *
     * @param pos   方块坐标
     * @param state 方块状态
     */
    public StarCoreBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.STAR_CORE.get(), pos, state);
    }

    /** 查询结构是否已经激活（星核是否在工作中）。 */
    public boolean isActivated() {
        return activated;
    }

    /**
     * 更新激活状态，并重新把显示数据推给客户端。
     *
     * <p>方块状态 {@code ACTIVATED} 会自己同步，但净结果里“有没有领域”依赖激活状态，
     * 所以激活状态一变就 {@link #refreshDisplay()}：重算净结果 + 走原版方块实体更新包。</p>
     *
     * @param activated 是否已激活
     */
    public void setActivated(boolean activated) {
        this.activated = activated;
        setChanged();
        refreshDisplay();
    }

    /**
     * 重新计算净结果并推给跟踪该区块的玩家（原版方块实体同步通道）。
     *
     * <p>名字 / 激活 / 风味 / 等级 / 领域开关任何一项变化后都要调用一次：净结果是它们的
     * 合并产物，源数据变了不重算，客户端会一直显示旧结论。</p>
     *
     * <p>只读方块实体与配置，不需要额外网络包——{@code sendBlockUpdated} 会带上
     * {@link #getUpdateTag()} 的结果（含净结果）。客户端调用时直接跳过。</p>
     */
    public void refreshDisplay() {
        // 走 getLevel()：本类的 int 字段 `level`（星引等级）遮蔽了 BlockEntity 的 Level 字段
        if (!(getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        syncStabilityFromRegistry(serverLevel);
        prepareStabilityDisplay();
        displaySummary = computeSummary(serverLevel);
        summaryComputed = true;
        serverLevel.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
    }

    /**
     * 把活跃星引的稳定度从注册表镜像同步到本地字段（不改时间、不标脏）。
     *
     * <p>活跃星引在注册表里的状态是权威：区块可能很久没加载，本地 NBT 是旧的；而注册表
     * 一直在按游戏时间推进。未激活的星核没有注册表条目，沿用本地保留的数值。</p>
     *
     * @param serverLevel 星核所在的服务端维度
     */
    private void syncStabilityFromRegistry(ServerLevel serverLevel) {
        if (!activated || starId == null) {
            return;
        }
        StabilityState synced = StarRegistryData.get(serverLevel).stability(starId);
        if (synced != null && !synced.equals(stability)) {
            // 只刷新镜像；落盘由注册表负责，避免在只读同步路径上标脏区块
            stability = synced;
        }
    }

    /**
     * 按当前配置与激活状态算出要同步给客户端的稳定度显示数据。
     *
     * <p>分母在这里由服务端选好（非负用上限、负值用下限），客户端只读结果——联机服上
     * 客户端本地配置不可信，不能拿本地上下限自己算。</p>
     */
    private void prepareStabilityDisplay() {
        StabilitySettings settings = StabilitySettings.fromConfig();
        boolean shown = activated && Config.stabilityEnabled && stability != null;
        displayStabilityShown = shown;
        displayStabilityValue = stability == null ? 0.0D : stability.value();
        displayStabilityBound = displayStabilityValue >= 0.0D ? settings.max() : settings.min();
        displayStabilityClosed = shown && stability != null && stability.closed();
        // 修复材料表也随同步包发给客户端做右键预测；配置改了之后下一次扫描就能比较到差异并推送。
        // 服务端只比较并发送原始条目；解析同步表在客户端 load 时做一次，避免每颗星核重复解析。
        List<String> entries = List.copyOf(Config.stabilityRepairMaterials);
        if (!entries.equals(displayRepairEntries)) {
            displayRepairEntries = entries;
        }
    }

    /**
     * 稳定度显示有变化时重算并推送方块实体数据（由稳定度服务的每秒扫描调用）。
     *
     * @param serverLevel 星核所在的服务端维度
     */
    public void refreshStabilityDisplayIfNeeded(ServerLevel serverLevel) {
        syncStabilityFromRegistry(serverLevel);
        boolean oldShown = displayStabilityShown;
        double oldValue = displayStabilityValue;
        double oldBound = displayStabilityBound;
        boolean oldClosed = displayStabilityClosed;
        List<String> oldRepairEntries = displayRepairEntries;
        prepareStabilityDisplay();
        if (oldShown == displayStabilityShown
                && Double.compare(oldValue, displayStabilityValue) == 0
                && Double.compare(oldBound, displayStabilityBound) == 0
                && oldClosed == displayStabilityClosed
                && oldRepairEntries.equals(displayRepairEntries)) {
            return;
        }
        refreshDisplay();
    }

    /**
     * 按需重算净结果：**没算过**，或者算它时用的风味定义版本已经不是当前版本（{@code /reload}
     * 之后），就重算一次。
     *
     * <p><b>为什么必须在这里补算</b>：{@code /reload} 只替换了 {@link FlavorRegistry}，
     * 没有任何钩子会遍历已经加载的星核；如果不在同步前比对版本，客户端会一直拿着旧净结果，
     * 而悬停框还会提示“规则已重载，走近星核刷新”——那条提示本来刷新不了的正是这里。</p>
     *
     * <p><b>为什么放在 {@link #getUpdateTag()}</b>：区块加载、玩家进入跟踪范围、方块更新
     * 三条同步路径都会经过它，是唯一能覆盖“所有星核、所有时机”的收口点。客户端调用时
     * {@code getLevel()} 不是 {@link ServerLevel}，直接跳过。</p>
     */
    private void refreshStaleSummary() {
        if (!(getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        // 版本一致就什么都不做：这是绝大多数同步的路径，不能每次同步都重算
        if (summaryComputed && displaySummary != null
                && displaySummary.definitionRevision() == FlavorRegistry.revision()) {
            return;
        }
        displaySummary = computeSummary(serverLevel);
        summaryComputed = true;
    }

    /**
     * 查询服务端算好的净结果（客户端显示用）。
     *
     * @return 净结果；还没算过 / 没有风味时返回 {@link NetFlavorSummary#EMPTY}
     */
    public NetFlavorSummary displaySummary() {
        return displaySummary == null ? NetFlavorSummary.EMPTY : displaySummary;
    }

    /**
     * 显示数据版本（每次收到方块实体同步包都会变）。
     *
     * @return 版本号
     */
    public int displayRevision() {
        return displayRevision;
    }

    /**
     * 合并这台星核的风味，算出“净结果”（悬停框“最终效果”段的数据源）。
     *
     * <p>风味总开关关闭时 {@link DomainRules#of(java.util.Map)} 返回空规则，于是净结果里各项
     * 都是默认值、倍率为 1、规则为 {@code null}，客户端不会画出任何净结果行——与“效果一律
     * 不算数”一致。</p>
     *
     * <p><b>实际格数</b>的公式与兜底必须与真正生效的地方逐项一致，否则悬停框会显示一个
     * “看起来对、实际不是”的数字：领域半径 / 垂直半高同 {@code DomainIndex#rebuild}
     * （round 后夹到 1~512），搜索半径同 {@code AstrolabeSearchService#searchRadiusFor}
     * （round 后兜到 ≥16）。星引未激活时等级与领域都还没有可信值，格数一律给 0。</p>
     *
     * @param serverLevel 星核所在服务端维度
     * @return 净结果；没有风味时返回 {@link NetFlavorSummary#EMPTY}
     */
    private NetFlavorSummary computeSummary(ServerLevel serverLevel) {
        Map<ResourceLocation, Integer> levels = flavors.levels();
        if (levels.isEmpty()) {
            return NetFlavorSummary.EMPTY;
        }
        // 三面分开合并：位置规则 / 几何倍率 / 星核面属性，各自只收自己那一面的原语
        DomainRules rules = DomainRules.of(levels);
        DomainGeometryRules geometryRules = DomainGeometryRules.of(levels);
        StarStats stats = StarStats.of(levels);
        // 有风味给了几何 / 搜索效果时，即使净倍率恰好是 1.0 也要显示——那正是“互相抵消”
        boolean hasGeometry = false;
        boolean hasSearch = false;
        for (ResourceLocation id : levels.keySet()) {
            FlavorType flavor = FlavorRegistry.byId(id);
            if (flavor == null) {
                continue;
            }
            for (FlavorEffect effect : flavor.effects()) {
                // 按台账判断，不再 instanceof 具体类：加原语时这里不用跟着改。
                // 直接读 effect.kind()（效果自己声明的台账条目），不再从 type 字符串反查
                if (effect.kind() == FlavorEffectKind.DOMAIN_GEOMETRY) {
                    hasGeometry = true;
                } else if (effect.kind() == FlavorEffectKind.SEARCH) {
                    hasSearch = true;
                }
            }
        }
        UUID starId = getStarId();
        // 领域几何统一走 DomainGeometry（与领域索引、星空快照同一份公式）。
        // 未激活时等级可能是旧值、领域也没生效，直接按“没有领域”处理
        DomainGeometry geometry = activated && starId != null
                ? DomainGeometry.of(level, levels)
                : DomainGeometry.NONE;
        boolean hasDomain = geometry.hasDomain()
                && StarRegistryData.get(serverLevel).isDomainActive(starId);
        if (!hasDomain) {
            geometry = DomainGeometry.NONE;
        }
        // 已激活才谈“实际格数”：未激活时等级可能是旧值、领域也没生效，给 0 让客户端只显示倍率
        int domainRadiusBlocks = 0;
        int verticalHalfBlocks = 0;
        int searchRadiusBlocks = 0;
        if (activated) {
            int starLevel = level;
            if (hasDomain) {
                domainRadiusBlocks = geometry.radius();
                verticalHalfBlocks = geometry.verticalHalf();
            }
            if (hasSearch) {
                searchRadiusBlocks = Math.max(16,
                        (int) Math.round(Config.searchRadiusForLevel(starLevel) * stats.searchMultiplier()));
            }
        }
        List<NetFlavorSummary.PlayerEffect> effects = new ArrayList<>();
        for (DomainRules.PlayerEffect effect : rules.playerEffects()) {
            effects.add(new NetFlavorSummary.PlayerEffect(effect.effect(), effect.amplifier(),
                    effect.durationTicks()));
        }
        // 玩家数值倍率：与附加项分开收进子记录，主记录不随原语增长而膨胀
        NetFlavorSummary.Rates rates = new NetFlavorSummary.Rates(
                rules.rates().damageTaken(), rules.rates().knockback(),
                rules.rates().mineSpeed(), rules.rates().expGain());
        // 附加项：随原语增长的领域附加项 + 星核面的传送费用，打包成一个子记录免得主记录无限膨胀
        StarStats.TollSpec toll = stats.toll();
        NetFlavorSummary.Extras extras = new NetFlavorSummary.Extras(
                rules.allowFlight(), rules.feedFood(), rules.feedSaturation(), rules.breathAir(),
                rules.clearedEffects(), List.copyOf(rules.blockedMobs()),
                List.copyOf(rules.blockedCategories()),
                toll.hunger(), toll.experience(), toll.items(),
                toll.effect(), toll.durationTicks());
        // 每秒节拍 / 伤害窗口 / 属性加成 / 进出代价：与附加项同级的子记录，
        // 主记录不随原语增长而膨胀（与 Rates / Extras 的收法一致）
        NetFlavorSummary.Pulse pulse = new NetFlavorSummary.Pulse(
                rules.pulse().heal(), rules.pulse().bleed(), rules.pulse().repair(),
                rules.pulse().armorWear(), rules.pulse().drainExperience(), rules.pulse().starve());
        NetFlavorSummary.Window window = new NetFlavorSummary.Window(
                rules.window().cap(), rules.window().floor());
        NetFlavorSummary.Attributes attributes = new NetFlavorSummary.Attributes(
                rules.attributes().speed(), rules.attributes().armor(), rules.attributes().luck());
        // 离开惩罚是列表：领域重叠时多条都生效（同效果已在 DomainGate 里合并成最长时长）
        NetFlavorSummary.Gate gate = new NetFlavorSummary.Gate(
                rules.gate().entryHunger(), rules.gate().entryExperience(), rules.gate().entryItem(),
                rules.gate().entryCount(),
                rules.gate().entryEffect(), rules.gate().entryEffectTicks(),
                rules.gate().leaveEffects().stream()
                        .map(effect -> new NetFlavorSummary.Gate.LeaveEffect(
                                effect.effect(), effect.durationTicks()))
                        .toList(),
                rules.gate().leaveExperience());
        // 外部资源（附属原语的合并值）由服务端算成展示行：客户端不装附属也能准确显示
        List<FlavorSummaryRow> extraRows = new ArrayList<>();
        // 带上世界 / 星核坐标 / 星核身份：展示函数可以据此按地点变化（悬停框没有具体查看者）
        FlavorDescribeContext describeContext = FlavorDescribeContext.of(serverLevel, worldPosition, starId);
        extraRows.addAll(rules.resources().describe(describeContext));
        extraRows.addAll(stats.resources().describe(describeContext));
        return new NetFlavorSummary(hasDomain, rules.fallDamage(), rules.spawn(), rules.explosion(),
                rules.sleep(),
                hasGeometry, geometryRules.radiusMultiplier(), geometryRules.verticalMultiplier(),
                hasSearch, stats.searchMultiplier(), stats.treatAsOutdoors(),
                stats.shatter(), stats.shatterDust(),
                domainRadiusBlocks, verticalHalfBlocks, searchRadiusBlocks,
                // 记下这份净结果是用哪一版风味定义算的：客户端据此识别 /reload 后的旧快照
                FlavorRegistry.revision(), effects, rates, extras,
                stats.searchToll(), pulse, window, attributes, gate, extraRows);
    }

    /** 查询激活时锁定的成员方块坐标清单。 */
    public List<BlockPos> getMembers() {
        return members;
    }

    /** 判断指定坐标是否属于这台星核锁定的结构成员。 */
    public boolean isMember(BlockPos pos) {
        return members.contains(pos);
    }

    /** 记录激活时锁定的成员方块坐标清单。 */
    public void setMembers(List<BlockPos> members) {
        List<BlockPos> copied = new ArrayList<>(members.size());
        for (BlockPos pos : members) {
            copied.add(pos.immutable());
        }
        this.members = Collections.unmodifiableList(copied);
        setChanged();
    }

    /**
     * 取这台星核的唯一身份；还没有时**立即生成并持久化**。
     *
     * <p>生成时机放在「真正需要身份」的时刻（激活星引时），而不是方块实体构造时：
     * 未激活的星核只是一块方块，不需要占用身份；一旦星引激活，就固定下来。</p>
     *
     * @return 星核唯一身份
     */
    public UUID getOrCreateStarId() {
        if (starId == null) {
            starId = UUID.randomUUID();
            setChanged();
        }
        return starId;
    }

    /**
     * 取这台星核的唯一身份（可能为空，表示还没激活过）。
     *
     * @return 星核身份；从未激活过时为 {@code null}
     */
    @Nullable
    public UUID getStarId() {
        return starId;
    }

    /**
     * 换发一个新的星星身份（只用于“同一身份出现在两个坐标”的复制品）。
     *
     * <p>精准采集让身份可以随物品转移，复制物品就会造出两台同 id 的星核；注册表按 id
     * 建总索引，两条同 id 记录互相覆盖会让观星里选中的星与实际传送坐标错位。检测到这种情况时
     * 给**后激活的那一台**换新身份：名字、创建者、公有私有全部保留，只是它从此是
     * “另一颗长得一模一样的星星”（已记录它的玩家因此看不到这一台，与“合法搬运”保持区别）。</p>
     *
     * @return 新的星星身份
     */
    public UUID regenerateStarId() {
        starId = UUID.randomUUID();
        setChanged();
        return starId;
    }

    /**
     * 创建者名字（用于拼默认名）。
     *
     * <p>方法名带 {@code Star} 前缀：{@code BlockEntity} 自身已有一批获取类方法
     * （如 {@code getLevel()} 返回 {@code Level}），普通命名容易撞签名导致“无法覆盖”编译错误。</p>
     *
     * @return 创建者名字；未登记过时为空串
     */
    public String getStarOwner() {
        return owner;
    }

    /**
     * 创建者 UUID 字符串。
     *
     * @return 创建者 UUID；旧存档缺省时为空串
     */
    public String getStarOwnerUuid() {
        return ownerUuid;
    }

    /**
     * 判断指定玩家是否是这台星核的拥有者。
     *
     * <p>判定规则与 {@link com.glasstarnight.starwardhearth.star.StarEntry#isOwnedBy(String, String)}
     * 一致：优先比对 UUID（离线服重名也不会串），旧存档缺 UUID 时退回名字匹配。</p>
     *
     * @param playerUuid 玩家 UUID 字符串
     * @param playerName 玩家名字
     * @return 是拥有者返回 {@code true}
     */
    public boolean isOwnedBy(String playerUuid, String playerName) {
        if (!ownerUuid.isEmpty()) {
            return ownerUuid.equals(playerUuid);
        }
        return !owner.isEmpty() && owner.equals(playerName);
    }

    /**
     * 玩家自定义名字（空串表示用默认名）。
     *
     * @return 自定义名字
     */
    public String getStarName() {
        return customName;
    }

    /**
     * 星引等级。
     *
     * @return 等级（至少 1）
     */
    public int getStarLevel() {
        return level;
    }

    /**
     * 是否公有。
     *
     * @return 公有返回 {@code true}
     */
    public boolean isStarPublic() {
        return publicFlag;
    }

    /**
     * 覆写星引等级（激活时由匹配到的结构配方决定——**只与星引结构有关、被 json 定义**）。
     *
     * <p>为什么等级与拥有者分开写：拥有者只在放置时认主一次，等级则**每次激活都按当时
     * 匹配到的结构重算**——同一颗星搬到别处、换一套更高级的祭坛结构，它就是更高级的
     * 星引了。也正因等级跟着结构走，物品 NBT **不携带等级**（见 {@link #writeCarriedStarTag}）。</p>
     *
     * @param level 新等级（小于 1 时归一为 1）
     */
    public void setStarLevel(int level) {
        int normalized = Math.max(1, level);
        if (this.level == normalized) {
            return;
        }
        this.level = normalized;
        setChanged();
        // 等级决定“有没有领域”与几何倍率，净结果会跟着变：等级一改就重算重推，
        // 否则原地把 1 级星引升级成 3 级后，客户端还拿着旧结论、领域项一直不出现
        refreshDisplay();
    }

    /**
     * 在**放置时**把放置者写成这颗星的拥有者。
     *
     * <p>拥有者不随物品传承（见 {@link #saveStarTag()}）：谁把星核放下，谁就是它的主人。
     * 于是“用精准采集搬来的星核”对新主人天然可见可改，不会出现“自己搬的星核却又看不见”
     * 的怪事；服务器里两个人交接星核也不需要额外仪式——放下即易主。</p>
     *
     * <p>只在方块实体还没有拥有者时写入；已经有的不动，避免同一次放置流程里被重复覆盖。
     * 等级不在这里定，仍由激活时匹配到的结构配方决定（见 {@link #setStarLevel(int)}）。</p>
     *
     * @param ownerName 放置者名字
     * @param ownerUuid 放置者 UUID 字符串
     * @return 本次确实写入了拥有者返回 {@code true}
     */
    public boolean claimBy(String ownerName, String ownerUuid) {
        if (!this.owner.isEmpty() || ownerName == null || ownerName.isBlank()) {
            return false;
        }
        this.owner = ownerName;
        this.ownerUuid = ownerUuid == null ? "" : ownerUuid;
        setChanged();
        return true;
    }

    /**
     * 覆写自定义名字（改名时调用）。
     *
     * @param customName 新名字；空串表示回落到默认名
     */
    public void setStarName(String customName) {
        this.customName = customName == null ? "" : customName;
        setChanged();
        refreshDisplay();
    }

    /**
     * 覆写公有标志（切换公有 / 私有时调用）。
     *
     * @param publicFlag 是否公有
     */
    public void setStarPublic(boolean publicFlag) {
        this.publicFlag = publicFlag;
        setChanged();
        refreshDisplay();
    }

    /**
     * 当前挂着的风味集合。
     *
     * @return 不可变风味集合；没有风味时是 {@link AppliedFlavors#EMPTY}
     */
    public AppliedFlavors getFlavors() {
        return flavors;
    }

    /**
     * 覆盖风味集合并同步给客户端。
     *
     * <p>客户端悬停框直接读方块实体（玩家看得见的星核，区块一定在客户端加载着），
     * 所以这里必须补发一次方块更新——否则附加 / 洗掉风味后，玩家要等区块重载
     * 才能看到变化。</p>
     *
     * @param newFlavors 新的风味集合；{@code null} 视为空
     */
    public void setFlavors(@Nullable AppliedFlavors newFlavors) {
        this.flavors = newFlavors == null ? AppliedFlavors.EMPTY : newFlavors;
        setChanged();
        // 风味变了净结果必然变：refreshDisplay 会重算并走原版方块实体更新包。
        // 注意不能用 `level`：本类有一个 int 字段 `level`（星引等级），它遮蔽了
        // BlockEntity 的 `Level level` 字段；refreshDisplay 内部走 getLevel() 才拿得到世界
        refreshDisplay();
    }

    /**
     * 当前保存 / 携带的稳定度状态（激活时把它接回注册表，解除时由注册表回写）。
     *
     * @return 稳定度状态；旧存档没有记录时为 {@code null}
     */
    @Nullable
    public StabilityState stabilityState() {
        return stability;
    }

    /**
     * 静默写入稳定度状态（不刷新显示、不立刻推送方块更新）。
     *
     * <p>用于注册表在解除结构时把权威值交还给方块实体；显示与时间推进的服务会按需刷新。</p>
     *
     * @param state 新状态；{@code null} 表示清除
     */
    public void setStabilityState(@Nullable StabilityState state) {
        this.stability = state;
        setChanged();
    }

    /**
     * 当前同步给客户端的显示数据是否包含稳定度（服务端配置 + 激活状态共同决定）。
     *
     * @return 应该显示返回 {@code true}
     */
    public boolean showsStability() {
        return displayStabilityShown;
    }

    /**
     * 判断主手物品是不是稳定度修复材料（客户端预测用）。
     *
     * <p>联机服上客户端本地 COMMON 配置可能与服务器不同；优先使用服务端随方块实体
     * 同步下来的修复材料表，只有旧服务端没有下发该字段时才退回本地表。</p>
     *
     * @param stack 主手物品
     * @return 命中修复材料返回 {@code true}
     */
    public boolean matchesRepairMaterial(ItemStack stack) {
        return displayRepairRulesSynced
                ? StabilityRepairRules.matchAmount(stack, displayRepairRules) > 0.0D
                : StabilityRepairRules.matchAmount(stack) > 0.0D;
    }

    /**
     * 客户端悬停框要显示的稳定值。
     *
     * @return 当前值；未显示时值为 0
     */
    public double shownStabilityValue() {
        return displayStabilityValue;
    }

    /**
     * 客户端悬停框要显示的分母（非负为上限、负值为下限，服务端已选好）。
     *
     * @return 上限或下限
     */
    public double shownStabilityBound() {
        return displayStabilityBound;
    }

    /**
     * 当前稳定度是否因跌至下限而关闭了领域（用于悬停框给出正确原因）。
     *
     * @return 关闭中返回 {@code true}
     */
    public boolean shownStabilityClosed() {
        return displayStabilityClosed;
    }

    /**
     * 拼出这台星核的显示名（悬停框与星空共用同一套规则）。
     *
     * <p>优先自定义名，其次“XX的星引”，都没有则“无名星引”。未激活的星核没有星空档案，
     * 但方块实体里已经有拥有者与自定义名，因此同样能拼出正确的名字。</p>
     *
     * @return 显示名组件
     */
    public Component displayName() {
        return StarEntry.displayName(owner, customName);
    }

    /**
     * 客户端同步用的方块实体数据（显示字段 + 净结果，**不含 members**）。
     *
     * <p><b>必须重写</b>：1.20.1 的 {@code BlockEntity#getUpdateTag()} 默认返回**空标签**，
     * 区块数据包与 {@code sendBlockUpdated} 都靠它。不重写的话，客户端的星核方块实体里
     * 没有任何星星信息——悬停框会显示“无名星引 / 未激活 / 没有风味”，而服务端一切正常。</p>
     *
     * <p><b>净结果在这里现算</b>：它是派生数据，存档不存（见 {@link #displaySummary}），
     * 所以服务端第一次同步（区块加载 / 玩家进入跟踪范围）时补算一次；之后每次
     * {@link #refreshDisplay()} 都会先算好。**{@code /reload} 之后**内存里那份净结果是用
     * 旧定义算的，这里会比对 {@link FlavorRegistry#revision()} 自动重算（见
     * {@link #refreshStaleSummary()}）。客户端调用本方法时不会走服务端分支。</p>
     *
     * <p><b>为什么不直接 {@code saveWithoutMetadata()}</b>：那会把 {@code members}（星引成员
     * 坐标清单）也带上。客户端没有任何代码读它（{@link #getMembers()} 只在服务端的破坏 /
     * 解除流程里用），结构一大（上限 128 件）就是每个星核的区块包与更新包白背一份坐标表。
     * <b>客户端不要读 {@code members}——同步包里没有它。</b></p>
     *
     * @return 发给客户端的方块实体数据
     */
    @Override
    public CompoundTag getUpdateTag() {
        // 没算过 / 风味定义已重载时在这里补算：同步是唯一覆盖所有星核与所有时机的收口点
        refreshStaleSummary();
        // 稳定度：先按注册表权威值刷新本地镜像，再按服务端配置算好显示字段（客户端不读服务端配置）
        if (getLevel() instanceof ServerLevel serverLevel) {
            syncStabilityFromRegistry(serverLevel);
            prepareStabilityDisplay();
        }
        CompoundTag tag = new CompoundTag();
        writeDisplayTag(tag);
        return tag;
    }

    /**
     * 供服务端在数据变化时把方块实体内容推给**跟踪该区块**的玩家。
     *
     * <p>1.20.1 的 {@code BlockEntity#getUpdatePacket()} 默认返回 {@code null}，也就是
     * {@code sendBlockUpdated} 只发方块状态、**不发方块实体数据**——客户端会一直停在
     * 区块加载那一刻的值，直到退出重进（区块重新加载走 {@link #getUpdateTag()}）。
     * 之前悬停框“实测要退出重进才更新”的根因就是这里漏了覆写。</p>
     *
     * <p>数据由 {@link #getUpdateTag()} 提供，因此同样不含 {@code members}。</p>
     *
     * @return 方块实体更新包
     */
    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /**
     * 写“客户端显示所需”的那部分字段（激活状态 + 星星信息 + 净结果）。
     *
     * <p>与存档用的 {@link #saveAdditional} 分开：这边刻意不写成员坐标清单，
     * 净结果也只进同步包、不进存档。</p>
     *
     * @param tag 待写入的 NBT 标签
     */
    private void writeDisplayTag(CompoundTag tag) {
        tag.putBoolean(KEY_ACTIVATED, activated);
        writeStarTag(tag);
        // 显示用的分母由服务端按当前配置选好（非负取上限、负值取下限），客户端只负责显示
        tag.putBoolean(KEY_STABILITY_SHOWN, displayStabilityShown);
        tag.putDouble(KEY_STABILITY_BOUND, displayStabilityBound);
        if (displayStabilityShown) {
            ListTag repairList = new ListTag();
            for (String entry : displayRepairEntries) {
                repairList.add(StringTag.valueOf(entry));
            }
            tag.put(KEY_STABILITY_REPAIR_RULES, repairList);
        }
        if (displaySummary != null) {
            CompoundTag summaryTag = new CompoundTag();
            displaySummary.save(summaryTag);
            tag.put(KEY_SUMMARY, summaryTag);
        }
    }

    /**
     * 将激活状态、成员清单与完整星星信息写入 NBT。
     *
     * @param tag 待写入的 NBT 标签
     */
    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean(KEY_ACTIVATED, activated);
        ListTag memberList = new ListTag();
        for (BlockPos member : members) {
            memberList.add(LongTag.valueOf(member.asLong()));
        }
        tag.put(KEY_MEMBERS, memberList);

        writeStarTag(tag);
    }

    /**
     * 从 NBT 读取激活状态、成员清单与完整星星信息。
     *
     * @param tag 区块存档中的 NBT 标签
     */
    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        activated = tag.getBoolean(KEY_ACTIVATED);
        // 兼容没有成员清单的旧存档：缺省视为空清单，解除时宁可漏判也不误判。
        // 注意 1.20.1 的 ListTag 没有数值取值方法，必须把元素取出为 LongTag 再读 long。
        ListTag memberList = tag.getList(KEY_MEMBERS, Tag.TAG_LONG);
        List<BlockPos> loaded = new ArrayList<>(memberList.size());
        for (int i = 0; i < memberList.size(); i++) {
            loaded.add(BlockPos.of(((LongTag) memberList.get(i)).getAsLong()));
        }
        // 不变量守卫：未激活的星核绝不该持有成员清单。精准采集掉落的物品 NBT 可以被人为改写，
        // 这里兜住“带着旧清单被搬到别处”的情况，避免下次解除时去还原一堆不相干的坐标。
        members = activated ? Collections.unmodifiableList(loaded) : List.of();

        readStarTag(tag);
        // 稳定度显示数据：读档（存档 NBT 不含这些键）时默认不显示，服务端首次同步会现算；
        // 客户端从同步包读回来的才是完整显示状态
        displayStabilityShown = tag.getBoolean(KEY_STABILITY_SHOWN);
        displayStabilityBound = tag.getDouble(KEY_STABILITY_BOUND);
        displayStabilityValue = stability == null ? 0.0D : stability.value();
        displayStabilityClosed = displayStabilityShown && stability != null && stability.closed();
        // 修复材料表：有键表示服务端明确下发了服务端权威表（空列表也是权威值：没有可修复材料）；
        // 没键时旧服务端 / 存档读回，客户端预测退回本地表。
        if (tag.contains(KEY_STABILITY_REPAIR_RULES, Tag.TAG_LIST)) {
            ListTag repairList = tag.getList(KEY_STABILITY_REPAIR_RULES, Tag.TAG_STRING);
            List<String> entries = new ArrayList<>(repairList.size());
            for (int i = 0; i < repairList.size(); i++) {
                entries.add(repairList.getString(i));
            }
            displayRepairEntries = List.copyOf(entries);
            displayRepairRules = StabilityRepairRules.parseAll(displayRepairEntries, false);
            displayRepairRulesSynced = true;
        } else {
            displayRepairEntries = List.of();
            displayRepairRules = List.of();
            displayRepairRulesSynced = false;
        }
        // 净结果是同步包里的派生数据（存档没有它）：读档时为空，服务端首次同步会现算。
        // displayRevision 每次 load 自增——客户端据此丢弃悬停框的旧行列表。
        displaySummary = NetFlavorSummary.load(tag.contains(KEY_SUMMARY)
                ? tag.getCompound(KEY_SUMMARY) : null);
        summaryComputed = tag.contains(KEY_SUMMARY);
        displayRevision++;
    }

    /**
     * 把星星信息（身份 / 创建者 / 名字 / 等级 / 公有）写入指定标签。
     *
     * <p>存档与“精准采集掉落的物品 NBT”共用这一份键：同一段数据两处读写，
     * 就不会出现搬完家丢字段的偏差。</p>
     *
     * @param tag 待写入的 NBT 标签
     */
    private void writeStarTag(CompoundTag tag) {
        if (starId != null) {
            tag.putString(KEY_STAR_ID, starId.toString());
        }
        tag.putString(KEY_OWNER, owner);
        tag.putString(KEY_OWNER_UUID, ownerUuid);
        tag.putString(KEY_CUSTOM_NAME, customName);
        tag.putInt(KEY_LEVEL, level);
        tag.putBoolean(KEY_PUBLIC, publicFlag);
        flavors.save(tag, KEY_FLAVORS);
        writeStabilityTag(tag);
    }

    /**
     * 把稳定度状态写入指定标签（存档 / 物品携带共用）。
     *
     * @param tag 目标标签
     */
    private void writeStabilityTag(CompoundTag tag) {
        if (stability == null) {
            return;
        }
        CompoundTag stabilityTag = new CompoundTag();
        stability.writeTo(stabilityTag);
        tag.put(KEY_STABILITY, stabilityTag);
    }

    /**
     * 把**要随物品搬走**的星星信息写入指定标签（比存档少写三个键）。
     *
     * <p><b>刻意不写 {@code owner} / {@code ownerUuid}</b>：拥有者由**放置时**的玩家决定，
     * 不是随物品传承的历史信息。这样“谁把它放下，谁就是这颗星的主人”——搬运后的星核
     * 对新主人天然可见可改，不会出现“我辛苦搬来的星核，自己却看不见也用不了”的怪事。</p>
     *
     * <p><b>刻意不写 {@code level}</b>：星引等级只与星引结构有关（被 json 定义），
     * 每次激活都按当时匹配到的配方重算——搬到新位置换一套结构，等级就跟着新结构走。
     * 自定义名 / 公有标志 / 身份仍随物品走，星星本身还是同一颗。</p>
     *
     * @param tag 待写入的 NBT 标签
     */
    private void writeCarriedStarTag(CompoundTag tag) {
        if (starId != null) {
            tag.putString(KEY_STAR_ID, starId.toString());
        }
        tag.putString(KEY_CUSTOM_NAME, customName);
        tag.putBoolean(KEY_PUBLIC, publicFlag);
        // 风味属于“这颗星星记得的东西”，与名字 / 公有位同一层级，随物品搬家
        flavors.save(tag, KEY_FLAVORS);
        // 稳定度同样跟随星核身份：精准采集搬家 / 解除后重新激活都不能丢
        writeStabilityTag(tag);
    }

    /**
     * 从指定标签读出星星信息。
     *
     * <p>旧存档（以及任何缺字段的外部 NBT）都按“未赋予身份 / 空创建者 / 1 级 / 私有”兜底，
     * 宁可当作一颗全新的无名星星，也不要把别人的名字 / 所有权误读进来。</p>
     *
     * @param tag 存放星星信息的 NBT 标签
     */
    private void readStarTag(CompoundTag tag) {
        String rawId = tag.getString(KEY_STAR_ID);
        starId = rawId.isEmpty() ? null : parseUuid(rawId);
        owner = tag.getString(KEY_OWNER);
        ownerUuid = tag.getString(KEY_OWNER_UUID);
        customName = tag.getString(KEY_CUSTOM_NAME);
        level = Math.max(1, tag.getInt(KEY_LEVEL));
        publicFlag = tag.getBoolean(KEY_PUBLIC);
        flavors = AppliedFlavors.load(tag, KEY_FLAVORS);
        stability = StabilityState.readFrom(tag.getCompound(KEY_STABILITY));
    }

    /**
     * 判断这台星核是否**真的携带星星信息**（会随精准采集掉落的那些）。
     *
     * <p>判据只看“随物品搬走的那部分”：<b>身份 {@code starId}</b>（首次激活时生成）或
     * <b>自定义名</b>。刻意<b>不</b>把 {@code owner} 算进来：拥有者在放置时就写好了，
     * 一台刚放下、从未激活的星核已经“有主人”，但它还不是一颗星星——若把它也判成
     * “带星星信息”，掉落物就会挂上一段只有默认值（空名字 / 私有）的空壳 NBT，
     * 既没意义，还会因为 NBT 不同而**无法与正常星核堆叠**。</p>
     *
     * <p>这也是 Waystones 的行为：只有已经被“点亮 / 使用过”的石碑才会记住名字等内容，
     * 一块刚放下就拆走的石碑就是一块普通石碑。</p>
     *
     * @return 真的携带星星信息返回 {@code true}
     */
    public boolean hasStarInfo() {
        return starId != null || !customName.isEmpty() || !flavors.isEmpty();
    }

    /**
     * 从**物品**上取出星星信息那一段 NBT。
     *
     * @param stack 星核物品
     * @return 星星信息 NBT；物品没有携带时返回 {@code null}
     */
    @Nullable
    public static CompoundTag starTagOf(ItemStack stack) {
        return stack.getTagElement(ITEM_BLOCK_ENTITY_TAG);
    }

    /**
     * 把星星信息写进**物品**的方块实体数据段（精准采集掉落时调用）。
     *
     * <p>只覆盖 {@code BlockEntityTag} 里的星星字段，不碰物品自身其它 NBT。</p>
     *
     * @param stack 星核物品
     * @param star  星星信息 NBT（来自 {@link #saveStarTag()}）
     */
    public static void attachStarTag(ItemStack stack, CompoundTag star) {
        stack.getOrCreateTag().put(ITEM_BLOCK_ENTITY_TAG, star);
    }

    /**
     * 判断一段“物品上的方块实体 NBT”里是否混入了**不随物品走的字段**。
     *
     * <p>正常掉落流程（{@link #saveStarTag()}）绝不会写这三个键，所以命中即说明这段 NBT
     * 被命令 / 其它模组改写过、或来自旧版本的掉落物——放置前必须清理。</p>
     *
     * @param tag 物品上的方块实体 NBT
     * @return 含 {@code activated}、{@code members} 或 {@code level} 时返回 {@code true}
     */
    public static boolean hasNonCarriableKeys(CompoundTag tag) {
        return tag.contains(KEY_ACTIVATED) || tag.contains(KEY_MEMBERS) || tag.contains(KEY_LEVEL);
    }

    /**
     * 剔除不随物品走的字段，返回一份干净的星星 NBT 副本。
     *
     * <p>三个键都不该跟着物品走：</p>
     * <ul>
     *     <li>{@code activated}：搬家后必须重新激活；</li>
     *     <li>{@code members}：**绝对坐标**清单，带过去只会指到别人的结构上；</li>
     *     <li>{@code level}：星引等级只与结构有关（被 json 定义），激活时重算，
     *         不是随物品传承的属性。</li>
     * </ul>
     *
     * @param tag 物品上的方块实体 NBT
     * @return 剔除了不随物品走字段的副本（不修改入参）
     */
    public static CompoundTag withoutNonCarriableKeys(CompoundTag tag) {
        CompoundTag cleaned = tag.copy();
        cleaned.remove(KEY_ACTIVATED);
        cleaned.remove(KEY_MEMBERS);
        cleaned.remove(KEY_LEVEL);
        return cleaned;
    }

    /**
     * 导出**只含星星信息**的 NBT，供精准采集掉落的物品携带。
     *
     * <p>刻意不写 {@code activated} 与 {@code members}：激活状态属于“这台星引此刻是否
     * 在工作”，搬家后必须重新激活才算数；成员清单更是**绝对坐标**，跟着物品走会指到
     * 别人的结构上。物品只带走“我是哪颗星星、我叫什么、公有还是私有”。</p>
     *
     * <p><b>同样不写拥有者与等级</b>（见 {@link #writeCarriedStarTag}）：拥有者由放置者
     * 决定；星引等级只与结构有关（被 json 定义），重新激活时按新结构重算。</p>
     *
     * <p>这段 NBT 被放回物品的 {@code BlockEntityTag} 后，重新放置时由原版
     * {@code BlockItem#updateCustomBlockEntityTag} 自动灌回新的方块实体，
     * 于是身份 / 名字 / 公有私有原样恢复。</p>
     *
     * <p><b>没有任何可搬走的信息时返回空 {@link CompoundTag}</b>（见 {@link #hasStarInfo()}）：
     * 掉落流程据此决定“要不要挂 NBT”。挂一段只有默认值（空名字 / 私有）的空壳，
     * 除了让物品无法与普通星核堆叠之外没有任何作用。</p>
     *
     * @return 只含星星信息的 NBT 片段；没有星星信息时为空片段
     */
    public CompoundTag saveStarTag() {
        CompoundTag tag = new CompoundTag();
        if (!hasStarInfo()) {
            // 从没激活过、也没改过名的星核：一颗“还没有成为星星”的方块，什么都不带走
            return tag;
        }
        // 活跃星引的注册表镜像才是权威：掉落前先同步，避免把最多一秒前的旧值写进物品 NBT
        if (getLevel() instanceof ServerLevel serverLevel) {
            syncStabilityFromRegistry(serverLevel);
        }
        writeCarriedStarTag(tag);
        return tag;
    }

    /**
     * 从物品携带的 NBT 判断是否是一台“带星星的星核”（供物品 tooltip 用）。
     *
     * <p>与无参的 {@link #hasStarInfo()} 分开命名，避免“实例 / 静态同名重载”在阅读时混淆：
     * 那个问的是“这台方块实体带不带星星”，这个问的是“这段物品 NBT 带不带星星”。</p>
     *
     * @param tag 物品上的星星 NBT；可为 {@code null}
     * @return 带有星星信息返回 {@code true}
     */
    public static boolean hasStarInfoIn(@Nullable CompoundTag tag) {
        if (tag == null || tag.isEmpty()) {
            return false;
        }
        return !tag.getString(KEY_STAR_ID).isEmpty()
                || !tag.getString(KEY_CUSTOM_NAME).isEmpty()
                || !AppliedFlavors.load(tag, KEY_FLAVORS).isEmpty();
    }

    /**
     * 从物品携带的 NBT 读出**自定义名字**（tooltip 用；物品不带拥有者，故没有默认名可拼）。
     *
     * @param tag 物品上的星星 NBT；可为 {@code null}
     * @return 自定义名字；未自定义时为空串
     */
    public static String starCustomNameOf(@Nullable CompoundTag tag) {
        return tag == null ? "" : tag.getString(KEY_CUSTOM_NAME);
    }

    /**
     * 从物品携带的 NBT 拼出星星显示名（与星空里显示的名字同源，见
     * {@link com.glasstarnight.starwardhearth.star.StarEntry#displayName(String, String)}）。
     *
     * <p>物品**不携带拥有者**（拥有者在放置时由放置者确定），因此这里没有“XX的星引”
     * 可拼：有自定义名就显示自定义名，否则显示“无名星引”。</p>
     *
     * @param tag 物品上的星星 NBT；可为 {@code null}
     * @return 显示名；没有自定义名时返回“无名星引”
     */
    public static Component starDisplayName(@Nullable CompoundTag tag) {
        return StarEntry.displayName("", starCustomNameOf(tag));
    }

    /**
     * 从物品携带的 NBT 读出公有标志（tooltip 用）。
     *
     * @param tag 物品上的星星 NBT；可为 {@code null}
     * @return 公有返回 {@code true}
     */
    public static boolean starPublicOf(@Nullable CompoundTag tag) {
        return tag != null && tag.getBoolean(KEY_PUBLIC);
    }

    /**
     * 从物品携带的 NBT 读出**已附加的风味**（tooltip 用）。
     *
     * <p>风味属于“这颗星星记得的东西”，随精准采集跟着物品走（见 {@link AppliedFlavors}）。
     * 但旧版物品提示只显示名字与公有标志，搬进背包的星核看不出自己挂了什么风味，只能
     * 放下再对准它看悬停框。这里给一个只读入口，客户端 tooltip 直接用。</p>
     *
     * @param tag 物品上的星星 NBT；可为 {@code null}
     * @return 风味集合；没有时返回 {@link AppliedFlavors#EMPTY}
     */
    public static AppliedFlavors flavorsOf(@Nullable CompoundTag tag) {
        return tag == null ? AppliedFlavors.EMPTY : AppliedFlavors.load(tag, KEY_FLAVORS);
    }

    /**
     * 从字符串解析 UUID，失败时返回 {@code null}。
     *
     * @param raw UUID 字符串
     * @return 解析结果；格式非法时为 {@code null}
     */
    @Nullable
    private static UUID parseUuid(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
