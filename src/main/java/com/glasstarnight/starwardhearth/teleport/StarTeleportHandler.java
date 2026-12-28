package com.glasstarnight.starwardhearth.teleport;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.api.StarwardHearthEvents;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlock;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.damage.ModDamageTypes;
import com.glasstarnight.starwardhearth.effect.ModEffects;
import com.glasstarnight.starwardhearth.event.DissonanceAfterglowHandler;
import com.glasstarnight.starwardhearth.event.GravityDisorderHandler;
import com.glasstarnight.starwardhearth.flavor.FlavorPresentation;
import com.glasstarnight.starwardhearth.flavor.StarStats;
import com.glasstarnight.starwardhearth.flavor.effect.PresentationTrigger;
import com.glasstarnight.starwardhearth.guide.GuideService;
import com.glasstarnight.starwardhearth.guide.GuideStep;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.glasstarnight.starwardhearth.star.GuidingStarData;
import com.glasstarnight.starwardhearth.star.GuidingStarEntry;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarKey;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.glasstarnight.starwardhearth.stat.ModStats;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 观星传送的服务端权威逻辑。
 *
 * <p>客户端只在“长按拉满”时发来一个目标（{@link StarKey}：维度 + 星核坐标），其余全部由服务端决定：
 * 目标维度是否存在、目标是否仍在该维度的星空注册表里、是否允许跨维度、玩家是否还站在已激活星核上、
 * 落点是否安全、这次传送算不算“规范”。客户端伪造维度或坐标只能得到一个“星引已失联”的提示。</p>
 *
 * <p>流程（全部在服务端主线程执行）：</p>
 * <ol>
 *     <li>校验总开关，并把目标维度 ID 解析成 {@link ServerLevel}（未加载 / 不存在则拒绝）；</li>
 *     <li>按**目标维度**反查星引档案并核对身份（{@link StarRegistryData#star}）；
 *         跨维度时再校验服务器是否允许（{@link Config#teleportCrossDimensionEnabled}）；</li>
 *     <li>可选校验“玩家仍站在已激活星核上”，同维度下拒绝“传送到脚下这台星引”；</li>
 *     <li>在**目标维度**里用 {@link LandingSite} 找落点：星核上方优先，被挡住就在附近找安全点；</li>
 *     <li>传送（朝向不变）、清掉落速度；**只有“不规范的传送”才结算引星失谐**
 *         （{@link TeleportRegularity} 判出发 / 目标星核是否露天、头顶三格是否空着）；
 *         规范传送不结算引星失谐（风味传送费用另计，见 {@link TeleportToll}）；</li>
 *     <li>最后在起点与落点各播一次下界传送门音效，并把“起点 + 落点”按维度分别广播
 *         —— <b>服务端不生成任何粒子</b>，粒子由各客户端按自己的配置生成（见
 *         {@code network/StarTeleportEffectMessage} 与 {@code client/StarTeleportEffect}）。</li>
 * </ol>
 *
 * <p><b>跨维度是怎么走通的</b>：原版 {@code ServerPlayer#teleportTo(ServerLevel, x, y, z, yaw, pitch)}
 * 内部会发 Respawn 包、把玩家从未加载列表迁到目标维度、刷新权限 / 等级 / 状态并触发
 * {@code PlayerChangedDimensionEvent}（{@code event/StarSyncHandler} 借此重发星空数据）。
 * 但它会被其它模组通过 {@code EntityTravelToDimensionEvent} 取消，因此调用后必须
 * 复查 {@code player.serverLevel()} 是否真的换了维度，没换就按失败处理——
 * 不能再往下结算代价、播落点音效，否则玩家会“在原地受罚”。</p>
 */
public final class StarTeleportHandler {

    /** 日志记录器：排查“音效 / 粒子没出现”时确认起点、落点与广播人数。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 工具类，禁止实例化。 */
    private StarTeleportHandler() {
    }

    /**
     * 处理一次观星传送请求。
     *
     * @param player 发起请求的服务端玩家
     * @param target 传送目标（目标维度 + 目标星核坐标）
     */
    public static void attempt(ServerPlayer player, StarKey target) {
        // 总开关关掉时告诉玩家（客户端本地开关同步关闭时不会走到这里）
        TeleportFailure failure = TeleportGate.checkEnabled(
                Config.stargazingEnabled, TeleportFailure.STARGAZING_DISABLED);
        if (failure != null) {
            failure.send(player);
            return;
        }

        ServerLevel originLevel = player.serverLevel();
        // 先认“是不是自己的引路星”：引路星不是星核、不在星引注册表里，必须在普通星核校验
        // 之前分流，否则一定会被下面的注册表检查判成“星引已失联”。服务端只按发送者自己的
        // 记录比对身份，客户端伪造别人的引路星 id 也只会掉进普通分支被拒绝。
        // 判定本身在 TeleportRouting（纯函数，三分支由 Selftest 覆盖），这里只取记录并转发。
        GuidingStarEntry guiding = TeleportRouting.selectGuidingStar(
                GuidingStarData.get(originLevel).get(player.getGameProfile().getId()), target.id());
        if (guiding != null) {
            GuidingStarTeleport.attempt(player, guiding);
            return;
        }
        MinecraftServer server = player.getServer();
        ServerLevel targetLevel = server == null ? null : resolveLevel(server, target.dimension());
        if (targetLevel == null) {
            // 维度被移除，或该维度当前没有加载（例如模组维度尚未初始化）
            TeleportFailure.DIMENSION_UNREACHABLE.send(player);
            return;
        }

        boolean crossDimension = targetLevel != originLevel;
        // 服务器关闭跨维度传送时直接拒绝
        failure = TeleportGate.checkCrossDimension(crossDimension, Config.teleportCrossDimensionEnabled,
                TeleportFailure.CROSS_DIMENSION_DENIED);
        if (failure != null) {
            failure.send(player);
            return;
        }

        // 目标校验：客户端声称的“身份 + 维度 + 坐标”必须与活跃索引完全对上。
        // 按位置反查后比对身份，一举挡住两类伪造：① 坐标指向别处；② 星核被拆掉重建后
        // 旧身份（坐标相同但 id 已变）冒充新星核。
        StarRegistryData registry = StarRegistryData.get(originLevel);
        StarEntry byPos = registry.star(target.dimension(), target.pos());
        if (byPos == null || !byPos.id().equals(target.id())) {
            TeleportFailure.STAR_LOST.send(player);
            return;
        }
        StarEntry targetStar = byPos;

        // 可见性校验：私有且未记录的星核，其它玩家看不见也传不过去（与 Waystones 一致）。
        // 客户端缓存里根本没有这颗星，正常情况下选不到；这里再挡一次伪造坐标的直连请求。
        boolean discovered = registry.hasDiscovered(player.getGameProfile().getId(), target.id());
        if (!targetStar.isVisibleTo(player.getGameProfile().getId().toString(),
                player.getGameProfile().getName(), discovered)) {
            TeleportFailure.NOT_RECORDED.send(player);
            return;
        }

        // 本人主动忽略（灰显 / 已移除）的星不传送：客户端本来长按不动它，这里再挡一次伪造直连
        UUID playerId = player.getGameProfile().getId();
        if (registry.isIgnored(playerId, targetStar.id())) {
            TeleportFailure.IGNORED.send(player);
            return;
        }

        // 记录玩家此刻站着的星核（找不到时为 null），用于反作弊与“自身传送”拦截
        BlockPos standingCore = findStandingCore(player);
        failure = TeleportGate.checkStandingCore(Config.teleportRequireStandingOnCore, standingCore != null,
                TeleportFailure.NEED_STANDING_CORE);
        if (failure != null) {
            failure.send(player);
            return;
        }
        // 不能传送到自己正站着的这台星引：那样玩家原地不动，却会白跑一次传送流程。
        // 跨维度时玩家根本不在目标世界，坐标数值相同也不是同一台星引，故只在同维度下判等。
        failure = TeleportGate.checkSameCore(
                !crossDimension && target.pos().equals(standingCore), TeleportFailure.SAME_CORE);
        if (failure != null) {
            failure.send(player);
            return;
        }

        // 校验链走完：实物校验 / 落点搜索 / 移动 / 结算全部交给公共骨架（travel）。
        // 观星镜复用同一个骨架，区别只有「不站桩」与「不叠加星核风味的传送费用」两项。
        BlockPos fromPos = player.blockPosition();
        if (travel(player, targetLevel, target, targetStar, true, true,
                StarwardHearthEvents.StarTeleportCompleted.Kind.CORE)) {
            // 对外只读通知：整条传送结算完成（移动 / 扣费 / 表现 / 引导）之后才发
            TeleportCompletion.postCompleted(player, StarwardHearthEvents.StarTeleportCompleted.Kind.CORE,
                    originLevel, fromPos, targetLevel, target.id());
        }
    }

    /**
     * 把玩家移动到目标维度的落点。
     *
     * <p><b>为什么先给落点区块打票</b>（对照 Waystones 的 {@code teleportEntity}）：
     * 原版给玩家自己的 {@code PLAYER} ticket 要等“位置包发完、下一个 tick 的区块追踪”
     * 才接管；在这几 tick 的空窗里，刚被我们读进内存的落点区块仍可能被卸载。
     * 客户端收不到地形时，本地玩家会按“脚下没有方块”做下落预测——服务端坐标是对的，
     * 但观感就是“传送后往下坠”。{@code TicketType.POST_TELEPORT} 是原版为传送准备的
     * 短命 ticket（自带超时，不需要手动释放），把它按 Waystones 的用法打在落点区块上
     * （半径 1、持有者为实体 ID），正好覆盖这段空窗，且不会留下永久强加载。</p>
     *
     * <p>「提前短暂强加载」的正确形态就是这一步：不是把区块钉死，而是让它在传送前后
     * 若干 tick 内不会被回收，等玩家的常规区块追踪接上就自动失效。</p>
     *
     * @param player      服务端玩家
     * @param targetLevel 目标维度
     * @param site        落点坐标（{@link LandingSite} 给出的脚部位置）
     * @return 确实落在目标维度里返回 {@code true}；跨维度被取消返回 {@code false}
     */
    static boolean moveTo(ServerPlayer player, ServerLevel targetLevel, Vec3 site) {
        // 落点所在区块的短命票：位置包与客户端区块追踪之间的空窗靠它撑住
        ChunkPos landingChunk = new ChunkPos(BlockPos.containing(site.x, site.y, site.z));
        targetLevel.getChunkSource().addRegionTicket(TicketType.POST_TELEPORT, landingChunk, 1, player.getId());

        // 骑乘状态下传送会把坐骑留在原地、玩家被移动校验拉回去；原版 /tp 也不带坐骑，
        // 这里先下车（与 Waystones 一致），避免刚落地就被“拽回”到出发点。
        // 朝向在下车之前取：骑乘时玩家的 yaw 跟随坐骑，下车动作不该参与“传送后朝向”的计算
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        player.stopRiding();

        if (player.serverLevel() == targetLevel) {
            // 同维度：三参版本只发位置包，服务端坐标要等客户端回执才更新；
            // 这里立刻同步一次，否则后面的音效 / 粒子会按“旧位置”分发
            player.teleportTo(site.x, site.y, site.z);
            player.setPos(site.x, site.y, site.z);
            return true;
        }

        // 跨维度：朝向保持原样（yaw 在前、pitch 在后），原版会处理 Respawn 包与维度迁移，
        // 并触发 PlayerChangedDimensionEvent（星空数据随之重发）
        player.teleportTo(targetLevel, site.x, site.y, site.z, yaw, pitch);
        if (player.serverLevel() != targetLevel) {
            return false;
        }
        // 换维度后经验条可能不同步（Waystones 里同样补了这一发，注释说连原版 /tp 也会漏），
        // 不补的话跨维度传送后经验条会停在旧值，直到下次获得经验才刷新
        player.connection.send(new ClientboundSetExperiencePacket(
                player.experienceProgress, player.totalExperience, player.experienceLevel));
        return true;
    }

    /**
     * 把“目标维度 ID”解析成服务端维度对象。
     *
     * @param server    服务器实例
     * @param dimension 维度 ID（来自客户端，必须当作不可信输入）
     * @return 已加载的服务端维度；该维度不存在 / 未加载时返回 {@code null}
     */
    @Nullable
    static ServerLevel resolveLevel(MinecraftServer server, ResourceLocation dimension) {
        // 用 ResourceKey 查而不是自己维护映射，维度被数据包移除时这里自然返回 null
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
    }

    /**
     * 预热目标星核所在的区块（已加载时立刻返回）。
     *
     * <p><b>“跨维度会不会卡虚空”的结论：不会。</b>三条理由：</p>
     * <ol>
     *     <li>{@link LandingSite} 只接受“脚与头两格可通行、脚下有实心支撑、无危险方块”的位置，
     *         根本不会把玩家放进虚空——找不到安全点就拒绝传送；</li>
     *     <li>落点搜索走 {@code Level#getBlockState}，它在返回方块状态前会把区块加载到
     *         {@code FULL} 状态，因此“传过去时地形还没到”不存在；</li>
     *     <li>传送后玩家自带原版 {@code PLAYER} ticket，周围区块按视距被强加载；
     *         即使某一刻区块没加载，实体在未加载区块里也不 tick，不会下坠。</li>
     * </ol>
     *
     * <p>这里只做一次显式 {@code getChunk}：已加载时立即返回，真正读盘时把耗时写进日志，
     * 便于把卡顿归因到“读盘”而不是“传送逻辑”。落点区块的短命票在 {@link #moveTo} 里打。</p>
     *
     * @param level 目标维度
     * @param pos   目标星核坐标（只预热它所在的区块）
     */
    static void warmUpTargetChunk(ServerLevel level, BlockPos pos) {
        int chunkX = pos.getX() >> 4;
        int chunkZ = pos.getZ() >> 4;
        // hasChunk 只查“此刻是否已加载”、不会触发加载，用来决定是否值得记一条耗时日志
        boolean alreadyLoaded = level.hasChunk(chunkX, chunkZ);
        long startNanos = System.nanoTime();
        LevelChunk chunk = level.getChunk(chunkX, chunkZ);
        long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000L;
        if (!alreadyLoaded) {
            LOGGER.debug("[StarwardHearth] 目标区块已就位：{} {}，读盘 {} ms",
                    level.dimension().location(), chunk.getPos(), elapsedMillis);
        }
    }

    /**
     * 找出玩家当前站着的已激活星核。
     *
     * <p>玩家中心可能贴近方块边缘（判定允许 ±0.6 格），此时“脚下那一格”不一定
     * 正好是星核，所以在脚部附近 3×3×3 范围内逐格检查，与
     * {@link StarCoreBlock#isStandingOn} 使用同一套站立判定。</p>
     *
     * <p>只查玩家所在维度：站立判定是“同一世界里的相对位置”，跨维度时玩家不可能
     * 站在目标世界的星核上，因此跨维度分支不需要也不应该用它做自身传送判等。</p>
     *
     * @param player 服务端玩家
     * @return 站着的已激活星核坐标；不站在任何星核上时为 {@code null}
     */
    @Nullable
    // 这里只是用 level() 查方块状态，世界由服务端持有、不由本方法关闭，抑制“资源未关闭”检查
    @SuppressWarnings("resource")
    static BlockPos findStandingCore(ServerPlayer player) {
        BlockPos base = player.blockPosition();
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos candidate = base.offset(dx, dy, dz);
                    BlockState state = player.level().getBlockState(candidate);
                    if (state.is(ModBlocks.STAR_CORE.get())
                            && state.getValue(StarCoreBlock.ACTIVATED)
                            && StarCoreBlock.isStandingOn(player, candidate)) {
                        return candidate;
                    }
                }
            }
        }
        return null;
    }

    /**
     * 传送的**公共骨架**：实物校验 → 规范判定 → 落点搜索 → 移动 → 结算。
     *
     * <p>两个调用方：观星长按（{@link #attempt}，已经做完坐标 / 身份 / 可见性 / 站桩校验）
     * 与观星镜（{@code AstralMirrorTeleport}，已做完绑定 / 充能 / 冷却校验）。
     * 本方法<b>不重复</b>那些入口校验，只做「到了这里就该做的事」。</p>
     *
     * <p><b>出发端不站桩时会怎样</b>：{@code standingCore} 为 {@code null} 时，
     * {@link TeleportRegularity#isProper} 对这一头恒判规范；但玩家如果正好站在另一台星核上，
     * travel 现查到的 {@code standingCore} 非空，出发端仍会参与失谐判定（观星镜也一样）。</p>
     *
     * @param player      发起传送的玩家
     * @param targetLevel 目标维度（已解析）
     * @param target      目标星引（维度 + 坐标 + 身份）
     * @param targetStar  已按注册表校验过的目标档案
     * @param chargeToll  是否结算出发星核的传送费用（风味的 toll）；
     *                    观星长按为 {@code true}，观星镜为 {@code false}（它自己收充能）
     * @param allowDissonance 这一次传送是否参与引星失谐判定；观星长按恒为 {@code true}，
     *                    观星镜读 {@code mirror.dissonanceEnabled}（默认也参与）
     * @param kind        入口类型（{@code CORE} / {@code MIRROR}），决定成功计数落在普通 / 失谐还是观星镜一项
     * @return 真的传送成功返回 {@code true}；失败时已经给过提示
     */
    static boolean travel(ServerPlayer player, ServerLevel targetLevel, StarKey target, StarEntry targetStar,
                          boolean chargeToll, boolean allowDissonance,
                          StarwardHearthEvents.StarTeleportCompleted.Kind kind) {
        ServerLevel originLevel = player.serverLevel();
        boolean crossDimension = targetLevel != originLevel;
        // 出发星核每 tick 现查：玩家可能刚从星核上走下来，缓存一份只会过期
        BlockPos standingCore = findStandingCore(player);

        // 先把星核所在区块同步加载到位（已加载时是零开销的空操作），再搜落点。
        // 这一步不是为了“防掉虚空”——落点判定要求脚下有实心方块，玩家传送后还自带区块 ticket，
        // 结构上不可能落进虚空；它只是把“读盘 / 建区块”从落点搜索的副作用变成可度量的一步，
        // 跨维度第一次读盘时它才是唯一可能卡顿的地方（见日志里的毫秒数）。
        warmUpTargetChunk(targetLevel, target.pos());

        // waystone 式校验：目标坐标必须真的还是那台星核，身份也要对上。
        // 方块被外部搬运 / 区块被回滚时，注册表记录会与实物脱节——这里以实物为准，
        // 宁可拒绝也不把玩家送进空地；顺手把这名玩家的这颗星标为灰显（只影响他自己）。
        if (!(targetLevel.getBlockEntity(target.pos()) instanceof StarCoreBlockEntity core)
                || !targetStar.id().equals(core.getStarId())) {
            TeleportFailure.TARGET_CORE_MISSING.send(player);
            StarRegistryData originRegistry = StarRegistryData.get(originLevel);
            if (Config.teleportAutoIgnoreMissing
                    && originRegistry.setIgnored(player.getGameProfile().getId(), targetStar.id(), true)) {
                // 灰显位进了可见快照指纹；按**玩家当前所在**维度同步（跨维度时玩家还留在原维度）
                ModNetwork.sync(player.serverLevel());
            }
            return false;
        }

        // 「规范与否」在传送**之前**判定：出发星核与目标星核此刻的遮挡状态，就是这次传送发生时的状态。
        // 起点用玩家正站着的那台（没站在星核上时为 null → 这一头不参与判定），
        // 目标用调用方校验过的那台（身份 + 维度 + 坐标完全对上）。
        // 风味「视为露天」在这一层生效：它改的是判定结果，不改星核真实的遮挡状态。
        StarRegistryData registry = StarRegistryData.get(originLevel);
        StarStats originStats = StarStats.of(standingCore == null ? null : registry.star(originLevel, standingCore));
        StarStats targetStats = StarStats.of(targetStar);
        boolean originProper = TeleportRegularity.isProper(originLevel, standingCore, originStats.treatAsOutdoors());
        boolean targetProper = TeleportRegularity.isProper(targetLevel, target.pos(), targetStats.treatAsOutdoors());
        boolean proper = originProper && targetProper;

        // 落点搜索必须在**目标维度**里做：方块状态、危险方块、高度限制都属于那个世界
        Vec3 site = LandingSite.find(targetLevel, target.pos(), Config.teleportSearchRadius);
        if (site == null) {
            TeleportFailure.NO_SAFE_LANDING.send(player);
            return false;
        }

        // 记下出发位置：传送后要在起点也留一份音效与粒子，让原地的人知道有人“化光而去”
        Vec3 origin = player.position();

        // 传送费用：先检查、后扣。扣费放在 moveTo 成功之后——跨维度可能被世界规则拦下，
        // 先扣再传会让玩家白损失；观星镜走的是「不收星核费用」的分支（它自己的充能才是费用）
        if (chargeToll && !TeleportToll.canPay(player, originStats)) {
            TeleportFailure.TOLL_INSUFFICIENT.send(player);
            return false;
        }

        if (!moveTo(player, targetLevel, site)) {
            // 跨维度被其它模组 / 世界规则拦下：坐标没变，不能继续结算代价
            TeleportFailure.WORLD_RULE_DENIED.send(player);
            return false;
        }

        // 传送成功才扣费（检查已在前面做过，这里不会出现扣不起）
        if (chargeToll) {
            TeleportToll.pay(player, originStats);
        }

        // 传送可能把玩家送到高处或半空：清掉落速度与坠落距离，不额外摔一次
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        // 告服务端“这一帧已经站在地上”。落点判定保证脚下就是实心方块，因此这是事实而非糊弄；
        // 好处是接下来的移动校验不会按“玩家在腾空”去推算，避免刚落地的一两 tick 把位置判错
        // （判错的表现恰好就是客户端被拉回去、看着像往下掉）。
        player.setOnGround(true);

        // 引星失谐：只有「不规范的传送」才结算。开关关闭、或两台星核都规范时什么都不发生
        // —— 正常传送从此不再扣血、不再给任何效果；引星失谐是惩罚而不是通行费。
        // 结算结果不再刷动作栏：效果图标与进度 toast 已经说明了发生了什么
        boolean dissonance = allowDissonance && Config.teleportDissonanceEnabled && !proper;
        if (dissonance) {
            applyDissonance(player, targetLevel);
        }

        // 音效、粒子广播与首次传送进度：三条入口共用同一套收尾（见 TeleportCompletion）
        int notified = TeleportCompletion.announceAndAward(player, originLevel, origin, targetLevel, site);
        // 风味的「传送到达 / 离开」一次性表现：与音效同一时机，起点播 DEPART、终点播 ARRIVE。
        // 出发星核可能不存在（观星镜不要求站在星核上），此时只播到达那一次
        if (standingCore != null) {
            FlavorPresentation.play(originLevel, standingCore, originStats, PresentationTrigger.DEPART);
        }
        FlavorPresentation.play(targetLevel, target.pos(), targetStats, PresentationTrigger.ARRIVE);
        LOGGER.debug("[StarwardHearth] 传送 {} ({}) → {}（跨维度 {}，规范 {}［出发 {} / 目标 {}］，音效 {}，已向 {} 名玩家广播传送特效，粒子数量由各客户端配置决定）",
                originLevel.dimension().location(), origin, target, crossDimension ? "是" : "否",
                proper ? "是" : "否",
                // 判为不规范的那一头附上具体原因（第几格、什么方块、遮光几），不规范的传送很少，不影响性能
                originProper ? "是" : TeleportRegularity.describeFailure(originLevel, standingCore),
                targetProper ? "是" : TeleportRegularity.describeFailure(targetLevel, target.pos()),
                Config.teleportSoundEnabled ? "开" : "关", notified);

        // 统计按入口互斥归类：观星镜单独一项（不论是否触发失谐）；星核传送再按“本次是否真的触发失谐”
        // 分普通 / 失谐——失谐开关关闭时，不规范传送并不算失谐，仍归入普通传送
        if (kind == StarwardHearthEvents.StarTeleportCompleted.Kind.MIRROR) {
            ModStats.award(player, ModStats.TELEPORT_MIRROR);
        } else {
            ModStats.award(player, dissonance ? ModStats.TELEPORT_DISSONANCE : ModStats.TELEPORT_NORMAL);
        }
        return true;
    }

    /**
     * 结算“引星失谐”。
     *
     * <p>只有「不规范的传送」会走到这里（出发 / 目标星核不露天，或头顶三格被堵，
     * 见 {@link TeleportRegularity}）。结算顺序：</p>
     * <ol>
     *     <li>可选「重力絮乱」（{@code stargazing.teleport.gravityDisorderSeconds}，默认 0 = 关闭）；</li>
     *     <li>失谐余温：按<b>当前等级</b>扣除当前生命的 {@code healthCostPercent × 等级}%
     *         （无余温时等级为 0，不扣血），随后等级 +1 并刷新时长
     *         （等级用 amplifier 存，不封顶；创造 / 旁观默认免扣血）；</li>
     *     <li>可选虚弱（{@code weaknessSeconds}，默认 0），以及进度「与星同眠」（始终授予）。</li>
     * </ol>
     *
     * <p>失谐余温的等级读写与到期降级在 {@link DissonanceAfterglowHandler}；这里只做
     * 一次性的扣血与升级。</p>
     *
     * @param player 刚传送完成的玩家
     * @param level  玩家现在所在的服务端维度（伤害类型注册表从这里取）
     */
    private static void applyDissonance(ServerPlayer player, ServerLevel level) {
        // 可选惩罚：重力絮乱（时长 0 表示配置上关掉了这项表现）。
        // 随机倍率、刷新不重掷、非本途径施加时的兜底都在 handler 里，这里不重复实现
        if (Config.teleportGravityDisorderSeconds > 0) {
            GravityDisorderHandler.apply(player, Config.teleportGravityDisorderSeconds);
        }
        // 引导：第一次经历引星失谐（不规范传送）。罚不罚得动（创造模式）不影响“经历过”这件事
        GuideService.award(player, GuideStep.DISSONANCE);

        // 失谐余温：先读当前等级（无余温 = 0 级），按「基础扣血比例 × 等级」扣血，
        // 随后等级 +1 并刷新时长。创造 / 旁观默认免扣血，但等级照挂（与重力絮乱同一层）
        int afterglowLevel = DissonanceAfterglowHandler.levelOf(player);
        boolean exempt = (player.isCreative() || player.isSpectator()) && !Config.teleportCostInCreative;

        double percent = Config.teleportHealthCostPercent;
        if (!exempt && afterglowLevel > 0 && percent > 0.0D) {
            float amount = (float) (player.getHealth() * percent * afterglowLevel / 100.0D);
            if (amount > 0.0F) {
                // 清掉受击无敌帧，保证这次代价一定结算（刚被怪打过也不会被吞掉）
                player.invulnerableTime = 0;
                player.hurt(ModDamageTypes.starDissonance(level), amount);
            }
        }
        DissonanceAfterglowHandler.raise(player, afterglowLevel);

        if (exempt) {
            return;
        }
        if (Config.teleportWeaknessSeconds > 0) {
            player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS,
                    Config.teleportWeaknessSeconds * 20, 0));
        }
    }

}
