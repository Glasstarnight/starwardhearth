package com.glasstarnight.starwardhearth.block;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.chunk.StarAnchorTickets;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.glasstarnight.starwardhearth.network.OpenStarAnchorMessage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * 星锚：把所在区块（以及配置允许的邻接区块）钉成常加载的功能方块。
 *
 * <p><b>放下即生效</b>：放置当刻与读档后都会按这一台的设置（启停与半径，存在方块实体
 * NBT，右键打开界面改）重新申请强制加载；拆除时立即撤销，因此它不会像「一次性仪式」那样
 * 留下需要另行清理的绑定。</p>
 *
 * <p>真正的 ticket 申请 / 撤销在 {@link StarAnchorTickets}；本类只负责在方块生命周期的
 * 正确时机调用它。</p>
 *
 * <p><b>形状与朝向</b>：模型是非立方体的阶梯石座 + 悬浮星核 + 倾斜金环（v5），所以方块不再是
 * 完整方块；碰撞与选取框以 {@link #SHAPE} 为基准、跟着 {@link #FACING} 逐 90° 旋转，必须与
 * {@code models/block/star_anchor.json} 的 elements 对齐；改模型就要同步改它，否则选中框会浮在
 * 空气里或被整格挡住。</p>
 */
public class StarAnchorBlock extends Block implements EntityBlock {

    /**
     * 方块状态：星锚模型正面（菱形星核朝向）所在的水平方向。
     *
     * <p>放下时正面朝玩家（规则同熔炉等方向方块）。旧存档 / 命令放置缺这个属性时按
     * {@code north} 读入；blockstate JSON 把 north / east / south / west 分别旋转
     * 0° / 90° / 180° / 270°，下面的形状也按同一角度旋转。</p>
     */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    /**
     * 星锚的选取 / 碰撞形状（facing=north 的基准）：与 {@code models/block/star_anchor.json}
     * 的 elements 逐块对齐。
     *
     * <p>底板、阶梯石台、金箍、立杆直接按模型尺寸；星核与四根金环条在模型里带 rotation，
     * 而 {@link VoxelShape} 只能表达轴对齐盒，所以取它们旋转后的外接包围盒——会比看到的
     * 部分略大一点（菱形星核的四角、斜环的上下沿）。<b>改模型就要同步改这里</b>，否则
     * 选中框与实体部分对不上，又会回到「模型空处挡人 / 选中空气」的老问题。</p>
     */
    private static final VoxelShape SHAPE = shape(Direction.NORTH);

    /** facing=east 的形状（基准模型俯视顺时针转 90°）。 */
    private static final VoxelShape SHAPE_EAST = shape(Direction.EAST);

    /** facing=south 的形状（基准模型转 180°）。 */
    private static final VoxelShape SHAPE_SOUTH = shape(Direction.SOUTH);

    /** facing=west 的形状（基准模型转 270°）。 */
    private static final VoxelShape SHAPE_WEST = shape(Direction.WEST);

    /**
     * 按水平朝向构建星锚形状：把基准模型的 11 个盒子绕方块中心旋转到 facing 方向。
     *
     * <p>角度方向与 blockstate 的 {@code y} 旋转一致：east = 顺时针 90°、south = 180°、
     * west = 270°（俯视）。这样方块状态、模型外观、选取框与碰撞箱始终指向同一侧。</p>
     *
     * @param facing 目标水平朝向
     * @return 该朝向的星锚形状
     */
    private static VoxelShape shape(Direction facing) {
        return Shapes.or(
            // 底板（16×1×16）
            box(facing, 0, 0, 0, 16, 1, 16),
            // 三层阶梯石台（1..15 / 3..13 / 5..11，第三层只 1px 高）
            box(facing, 1, 1, 1, 15, 3, 15),
            box(facing, 3, 3, 3, 13, 5, 13),
            box(facing, 5, 5, 5, 11, 6, 11),
            // 金箍（6..10 × 6..7 × 6..10）
            box(facing, 6, 6, 6, 10, 7, 10),
            // 2×2 立杆（7..9 × 7..10 × 7..9）
            box(facing, 7, 7, 7, 9, 10, 9),
            // 星核：4×4×4 绕 z 轴 45°，取旋转后的外接盒（x / y 各外扩 2√2）
            box(facing, 5.17, 9.17, 6, 10.83, 14.83, 10),
            // 金环四条：绕 x 轴 22.5°，各取旋转后的外接盒（北 / 南 / 西 / 东）
            box(facing, 2, 12.57, 2.27, 14, 14.26, 4.5),
            box(facing, 2, 8.74, 11.5, 14, 10.43, 13.73),
            box(facing, 2, 9.51, 4.11, 4, 13.49, 11.89),
            box(facing, 12, 9.51, 4.11, 14, 13.49, 11.89));
    }

    /**
     * 把一个以 facing=north 为基准的盒子绕方块中心旋转到目标朝向。
     *
     * <p>只改 x / z，y 不变。映射与 blockstate 的 {@code y} 一致：east 取
     * x' = 16 − z、z' = x；south 两者都取 16 − 原值；west 取 x' = z、z' = 16 − x。</p>
     *
     * @param facing 目标水平朝向
     * @param x1     基准盒子的最小 x（0~16 方块空间）
     * @param y1     最小 y
     * @param z1     最小 z
     * @param x2     最大 x
     * @param y2     最大 y
     * @param z2     最大 z
     * @return 旋转后的轴对齐盒
     */
    private static VoxelShape box(Direction facing, double x1, double y1, double z1,
                                  double x2, double y2, double z2) {
        return switch (facing) {
            case EAST -> Block.box(16.0D - z2, y1, x1, 16.0D - z1, y2, x2);
            case SOUTH -> Block.box(16.0D - x2, y1, 16.0D - z2, 16.0D - x1, y2, 16.0D - z1);
            case WEST -> Block.box(z1, y1, 16.0D - x2, z2, y2, 16.0D - x1);
            default -> Block.box(x1, y1, z1, x2, y2, z2);
        };
    }

    /**
     * 构造星锚方块。
     *
     * @param properties 方块属性（硬度、抗性、音效、活塞行为等，见 {@code ModBlocks#starAnchorProperties()}）
     */
    public StarAnchorBlock(BlockBehaviour.Properties properties) {
        super(properties);
        // 默认朝北：与 blockstate JSON 的 facing=north（不旋转）一致，也是旧存档缺属性时的回退值
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    /**
     * 放置时按玩家水平朝向决定 {@link #FACING}：模型正面朝玩家（同熔炉等原版方向方块）。
     *
     * @param context 方块放置上下文
     * @return 带朝向的初始方块状态
     */
    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    /**
     * 注册方块状态属性，使 {@code facing} 能出现在 blockstate JSON 与存档里。
     *
     * @param builder 状态定义构造器
     */
    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    /**
     * 结构旋转时同步旋转 {@link #FACING}，免得结构模板 / 旋转命令只转了模型不转朝向。
     *
     * @param state    当前方块状态
     * @param rotation 旋转量
     * @return 旋转朝向后的方块状态
     */
    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    /**
     * 结构镜像时同步镜像 {@link #FACING}。
     *
     * @param state  当前方块状态
     * @param mirror 镜像方式
     * @return 镜像朝向后的方块状态
     */
    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    /**
     * 返回星锚的选取 / 碰撞形状。
     *
     * <p>同时用于碰撞箱与准星选取：模型不是完整立方体，默认整格形状会让模型上方的空处
     * 照样挡人、瞄准空处也能选中它。非完整方块必须重写此方法（与占星仪同样的做法）。</p>
     *
     * @param state   方块状态
     * @param level   世界（读取方块用）
     * @param pos     方块坐标
     * @param context 碰撞上下文
     * @return 星锚形状
     */
    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case EAST -> SHAPE_EAST;
            case SOUTH -> SHAPE_SOUTH;
            case WEST -> SHAPE_WEST;
            default -> SHAPE;
        };
    }

    /**
     * 创建星锚方块实体。
     *
     * <p><b>这是硬前置，漏了星锚就退化成普通方块</b>：只在 {@code ModBlockEntities} 里注册
     * 类型不会让方块真的持有方块实体；方块类还必须实现 {@link EntityBlock} 并重写本方法。
     * 少了它，放置时 {@code level.getBlockEntity(pos)} 永远是 {@code null}、{@code onLoad}
     * 也永远不触发——GameTest 的 ticket 断言会立刻变红（2026-12-13 第 25 次修改就踩了这个坑）。</p>
     *
     * <p>不需要 ticker：星锚的加载由 Forge 的 ticket 驱动，方块实体只借 {@code onLoad}
     * 在读档后重新校准。</p>
     *
     * @param pos   方块坐标
     * @param state 方块状态
     * @return 星锚方块实体
     */
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StarAnchorBlockEntity(pos, state);
    }

    /**
     * 方块放下后立即申请强制加载。
     *
     * <p><b>不经过方块实体、直接按坐标申请</b>：{@code onPlace} 在方块已经落进世界之后调用，
     * 坐标是权威的；这样即使方块实体的创建路径出问题（例如忘了实现 {@code EntityBlock}），
     * 也不会把「放下即生效」这个核心行为一起漏掉。{@code onLoad} 仍然兜底读档路径，
     * 两边重复调用由 Forge 去重。</p>
     *
     * @param state    新方块状态
     * @param level    所在世界
     * @param pos      方块坐标
     * @param oldState 被替换掉的旧状态
     * @param isMoving 是否由活塞移动
     */
    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
        super.onPlace(state, level, pos, oldState, isMoving);
        if (level instanceof ServerLevel serverLevel) {
            if (level.getBlockEntity(pos) instanceof StarAnchorBlockEntity anchor) {
                anchor.refreshTickets();
            } else {
                // 方块实体创建异常时按默认设置（启用、仅自身区块）申请，不让「放下即生效」静默丢失
                StarAnchorTickets.apply(serverLevel, pos, true, StarAnchorTickets.DEFAULT_RADIUS_CHUNKS);
            }
        }
    }

    /**
     * 右键打开这台星锚的设置界面。
     *
     * <p>界面需要的三项数据（这台是否启用、半径、服主总开关）由服务端在打开包里带齐，
     * 客户端不读自己的配置——多人服上客户端本地 toml 可能和服务器不一致。真正的保存请求
     * 走 {@code SetStarAnchorConfigMessage}，服务端校验距离与方块后才写 NBT。</p>
     *
     * <p>只认主手：与占星仪同样的原因——1.20.1 对方块右键会主手 / 副手各触发一次。</p>
     *
     * @param state  方块状态
     * @param level  所在世界
     * @param pos    方块坐标
     * @param player 交互玩家
     * @param hand   使用的手
     * @param hit    命中信息
     * @return 交互结果
     */
    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof StarAnchorBlockEntity anchor) {
            ModNetwork.sendToPlayer(serverPlayer, new OpenStarAnchorMessage(
                    pos, anchor.isEnabled(), anchor.radiusChunks(), Config.anchorEnabled));
        }
        return InteractionResult.SUCCESS;
    }

    /**
     * 方块被替换 / 拆除时撤销强制加载。
     *
     * <p><b>为什么释放放在这里、而不是方块实体的 {@code setRemoved}</b>：服务器关闭、
     * 维度卸载时方块实体的 {@code setRemoved} 也会执行；如果在里面撤销 ticket，存档里的
     * ticket 会随每次关服被删掉，下次开服就再也不会自动加载（常加载最关键的那一步丢了）。
     * {@code onRemove} 只在方块真正被替换时触发，正好区分这两种情况。</p>
     *
     * @param state    旧方块状态
     * @param level    所在世界
     * @param pos      方块坐标
     * @param newState 新方块状态
     * @param isMoving 是否由活塞移动
     */
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        // 同方块替换（这里没有状态，理论上不会发生）不算拆除，避免把刚申请的 ticket 又撤掉
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel serverLevel) {
            StarAnchorTickets.release(serverLevel, pos);
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }
}
