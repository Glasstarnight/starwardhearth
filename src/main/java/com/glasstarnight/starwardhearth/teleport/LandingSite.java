package com.glasstarnight.starwardhearth.teleport;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Set;

/**
 * 传送落点搜索。
 *
 * <p>需求是“传送到星核控制器上方”：默认落点就是星核正上方一格。但星核可能被
 * 盖住（头顶有方块、脚下被堵、被岩浆包围……），所以这里按“由近到远”搜索一套
 * 可站立且尽量安全的落点：</p>
 * <ol>
 *     <li>星核正上方（首选，脚下就是星核，最符合“传送至星引”的语义）；</li>
 *     <li>以星核为中心逐圈扩大半径，每圈检查上（星核顶面层）、平（星核同层）、
 *         下（低一层）、再上一层四个高度；</li>
 *     <li>所有候选都必须满足：脚与头两格可通过、脚下有实心支撑、位置本身不是
 *         岩浆/火/细雪/仙人掌等危险方块、四周紧邻没有会主动伤害玩家的方块。</li>
 * </ol>
 *
 * <p>找不到任何合法落点时返回 {@code null}，由调用方拒绝传送——
 * 宁可传送失败，也不把玩家丢进岩浆。</p>
 */
public final class LandingSite {

    /** 会造成持续伤害、吞没玩家或强制传送的方块：一律不作为落点，也不作为支撑面。 */
    private static final Set<Block> HAZARD_BLOCKS = Set.of(
            Blocks.LAVA,
            Blocks.FIRE,
            Blocks.SOUL_FIRE,
            Blocks.MAGMA_BLOCK,
            Blocks.CAMPFIRE,
            Blocks.SOUL_CAMPFIRE,
            Blocks.POWDER_SNOW,
            Blocks.CACTUS,
            Blocks.SWEET_BERRY_BUSH,
            Blocks.WITHER_ROSE,
            Blocks.LAVA_CAULDRON,
            Blocks.POINTED_DRIPSTONE,
            Blocks.NETHER_PORTAL,
            Blocks.END_PORTAL,
            Blocks.END_GATEWAY);

    /** 搜索时尝试的高度偏移（相对星核）：星核顶面层、同层、低一层、再上一层。 */
    private static final int[] VERTICAL_OFFSETS = {1, 0, -1, 2};

    /**
     * 未声明封闭顶层的维度里，触地模式从高度图高度往下最多检查多少格。
     *
     * <p>高度图给的是最高阻挡面，正常地形再往下十几格一定能找到落脚点；48 格足以穿透
     * 大树冠、多层屋顶与浅水，同时挡住“为了找洞穴一路挖到基岩”这种灾难性开销。</p>
     *
     * <p>声明了封闭顶层的维度（维度类型 {@code hasCeiling()}，如下界）不走这个深度：
     * 它们从逻辑封顶下方扫完整段可游玩高度，见 {@link #findFromAbove}。</p>
     */
    private static final int MAX_SCAN_DEPTH = 48;

    /** 工具类，禁止实例化。 */
    private LandingSite() {
    }

