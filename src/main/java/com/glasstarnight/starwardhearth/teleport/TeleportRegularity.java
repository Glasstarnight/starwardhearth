package com.glasstarnight.starwardhearth.teleport;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * 「规范的传送」判定：参与传送的星核是否**露天**、**头顶三格是否空着**。
 *
 * <p>引星失谐不再是“每次传送的代价”，而是“不规范的传送”的惩罚（见
 * {@code StarTeleportHandler#applyDissonance}）。不规范只有两种情况，出发点与目标点
 * **各判一次、任一处不合格即算不规范**：</p>
 * <ol>
 *     <li><b>不露天</b>：星核正上方一路查到世界顶部，只要中间存在<b>完整不透光方块</b>
 *         （遮光等级 {@code getLightBlock() >= 15}，即会挡住天空的整块方块）就算。
 *         玻璃、树叶、台阶、水这类不完整 / 透光方块<b>不算遮挡</b>——星核在玻璃棚下、
 *         在树冠下仍然算露天；</li>
 *     <li><b>头顶三格有方块</b>：星核正上方三格必须完全是空气。玩家要站在星核上传送、
 *         从星核上传送，任何方块（哪怕玻璃、树叶、花草这类不挡视线的）都会把站人的空间
 *         挤掉，因此这里用 {@code isAir()} 而不是“能不能站”。</li>
 * </ol>
 *
 * <p><b>为什么不直接禁止被挡住的星引传送</b>：被埋起来的星核照样能点着、能出现在星空里，
 * 只是把人送到它附近的安全落点（{@link LandingSite} 会绕开被堵的正上方）。这里不拦传送，
 * 只把它记成“不规范”，落地后由引星失谐结算——玩家仍然能去，只是要付出代价。</p>
 *
 * <p><b>成本</b>：一次传送只判两台星核，露天判定最多遍历约世界高度（主世界 384 格）次
 * 方块查询，全部读已在内存里的区块，是微秒级的一次性开销；不做任何缓存，避免“把方块
 * 盖上去之后判定还是旧的”这种脏状态。</p>
 */
public final class TeleportRegularity {

    /** 星核正上方必须保持空置的格数：站人需要脚 + 头，再多留一格避免贴脸。 */
    public static final int REQUIRED_HEADROOM = 3;

    /** 原版天空光上限：遮光等级达到它就是“完全挡光”的整块方块。 */
    private static final int FULLY_BLOCKING_LIGHT = 15;

    /** 工具类，禁止实例化。 */
    private TeleportRegularity() {
    }

    /**
     * 判断一台星核是否满足“规范传送”的条件。
     *
     * @param level 星核所在的服务端维度
     * @param core  星核坐标；为 {@code null} 表示这一次没有这一头的星核（例如玩家没有站在
     *              星核上就传送，且服务器允许如此），此时这一头不构成不规范
     * @return 露天且头顶三格全空时返回 {@code true}
     */
    public static boolean isProper(ServerLevel level, @Nullable BlockPos core) {
        return isProper(level, core, false);
    }

    /**
     * 判断一台星核是否满足“规范传送”的条件（带风味修正）。
     *
     * <p>风味「视为露天」只绕过第一条（不露天），**不绕过**头顶三格：
     * 那三格是“玩家站得下”的物理条件，不是审美条件，风味不该让人卡进方块里。</p>
     *
     * @param level           星核所在的服务端维度
     * @param core            星核坐标；为 {@code null} 时这一头不构成不规范
     * @param treatAsOutdoors 风味是否让这台星核被视为露天
     * @return 合规时返回 {@code true}
     */
    public static boolean isProper(ServerLevel level, @Nullable BlockPos core, boolean treatAsOutdoors) {
        if (core == null) {
            return true;
        }
        return (treatAsOutdoors || isOutdoors(level, core)) && hasHeadroom(level, core);
    }

    /**
     * 判断星核是否露天：正上方一路到世界顶部都没有完整不透光方块。
     *
     * <p><b>为什么不用 {@code canOcclude()}</b>：它对**空气**同样返回 {@code true}
     * （原版 {@code Properties#air()} 只设 isAir，没有设 noOcclusion），拿它当唯一判据会
     * 从星核上方第一格空气就算“被遮住”，结果露天星核也恒判不规范——实测踩过这个坑。
     * 这里改用<b>遮光等级</b> {@code getLightBlock(level, pos) >= 15}：石头 / 泥土 / 木头
     * 这类整块不透光方块是 15，玻璃 0、水 1、树叶 1、台阶 0，正好等于“完整不透光”的语义。</p>
     *
     * @param level 星核所在的服务端维度
     * @param core  星核坐标
     * @return 露天返回 {@code true}
     */
    public static boolean isOutdoors(ServerLevel level, BlockPos core) {
        // 复用同一个可变坐标，避免在“一路查到世界顶部”的循环里反复分配
        BlockPos.MutableBlockPos cursor = core.mutable();
        int top = level.getMaxBuildHeight();
        for (int y = core.getY() + 1; y < top; y++) {
            cursor.setY(y);
            BlockState state = level.getBlockState(cursor);
            // 空气先跳过：即便某个模组给空气配了奇怪的遮光值，天空仍是通的
            if (state.isAir()) {
                continue;
            }
            if (state.getLightBlock(level, cursor) >= FULLY_BLOCKING_LIGHT) {
                return false;
            }
        }
        return true;
    }

    /**
     * 判断星核正上方三格是否完全空置（站人空间没被占）。
     *
     * @param level 星核所在的服务端维度
     * @param core  星核坐标
     * @return 三格全是空气时返回 {@code true}
     */
    public static boolean hasHeadroom(ServerLevel level, BlockPos core) {
        for (int i = 1; i <= REQUIRED_HEADROOM; i++) {
            if (!level.getBlockState(core.above(i)).isAir()) {
                return false;
            }
        }
        return true;
    }

    /**
     * 生成“为什么不规范”的可读说明（**只给日志排查用，不参与判定**）。
     *
     * <p>只有在 {@link #isProper} 已经判为不规范、需要把原因写进日志时才调用；
     * 它会把命中的具体格子、方块 ID、遮光等级一起打出来，免得双方对着坐标猜。</p>
     *
     * @param level 星核所在的服务端维度
     * @param core  星核坐标
     * @return 形如「星核上方第 3 格是 minecraft:oak_leaves（遮光 1）@-233,66,54」
     */
    public static String describeFailure(ServerLevel level, @Nullable BlockPos core) {
        if (core == null) {
            return "没有这一头的星核（不参与判定）";
        }
        // 先查头顶三格：这是最常被忽略的一条（半砖、雪层、藤蔓、树叶都算“非空气”）
        for (int i = 1; i <= REQUIRED_HEADROOM; i++) {
            BlockPos pos = core.above(i);
            BlockState state = level.getBlockState(pos);
            if (!state.isAir()) {
                return "星核上方第 " + i + " 格是 " + describeBlock(level, pos, state);
            }
        }
        // 再查到世界顶部为止的第一处“完整挡光方块”
        BlockPos.MutableBlockPos cursor = core.mutable();
        int top = level.getMaxBuildHeight();
        for (int y = core.getY() + 1; y < top; y++) {
            cursor.setY(y);
            BlockState state = level.getBlockState(cursor);
            if (state.isAir()) {
                continue;
            }
            if (state.getLightBlock(level, cursor) >= FULLY_BLOCKING_LIGHT) {
                return "星核上方第 " + (y - core.getY()) + " 格被完整方块挡住："
                        + describeBlock(level, cursor, state);
            }
        }
        // 走到这里说明判定与诊断不一致（理论上不会发生），把坐标吐出来便于复现
        return "判定不一致：未找到具体阻挡（星核 " + core.toShortString() + "）";
    }

    /**
     * 拼一条“方块是什么”的说明：注册 ID + 遮光等级 + 坐标。
     *
     * @param level 星核所在的服务端维度
     * @param pos   方块坐标
     * @param state 方块状态
     * @return 形如 {@code minecraft:oak_leaves（遮光 1）@-233,66,54}
     */
    private static String describeBlock(ServerLevel level, BlockPos pos, BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock())
                + "（遮光 " + state.getLightBlock(level, pos) + "）@"
                + pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }
}
