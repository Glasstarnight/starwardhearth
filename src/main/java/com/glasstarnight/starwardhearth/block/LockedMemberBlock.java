package com.glasstarnight.starwardhearth.block;

import com.mojang.logging.LogUtils;
import com.glasstarnight.starwardhearth.multiblock.MultiblockStructure;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.client.model.data.ModelProperty;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 锁定成员方块：星引结构激活时，把成员方块（底座 / 立柱）替换成它，使结构「物化」为受保护状态。
 *
 * <p>外观默认由动态模型路径画成「原方块」的样子（{@link #getRenderShape} 返回 {@code MODEL}，
 * 区块网格里的 {@code client.LockedMemberBakedModel} 按原方块状态取模型）；把系统属性
 * {@code -Dstarwardhearth.dynamicModel=false} 时退回 BER（{@code INVISIBLE} +
 * {@code client.LockedMemberBlockRenderer}）。因此玩家看到的仍是自己放的材料。真正的
 * 「保护」来自它的方块属性：</p>
 * <ul>
 *     <li>{@link net.minecraft.world.level.material.PushReaction#BLOCK}：活塞推不动也拉不走它——
 *         粘性活塞收缩时活塞头正常缩回、成员方块留在原地，正是「像基岩一样」的语义；</li>
 *     <li>高抗爆值：与星核同级，等价于完全防爆；</li>
 *     <li>它是本模组自己的方块：其它模组的「方块转化 / 侵染」机制默认不会把它当目标。</li>
 * </ul>
 *
 * <p><b>形状代理</b>：光是「画成原方块」不够——台阶、活板门、栅栏、玻璃板这些非完整方块的
 * 碰撞箱 / 选取框 / 支撑面 / 寻路 / 音效 / 硬度 / 中键复制 / 发光也得跟着原方块走，否则会出现
 * 「看着是台阶、走过去被整块挡住」的错位感。这里把方块实体里记着的原方块状态当作权威，
 * 把几何相关的钩子全部转发给它；读不到原方块时统一退回整块（旧存档 / 客户端未同步时的保守兜底）。</p>
 *
 * <p>解除结构时由 {@code MultiblockStructure.deactivate} 把它换回原方块。正常玩家挖它会先被
 * {@code StructureBreakingHandler} 拦下并解除结构，所以看到的掉落来自还原后的原方块；
 * 锁定方块自身的战利品表为空（没有 BlockItem、也不进创造栏）——命令 / 爆炸等绕过流程的
 * 直接移除不会掉落原方块，这是防止把「锁定」变成复制手段的刻意选择。</p>
 */
public class LockedMemberBlock extends BaseEntityBlock {

    /** 日志。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 「读不到原方块」日志的最短间隔（毫秒）：形状查询在碰撞热路径上，必须限流。 */
    private static final long MISSING_LOG_INTERVAL_MILLIS = 3000L;

    /** 上一次输出「读不到原方块」日志的时间戳（毫秒），用于限流。 */
    private static long lastMissingLogMillis;

    /** 上一次输出「实时碰撞形状为空」日志的时间戳（毫秒）；与上一条分开，避免互相吞掉。 */
    private static long lastEmptyCollisionLogMillis;

    /**
     * 动态模型开关：系统属性 {@code -Dstarwardhearth.dynamicModel}，默认 {@code true}。
     *
     * <p>默认走区块网格 + {@code client.LockedMemberBakedModel} 按原方块状态绘制：
     * 渲染距离与普通方块一致、享受区块剔除与 AO，且 Embeddium 0.3.31 实测通过。
     * 加 {@code -Dstarwardhearth.dynamicModel=false} 可退回 BER 路径
     * （渲染器不传 {@code ModelData} 时的退路）。</p>
     */
    private static final boolean DYNAMIC_MODEL =
            Boolean.parseBoolean(System.getProperty("starwardhearth.dynamicModel", "true"));

    /**
     * 渲染器读取的「原方块状态」属性键。
     *
     * <p>方块实体通过 {@code getModelData()} 把原方块状态塞进 {@code ModelData}，
     * 区块网格重建时由 {@code LockedMemberBakedModel#getQuads} 取出来委派渲染。</p>
     */
    public static final ModelProperty<BlockState> ORIGINAL_STATE = new ModelProperty<>();

    /**
     * 构造锁定成员方块。
     *
     * @param properties 方块属性（由 ModBlocks 提供：防爆、不可推动等）
     */
    public LockedMemberBlock(Properties properties) {
        super(properties);
    }

    /**
     * 锁定成员被外力移除（命令 / 其他模组 / 没有被拦下的破坏）时，自愈地解除所属星引。
     *
     * <p>正常解除（{@link MultiblockStructure#deactivate} 与星核被拆时）会通过
     * {@link LockedMemberBlockEntity#restore} 把方块换回原状，那条路径已经在方块实体上打了
     * {@code restoring} 标记，这里直接放行。走到这里的移除说明结构少了一件，星核却还亮着：
     * 先把当前坐标从成员清单里摘掉（避免 {@code deactivate} 对正在移除的这一格再调
     * {@code setBlock} 形成嵌套），再走统一的解除流程，让星核状态、其它成员与活跃索引
     * 一起回到未激活。</p>
     */
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (!state.is(newState.getBlock()) && !level.isClientSide
                && level instanceof ServerLevel serverLevel
                && level.getBlockEntity(pos) instanceof LockedMemberBlockEntity locked
                && !locked.isRestoring()) {
            BlockPos corePos = locked.getCorePos();
            if (corePos != null && level.getBlockEntity(corePos) instanceof StarCoreBlockEntity core
                    && core.isActivated() && core.isMember(pos)) {
                List<BlockPos> remaining = new ArrayList<>(core.getMembers());
                remaining.remove(pos);
                core.setMembers(remaining);
                MultiblockStructure.deactivate(serverLevel, corePos, null);
            }
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }

    /**
     * 创建方块实体，保存「原方块 + 归属星核」。
     *
     * @param pos   方块坐标
     * @param state 方块状态
     * @return 锁定成员方块实体
     */
    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LockedMemberBlockEntity(pos, state);
    }

    /**
     * 渲染形状：默认交给区块网格的动态模型，关闭开关时退回 BER。
     *
     * <p><b>渲染路径开关</b>：系统属性 {@code -Dstarwardhearth.dynamicModel} 默认 {@code true}
     * → 返回 {@code MODEL}，区块网格用 {@code LockedMemberBakedModel} 按原方块状态绘制
     * （渲染距离与普通方块一致、享受区块剔除与 AO）；显式设为 {@code false} → 返回
     * {@code INVISIBLE}，改由 {@code LockedMemberBlockRenderer} 的 BER 路径绘制
     * （不传 {@code ModelData} 的渲染器需要这条退路，代价是 64 格外会消失）。</p>
     *
     * @param state 方块状态
     * @return 默认 {@code MODEL}；系统属性关闭动态模型时返回 {@code INVISIBLE}
     */
    @Override
    public RenderShape getRenderShape(BlockState state) {
        return DYNAMIC_MODEL ? RenderShape.MODEL : RenderShape.INVISIBLE;
    }

    /**
     * 动态模型是否打开（渲染器据此避免 BER 与区块网格重影）。
     *
     * @return 默认 true；系统属性显式设为 false 时为 false
     */
    public static boolean isDynamicModel() {
        return DYNAMIC_MODEL;
    }

    /**
     * 选取框 / 射线检测形状：转发给原方块。
     *
     * <p>这是「手感变整块」的核心——不重写时默认返回整格外框，准星会提前选中、挖掘轮廓也是方块。
     * 委托后台阶就是台阶、活板门就是薄片，和玩家看到的模型一致。</p>
     *
     * @param state   方块状态
     * @param level   世界（读取原方块状态用）
     * @param pos     方块坐标
     * @param context 碰撞上下文
     * @return 原方块的选取形状；读不到原方块时返回整块
     */
    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        BlockState original = originalAt(level, pos);
        return original == null ? Shapes.block() : original.getShape(resolveWorld(level), pos, context);
    }

    /**
     * 碰撞形状：转发给原方块。
     *
     * <p>不重写时台阶的碰撞是整格，玩家会「站不上去、被空气挡住」。委托后能正常踩上半格、
     * 能从活板门的空隙穿过，实体卡位与原方块完全一致。</p>
     *
     * @param state   方块状态
     * @param level   世界
     * @param pos     方块坐标
     * @param context 碰撞上下文
     * @return 原方块的碰撞形状；读不到原方块时返回整块
     */
    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        LockedMemberBlockEntity locked = findLockedEntity(level, pos);
        if (locked == null) {
            logMissingOriginal(level, pos);
            return Shapes.block();
        }
        BlockState original = originalOf(locked);
        if (original == null) {
            return Shapes.block();
        }
        // 碰撞形状**优先用锁定时留下的快照**：那是原方块在自己的位置、自己的方块实体还在时
        // 算出来的，最可信。锁定之后原方块状态冻结、不会再变，形状自然也不会变；而实时再算
        // 会踩到两类坑——碰撞路径传的是 LevelChunk（跨区块邻居错位）、以及依赖自身方块实体
        // 的模组方块（实体已被换掉，算出来是空）。这两种情况都会让玩家直接穿过方块。
        VoxelShape snapshot = locked.getCollisionShapeSnapshot();
        if (snapshot != null) {
            return clampInsideCell(snapshot);
        }
        // 没有快照（旧存档 / 从没走过 setLocked）才实时算，算不出来就退回整块保证「至少站得住」
        BlockGetter world = resolveWorld(level);
        VoxelShape shape = clampInsideCell(original.getCollisionShape(world, pos, context));
        if (shape.isEmpty()) {
            // 原方块本来就没有形状（花草等）→ 如实返回空，不要凭空造一个整块
            if (original.getShape(world, pos, context).isEmpty()) {
                return Shapes.empty();
            }
            logEmptyCollision(original, pos);
            return Shapes.block();
        }
        return shape;
    }

    /**
     * 把碰撞形状裁剪回「方块格内」。
     *
     * <p>有些方块（例如 Create 的石墙、栅栏一类）的碰撞形状会超过 1.0 格高。MC 的
     * {@code BlockCollisions} 只遍历实体 AABB 覆盖到的方块格，超出格子的那部分实际上查不到——
     * 于是玩家从上方落下、或贴着它跳跃时会直接穿过，表现为「三面能挡、上面能钻」。
     * 统一裁剪到 0~1 之后，超出的部分折成该格的地面：玩家能正常站上去、也不再穿透。
     * 代价是这类「高过一格」的方块站上去只有 1.0 高，达不到原方块视觉上的 1.5。</p>
     *
     * @param shape 原方块给的碰撞形状
     * @return 裁剪到方块格内的形状
     */
    private static VoxelShape clampInsideCell(VoxelShape shape) {
        if (shape.isEmpty()) {
            return shape;
        }
        AABB bounds = shape.bounds();
        boolean inside = bounds.minX >= 0.0D && bounds.minY >= 0.0D && bounds.minZ >= 0.0D
                && bounds.maxX <= 1.0D && bounds.maxY <= 1.0D && bounds.maxZ <= 1.0D;
        return inside ? shape : Shapes.join(shape, Shapes.block(), BooleanOp.AND);
    }

    /**
     * 可见形状（视觉射线 / 选中判定用）：转发给原方块。
     *
     * @param state   方块状态
     * @param level   世界
     * @param pos     方块坐标
     * @param context 碰撞上下文
     * @return 原方块的可见形状；读不到原方块时返回整块
     */
    @Override
    public VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        BlockState original = originalAt(level, pos);
        return original == null ? Shapes.block() : original.getVisualShape(resolveWorld(level), pos, context);
    }

    /**
     * 交互形状（挖掘粒子 / 破坏进度）转发给原方块。
     *
     * @param state 方块状态
     * @param level 世界
     * @param pos   方块坐标
     * @return 原方块的交互形状；读不到原方块时返回整块
     */
    @Override
    public VoxelShape getInteractionShape(BlockState state, BlockGetter level, BlockPos pos) {
        BlockState original = originalAt(level, pos);
        return original == null ? Shapes.block() : original.getInteractionShape(resolveWorld(level), pos);
    }

    /**
     * 支撑面形状（火把 / 铁轨 / 作物等能否附着）转发给原方块。
     *
     * <p>不委托时整块形状会让「上半台阶下方」也错误地支撑附着物；委托后与原方块一致，
     * 也顺带避免锁定瞬间外围附着方块因支撑判定变化而掉落。</p>
     *
     * @param state 方块状态
     * @param level 世界
     * @param pos   方块坐标
     * @return 原方块的支撑形状；读不到原方块时返回整块
     */
    @Override
    public VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        BlockState original = originalAt(level, pos);
        return original == null ? Shapes.block() : original.getBlockSupportShape(resolveWorld(level), pos);
    }

    /**
     * 遮挡形状转发给原方块。
     *
     * <p>本方块是 {@code noOcclusion}，原版一般不会拿它做面剔除；这里仍委托，是为了让
     * 「是否满块」这类判断（部分模组会直接查遮挡形状）与原方块保持一致。</p>
     *
     * @param state 方块状态
     * @param level 世界
     * @param pos   方块坐标
     * @return 原方块的遮挡形状；读不到原方块时返回整块
     */
    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        BlockState original = originalAt(level, pos);
        return original == null ? Shapes.block() : original.getOcclusionShape(resolveWorld(level), pos);
    }

    /**
     * 寻路通行性转发给原方块。
     *
     * <p>台阶 / 活板门 / 栅栏门对怪物寻路的影响与原方块不同，不委托会让锁定结构变成
     * 「怪物能穿过的空气格子」或反之。</p>
     *
     * @param state 方块状态
     * @param level 世界
     * @param pos   方块坐标
     * @param type  寻路类型
     * @return 原方块的寻路通行性；读不到原方块时返回 false
     */
    @Override
    public boolean isPathfindable(BlockState state, BlockGetter level, BlockPos pos, PathComputationType type) {
        BlockState original = originalAt(level, pos);
        return original != null && original.isPathfindable(resolveWorld(level), pos, type);
    }

    /**
     * 挖掘速度转发给原方块（工具匹配、硬度、效率附魔都走原方块的计算）。
     *
     * @param state  方块状态
     * @param player 挖掘的玩家
     * @param level  世界
     * @param pos    方块坐标
     * @return 原方块的破坏进度增量；读不到原方块时按本方块自身硬度
     */
    @Override
    public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        BlockState original = originalAt(level, pos);
        return original == null
                ? super.getDestroyProgress(state, player, level, pos)
                : original.getBlock().getDestroyProgress(original, player, level, pos);
    }

    /**
     * 音效转发给原方块（走上去 / 挖掘 / 放置的声音应当是原材料的）。
     *
     * @param state  方块状态
     * @param level  世界
     * @param pos    方块坐标
     * @param entity 触发音效的实体（可为空）
     * @return 原方块的音效；读不到原方块时用石头音效兜底
     */
    @Override
    public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, @Nullable Entity entity) {
        BlockState original = originalAt(level, pos);
        return original == null ? SoundType.STONE : original.getSoundType();
    }

    /**
     * 发光等级转发给原方块（萤石 / 灯笼等发光材料锁定后仍然亮）。
     *
     * @param state 方块状态
     * @param level 世界
     * @param pos   方块坐标
     * @return 原方块的发光等级；读不到原方块时为 0
     */
    @Override
    public int getLightEmission(BlockState state, BlockGetter level, BlockPos pos) {
        BlockState original = originalAt(level, pos);
        return original == null ? 0 : original.getLightEmission();
    }

    /**
     * 创造模式中键复制：给出原方块对应的物品，而不是空的锁定方块。
     *
     * @param state  方块状态
     * @param target 命中信息
     * @param level  世界
     * @param pos    方块坐标
     * @param player 玩家
     * @return 原方块对应的物品；读不到原方块时返回空栈
     */
    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, BlockGetter level, BlockPos pos,
                                       Player player) {
        BlockState original = originalAt(level, pos);
        return original == null ? ItemStack.EMPTY : new ItemStack(original.getBlock());
    }

    /**
     * 属性谓词用：该格是否挡视线（按原方块判定）。
     *
     * <p>1.20.1 的 {@code isViewBlocking} 是注册时定死的属性谓词，只能拿到 {@code BlockGetter}，
     * 因此在这里反查方块实体拿原方块状态；读不到时按「挡视线」保守处理。</p>
     *
     * @param level 世界
     * @param pos   方块坐标
     * @return 原方块是否挡视线
     */
    public static boolean isViewBlockingAt(BlockGetter level, BlockPos pos) {
        BlockState original = originalAt(level, pos);
        return original == null || original.isViewBlocking(resolveWorld(level), pos);
    }

    /**
     * 属性谓词用：该格是否让玩家窒息（按原方块判定）。
     *
     * @param level 世界
     * @param pos   方块坐标
     * @return 原方块是否窒息
     */
    public static boolean isSuffocatingAt(BlockGetter level, BlockPos pos) {
        BlockState original = originalAt(level, pos);
        return original == null || original.isSuffocating(resolveWorld(level), pos);
    }

    /**
     * 把「碰撞路径上的区块视图」换成它所属的真实世界。
     *
     * <p>{@code BlockCollisions} 为了不在移动检测时加载区块，会把 {@code LevelChunk} 当作
     * {@code BlockGetter} 传进来。对只读 {@code state} 的方块（台阶 / 活板门 / 栅栏）这没问题，
     * 但部分模组方块会拿 {@code level} 去查邻居方块或方块实体算形状——{@code LevelChunk}
     * 查跨区块邻居时用 {@code &15} 截断，会读到本区块内的错误位置。因此形状委托前统一换成
     * {@code LevelChunk#getLevel()}；不是区块视图时原样返回。</p>
     *
     * @param level 传入的方块读取器
     * @return 背后的真实世界（拿不到时退回传入值）
     */
    private static BlockGetter resolveWorld(BlockGetter level) {
        return level instanceof LevelChunk chunk ? chunk.getLevel() : level;
    }

    /**
     * 限流记录「碰撞路径上读不到原方块」。
     *
     * <p>形状查询在实体碰撞热路径上，直接打日志会刷屏；按
     * {@link #MISSING_LOG_INTERVAL_MILLIS} 限流，并统一走 {@code debug} 级（项目日志约定）。</p>
     *
     * @param level 传入的方块读取器（用于打印类型，定位是哪条路径）
     * @param pos   方块坐标
     */
    private static void logMissingOriginal(BlockGetter level, BlockPos pos) {
        long now = System.currentTimeMillis();
        if (now - lastMissingLogMillis < MISSING_LOG_INTERVAL_MILLIS) {
            return;
        }
        lastMissingLogMillis = now;
        LOGGER.debug("[StarwardHearth] 锁定成员方块 {} 读不到原方块（传入的 BlockGetter = {}），临时按整块兜底",
                pos, level == null ? "null" : level.getClass().getName());
    }

    /**
     * 限流记录「原方块算出的碰撞形状为空」。
     *
     * <p>实心原方块不该出现空碰撞形状；出现时说明委托上下文中原方块算不出几何（多为模组方块
     * 依赖 {@code level} / 方块实体），限流记录以便定位。</p>
     *
     * @param original 原方块状态
     * @param pos      方块坐标
     */
    private static void logEmptyCollision(BlockState original, BlockPos pos) {
        long now = System.currentTimeMillis();
        if (now - lastEmptyCollisionLogMillis < MISSING_LOG_INTERVAL_MILLIS) {
            return;
        }
        lastEmptyCollisionLogMillis = now;
        LOGGER.debug("[StarwardHearth] 原方块 {} 在 {} 处算出的碰撞形状为空，玩家会直接穿过",
                original, pos);
    }

    /**
     * 取「被锁定前」的原方块状态。
     *
     * <p>原方块状态由方块实体持有（服务端写入、客户端随更新包同步）。这里刻意排除
     * 「原方块又是锁定方块」的异常数据（旧存档 / 外部模组写入），避免形状代理递归。</p>
     *
     * <p><b>只能用 {@link BlockGetter#getBlockEntity(BlockPos)}，禁止再套
     * {@code instanceof LevelReader} 前置判断</b>：实体碰撞走
     * {@code CollisionGetter#getBlockCollisions} → {@code BlockCollisions}，后者为了不在
     * 移动检测里加载区块，会用 {@code Level#getChunkForCollisions} 取到的 <b>LevelChunk</b>
     * 当作 {@code BlockGetter} 传给 {@link #getCollisionShape}。{@code LevelChunk} 实现了
     * {@code BlockGetter} 却<b>不是</b> {@code LevelReader}，一旦要求 {@code LevelReader}，
     * 碰撞形状就会在每一次实体移动检测里退化成整块——表现为台阶 / 栏杆站不上去、
     * 竖着的活板门把玩家顶出格子，而准星选取框（走 {@code Level#clip}，传入真正的 Level）
     * 却是对的。{@code Level} 与 {@code LevelChunk} 都正确实现了 {@code getBlockEntity}，
     * 用它取方块实体对「准星 / 光照 / 碰撞」全部路径都成立。</p>
     *
     * <p>区块视图的 {@code getBlockEntity} 查不到时，直接读区块自己的方块实体表兜底：
     * 不同 {@code BlockGetter} 实现偶尔只在一个入口上能取到实体。</p>
     *
     * @param level 方块读取器（可能是 {@code Level}，也可能是碰撞路径上的 {@code LevelChunk}）
     * @param pos   方块坐标
     * @return 原方块状态；读不到或数据异常时为 {@code null}
     */
    @Nullable
    private static BlockState originalAt(BlockGetter level, BlockPos pos) {
        LockedMemberBlockEntity locked = findLockedEntity(level, pos);
        if (locked == null) {
            logMissingOriginal(level, pos);
            return null;
        }
        return originalOf(locked);
    }

    /**
     * 取方块实体里记录的原方块状态，并剔除异常数据（空 / 自己）。
     *
     * @param locked 锁定成员方块实体
     * @return 可用的原方块状态；无记录或数据异常时为 {@code null}
     */
    @Nullable
    private static BlockState originalOf(LockedMemberBlockEntity locked) {
        BlockState original = locked.getOriginalState();
        if (original == null || original.isAir() || original.getBlock() instanceof LockedMemberBlock) {
            return null;
        }
        return original;
    }

    /**
     * 从方块读取器里找锁定成员方块实体。
     *
     * <p>实体碰撞传进来的是 {@code LevelChunk}；它的 {@code getBlockEntity} 查不到时，
     * 再直接读区块自己的方块实体表（不走 {@code Level#getBlockEntity}，避免它用
     * {@code IMMEDIATE} 语义凭空造一个空实体）。</p>
     *
     * @param level 方块读取器（可能是 {@code Level}，也可能是碰撞路径上的 {@code LevelChunk}）
     * @param pos   方块坐标
     * @return 方块实体；不存在或类型不符时为 {@code null}
     */
    @Nullable
    private static LockedMemberBlockEntity findLockedEntity(BlockGetter level, BlockPos pos) {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (blockEntity == null && level instanceof LevelChunk chunk) {
            blockEntity = chunk.getBlockEntities().get(pos);
        }
        return blockEntity instanceof LockedMemberBlockEntity locked ? locked : null;
    }
}
