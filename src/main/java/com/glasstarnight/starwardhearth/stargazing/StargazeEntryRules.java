package com.glasstarnight.starwardhearth.stargazing;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * 观星入口的共享判定规则。
 *
 * <p><b>三种消费者，一套规则</b>：</p>
 * <ul>
 *     <li>客户端 {@code StargazingInputHandler}——判断这一记右键该不该进入观星；</li>
 *     <li>客户端 {@code ClientStargazingOrb}——判断哪些星核上方该画出星影球
 *         （**当前渲染已关闭，暂不对外开放**，见 {@code RENDERING_ENABLED}）；</li>
 *     <li>服务端 {@code StargazeEntryHandler}——校验客户端发来的进度请求是不是真的站在星核上抬头。</li>
 * </ul>
 *
 * <p><b>为什么判定要放在 common 侧</b>：服务端校验必须与客户端入口用同一份常量与公式，
 * 但又不能加载客户端类（专用服务器会直接炸）。因此本类只依赖方块状态与玩家姿态，
 * 不引用任何 {@code client/} 下的东西。</p>
 *
 * <p><b>星影球是纯视觉的</b>：它不占方块、不是实体，只由客户端在世界坐标画几层半透明球壳。
 * 「被阻挡不生成」的判据在 {@link #isOrbSite}，只管视觉。**入口不再依赖它**——
 * 星影球渲染已关闭（暂不对外开放），抬头右键进观星只看位置与姿态。</p>
 *
 * <p><b>两条判据</b>：</p>
 * <ul>
 *     <li>{@code canEnter}：站在已激活星核上（{@code StarCoreBlock.isStandingOn}）+
 *         <b>未蹲下</b> + {@code getXRot() <= Config.stargazingEntryPitch}；
 *         {@code coreUnderFoot} 从玩家脚下逐格向下扫 4 格找已激活星核；</li>
 *     <li>{@code isOrbSite}（只服务视觉）：星影球在 {@code corePos.above(3)}，
 *         第三格是空气且上方第 1、2 格遮光等级 &lt; 15。<b>不能用 {@code canOcclude()}</b>
 *         ——它对空气也返回 true；判据与 {@code TeleportRegularity} 共用
 *         {@code getLightBlock}，玻璃 / 水 / 树叶 / 台阶不算遮挡。</li>
 * </ul>
 *
 * <p><b>抬头阈值默认 -1 而不是 0</b>：{@code stargazing.entryPitchDeg}（度，{@code -90~0}），
 * 0 = 平视、越负越要抬头；-1 是为了避开平视时 0 附近的浮点抖动。多人游戏里客户端与服务端
 * 各读各自那份，不一致也只影响「首次观星」进度是否当场补上，不影响能否进入观星。</p>
 */
public final class StargazeEntryRules {

    /**
     * 星影球所在的格数：星核正上方第三格。
     *
     * <p>用「格数」而不是「方块」是因为星影球没有方块，{@code corePos.above(ORB_HEIGHT)}
     * 就是渲染与判定的唯一几何依据。</p>
     */
    public static final int ORB_HEIGHT = 3;

    /** 星核上方需要保持「不遮挡」的格数（第 1、2 格）。 */
    private static final int CLEAR_HEADROOM = ORB_HEIGHT - 1;

    /** 判定「完整遮挡」的光照阈值，与 {@code TeleportRegularity} 同一套：遮光等级 ≥ 15。 */
    private static final int OPAQUE_LIGHT_BLOCK = 15;

    /** 找脚下星核时向下最多扫几格（跳起一点也还能找到）。 */
    private static final int CORE_SCAN_DEPTH = 4;

    /** 工具类，禁止实例化。 */
    private StargazeEntryRules() {
    }

    /**
     * 取星影球所在的方块坐标（星核正上方第三格）。
     *
     * @param corePos 星核坐标
     * @return 星影球所在格
     */
    public static BlockPos orbPos(BlockPos corePos) {
        return corePos.above(ORB_HEIGHT);
    }

    /**
     * 找到玩家**脚下**那台已激活的星核。
     *
     * <p>客户端入口与服务端校验都从这里出发：玩家站在星核顶面上时，脚部所在格是星核上方
     * 那一格，逐格向下扫就能找到星核。扫 {@link #CORE_SCAN_DEPTH} 格是为了让「跳起来一点
     * 再右键」也能命中（观星本身允许轻微跳跃，见 {@code StarCoreBlock#isStandingOn}）。</p>
     *
     * <p>找到的坐标还要再过一遍 {@link #canEnter} 里的「站在星核上方」判定——向下扫可能扫到
     * 玩家脚下的远处星核，位置不对时这里返回的坐标会被后者否决。</p>
     *
     * @param player 玩家
     * @return 已激活星核的坐标；附近没有时返回 {@code null}
     */
    @Nullable
    public static BlockPos coreUnderFoot(Player player) {
        BlockPos origin = BlockPos.containing(player.getX(), player.getY() + 0.5D, player.getZ());
        Level level = player.level();
        for (int depth = 0; depth <= CORE_SCAN_DEPTH; depth++) {
            BlockPos candidate = origin.below(depth);
            if (isActivatedCore(level, candidate)) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * 这个坐标上是不是一台**已激活**的星核。
     *
     * @param level 所在世界
     * @param corePos 坐标
     * @return 是已激活星核返回 {@code true}
     */
    public static boolean isActivatedCore(Level level, BlockPos corePos) {
        BlockState state = level.getBlockState(corePos);
        return state.is(ModBlocks.STAR_CORE.get()) && state.getValue(StarCoreBlock.ACTIVATED);
    }

    /**
     * 这台星核上方现在**该不该有星影球**。
     *
     * <p>两条判据（全部与「站在星核上能看见天空」的直觉一致）：</p>
     * <ol>
     *     <li>星影球所在格必须是空气——被玩家塞了方块就不生成，球不许「嵌在墙里」；</li>
     *     <li>星核上方第 1、2 格不能有完整遮挡方块——头顶盖了屋顶就看不见球。</li>
     * </ol>
     *
     * <p><b>遮挡判据不能用 {@code canOcclude()}</b>：它对空气也返回 true，从第一格空气就会
     * 判成被遮住。这里沿用 {@code TeleportRegularity} 的 {@code getLightBlock}（遮光等级 ≥ 15），
     * 于是玻璃 0 / 水 1 / 树叶 1 / 台阶 0 都不算遮挡，和「规范的观星 / 传送」保持同一语义。</p>
     *
     * <p><b>星影球渲染已关闭（暂不对外开放）</b>，所以这里不再要求「星影球可见」——抬头右键
     * 进观星只看位置与姿态，即使头顶被方块挡住 / 第三格被占用也照常进入。</p>
     *
     * @param level 所在世界
     * @param corePos 星核坐标
     * @return 该生成星影球返回 {@code true}（仅视觉，入口不再消费）
     */
    public static boolean isOrbSite(Level level, BlockPos corePos) {
        // 第三格必须是空气：被方块占了就不生成（纯视觉规则，不涉及任何世界改动）
        if (!level.getBlockState(orbPos(corePos)).isAir()) {
            return false;
        }
        // 上方第 1、2 格不能有完整遮挡方块：头顶有屋顶 / 石头就看不到球
        for (int dy = 1; dy <= CLEAR_HEADROOM; dy++) {
            BlockPos pos = corePos.above(dy);
            if (level.getBlockState(pos).getLightBlock(level, pos) >= OPAQUE_LIGHT_BLOCK) {
                return false;
            }
        }
        return true;
    }

    /**
     * 玩家此刻能不能从这台星核进入观星。
     *
     * <p>与客户端入口、服务端校验共用：站在星核上方 + 抬头过阈值，且**不在蹲下**——蹲下保留给
     * 「改名 / 建造预览」那套既有语义，蹲着抬头右键不进观星。</p>
     *
     * <p>抬头阈值来自 {@link Config#stargazingEntryPitch}（默认 -1°，即视线略高于地平线；
     * 0 表示不低于地平线）。多人游戏里客户端与服务端各读各自那份配置，即使不一致也只影响
     * 「首次观星」进度是否当场补上，不影响能否进入观星。</p>
     *
     * <p><b>不再判星影球可见</b>：星影球渲染已关闭（暂不对外开放），入口只看位置与姿态，
     * 头顶有方块也照常可以进入观星。</p>
     *
     * @param player  玩家
     * @param level   所在世界
     * @param corePos 星核坐标
     * @return 可以进入返回 {@code true}
     */
    public static boolean canEnter(Player player, Level level, BlockPos corePos) {
        return isActivatedCore(level, corePos)
                && StarCoreBlock.isStandingOn(player, corePos)
                && !player.isShiftKeyDown()
                && player.getXRot() <= Config.stargazingEntryPitch;
    }
}
