package com.glasstarnight.starwardhearth.block;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.api.StarView;
import com.glasstarnight.starwardhearth.api.StarwardHearthEvents;
import com.glasstarnight.starwardhearth.bridge.StarViews;
import com.glasstarnight.starwardhearth.client.StarRenameClient;
import com.glasstarnight.starwardhearth.client.StargazingClient;
import com.glasstarnight.starwardhearth.flavor.FlavorPresentation;
import com.glasstarnight.starwardhearth.flavor.StarStats;
import com.glasstarnight.starwardhearth.flavor.effect.PresentationTrigger;
import com.glasstarnight.starwardhearth.guide.GuideService;
import com.glasstarnight.starwardhearth.guide.GuideStep;
import com.glasstarnight.starwardhearth.item.ModItems;
import com.glasstarnight.starwardhearth.multiblock.MultiblockValidator;
import com.glasstarnight.starwardhearth.multiblock.MultiblockStructure;
import com.glasstarnight.starwardhearth.multiblock.StructurePreviewService;
import com.glasstarnight.starwardhearth.multiblock.StructureRecipe;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.glasstarnight.starwardhearth.star.StabilityRepairRules;
import com.glasstarnight.starwardhearth.star.StabilityService;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.DistExecutor;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 多方块结构的控制器方块“星核”。
 *
 * <p>它同时承担五件事：</p>
 * <ol>
 *     <li>作为结构唯一的控制器，只有它被“激活物品”右键时才会触发判定；</li>
 *     <li>通过 {@link #ACTIVATED} 方块状态切换外观（普通 / 激活后），并同步到客户端；</li>
 *     <li>通过 {@link StarCoreBlockEntity} 持久化“是否已经激活”，重进世界后仍然有效；</li>
 *     <li>作为“观星台”：站在已激活的星核上右键它可进入观星模式（多星维度下观星中右键 = 切换星维度、蹲下 = 退出，两条都由客户端处理）；</li>
 *     <li>作为“命名台”：**空手** 蹲下右键已激活的星核可给绑定星星改名（观星模式中不可改名）。</li>
 * </ol>
 */
public class StarCoreBlock extends BaseEntityBlock {

    /** 日志记录器：右键入口是排查“一次点击为什么进两次 use”的关键，按事件级用 debug。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 方块状态：结构是否已激活，用于切换模型与阻止重复激活。 */
    public static final BooleanProperty ACTIVATED = BooleanProperty.create("activated");

    /** 未激活时的光照等级：7 级（比火把弱一半，暗示“星核还在沉睡”）。 */
    public static final int LIGHT_WHEN_IDLE = 7;

    /** 激活后的光照等级：15 级（与萤石 / 海晶灯同为满亮度）。 */
    public static final int LIGHT_WHEN_ACTIVATED = 15;

    /**
     * 构造星核方块。
     *
     * @param properties 方块属性（硬度、地图颜色等，由 ModBlocks 提供）
     */
    public StarCoreBlock(Properties properties) {
        super(properties);
        // 默认状态为“未激活”
        registerDefaultState(stateDefinition.any().setValue(ACTIVATED, false));
    }

    /**
     * 注册方块状态属性，使 activated 能出现在方块状态（block state）JSON 中。
     *
     * @param builder 状态定义构造器
     */
    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ACTIVATED);
    }

    /**
     * 方块光照等级函数，供 {@code ModBlocks} 的 {@code Properties#lightLevel} 引用。
     *
     * <p>之所以把函数体放在这里而不是写成 lambda，是因为光照值必须跟着 {@link #ACTIVATED}
     * 走：把两者放在同一个类里，改状态属性时不会漏掉光照分支。光照值本身仍由方块属性
     * （{@code Properties#lightLevel}）注册，只在本类取常量。</p>
     *
     * <p>切换激活状态时 {@code setBlock(..., Block.UPDATE_ALL)} 会触发原版光照引擎重算，
     * 7 与 15 的差别会立刻体现在世界里，无需额外代码。</p>
     *
     * @param state 星核方块状态（必然带有 {@link #ACTIVATED} 属性）
     * @return 未激活返回 7，激活后返回 15
     */
    public static int lightLevel(BlockState state) {
        return state.getValue(ACTIVATED) ? LIGHT_WHEN_ACTIVATED : LIGHT_WHEN_IDLE;
    }

    /**
     * 创建方块实体，用于保存激活状态。
     *
     * @param pos   方块坐标
     * @param state 方块状态
     * @return 新的星核方块实体
     */
    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StarCoreBlockEntity(pos, state);
    }

    /**
     * 指定渲染方式。BaseEntityBlock 默认不渲染，必须显式改为 MODEL，
     * 否则方块不会被绘制出来。
     *
     * @param state 方块状态
     * @return 普通模型渲染
     */
    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    /**
     * 判断玩家是否“站在”指定星核上。
     *
     * <p>判定分两部分：玩家中心水平落在星核方块的范围内，且脚部高度位于
     * 星核顶面到“顶面上方一格多一点”之间（把跳跃也算作站在上面，避免跳一下
     * 就退出观星模式）。客户端与服务端使用同一判定，避免两端观星状态不一致。</p>
     *
     * @param player  玩家
     * @param corePos 星核坐标
     * @return 站在星核上返回 {@code true}
     */
    public static boolean isStandingOn(Player player, BlockPos corePos) {
        // 水平方向允许玩家中心略微偏出方块边缘（玩家自身有碰撞宽度）
        double horizontalTolerance = 0.6D;
        double relativeX = player.getX() - (corePos.getX() + 0.5D);
        double relativeZ = player.getZ() - (corePos.getZ() + 0.5D);
        if (Math.abs(relativeX) > horizontalTolerance || Math.abs(relativeZ) > horizontalTolerance) {
            return false;
        }
        // 星核顶面为 corePos.y + 1；跳跃最高点约在顶面上方 1.25 格，这里留出余量
        double feetY = player.getY();
        return feetY >= corePos.getY() + 0.9D && feetY <= corePos.getY() + 2.6D;
    }

    /**
     * 玩家右键星核时的交互入口。
     *
     * <p>优先级：</p>
     * <ol>
     *     <li>已激活 + 空手 + 蹲下 → 给绑定星星改名（手持物品时交给物品逻辑，不算改名）；</li>
     *     <li>已激活 + 未蹲下 + 玩家站在星核上 → 进入观星模式（客户端视觉状态；已在观星时是空操作，
     *         星维度切换由客户端读右键按下沿完成，见 {@code StargazingClient#cycleSky()}）；</li>
 *     <li>手持星引之钥 → 未激活时激活结构、已激活时解除结构（星核与星星信息保留）；</li>
     *     <li>其它情况交回原版处理。</li>
     * </ol>
     *
     * <p>蹲下优先于观星，是为了让“站在星核上改名”也能用：否则站在星核上
     * 蹲下右键会直接进入观星模式，永远改不了自己脚下这颗星的名字。
     * 反过来，已经处于观星模式时蹲下右键不会改名（由客户端闸门拦下并提示），
     * 这样“观星中右键星核”的含义保持唯一。</p>
     *
     * <p>观星模式的进入没有额外条件：观星期间右键会被客户端整体接管（多星维度下切换星维度），
     * 走到这里也只是一次 {@code enter} 空操作；蹲下则一律在上一条返回，不会出现
     * “蹲着进观星、同一 tick 又被蹲键踢出来”的抖动。</p>
     *
     * <p><b>关于 {@code @SuppressWarnings("deprecation")}</b>：1.20.1 的
     * {@code BlockBehaviour#use} 带有 {@code @Deprecated}，原版的意思是“不要在外部直接调用，
     * 一律走 {@code BlockState#use}”，但重写这个钩子本身就是模组的正规做法（没有替代 API）。
     * 这里显式抑制弃用警告，避免它淹没真正需要关注的弃用提示，行为不做任何改变。</p>
     *
     * @param state  当前方块状态
     * @param level  所在世界
     * @param pos    星核坐标
     * @param player 右键的玩家
     * @param hand   使用的手
     * @param hit    命中信息
     * @return 交互结果
     */
    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        // 入口日志：右键星核是低频交互，记下 hand / 游戏刻 / 蹲下态，排查“同一次点击
        // 为什么进两次”时一望即知（副手也会打一条，随后被下面的主手判断拦掉）。
        LOGGER.debug("[StarwardHearth] 星核 use 入口：{}，hand {}，客户端 {}，游戏刻 {}，玩家刻 {}，蹲下 {}",
                pos.toShortString(), hand, level.isClientSide, level.getGameTime(), player.tickCount,
                player.isShiftKeyDown());
        // 只认主手，避免双手各触发一次
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }

        // 情况零（最高优先级）：右键一台「已激活但本地缓存里没有」的星核 → 记录（发现）它。
        // 客户端星空缓存只保存“可见”的星星，缓存里没有 = 私有且自己尚未记录。此分支对
        // “是否空手 / 是否蹲下 / 是否站在星核上”一视同仁，符合“右键（无论是否空手）其星核来记录”。
        // 只有客户端会走这条：服务端拿不到客户端缓存，真正的记录由 DiscoverStarRequestMessage 权威处理。
        if (state.getValue(ACTIVATED) && level.isClientSide) {
            if (DistExecutor.unsafeCallWhenOn(Dist.CLIENT,
                    () -> () -> StarRenameClient.recordIfHidden(pos))) {
                return InteractionResult.SUCCESS;
            }
        }

        // 情况一：空手 + 蹲下 + 右键已激活的星核 → 重命名绑定星星
        // 手持物品时不介入：右键照常交给物品（放置 / 使用），与原版行为一致
        if (state.getValue(ACTIVATED) && player.isShiftKeyDown()) {
            if (!player.getMainHandItem().isEmpty()) {
                return InteractionResult.PASS;
            }
            if (level.isClientSide) {
                // 观星模式由客户端判定（服务端不保存该状态），改名界面由服务端校验后下发
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> StarRenameClient.request(pos));
            }
            // 服务端只“吃掉”这次空手右键；真正的打开界面由请求包触发，避免两端各弹一次
            return InteractionResult.SUCCESS;
        }

        // 情况一·五：不蹲下、主手是修复材料 → 修复稳定度，优先于站立观星。
        // 蹲下 + 材料已经在上一个分支交回原版物品逻辑（PASS），符合“保持原版使用物品语义”。
        // 客户端只用服务端随方块实体同步下来的显示开关与修复材料表做预测（不能用本地
        // COMMON 配置）；服务端用自己的权威表决定是否修复。未启用机制时原样交回物品逻辑。
        if (state.getValue(ACTIVATED) && !player.isShiftKeyDown()) {
            if (level.isClientSide) {
                if (level.getBlockEntity(pos) instanceof StarCoreBlockEntity core
                        && core.showsStability()
                        && core.matchesRepairMaterial(player.getMainHandItem())) {
                    return InteractionResult.SUCCESS;
                }
            } else if (Config.stabilityEnabled && player instanceof ServerPlayer serverPlayer
                    && level instanceof ServerLevel serverLevel
                    && level.getBlockEntity(pos) instanceof StarCoreBlockEntity core
                    && StabilityRepairRules.matchAmount(player.getMainHandItem()) > 0.0D) {
                ensureRegistered(serverLevel, pos, core, serverPlayer);
                if (StabilityService.repair(serverPlayer, core, player.getMainHandItem())) {
                    return InteractionResult.SUCCESS;
                }
            }
        }

        // 情况二：站在已激活的星核上右键 → 进入观星模式
        // 蹲下的情况在上一条已经返回（空手 → 改名、手持物品 → 交给物品逻辑），因此这里必为“未蹲下”。
        // 手持星引之钥时不抢观星：钥匙右键要给「解除结构」让路。
        if (state.getValue(ACTIVATED) && isStandingOn(player, pos)
                && !player.getMainHandItem().is(ModItems.STAR_KEY.get())) {
            if (level.isClientSide) {
                // 观星模式完全是客户端视觉状态，服务端不需要保存
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> StargazingClient.enter(pos));
            } else if (level instanceof ServerLevel serverLevel) {
                // 兼容旧存档：已激活但活跃索引里还没有它时补登记。
                // 星星信息统一从星核方块实体读（它是权威），只有方块实体也缺身份时才现生成。
                if (level.getBlockEntity(pos) instanceof StarCoreBlockEntity core) {
                    ensureRegistered(serverLevel, pos, core, player);
                }
                // 进入观星的“叮”声由客户端在 StargazingClient.enter 里用 forUI 播放：
                // 观星是纯客户端状态，只有进入者自己需要听到，不必广播给周围玩家
                // 引导：站在星核上右键就是“第一次观星”，服务端在这里记一步
                if (player instanceof ServerPlayer serverPlayer) {
                    GuideService.award(serverPlayer, GuideStep.STARGAZE);
                }
            }
            return InteractionResult.SUCCESS;
        }

        // 以下都是服务端逻辑，客户端只负责把右键结果发上去
        if (level.isClientSide) {
            return InteractionResult.PASS;
        }

        // 只有手持星引之钥才视为激活操作，其它物品交回原版处理
        if (!player.getMainHandItem().is(ModItems.STAR_KEY.get())) {
            return InteractionResult.PASS;
        }

        if (!(level.getBlockEntity(pos) instanceof StarCoreBlockEntity core)) {
            return InteractionResult.PASS;
        }

        // 已激活的结构：手持星引之钥右键 = 解除结构（星核方块与星星信息保留，改造后可重新激活）
        if (core.isActivated()) {
            if (player instanceof ServerPlayer serverPlayer && level instanceof ServerLevel serverLevel) {
                MultiblockStructure.deactivateByKey(serverPlayer, serverLevel, pos);
            } else {
                player.displayClientMessage(
                        Component.translatable("message.starwardhearth.activate.already"), true);
            }
            return InteractionResult.SUCCESS;
        }

        // 预览兜底：正常路径下，蹲下 + 手持星引之钥右键走的是物品 use（原版“蹲下 + 手持物品”
        // 不调用方块 use），入口在 StarKeyItem#use；这里保留一份，给“客户端仍发 useItemOn”的
        // 情况（其它模组改了输入行为）兜底。两边都有 1 秒节流，不会重复提示。
        if (player.isShiftKeyDown() && player instanceof ServerPlayer serverPlayer) {
            StructurePreviewService.show(serverPlayer, level, pos);
            return InteractionResult.SUCCESS;
        }

        // 维度限制：黑名单优先；白名单为空 = 不限制。放在结构匹配之前，被禁止的维度
        // 不必再遍历配方。只拦新的激活——已经激活的星核在上面已提前返回，不受影响；
        // 预览分支也在上面，照常可以查看。
        if (!Config.activationAllowed(level.dimension().location())) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.activate.dimension_denied"), true);
            return InteractionResult.SUCCESS;
        }

        // 结构判定：遍历数据包加载的全部配方，找出匹配到的「配方 + 朝向变换」。
        // 拿到匹配结果后，立刻把该配方该朝向下的部件展开成「成员方块绝对坐标清单」，
        // 激活那一刻锁定下来，此后破坏 / 活塞推动都按这张清单查表判定，不再反推。
        MultiblockValidator.StructureMatch match = MultiblockValidator.findMatch(level, pos);
        if (match == null) {
            player.displayClientMessage(Component.translatable("message.starwardhearth.activate.incomplete"), true);
            return InteractionResult.SUCCESS;
        }

        // 展开成员清单：配方部件偏移 → 经匹配到的朝向变换 → 加上星核坐标得到世界坐标
        List<BlockPos> members = new ArrayList<>();
        for (BlockPos offset : match.recipe().transformedOffsets(
                StructureRecipe.TRANSFORMS.get(match.transformIndex()))) {
            members.add(pos.offset(offset));
        }

        // 物化成员方块：把「星核自身以外」的成员方块替换成锁定成员方块。锁定细节收在
        // MultiblockStructure#lockMember，避免碰撞快照 / 同步时序散落。
        for (BlockPos memberPos : members) {
            MultiblockStructure.lockMember((ServerLevel) level, pos, memberPos, player);
        }

        // 判定通过：先切换方块状态驱动外观，再把「激活状态 + 成员清单」写进方块实体持久化
        level.setBlock(pos, state.setValue(ACTIVATED, true), Block.UPDATE_ALL);
        if (level.getBlockEntity(pos) instanceof StarCoreBlockEntity activatedCore) {
            activatedCore.setActivated(true);
            activatedCore.setMembers(members);
            // 星星信息由星核方块实体持有（权威）。身份在首次激活时生成，之后固定不变：
            // 同一台星核“解除后再激活”仍是同一颗星星（保留原拥有者 / 名字 / 公有私有）；
            // 星核被破坏后重建的是新方块实体 → 新身份，天然是另一颗星星。
            // 拥有者在**放置时**就由放置者写好了（见 StarCoreItem#claimForPlacer），
            // 这里只在“根本没有拥有者”时兜底（发射器放置、旧存档、命令直接 setblock）。
            activatedCore.claimBy(player.getGameProfile().getName(),
                    player.getGameProfile().getId().toString());
            // 星引等级只与星引结构有关（被 json 定义）：由**这次激活匹配到的配方**决定，
            // 每次激活都重算；物品也不携带等级——搬家后换一套结构，等级就跟着新结构走。
            // 只写等级、不动拥有者，避免把别人的星核“激活成自己的”。
            activatedCore.setStarLevel(match.recipe().level());

            // 激活 = 星核开始工作：把方块实体上的权威信息登记进活跃索引。
            // 激活者顺带被记为“已记录”（registerStar 内部处理），因此他一定看得见这颗星
            if (level instanceof ServerLevel serverLevel) {
                UUID starId = registerStar(serverLevel, pos, activatedCore, player);
                // 每次激活都把领域恢复成默认开启（作者确认：搬走 / 拆掉再激活不继承旧的关闭状态）
                StarRegistryData.get(serverLevel).setDomainEnabled(starId, true);
                // 激活完成后再刷新一次显示数据：上面的 setStarLevel 发生在新身份生成之前，
                // 那时算出的“有没有领域”还依赖 starId，净结果会缺领域项；这里补一次
                // 带最终等级 + 身份的，原地升级成更高级结构后立刻就能显示领域
                activatedCore.refreshDisplay();
                // 对外只读通知：结构已激活、已登记并恢复领域开关（放在刷新之后，监听者查到的状态已是最终值）
                MinecraftForge.EVENT_BUS.post(new StarwardHearthEvents.StarCoreActivated(
                        serverLevel.dimension().location(), pos, starId, activatedCore.getStarLevel(), player));
                // 表现面：激活这一刻播一次（粒子 / 音效由风味数据包定义，没写就什么都不发生）
                FlavorPresentation.play(serverLevel, pos,
                        StarStats.of(activatedCore.getFlavors().levels()), PresentationTrigger.ACTIVATE);
            }
        }

        // 结构创建音效（暂时借用原版信标激活音效，等专属音效就绪后替换）
        level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.0F, 1.0F);
        // 动作栏不再播报“激活成功”：音效 + 星空里多出这颗星就是反馈（进度另有 toast）
        // 激活成功后预览已经没用了，立刻撤掉所有玩家的线框（不必等自然过期）。
        // 用 clearAt 而非 clear(player)：其他玩家可能也对这台星核开着预览。
        StructurePreviewService.clearAt(level, pos);
        // 引导：第一次把星引点亮（星引之钥只从流星产物获得，这一步意味着玩家已经走完获取链）
        if (player instanceof ServerPlayer serverPlayer) {
            GuideService.award(serverPlayer, GuideStep.ALTAR);
            // 「沐浴于星光」：这次激活匹配到的结构达到 2 级（更高等级也自然满足）
            if (match.recipe().level() >= 2) {
                GuideService.award(serverPlayer, GuideStep.BATHED_IN_STARLIGHT);
            }
            // 「星空摇篮」：这次激活匹配到的结构达到 3 级（更高等级也自然满足）
            if (match.recipe().level() >= 3) {
                GuideService.award(serverPlayer, GuideStep.STAR_CRADLE);
            }
        }
        return InteractionResult.SUCCESS;
    }

    /**
     * 把一台正在工作的星核登记进活跃索引，并广播给全服。
     *
     * <p><b>为什么要有复制品检测</b>：精准采集让“星星身份”可以跟着物品搬家，于是复制物品
     * （创造模式中键、命令克隆 NBT、存档回档）会造出两台**共用同一个 {@code starId}** 的星核。
     * 注册表的“身份 → 档案”总索引只存一条，两条同 id 记录会互相覆盖，表现为
     * “观星里选中的星”和“实际传送到的坐标”错位。判定：该 id 已经登记在**别处**
     * （别的坐标或别的维度）就说明这一台是复制品，给它换发新身份——名字 / 拥有者 / 公有私有
     * 全部保留，玩家看不出差别。而“原坐标拆掉重装”不会命中：旧条目已随破坏注销。</p>
     *
     * <p><b>激活者自动记录</b>：激活这台星引的人视同“记录过”这颗星。不区分“激活”与“记录”
     * 两套行为——一个人亲手把星引点着了，却因为“这台星核的拥有者是别人、自己又没蹲下右键过”
     * 而看不见它，是说不通的。旧拥有者尤其吃这一条：星核被精准采集搬走易主后，他不再是主人，
     * 但当初常常正是他激活的，于是仍能保留这颗星的可见性，不必专门去追历史拥有者。</p>
     *
     * <p>首次激活与“旧存档补登记”两条路径都走这里，避免两处各自拼装出一份不一致的档案。
     * 因此它是 {@code public static}：网络包里的旧存档补登记（改名 / 记录请求）也复用这一份，
     * 免得三处各写一遍“登记 + 记录”而漏掉其中一步。</p>
     *
     * @param serverLevel 星核所在的服务端维度
     * @param pos         星核坐标
     * @param core        星核方块实体（权威信息来源）
     * @param actor       激活（或触发登记）的玩家；为空时不做自动记录
     * @return 最终登记使用的星星身份
     */
    public static UUID registerStar(ServerLevel serverLevel, BlockPos pos, StarCoreBlockEntity core,
                                    @Nullable Player actor) {
        StarRegistryData registry = StarRegistryData.get(serverLevel);
        UUID starId = core.getOrCreateStarId();
        if (registry.isRegisteredElsewhere(starId, serverLevel.dimension().location(), pos)) {
            starId = core.regenerateStarId();
        }
        registry.add(serverLevel, new StarEntry(starId, pos,
                core.getStarOwner(), core.getStarOwnerUuid(),
                core.getStarName(), core.getStarLevel(), core.isStarPublic(),
                core.getFlavors().levels()));
        // 把身份上携带的稳定度接回活跃注册表（解除后重新激活保留原值，首次激活按初始值建立）
        StabilityService.ensureOnActivation(serverLevel, core, starId);
        // 激活者视同记录者：与右键“记录（发现）”走同一条通道，不新造概念。
        // discover 自带去重，重复激活不会重复写入，也不会让集合无谓增长。
        if (actor != null) {
            registry.discover(actor.getGameProfile().getId(), starId);
        }
        ModNetwork.sync(serverLevel);
        return starId;
    }

    /**
     * 旧存档的已激活星核可能还没登记进活跃索引；修复 / 观星等互动前先补登记。
     *
     * <p>稳定度必须等登记完成后再写：只写 {@code stabilityById} 而没有 {@code starsById}
     * 对应条目的状态会在下次读档时被清掉，也永远不会被稳定度扫描遍历到。这里沿用观星
     * 路径的逻辑：无主星核先兜底认领，再走统一的 {@link #registerStar}。</p>
     *
     * @param serverLevel 星核所在服务端维度
     * @param pos         星核坐标
     * @param core        星核方块实体
     * @param actor       触发互动的玩家
     */
    private static void ensureRegistered(ServerLevel serverLevel, BlockPos pos,
                                         StarCoreBlockEntity core, Player actor) {
        if (!StarRegistryData.get(serverLevel).contains(serverLevel.dimension().location(), pos)) {
            // 旧存档的星核可能没有拥有者：此处兜底认领，免得它变成“谁都拆得掉、
            // 谁都改不了名的无主星核”。已有拥有者则不动。
            core.claimBy(actor.getGameProfile().getName(), actor.getGameProfile().getId().toString());
            // 触发登记的这名玩家同样视同记录者（与激活路径一致）
            registerStar(serverLevel, pos, core, actor);
        }
    }

    /**
     * 方块被玩家（挖掘完成、即将掉落时）调用：决定掉落什么。
     *
     * <p><b>精准采集搬运</b>（：工具带精准采集附魔、
     * 且这台星核真的带着星星信息时，掉落一枚**携带星星 NBT 的星核物品**——身份 UUID、
     * 自定义名、公有私有跟着物品走，{@code BlockEntityTag} 在重新放置时
     * 由原版 {@code BlockItem} 自动灌回新的方块实体。于是：</p>
     * <ul>
     *     <li>搬到新位置重新激活 → 还是**同一颗星星**（starId 不变）；</li>
     *     <li>“已记录”清单按 starId 存在玩家数据里，id 不变 ⇒ 别人的记录**自动继续有效**；</li>
     *     <li>名字 / 公有私有原样保留，重新激活不覆盖原主人。</li>
     * </ul>
     *
     * <p><b>等级不随物品走</b>：星引等级只与星引结构有关（被 json 定义），到新位置
     * 重新激活时按当地匹配到的结构重算，物品上不出现任何等级字眼。</p>
     *
     * <p>没有精准采集则照常走战利品表（掉一台空白星核），星星信息随之消失。</p>
     *
     * <p>注意激活状态与成员清单**不跟着物品走**：搬家后必须重新组结构才算激活，
     * 成员清单是绝对坐标，带过去只会指到别人的方块上。</p>
     *
     * @param level      所在世界
     * @param player     破坏方块的玩家
     * @param pos        方块坐标
     * @param state      被破坏的方块状态
     * @param blockEntity 被破坏的方块实体（可能已被移除，故判空）
     * @param tool       玩家手中的工具（副手不会在挖掘时生效）
     */
    @Override
    public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state,
                              @Nullable BlockEntity blockEntity, ItemStack tool) {
        if (blockEntity instanceof StarCoreBlockEntity core) {
            // 风味「粉碎」：这颗星核不留星星信息，只按风味掉少量落星尘。
            // 掉落统一放在 onRemove（爆炸 / 命令 / 玩家破坏都走那一条路），这里只补统计，
            // 然后直接返回——绝不能再走战利品表或精准采集，否则会同时掉星核和星尘。
            if (shatters(core)) {
                player.awardStat(Stats.BLOCK_MINED.get(this));
                player.causeFoodExhaustion(0.005F);
                return;
            }
            if (dropCarriedStarCore(level, pos, core, tool)) {
                // 补上原版默认实现里的统计与消耗：自定义掉落不走 dropResources，这两步得自己做
                player.awardStat(Stats.BLOCK_MINED.get(this));
                player.causeFoodExhaustion(0.005F);
                return;
            }
        }
        super.playerDestroy(level, player, pos, state, blockEntity, tool);
    }

    /**
     * 判断这台星核是否带有「被破坏后粉碎」的风味。
     *
     * @param core 星核方块实体
     * @return 需要粉碎返回 {@code true}
     */
    private static boolean shatters(StarCoreBlockEntity core) {
        return StarStats.of(core.getFlavors().levels()).shatter();
    }

    /**
     * 若条件成立，把一台携带星星信息的星核作为物品掉落在指定位置。
     *
     * <p>条件只有两项：工具带精准采集、方块实体确实带星星信息。满足时构造物品并写入
     * {@code BlockEntityTag}，返回 {@code true} 表示“掉落已自行处理，别再走战利品表”。</p>
     *
     * <p>刻意**不**要求“已解除激活”：正常流程下已激活的星核会被
     * {@code StructureBreakingHandler} 先拦下解除、第二次挖掘才掉落，但若激活中的星核
     * 被别的模组 / 命令直接破坏，此刻把星星信息带走也比丢掉强（原坐标的注册表条目由
     * {@code onRemove} 负责注销，成员方块也在那里还原）。</p>
     *
     * @param level 所在世界
     * @param pos   掉落位置
     * @param core  被破坏的星核方块实体
     * @param tool  玩家手中的工具
     * @return 确实掉落了携带星星的星核物品时返回 {@code true}
     */
    public static boolean dropCarriedStarCore(Level level, BlockPos pos, StarCoreBlockEntity core, ItemStack tool) {
        // 风味「粉碎」的星核不带走任何星星信息：掉落物只有星尘，且由 onRemove 统一产出，
        // 这里返回 true 表示“掉落已由本模组处理”，避免外层再补一份星核物品。
        if (shatters(core)) {
            return true;
        }
        // 精准采集判定走原版 helper：任何把 SILK_TOUCH 附魔加到工具上的模组都算
        if (!EnchantmentHelper.hasSilkTouch(tool)) {
            return false;
        }
        // 只写星星信息那一段（saveStarTag 已刻意排除 activated / members / owner / level）。
        // 没激活过、也没改过名的星核会拿到空片段——那就当普通星核掉，不挂任何 NBT，
        // 否则凭空多出一段只有默认值的空壳，还会害它无法与正常星核堆叠。
        CompoundTag star = core.saveStarTag();
        if (star.isEmpty()) {
            return false;
        }
        ItemStack dropped = new ItemStack(ModItems.STAR_CORE_ITEM.get());
        StarCoreBlockEntity.attachStarTag(dropped, star);
        Block.popResource(level, pos, dropped);
        return true;
    }

    /**
     * 从世界上按坐标取星核方块实体，再走 {@link #dropCarriedStarCore}。
     *
     * <p>供**创造模式**使用：原版创造模式破坏方块直接 {@code removeBlock}，既不调用
     * {@link #playerDestroy} 也没有战利品表，于是“精准采集带走星星”在创造模式里会凭空失效。
     * 创造模式又恰恰是最常用来试装的模式，因此在破坏事件里补一次掉落（见
     * {@code StructureBreakingHandler}）。</p>
     *
     * @param level 服务端世界
     * @param pos   被破坏的星核坐标
     * @param tool  玩家手中的工具
     * @return 确实掉落了携带星星的星核物品时返回 {@code true}
     */
    public static boolean dropCarriedStarCore(ServerLevel level, BlockPos pos, ItemStack tool) {
        return level.getBlockEntity(pos) instanceof StarCoreBlockEntity core
                && dropCarriedStarCore(level, pos, core, tool);
    }

    /**
     * 方块被替换成其它方块时调用：星核被破坏后，绑定在它上面的星星随之消失。
     *
     * <p>只处理方块种类发生变化的情况；激活状态切换（state → state）不会触发注销。
     * 这里同时兜住爆炸、命令等方式造成的星核消失，玩家挖掘则由 BreakEvent 链路
     * 走完“首次解除结构、再次真正破坏”的流程后进入本方法。</p>
     *
     * <p><b>关于 {@code @SuppressWarnings("deprecation")}</b>：与 {@link #use} 同理，1.20.1 的
     * {@code BlockBehaviour#onRemove} 标注了 {@code @Deprecated}（原版不希望外部直接调用），
     * 但重写它、并在末尾调 {@code super.onRemove(...)} 保留“移除方块实体”的原版逻辑，
     * 是 1.20.1 里唯一可行的写法。这里显式抑制弃用警告，行为不做任何改变。</p>
     *
     * @param state    旧方块状态
     * @param level    所在世界
     * @param pos      方块坐标
     * @param newState 新方块状态
     * @param isMoving 是否是移动中的方块（活塞等）
     */
    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel serverLevel) {
            // 星核被真正破坏：先把物化的成员方块（锁定方块）换回原方块，避免残留锁定方块
            if (level.getBlockEntity(pos) instanceof StarCoreBlockEntity core) {
                // 风味「粉碎」：星核不再掉落，改为按风味产出少量落星尘。
                // 放在这里统一处理，玩家挖掘 / 爆炸 / 命令替换都会走到，不会重复掉落。
                // 只合并一次：旧版 shatters() 与这里各 merge 一遍，同一路径重复计算
                StarStats stats = StarStats.of(core.getFlavors().levels());
                // 「被拆的那一刻」的表现：与粉碎是两件事，不需要 on_break 配合
                FlavorPresentation.play(serverLevel, pos, stats, PresentationTrigger.SHATTER);
                if (stats.shatter()) {
                    int dust = stats.shatterDust();
                    if (dust > 0) {
                        Block.popResource(level, pos, new ItemStack(ModItems.STAR_DUST.get(), dust));
                    }
                }
                for (BlockPos memberPos : core.getMembers()) {
                    if (memberPos.equals(pos)) {
                        continue; // 跳过星核自身
                    }
                    // 与 MultiblockStructure#deactivate 保持一致：还原 + 支撑自检都走方块实体，
                    // 否则星核被炸 / 被命令替换时，成员方块会带着锁定期间积压的“浮空”状态回来
                    if (level.getBlockEntity(memberPos) instanceof LockedMemberBlockEntity locked) {
                        locked.restore(level);
                    }
                }
            }
            // 注销绑定星星
            StarRegistryData serverRegistry = StarRegistryData.get(serverLevel);
            StarEntry existing = serverRegistry.star(serverLevel, pos);
            StarView removedStar = existing == null ? null : StarViews.of(
                    serverLevel.dimension().location(), existing, serverRegistry.isDomainActive(existing.id()));
            if (serverRegistry.remove(serverLevel, pos)) {
                ModNetwork.sync(serverLevel);
                if (removedStar != null) {
                    // 对外只读通知：快照在移除前生成，监听者不必再回注册表查一颗已经不存在的星
                    MinecraftForge.EVENT_BUS.post(new StarwardHearthEvents.StarCoreRemoved(removedStar));
                }
            }
            // 预览会话随星核一起清掉：玩家可能正对着它看蓝图，砸掉后不能继续画
            StructurePreviewService.clearAt(level, pos);
            // 悬停框不再需要手动清缓存：方块实体随方块一起移除，客户端那边的数据自然也没了
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }
}
