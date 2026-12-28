package com.glasstarnight.starwardhearth.block;

import com.glasstarnight.starwardhearth.search.AstrolabeSearchService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 占星仪：结构搜索的“观测设备”方块。
 *
 * <p>它本身不持有等级、也不保存任何状态——右键时由服务端在 {@code search.astrolabeRange}
 * 范围内找最近的**已激活星引**，借用它的等级换算出搜索半径，再把目录与历史下发给客户端。
 * 因此占星仪没有方块实体、没有 NBT、没有同步状态：搬走 / 拆掉只是“看不了”，不会留下悬空绑定。</p>
 *
 * <p>搜索本身在 {@link AstrolabeSearchService} 里按小圆网格分帧推进；这里只负责把右键转成
 * 一次“打开界面”的请求。客户端不参与任何搜索计算，也不缓存“这台占星仪属于哪座星引”。</p>
 *
 * <p><b>形状</b>：四脚支架（4 脚垫 + 4 立柱 + 1 托檐 + 顶盘，四角对称），总高 12/16，<b>不是完整方块</b>。
 * 形状常量必须与 {@code models/block/astrolabe.json} 的 elements 逐块对齐，
 * 改模型就要同步改这里，否则选中框会浮在空气里或漏掉实体部分。</p>
 */
public class AstrolabeBlock extends Block {

    /**
     * 占星仪的选取 / 碰撞形状：与模型 elements 一一对应。
     *
     * <p>顺序按“从下到上”排列便于对照模型：4 个脚垫 → 4 根立柱 → 1 层托檐 → 1 块顶盘。
     * 四角对称（2/12 两档），盘面在 y=10~12，因此玩家可以站在盘上（脚底高度 0.75）。
     * 托檐（y=8~10、12×12）比盘缩进一圈，用来把盘垫出层次；柱顶相应的只到 y=8。</p>
     */
    private static final VoxelShape SHAPE = Shapes.or(
            // 脚垫（4x1x4，四角对称，比立柱各向外扩 1px）
            Block.box(1, 0, 1, 5, 1, 5),
            Block.box(11, 0, 1, 15, 1, 5),
            Block.box(1, 0, 11, 5, 1, 15),
            Block.box(11, 0, 11, 15, 1, 15),
            // 立柱（2x7x2，四角对称，柱顶让给托檐）
            Block.box(2, 1, 2, 4, 8, 4),
            Block.box(12, 1, 2, 14, 8, 4),
            Block.box(2, 1, 12, 4, 8, 14),
            Block.box(12, 1, 12, 14, 8, 14),
            // 托檐（12x2x12，比盘缩进一圈）
            Block.box(2, 8, 2, 14, 10, 14),
            // 顶盘（14x2x14）
            Block.box(1, 10, 1, 15, 12, 15)
    );

    /**
     * 构造占星仪方块。
     *
     * @param properties 方块属性（硬度、抗性、音效、活塞行为等，见 {@code ModBlocks#astrolabeProperties()}）
     */
    public AstrolabeBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    /**
     * 返回占星仪的三脚支架形状。
     *
     * <p>同时作为选取框与碰撞箱：玩家能站上盘面，也能从立柱之间穿过，
     * 但不会“撞到空气”。非完整方块必须重写此方法，否则默认返回整格外框。</p>
     *
     * @param state   方块状态
     * @param level   世界（读取方块用）
     * @param pos     方块坐标
     * @param context 碰撞上下文
     * @return 支架形状
     */
    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    /**
     * 右键占星仪：服务端校验“附近有可见的已激活星引”后打开搜索界面。
     *
     * <p>客户端直接返回 {@link InteractionResult#SUCCESS}：既阻止副手 / 物品逻辑重复处理，
     * 也让挥手动画正常播放；真正的逻辑只由服务端执行，客户端只会收到随后下发的界面包。</p>
     *
     * <p>这里重写的是 {@code BlockBehaviour#use}——1.20.1 中该钩子仍被标为
     * {@code @Deprecated}，但方块交互没有替代入口，必须重写，故显式抑制警告。</p>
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
        // 只认主手，避免双手各触发一次
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }

        if (level.isClientSide) {
            // 客户端不做任何判断：附近有没有星引、等级多少，全部由服务端权威决定
            return InteractionResult.SUCCESS;
        }

        if (player instanceof ServerPlayer serverPlayer) {
            AstrolabeSearchService.openFor(serverPlayer, pos);
        }
        return InteractionResult.SUCCESS;
    }
}
