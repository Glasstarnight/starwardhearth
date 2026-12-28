package com.glasstarnight.starwardhearth.block;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.item.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * 落星簇：流星落地后在撞击点结出的发光小簇。
 *
 * <p>形态是「平铺面片」（与粉红色花簇 `pink_petals` 同路数）：渲染层由一张贴地的
 * 水平面（y = 0.01）完成，俯视看是几朵散落的十字小花，侧视只是一层薄贴片。
 * 方块只提供碰撞 / 放置规则；光照上<b>常态发光 10 级</b>（需求原文：落星簇
 * 常态发光，亮度与灵魂火把 / 灵魂灯笼同级），夜里会像一盏小灯。</p>
 *
 * <p>客户端随机刻（{@link #animateTick}）会在簇体周围偶尔撒一两粒发光星屑，
 * 制造「还在缓慢结晶」的 mysterious 感；纯客户端表现，不影响服务端逻辑。</p>
 *
 * <p>放置规则：只能放在<b>实心顶面</b>上（{@code isFaceSturdy(UP)}）——石面 / 泥面
 * 都行，但玻璃片 / 沙子边缘这类不承重的位置不行。<b>下方支撑消失时必须掉下来</b>：
 * 与火把同款，邻居变化时复核一次 {@link #canSurvive}，不满足就掉落自身产物并移除
 * （否则把底下的方块挖掉，贴片会悬在半空）。被破坏后掉落「落星尘」，
 * 并按配置概率额外掉「星引之钥」——这是星核 / 占星仪合成材料的唯一来源，
 * 也是激活星引的钥匙的唯一来源（见 {@code MeteorEntity} 的击中掉落）。</p>
 *
 * <p><b>朝向</b>：{@link #FACING} 是水平四向；玩家放置时正面朝玩家，流星生成的落星簇随机朝向。
 * 水平面贴图的方向跟着 {@code FACING} 转；选取轮廓是一块贴地薄片，不随朝向变化。</p>
 *
 * <p><b>存在时限</b>：只有流星生成的簇才带时限（{@link #NATURAL} = true，由
 * {@code MeteorEntity#tryPlaceCluster} 排计划刻，默认一个游戏日）。到期在
 * {@link #tick} 里照常弹出星尘 / 钥匙并移除；玩家放置的簇是 {@code natural=false}，
 * 不排程，残留的旧计划刻落到它身上也会被校验跳过。</p>
 */
public class FallenStarClusterBlock extends Block {

    /**
     * 方块状态：落星簇模型正面所在的水平方向。
     *
     * <p>玩家放置时正面朝玩家（与星锚同一条规则）；流星生成的落星簇由
     * {@code MeteorEntity#tryPlaceCluster} 在四个水平朝向里随机挑一个。
     * 旧存档 / 命令放置缺这个属性时按 {@code north} 读入。</p>
     */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    /**
     * 是否是流星生成的簇（带时限）：玩家放置 / 命令放置默认 false。
     *
     * <p>为什么要有这一个状态：方块被打碎后旧计划刻可能还留在队列里，
     * 只按「同位置还是落星簇」判断会把后来玩家放的簇误删；带 natural 标记后在
     * {@link #tick} 里校验，玩家放的（false）不会被过期计划刻动到。</p>
     */
    public static final BooleanProperty NATURAL = BooleanProperty.create("natural");

    /**
     * 碰撞 / 视野轮廓：贴地的薄片（1.5/16 厚）。
     * 方块本体 {@code noCollission}，这个形状只参与光线 / 目标选取。
     *
     * <p>高度取 1.5 与粉红色花簇一致：贴图是平铺的花瓣层，做成立体盒子会让
     * 准星从侧面「提前」选中它，轮廓框也会浮在花上方。</p>
     *
     * <p><b>改模型就要改这里</b>，否则轮廓会和看到的模型对不上。</p>
     */
    protected static final VoxelShape SHAPE = Block.box(1.0D, 0.0D, 1.0D, 15.0D, 1.5D, 15.0D);

    /**
     * 暖金星屑（与流星尾迹同一族颜色）：晶体周围缓慢上浮的微光。
     */
    private static final DustParticleOptions GOLD_MOTE =
            new DustParticleOptions(new Vector3f(1.0F, 0.86F, 0.38F), 1.0F);

    /**
     * 紫芯星屑：与柱身的紫芯呼应，十次里才出现一次。
     */
    private static final DustParticleOptions VIOLET_MOTE =
            new DustParticleOptions(new Vector3f(0.76F, 0.58F, 0.94F), 0.9F);

    /**
     * 构造。
     *
     * @param properties 方块属性（见 {@code ModBlocks#fallenStarClusterProperties()}）
     */
    public FallenStarClusterBlock(Properties properties) {
        super(properties);
        // 默认朝北：与 blockstate JSON 的 facing=north（不旋转）一致，也是旧存档缺属性时的回退值
        // NATURAL 默认 false：玩家放置 / 旧存档缺属性都按「不带时限」处理
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(NATURAL, false));
    }

    /**
     * 玩家放置时按水平朝向决定 {@link #FACING}：模型正面朝玩家（同星锚 / 熔炉的规则）。
     * 流星生成的落星簇不走这里，由 {@code MeteorEntity#tryPlaceCluster} 直接挑随机朝向。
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
        builder.add(FACING, NATURAL);
    }

    /**
     * 计划刻回调：流星生成的簇到期后照常弹出产物并移除。
     *
     * <p><b>为什么用计划刻而不是每 tick 扫描 / 随机刻：</b>计划刻由原版随区块 NBT
     * 持久化，卸载期间时间照走、回来发现过期就立刻执行，且每座簇只排一次、到期执行
     * 一次；不需要方块实体或新的 SavedData。</p>
     *
     * <p>两道守卫：<b>①</b>玩家放置的簇是 {@code natural=false}，旧计划刻可能在同一
     * 位置残留，必须跳过；<b>②</b>服主把时限改成 0（永不消失）后，已经排上的计划刻
     * 到期时也不再移除。</p>
     *
     * @param state  当前方块状态
     * @param level  服务端世界
     * @param pos    方块坐标
     * @param random 原版给的随机源（未使用）
     */
    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.getValue(NATURAL)) {
            return;
        }
        if (Config.meteorClusterLifetimeTicks <= 0) {
            return;
        }
        // 与打碎 / 失去支撑共用同一套产物：到期不是无声变空气
        dropClusterLoot(level, pos);
        level.removeBlock(pos, false);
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
     * 返回贴地薄片轮廓（供准星选取与粒子落点计算用）；水平面旋转后外形不变，
     * 所以不按 {@link #FACING} 取不同形状。
     */
    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    /**
     * 客户端随机刻：在簇体周围偶尔撒一两粒发光的星屑，制造「神秘感」。
     *
     * <p><b>为什么是「偶尔」而不是每刻都撒：</b>原版只在客户端调用
     * {@code animateTick}，而且是随机挑方块调用；每刻都撒会让一小簇落星簇
     * 变成一团糊住的光雾，反而看不见晶体本身。这里再压一道概率
     * （六次里中一次），粒子稀疏、偶尔一闪，才是「点缀」。</p>
     *
     * <p><b>为什么用 {@code Level#addParticle} 而不是项目里流星那套
     * {@code ParticleEngine#createParticle}：</b>流星要划过玩家 32 格以外，
     * 才需要绕开 {@code ClientLevel} 的相机距离闸门；这里的星屑本来就该
     * 只在眼前出现，走 {@code addParticle} 正好顺带被那道闸门挡住远处多余的粒子。</p>
     *
     * @param state  本方块的当前状态
     * @param level  所在世界（客户端才会走到这里）
     * @param pos    方块坐标
     * @param random 原版给的随机源
     */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!level.isClientSide) {
            return;
        }
        // 「时不时」：六次随机刻才撒一次
        if (random.nextInt(6) != 0) {
            return;
        }
        // 撒在簇体上方，随机给粒子一个起始高度（花片本身贴地，粒子从它上方飘起）；
        // 高度限定在簇体上方 0.2~0.9 格：原来的 * 9.0D 会把星屑抛到 10 格高空，像在半空发光
        double x = pos.getX() + 0.5D + (random.nextDouble() - 0.5D) * 0.7D;
        double z = pos.getZ() + 0.5D + (random.nextDouble() - 0.5D) * 0.7D;
        double y = pos.getY() + 0.2D + random.nextDouble() * 0.7D;
        int roll = random.nextInt(10);
        if (roll == 0) {
            // 紫芯星屑：最稀有色
            level.addParticle(VIOLET_MOTE, x, y, z, 0.0D, 0.012D, 0.0D);
        } else if (roll <= 2) {
            // 末地烛提亮：亮白的小点，像星光一闪
            level.addParticle(ParticleTypes.END_ROD, x, y, z, 0.0D, 0.008D, 0.0D);
        } else {
            level.addParticle(GOLD_MOTE, x, y, z, 0.0D, 0.010D, 0.0D);
        }
    }

    /**
     * 挖掘进度：一击即碎（花草 / 火把同款手感）。
     *
     * <p>硬度按需求设为 0.2（与树叶一致），但原版只写硬度时，空手破坏 0.2 硬度的方块
     * 需要挖两下，达不到「无需工具、像花草火把一样一下就被破坏」。原版把硬度 0 的方块
     * 视为立即破坏，本质是「每 tick 挖掘进度 ≥ 1」——这里直接返回 1.0F，
     * 让任何工具（含空手）在开始挖掘的瞬间完成破坏；硬度 0.2 与抗性 0 仍保留，
     * 继续参与爆炸等其它判定。</p>
     *
     * @param state  方块状态
     * @param player 挖掘的玩家
     * @param level  所在世界（客户端与服务端共用）
     * @param pos    方块坐标
     * @return 每 tick 的挖掘进度，恒为 1.0（一击即碎）
     */
    @Override
    public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return 1.0F;
    }

    /**
     * 放置存活条件：正下方必须是「顶面实心」的方块（任意石头 / 泥土都行，
     * 但不能悬空、不能立在栅栏沿上）。
     *
     * <p>这个条件在三条路径上被用到：原版 {@code BlockItem} 放置前校验、
     * 流星结簇前校验（{@code MeteorEntity#tryPlaceCluster}），以及
     * {@link #neighborChanged} 的「支撑没了就掉下来」复核。</p>
     */
    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }

    /**
     * 邻居变化：与火把同款——下方支撑方块被破坏 / 被替换后，立刻掉落并成为空气。
     *
     * <p>{@code canSurvive} 只会在放置时被调用，不监听邻居变化的话，把落星簇底下的
     * 方块挖掉它也会一直悬在半空。这里每次邻居更新都复核一次存活条件，不满足就
     * 走与玩家挖掘相同的产物掉落（{@link #dropClusterLoot}）再移除方块。</p>
     *
     * @param state   本方块的当前状态
     * @param level   所在世界（客户端与服务端共用，只在服务端处理）
     * @param pos     方块坐标
     * @param block   引发变化的相邻方块
     * @param fromPos 引发变化的方块坐标
     * @param isMoving 是否由活塞移动引发
     */
    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                BlockPos fromPos, boolean isMoving) {
        if (level.isClientSide) {
            return;
        }
        if (!state.canSurvive(level, pos)) {
            dropClusterLoot(level, pos);
            level.removeBlock(pos, false);
        }
    }

    /**
     * 弹出「落星簇」的全部产物：星尘（配置区间）+ 按配置概率额外一枚星引之钥。
     *
     * <p>玩家挖掘（{@link #playerDestroy}）与失去支撑（{@link #neighborChanged}）
     * 共用同一套产量，保证两条路径的产物一致；loot table 只作为爆炸等
     * 其它破坏路径的兜底。</p>
     *
     * @param level 所在世界（服务端）
     * @param pos   方块坐标
     */
    private static void dropClusterLoot(Level level, BlockPos pos) {
        // 兜底夹取：配置界面已限制区间，但 toml 手改可能出现 min > max
        int min = Math.max(1, Math.min(Config.meteorClusterDustMin, Config.meteorClusterDustMax));
        int max = Math.max(min, Config.meteorClusterDustMax);
        int dust = min + level.random.nextInt(max - min + 1);
        Block.popResource(level, pos, new ItemStack(ModItems.STAR_DUST.get(), dust));
        if (level.random.nextDouble() * 100.0D < Config.meteorKeyFromClusterChance) {
            Block.popResource(level, pos, new ItemStack(ModItems.STAR_KEY.get()));
        }
    }

    /**
     * 玩家挖掘完成：按配置掉落星尘与星引之钥。
     *
     * <p><b>为什么掉落写在代码里而不是 loot table</b>：星尘数量与钥匙概率都是
     * 配置界面上的滑条（{@code meteor.clusterDustMin/Max}、{@code meteor.keyFromClusterChance}），
     * loot table 读不到 Forge 配置。这里自己弹出产物（{@link #dropClusterLoot}），并补上原版
     * {@code playerDestroy} 的统计与饥饿消耗；<b>不调用 super</b>，所以不会与 loot table
     * 的星尘重复掉落。</p>
     *
     * <p>loot table 仍然保留一份（只有星尘），专门兜住爆炸 / 其它模组破坏这条路径——
     * 那些路径不会走玩家的 {@code playerDestroy}。</p>
     *
     * @param level       所在世界（服务端）
     * @param player      破坏方块的玩家
     * @param pos         方块坐标
     * @param state       被破坏的方块状态
     * @param blockEntity 方块实体（本方块没有，恒为 null）
     * @param tool        玩家手中的工具
     */
    @Override
    public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state,
                              @Nullable BlockEntity blockEntity, ItemStack tool) {
        // 产出统一走 dropClusterLoot（与失去支撑时的掉落共用同一套配置产量）
        dropClusterLoot(level, pos);
        // 自定义掉落不走 dropResources，统计与饥饿消耗得自己做（与星核的写法一致）
        player.awardStat(Stats.BLOCK_MINED.get(this));
        player.causeFoodExhaustion(0.005F);
    }
}