    /**
     * 寻找“星核上方优先、否则附近”的安全落点。
     *
     * @param level  星引所在的服务端维度
     * @param core   目标星核坐标
     * @param radius 周边搜索半径（格，会被夹到 1~8）
     * @return 落点的精确坐标（方块中心、脚部高度）；找不到安全点时返回 {@code null}
     */
    @Nullable
    public static Vec3 find(ServerLevel level, BlockPos core, int radius) {
        // 首选：星核正上方一格，也就是“站在星核控制器上”
        BlockPos primary = core.above();
        if (isSafeStanding(level, primary)) {
            return standAt(primary);
        }

        int clampedRadius = Mth.clamp(radius, 1, 8);
        // 由近到远逐圈搜索，保证“附近”里优先最近的点
        for (int ring = 1; ring <= clampedRadius; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    // 只处理当前这一圈，内圈已经在上一次循环里检查过
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
                        continue;
                    }
                    BlockPos column = core.offset(dx, 0, dz);
                    for (int dy : VERTICAL_OFFSETS) {
                        BlockPos candidate = column.offset(0, dy, 0);
                        if (isSafeStanding(level, candidate)) {
                            return standAt(candidate);
                        }
                    }
                }
            }
        }
        return null;
    }

    /**
     * 触地模式的落点搜索：在目标坐标周围**自上而下**逐列检测，找第一处能站人的位置。
     *
     * <p>与 {@link #find} 的区别：{@code find} 是围着星核“往上 / 平层 / 往下”找，适合
     * “传送回自己的星引”；引路星的目标是**占星仪搜到的世界结构坐标**，那里没有任何方块
     * 可以依托，所以要反过来——从高空往下扫，落到这片地形上第一个安全的位置。
     * 这正是需求里“从目标地点周围的高空向下检测，有合适的落点就投放玩家”。</p>
     *
     * <p><b>上封闭维度（如同一类下界）</b>：这些维度的高度图最高阻挡面往往是基岩屋顶，
     * 或者模组放在屋顶上方的上层结构；直接用高度图会把触地模式送到封闭层上。这里改从
     * 维度类型声明的逻辑封顶（{@code minBuildHeight + logicalHeight - 1}）之下开始扫，
     * 在完整可游玩高度内找第一处安全落点——只改变触地模式，高空模式的投放位置不受影响。</p>
     *
     * <p><b>成本</b>：每列先用 {@code MOTION_BLOCKING_NO_LEAVES} 高度图拿到最高阻挡面
     * （高度图查询只读已生成的区块数据，不需要逐格扫描整个世界），再从那里向下最多查
     * {@link #MAX_SCAN_DEPTH} 格——足够穿过树冠、屋顶与浅水，不会为了找洞穴一路挖到基岩。
     * 声明了封闭顶层的维度改从逻辑封顶往下扫到最低可建筑高度，最坏是「圆心列数 × 逻辑高度」次
     * 方块查询（下界一圈半径 6 约 169 列 × 128 格），仍只发生在一次传送内。</p>
     *
     * @param level  目标维度的服务端世界
     * @param target 占星仪命中的目标坐标
     * @param radius 水平搜索半径（格，会被夹到 0~16）
     * @return 落点的精确坐标（方块中心、脚部高度）；整片区域都没有安全点时返回 {@code null}
     */
    @Nullable
    public static Vec3 findFromAbove(ServerLevel level, BlockPos target, int radius) {
        int clampedRadius = Mth.clamp(radius, 0, 16);
        int maxFeetY = level.getMaxBuildHeight() - 2;
        // 原版用维度类型的 hasCeiling 声明“这个维度有逻辑天花板”（下界为 true）；
        // 它不保证实际方块封顶在哪一格，但比扫描方块猜顶层可靠，也不会把上层结构误判成屋顶。
        boolean roofed = level.dimensionType().hasCeiling();
        int roofedFeetTop = roofed
                ? LandingBounds.roofedFeetTop(level.getMinBuildHeight(), level.getMaxBuildHeight(),
                        level.dimensionType().logicalHeight())
                : maxFeetY;
        // 由近到远：同一个半径圈内先看离目标最近的那一列，落点不会莫名其妙偏出很远
        for (int ring = 0; ring <= clampedRadius; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
                        continue;
                    }
                    int x = target.getX() + dx;
                    int z = target.getZ() + dz;
                    int top;
                    int bottom;
                    if (roofed) {
                        // 高度图在这里指向屋顶顶面或上层结构，不能当“地表”；触地只走逻辑封顶之下。
                        // 逻辑高度只在这个声明了 hasCeiling 的分支里当搜索起点，不是全局硬上限。
                        top = roofedFeetTop;
                        bottom = level.getMinBuildHeight();
                    } else {
                        // 高度图给的是“最高阻挡方块之上”，从那里往下扫就能穿过树冠 / 屋顶
                        top = Math.min(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z),
                                maxFeetY);
                        bottom = Math.max(level.getMinBuildHeight(), top - MAX_SCAN_DEPTH);
                    }
                    for (int y = top; y >= bottom; y--) {
                        BlockPos feet = new BlockPos(x, y, z);
                        if (isSafeStanding(level, feet)) {
                            return standAt(feet);
                        }
                    }
                }
            }
        }
        return null;
    }

    /**
     * 高空模式的投放点：在目标周围随机取一点，送到它地表上方指定高度的天空里。
     *
     * <p>落点刻意**不做斜掠**：水平方向只在目标周围 ±{@code spread} 格内随机，之后玩家
     * 竖直坠落，因此“从哪个方向掉下来”一目了然，不会像流星事件那样横向划过来。
     * 起点若正好落在山体 / 建筑内部（高度图之上还有别的方块），向上找第一个能容下
     * 玩家两格的空位；到世界顶部仍被堵则退回“地表上方第一个空位”，再不行才失败。</p>
     *
     * @param level  目标维度的服务端世界
     * @param target 占星仪命中的目标坐标
     * @param spread 水平散布半径（格，会被夹到 0~32）
     * @param height 地表以上的投放高度（格，至少 1）
     * @param random 随机源（由调用方传入，便于调试与复现）
     * @return 投放点的精确坐标（方块中心、脚部高度）；没有可用空间时返回 {@code null}
     */
    @Nullable
    public static Vec3 findSkyDrop(ServerLevel level, BlockPos target, int spread, int height,
                                   RandomSource random) {
        int clampedSpread = Mth.clamp(spread, 0, 32);
        int x = target.getX() + random.nextInt(clampedSpread * 2 + 1) - clampedSpread;
        int z = target.getZ() + random.nextInt(clampedSpread * 2 + 1) - clampedSpread;
        int maxFeetY = level.getMaxBuildHeight() - 2;
        int surface = Math.min(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), maxFeetY);
        int startY = Math.min(maxFeetY, surface + Math.max(1, height));
        // 先向上找空位：山体 / 悬空建筑挡住起点时，从它顶上开始掉，而不是从它肚子里开始
        for (int y = startY; y <= maxFeetY; y++) {
            if (canOccupy(level, new BlockPos(x, y, z))) {
                return new Vec3(x + 0.5D, y, z + 0.5D);
            }
        }
        // 到了世界顶部还是被堵（极端的实心柱）：退一步，从地表往上找第一个空位
        for (int y = surface; y <= maxFeetY; y++) {
            if (canOccupy(level, new BlockPos(x, y, z))) {
                return new Vec3(x + 0.5D, y, z + 0.5D);
            }
        }
        return null;
    }

    /**
     * 判断某个位置能否容下玩家的碰撞箱（脚与头两格都可通行，不要求脚下有支撑）。
     *
     * @param level 服务端维度
     * @param feet  候选脚部坐标
     * @return 能容下返回 {@code true}
     */
    private static boolean canOccupy(ServerLevel level, BlockPos feet) {
        return isPassable(level, feet) && isPassable(level, feet.above());
    }

    /**
     * 判断某个位置是否可以作为玩家的落脚点。
     *
     * @param level 服务端维度
     * @param feet  候选落脚点（玩家脚部所在方块）
     * @return 安全可站立返回 {@code true}
     */
    private static boolean isSafeStanding(ServerLevel level, BlockPos feet) {
        // 玩家碰撞箱约 0.6×1.8，脚与头两格都必须能站人
        if (!isPassable(level, feet) || !isPassable(level, feet.above())) {
            return false;
        }
        BlockPos floorPos = feet.below();
        BlockState floor = level.getBlockState(floorPos);
        // 脚下必须有实心面支撑，否则玩家会直接开始坠落
        if (!floor.isFaceSturdy(level, floorPos, Direction.UP)) {
            return false;
        }
        if (isHazard(floor)) {
            return false;
        }
        // 落脚点与头部所在方块本身不能是危险方块 / 含流体（水、岩浆、细雪都算）
        if (isHazard(level.getBlockState(feet)) || isHazard(level.getBlockState(feet.above()))) {
            return false;
        }
        // 紧邻的位置不能是岩浆、火等会主动伤害玩家的方块，避免刚落地就被“推”进去
        return !hasHazardNeighbour(level, feet);
    }

    /**
     * 判断某个方块的碰撞形状是否允许玩家占据。
     *
     * @param level 服务端维度
     * @param pos   方块坐标
     * @return 碰撞为空（草、花、雪层等）返回 {@code true}
     */
    private static boolean isPassable(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    /**
     * 判断方块是否危险（含各类流体）。
     *
     * @param state 方块状态
     * @return 危险返回 {@code true}
     */
    private static boolean isHazard(BlockState state) {
        return isHazardBlock(state) || !state.getFluidState().isEmpty();
    }

    /**
     * 只按方块种类判断危险，不含流体（用于邻居检测，避免水边整片区域被判死）。
     *
     * @param state 方块状态
     * @return 属于危险方块返回 {@code true}
     */
    private static boolean isHazardBlock(BlockState state) {
        return HAZARD_BLOCKS.contains(state.getBlock());
    }

    /**
     * 检查落脚点四周（同层与上一层）是否紧邻会主动伤害玩家的方块。
     *
     * @param level 服务端维度
     * @param feet  落脚点
     * @return 有紧邻危险方块返回 {@code true}
     */
    private static boolean hasHazardNeighbour(ServerLevel level, BlockPos feet) {
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos beside = feet.relative(direction);
            if (isHazardBlock(level.getBlockState(beside))) {
                return true;
            }
            if (isHazardBlock(level.getBlockState(beside.above()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 把方块坐标转成“站在方块中心”的精确坐标。
     *
     * @param pos 方块坐标
     * @return 方块中心、脚部高度的坐标
     */
    private static Vec3 standAt(BlockPos pos) {
        return new Vec3(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
    }
}
