package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.block.StarCoreBlock;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.client.StarCoreHoverContent.Row;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 星核悬停信息框（HUD 层，不是 GUI 界面）。
 *
 * <p>准星指向一台星核时，在**准星右侧、垂直居中**浮出一个原版 tooltip 风格的小方框：
 * 星核图标 + 名字、激活状态，以及风味信息。**站立时先给净结果（“合起来到底怎样”），
 * 蹲下时换成逐条明细（“挂了哪些风味、各自说了什么”）**——结论优先，明细按需。</p>
 *
 * <p><b>为什么站立给净结果</b>：玩家站到星核前，绝大多数时候只想知道“这台星核现在
 * 到底会怎样”，而不是逐条读八种风味；逐条反而更长、更像在查文档。蹲下是玩家已有的
 * 主动查询动作（改名 / 预览都用它），拿它当“展开明细”不新增按键。</p>
 *
 * <p><b>尺寸约束</b>：行列表交给 {@link StarCoreHoverRender} 按它的正文宽度上限换行；
 * 行数超过屏幕可用高度时从尾部截断，并在末尾画一行“…还有 N 行”。风味种类上限默认
 * 无上限（{@code flavor.maxKindsPerCore}），没有这两道闸，整合包写两句长文案就能把框
 * 撑出屏幕——底部恰好是净结果段。</p>
 *
 * <p><b>不再整体缩放</b>：旧版用 {@code pose().scale(0.75)} 让字小一号，位图字体与
 * 16×16 物品图标都会走亚像素采样、发虚。版式改用原版字号 + 更紧凑的文案。</p>
 *
 * <p><b>数据从哪来</b>：直接读客户端方块实体——名字 / 激活 / 风味 / 净结果都随**原版方块实体
 * 同步通道**下发（{@code getUpdateTag} / {@code getUpdatePacket}），不再有自定义状态包与
 * 坐标缓存。这一点很关键：客户端见到的方块实体就是它所在维度的那一台，不存在“缓存串台”
 * 或“清除包漏发”的问题。风味效果名与效果文本来自 {@link ClientFlavorDefinitions}
 * （数据包文本客户端读不到，必须由服务端搬运）。</p>
 *
 * <p><b>行列表按版本缓存</b>：HUD 每帧都画，但风味 / 名字只在方块实体同步包到达时才会变。
 * 命中「方块实体实例 + 显示版本 + 风味定义版本 + 激活状态 + 语言 + 蹲下态 + 停用态」就直接
 * 复用上一次的 {@link Row} 列表，不再每帧重新拼词条、解析翻译键。风味定义版本单独计一个，
 * 因为 `/reload` 只重发风味定义、方块实体数据不变。</p>
 *
 * <p><b>距离</b>：直接复用游戏每帧已经算好的 {@code hitResult}（原版准星距离约 4.5 格），
 * 不额外做射线，零开销。</p>
 *
 * <p><b>职责边界</b>：行内容在 {@link StarCoreHoverContent} / {@link StarCoreHoverNet}，
 * 排版与定位在 {@link StarCoreHoverLayout}，绘制调度在 {@link StarCoreHoverRender}；
 * 本类只留触碰条件、缓存键与 {@code drawing} 状态。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StarCoreHoverHud {

    /** 最近一帧是否真的画了框（给材料 HUD 让位用，见 {@link #isDrawing()}）。 */
    private static boolean drawing;

    /** 上一次构建的行列表（缓存，见类注释）。 */
    @Nullable
    private static List<Row> cachedRows;

    /** 缓存对应的星核方块实体实例。 */
    @Nullable
    private static StarCoreBlockEntity cachedCore;

    /** 缓存对应的方块实体显示版本（每次同步包自增）。 */
    private static int cachedRevision;

    /** 缓存对应的风味定义版本（`/reload` 只重发定义、方块实体不变，必须单独计一个版本）。 */
    private static int cachedFlavorRevision;

    /** 缓存对应的方块状态激活值。 */
    private static boolean cachedActivated;

    /** 缓存对应的语言。 */
    @Nullable
    private static String cachedLanguage;

    /** 缓存对应的蹲下状态。 */
    private static boolean cachedSneaking;

    /** 缓存对应的“风味玩法是否停用”。 */
    private static boolean cachedDisabled;

    /** 工具类，禁止实例化。 */
    private StarCoreHoverHud() {
    }

    /**
     * HUD 绘制：准星指向星核时画信息框。
     *
     * @param event HUD 渲染事件（Post 阶段，画在原版 HUD 之上）
     */
    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        // 先落下「这一帧不画」：下面任何一条早返回都表示没画，材料 HUD 据此让位
        drawing = false;
        if (!Config.flavorHudEnabled) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || minecraft.screen != null) {
            return;
        }
        // F1 隐藏 HUD / 观星模式：都不该出现这个框（观星时准星指向天空，本来也命中不了方块，
        // 但星核在视野边缘时仍可能被射线擦到，明确排除更稳）
        if (minecraft.options.hideGui || StargazingClient.isActive()) {
            return;
        }
        // F3 调试屏幕打开时：左栏是 FPS / 坐标、右侧是区块 / 实体信息，框画上去只会互相遮挡。
        // 1.20.1 的 Minecraft 没有 getDebugOverlay() 这个 getter，直接读 Options 的开关字段。
        if (minecraft.options.renderDebug) {
            return;
        }
        if (!(minecraft.hitResult instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }
        BlockPos pos = hit.getBlockPos();
        if (!(minecraft.level.getBlockEntity(pos) instanceof StarCoreBlockEntity core)) {
            return;
        }
        BlockState state = minecraft.level.getBlockState(pos);
        if (!(state.getBlock() instanceof StarCoreBlock)) {
            return;
        }
        // 激活状态以方块状态为准：它随方块更新同步，不会像方块实体字段那样“慢一拍”
        boolean activated = state.getValue(StarCoreBlock.ACTIVATED);

        List<Row> rows = cachedRows(minecraft, core, activated);
        if (rows.isEmpty()) {
            return;
        }
        StarCoreHoverRender.draw(StarCoreHoverRender.ofGui(event.getGuiGraphics(), minecraft.font),
                rows, minecraft.getWindow().getGuiScaledWidth(),
                minecraft.getWindow().getGuiScaledHeight());
        drawing = true;
    }

    /**
     * 最近一帧是否真的画了悬停框。
     *
     * <p>给建造预览的材料 HUD 用：两者都爱待在屏幕右侧（悬停框在准星右侧垂直居中），
     * 同时出现会叠在一起。悬停框是玩家主动对准星核时才要的东西，优先让它画，
     * 材料 HUD 让一帧。</p>
     *
     * @return 上一帧画过悬停框时返回 {@code true}
     */
    public static boolean isDrawing() {
        return drawing;
    }

    /**
     * 取要显示的行列表（带缓存）。
     *
     * <p>缓存键是「方块实体实例 + 显示版本 + 风味定义版本 + 激活状态 + 语言 + 蹲下态 + 停用态」。
     * 方块实体每次收到同步包都会让 {@code displayRevision} 自增；`/reload` 只换风味定义、
     * 方块实体数据不变，所以定义版本要单独计。</p>
     *
     * @param minecraft 客户端实例
     * @param core      星核方块实体
     * @param activated 星核此刻是否在工作（方块状态兜底）
     * @return 行列表
     */
    private static List<Row> cachedRows(Minecraft minecraft, StarCoreBlockEntity core,
                                        boolean activated) {
        String language = minecraft.getLanguageManager().getSelected();
        boolean sneaking = minecraft.player != null && minecraft.player.isShiftKeyDown();
        boolean disabled = flavorsDisabled(minecraft);
        int flavorRevision = ClientFlavorDefinitions.revision();
        if (cachedRows != null && cachedCore == core
                && cachedRevision == core.displayRevision()
                && cachedFlavorRevision == flavorRevision
                && cachedActivated == activated
                && language.equals(cachedLanguage)
                && sneaking == cachedSneaking && disabled == cachedDisabled) {
            return cachedRows;
        }
        List<Row> rows = StarCoreHoverContent.buildRows(core, activated, language, sneaking, disabled);
        cachedRows = rows;
        cachedCore = core;
        cachedRevision = core.displayRevision();
        cachedFlavorRevision = flavorRevision;
        cachedActivated = activated;
        cachedLanguage = language;
        cachedSneaking = sneaking;
        cachedDisabled = disabled;
        return rows;
    }

    /**
     * 判断风味玩法是否已被停用。
     *
     * <p><b>单人游戏读本地配置</b>：单机时服务端与客户端同进程、共用同一份 COMMON 配置，
     * 玩家在配置界面改完开关立刻生效；而服务端只在登录 / 换维度 / {@code /reload} 时下发风味定义，
     * 改配置不会触发重发，只读快照会表现为“关了开关框里还显示效果”。</p>
     *
     * <p><b>联机服读服务端快照</b>：{@link ClientFlavorDefinitions#serverEnabled()} 是服务端
     * 随风味定义一起下发的权威值；那个场景下客户端自己的 toml 与服务器无关，不能拿来判断。</p>
     *
     * @param minecraft 客户端实例
     * @return 风味玩法已停用返回 {@code true}
     */
    private static boolean flavorsDisabled(Minecraft minecraft) {
        return minecraft.hasSingleplayerServer()
                ? !Config.flavorEnabled
                : !ClientFlavorDefinitions.serverEnabled();
    }
}
