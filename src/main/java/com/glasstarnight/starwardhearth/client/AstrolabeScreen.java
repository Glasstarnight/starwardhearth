package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.client.config.DimensionColors;
import com.glasstarnight.starwardhearth.network.AstrolabeCancelMessage;
import com.glasstarnight.starwardhearth.network.AstrolabeHistoryPageMessage;
import com.glasstarnight.starwardhearth.network.AstrolabeHistoryRequestMessage;
import com.glasstarnight.starwardhearth.network.AstrolabeProgressMessage;
import com.glasstarnight.starwardhearth.network.AstrolabeSearchRequestMessage;
import com.glasstarnight.starwardhearth.network.AstrolabeSearchResultMessage;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.glasstarnight.starwardhearth.network.OpenAstrolabeMessage;
import com.glasstarnight.starwardhearth.network.SetGuidingStarMessage;
import com.glasstarnight.starwardhearth.api.SearchDepth;
import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.star.DiscoveryEntry;
import com.glasstarnight.starwardhearth.teleport.LandingMode;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 占星仪搜索界面（客户端）。
 *
 * <p>原版极简风：不画自制面板贴图，只用半透明遮罩、原版输入框 / 按钮 / 文字。布局分四块：</p>
 * <ul>
 *     <li><b>顶栏</b>：标题“占星仪”与星引等级 / 搜索半径都靠左；右上角是「最近搜索」「最近查看」
 *         两个快捷按钮与关闭按钮——前两个点击后直接把右栏切到对应目标的历史坐标；</li>
 *     <li><b>左栏（占宽 70%）</b>：当前模式的可搜索目标——结构模式列结构集合、群系模式列群系，
 *         都按“原版在前、其它模组按命名空间分组”排序；左上角切换模式；每行显示翻译名 +
 *         右下角小字显示命名空间；列表用滚轮或按住鼠标拖动滚动，右缘画滚动条；</li>
 *     <li><b>右栏</b>：只在左栏选中某个目标时才列出**该目标**的历史搜寻结果（坐标 + 维度），
 *         同样用滚轮或按住鼠标拖动滚动；点坐标即可选中它用于“设为引路星”；</li>
 *     <li><b>底栏</b>：整栏展示搜索进度、预计剩余时间与最近一次搜索结果；右下角是
 *         “开始搜索 / 终止搜索”按钮，它左侧依次是“设为引路星”与“落点：触地 / 高空”按钮。</li>
 * </ul>
 *
 * <p><b>两个“最近”快捷按钮</b>：都是纯客户端记忆（静态字段，只本次游戏会话有效），
 * 点击后自动切到对应模式、清空过滤、选中目标并把右栏刷成它的历史坐标——用来在传送失败 /
 * 重开界面后“一键回到刚才那个目标”，不必再翻左栏目录。</p>
 *
 * <p><b>“设为引路星”的成功反馈</b>：按钮是否变暗不靠猜——收到的 {@code SyncGuidingStarMessage}
 * 会更新 {@link ClientGuidingStar}，下一帧刷新时若右栏选中的记录就是当前引路星，按钮即变暗并把
 * 文字换成“已设为引路星”；换选别的坐标自动恢复。失败时服务端不同步，按钮保持可点。
 * **落点也是引路星记录的一部分**：切了“触地 / 高空”就与记录不一致，按钮重新变亮，
 * 点一下按新落点重设成功后才再暗。</p>
 *
 * <p><b>两种模式共用一套界面</b>：目录、过滤、选中、历史、进度、结果、设为引路星全部按
 * {@link SearchKind} 区分显示名与记录类型，不维护两套界面控件。</p>
 *
 * <p><b>点目标只选中、不搜索</b>：必须再点右下角“开始搜索”才发请求，避免误触。</p>
 *
 * <p><b>关闭界面不会取消搜索</b>：服务端任务继续跑，完成时写记录并回结果包；
 * 重新打开占星仪会从打开包里带回最新任务摘要。因此本界面返回 {@code false} 的
 * {@link #isPauseScreen()}，单人游戏里也不会因为暂停把搜索冻住。</p>
 */
public class AstrolabeScreen extends Screen {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** 列表行高（像素）。 */
    private static final int ROW_HEIGHT = AstrolabeLayout.ROW_HEIGHT;

    /** 占星仪坐标。 */
    private final BlockPos astrolabePos;

    /** 借到的星引等级。 */
    private final int starLevel;

    /** 搜索半径（格）。 */
    private final int radiusBlocks;

    /** 当前维度可搜索的结构目录（集合 ID + 集合内结构 ID，后者用于翻译显示名）。 */
    private final List<OpenAstrolabeMessage.CatalogEntry> sets;

    /** 结构集合 ID → 集合内结构 ID（显示名按 {@code structure.*} 翻译键兜底用）。 */
    private final Map<ResourceLocation, List<ResourceLocation>> structureIdsBySet = new LinkedHashMap<>();

    /** 结构模式目录（已按来源排序，与服务器顺序无关，两端各自排）。 */
    private final List<ResourceLocation> structureIds;

    /** 群系模式目录（已按来源排序）。 */
    private final List<ResourceLocation> biomeIds;

    /** 已发现历史（客户端可增补：搜索完成时把新记录插到最前）。 */
    private final List<DiscoveryEntry> history;

    // ---- 控件（init 中创建） ----

    /** 左上角模式切换按钮。 */
    private Button modeButton;

    /** 群系采样高度档位按钮（只在群系模式显示）。 */
    private Button depthButton;

    /** 右下角开始 / 终止搜索按钮。 */
    private Button searchButton;

    /** 右下角“设为引路星”按钮（在搜索键左侧）。 */
    private Button guidingButton;

    /** 落点方式按钮（在“设为引路星”左侧）：切换触地 / 高空。 */
    private Button landingButton;

    /** 右上角“最近搜索”快捷按钮：直接跳到最近一次开始搜索的目标。 */
    private Button recentSearchButton;

    /** 右上角“最近查看”快捷按钮：直接跳到最近一次手动点开的目标。 */
    private Button recentViewButton;

    /** 右栏列表底部的“加载更早记录”按钮。 */
    private Button historyMoreButton;

    /**
     * 底部左侧的算法选择按钮（只列出服务端允许的算法）。
     *
     * <p>窗口过窄、布局给不出按钮宽度时不创建（保持 {@code null}），算法选择退回服务端默认。</p>
     */
    @Nullable
    private Button algorithmButton;

    /** 服务端允许的结构搜索算法候选（第一项为默认）。 */
    private final List<OpenAstrolabeMessage.AlgorithmEntry> structureAlgorithms;

    /** 服务端允许的群系搜索算法候选（第一项为默认）。 */
    private final List<OpenAstrolabeMessage.AlgorithmEntry> biomeAlgorithms;

    /** 结构模式下当前选中的算法下标。 */
    private int structureAlgorithmIndex;

    /** 群系模式下当前选中的算法下标。 */
    private int biomeAlgorithmIndex;

    /** 左栏过滤输入框。 */
    private EditBox filter;

    // ---- 界面状态 ----

    /** 模式 / 选择 / 过滤 / 滚动状态（纯数据，见 {@link AstrolabeUiState}）。 */
    private final AstrolabeUiState ui = new AstrolabeUiState();

    /**
     * 列表按住拖动滚动（左栏 / 右栏共用）：按下后移过阈值才算拖动，
     * 松开时没拖动过才把按下时记下的行当作一次点击。
     */
    private final DragScroll dragScroll = new DragScroll();

    /** 本次按下落在哪一栏；{@link AstrolabeInput.ScrollRegion#NONE} 表示不是列表手势。 */
    private AstrolabeInput.ScrollRegion dragRegion = AstrolabeInput.ScrollRegion.NONE;

    /** 按下时命中的列表行：松开且没拖动过才执行选中，拖动过就作废。 */
    @Nullable
    private AstrolabeInput.ClickAction pendingClick;

    /** 正在拖动的滚动条所在栏；{@link AstrolabeInput.ScrollRegion#NONE} 表示没在拖滚动条。 */
    private AstrolabeInput.ScrollRegion scrollbarDrag = AstrolabeInput.ScrollRegion.NONE;

    /** 抓取时鼠标到滑块顶部的偏移（像素）：拖动期间不变，滑块才会跟手。 */
    private double scrollbarGrab;

    /** 是否正有一个“加载更早记录”的请求在途（在途期间按钮禁用）。 */
    private boolean historyLoading;

    /** 上次选择的落点方式（跨界面记住；退出世界不清空也无害）。 */
    @Nullable
    private static LandingMode lastLandingMode;

    /** 上次选择的档位（跨界面记住；退出世界不清空也无害）。 */
    @Nullable
    private static SearchDepth lastDepth;

    /** 搜索任务 / 进度 / 最近结果状态（纯数据，见 {@link AstrolabeTaskState}）。 */
    private final AstrolabeTaskState taskState = new AstrolabeTaskState();

    /**
     * 最近一次搜索结果（静态缓存，跨界面保留）。
     *
     * <p>底栏要显示“最近一次结果，直到被下次结果顶替”，但界面可能在中途被关掉 / 被背包
     * 或暂停菜单盖住，结果包到达时 {@link #updateResult} 找不到占星仪界面。缓存一份，
     * 重新打开界面时恢复，底栏才不会退回“还没搜过”。退出世界时由
     * {@link #clearLastResult()} 清空。</p>
     */
    @Nullable
    private static AstrolabeSearchResultMessage lastResult;

    /**
     * 最近一次“开始搜索”的目标（跨界面保留，仅本次游戏会话有效）。
     *
     * <p>记在静态字段里而不是服务端：这是纯客户端的使用习惯，换界面、关界面、传送失败后重开
     * 都要还在。退出游戏后丢失是刻意的——不做磁盘持久化，免得跨存档 / 跨服残留一个当前维度
     * 根本不存在的目标。</p>
     */
    @Nullable
    private static RecentTarget recentSearched;

    /** 最近一次**手动**在左栏点开查看的目标（不包括两个快捷按钮自己的跳转）。 */
    @Nullable
    private static RecentTarget recentViewed;

    // ---- 布局（init 中计算，render / mouseClicked 共用） ----

    private int leftX;

    private int leftWidth;

    private int rightX;

    private int rightWidth;

    private int contentTop;

    private int contentBottom;

    private int bottomTop;

    private int catalogTop;

    /** 左栏目录与右栏历史共用的行数（两栏第一行对齐）。 */
    private int listRows;

    /**
     * 构造界面。
     *
     * @param message 打开界面的数据
     */
    private AstrolabeScreen(OpenAstrolabeMessage message) {
        super(Component.translatable("screen.starwardhearth.astrolabe.title"));
        this.astrolabePos = message.astrolabePos();
        this.starLevel = message.starLevel();
        this.radiusBlocks = message.radiusBlocks();
        // 目录按“来源”排序：原版在前，其它模组按命名空间分组（数据包结构同样按命名空间落位）
        this.sets = AstrolabeCatalog.sortBySource(message.sets());
        for (OpenAstrolabeMessage.CatalogEntry entry : this.sets) {
            this.structureIdsBySet.put(entry.id(), entry.structureIds());
        }
        List<ResourceLocation> structures = new ArrayList<>();
        for (OpenAstrolabeMessage.CatalogEntry entry : this.sets) {
            structures.add(entry.id());
        }
        this.structureIds = List.copyOf(structures);
        this.biomeIds = AstrolabeCatalog.sortIdsBySource(message.biomes());
        this.ui.setFilteredCatalog(new ArrayList<>(currentCatalog()));
        this.history = new ArrayList<>(message.history());
        this.structureAlgorithms = message.structureAlgorithms();
        this.biomeAlgorithms = message.biomeAlgorithms();
        // 记住上次选的采样高度档位：同一次会话里反复开关界面不必重选
        this.ui.setSearchDepth(SearchDepth.orDefault(lastDepth));
        // 落点方式同样跨界面记住：大多数玩家会连续生成几颗引路星，不该每次重选
        this.ui.setLandingMode(LandingMode.orDefault(lastLandingMode));

        // 恢复“最近一次搜索结果”：界面被关掉再打开时，底栏仍显示上次结果
        this.taskState.restoreResult(lastResult);

        OpenAstrolabeMessage.TaskSummary task = message.task();
        if (task != null) {
            // 同坐标也可能在另一维度（例如主世界与下界同一 x/z）；必须同时比对维度，
            // 否则会把别处占星仪的任务误认为本台
            Minecraft client = Minecraft.getInstance();
            ResourceLocation currentDimension = client.level == null
                    ? null : client.level.dimension().location();
            boolean elsewhere = !task.astrolabePos().equals(this.astrolabePos)
                    || currentDimension == null || !task.dimension().equals(currentDimension);
            this.taskState.restoreTask(task.kind(), task.targetId(), task.percent(), task.etaSeconds(),
                    elsewhere);
        }
    }

    /**
     * 打开界面（仅客户端，必须在客户端主线程执行）。
     *
     * @param message 打开界面的数据
     */
    public static void open(OpenAstrolabeMessage message) {
        Minecraft.getInstance().setScreen(new AstrolabeScreen(message));
    }

    /**
     * 收到进度包：更新底栏进度（界面没开时忽略）。
     *
     * @param message 进度消息
     */
    public static void updateProgress(AstrolabeProgressMessage message) {
        if (Minecraft.getInstance().screen instanceof AstrolabeScreen screen) {
            screen.acceptProgress(message);
        }
    }

    /**
     * 收到结果包：更新底栏最近结果、恢复“开始搜索”按钮（界面没开时忽略，记录已由服务端保存）。
     *
     * @param message 结果消息
     */
    public static void updateResult(AstrolabeSearchResultMessage message) {
        // 先缓存：无论此刻是不是占星仪界面（背包 / 暂停菜单盖住、或界面已关），
        // 重新打开时都要能显示这次结果，直到被下一次结果顶替
        lastResult = message;
        LOGGER.debug("[StarwardHearth] 收到搜索结果：status={}，kind={}，target={}，pos={}",
                message.status(), message.kind(), message.targetId(), message.pos());
        if (Minecraft.getInstance().screen instanceof AstrolabeScreen screen) {
            screen.acceptResult(message);
        }
    }

    /**
     * 收到历史分页包：把本页合并到当前界面（界面没开时忽略）。
     *
     * @param message 历史分页包
     */
    public static void updateHistoryPage(AstrolabeHistoryPageMessage message) {
        if (Minecraft.getInstance().screen instanceof AstrolabeScreen screen) {
            screen.acceptHistoryPage(message);
        }
    }

    /**
     * 清空“最近一次结果”缓存（退出世界时调用，避免把上个世界的结果带到新世界）。
     */
    public static void clearLastResult() {
        lastResult = null;
    }

    /**
     * 处理进度消息。
     *
     * @param message 进度消息
     */
    private void acceptProgress(AstrolabeProgressMessage message) {
        this.taskState.acceptProgress(message.kind(), message.targetId(), message.percent(),
                message.etaSeconds());
    }

    /**
     * 处理结果消息。
     *
     * @param message 结果消息
     */
    private void acceptResult(AstrolabeSearchResultMessage message) {
        if (this.taskState.acceptResult(message.status(), message.kind(), message.targetId(),
                message.pos(), message.distanceBlocks())) {
            this.addHistoryEntry(message);
        }
    }

    /**
     * 合并服务端发来的一页更早历史。
     *
     * <p>按去重键追加，首屏已包含的记录不会重复；响应与当前选择的目标不一致时仍合并
     * （用户可能刚切走，这些记录以后还会用到），但不更新当前目标的“已经到底”状态。</p>
     *
     * @param message 历史分页包
     */
    private void acceptHistoryPage(AstrolabeHistoryPageMessage message) {
        this.historyLoading = false;
        AstrolabeCatalog.appendHistory(this.history, message.entries());
        if (message.kind() == this.ui.mode() && message.targetId().equals(this.ui.selectedTarget())) {
            this.ui.setHistoryExhausted(!message.hasMore());
            this.ui.setHistoryScroll(AstrolabeLayout.clampScroll(this.ui.historyScroll(),
                    this.currentCoordEntries().size(), this.listRows));
        }
    }

    /**
     * 搜索完成时把新记录插到本地历史最前（服务端已落盘，这里只让界面立刻看到）。
     *
     * @param message 结果消息
     */
    private void addHistoryEntry(AstrolabeSearchResultMessage message) {
        if (this.minecraft == null || this.minecraft.player == null
                || this.minecraft.level == null || message.pos() == null) {
            return;
        }
        ResourceLocation hit = message.structureId() == null ? message.targetId() : message.structureId();
        // 搜索任务可能在玩家换维度后完成：优先用服务端带回的任务维度，缺省才退回当前维度
        ResourceLocation dimension = message.dimension() == null
                ? this.minecraft.level.dimension().location() : message.dimension();
        DiscoveryEntry entry = new DiscoveryEntry(
                this.minecraft.player.getUUID(),
                this.minecraft.player.getGameProfile().getName(),
                dimension, message.targetId(), hit, message.pos(),
                this.minecraft.level.getGameTime(), message.kind());
        AstrolabeCatalog.upsertHistory(this.history, entry);
        if (message.kind() == this.ui.mode()
                && message.targetId().equals(this.ui.selectedTarget())) {
            // 刚搜到的正是右栏正在看的这一类：滚回顶部，让新记录立刻可见
            this.ui.setHistoryScroll(0);
        } else {
            this.ui.setHistoryScroll(AstrolabeLayout.clampScroll(this.ui.historyScroll(),
                    this.currentCoordEntries().size(), this.listRows));
        }
    }

    /**
     * 构建界面：分栏布局 + 模式按钮 + 过滤框 + 底部按钮。
     */
    @Override
    protected void init() {
        // 窗口缩放 / 重建时丢掉未完成的手势，避免旧的按下状态挂在已换掉的布局上
        this.resetDrag();

        AstrolabeLayout.Geometry geometry = AstrolabeLayout.geometry(this.width, this.height);
        this.leftX = geometry.leftX();
        this.leftWidth = geometry.leftWidth();
        this.rightX = geometry.rightX();
        this.rightWidth = geometry.rightWidth();
        this.contentTop = geometry.contentTop();
        this.contentBottom = geometry.contentBottom();
        this.bottomTop = geometry.bottomTop();
        this.catalogTop = geometry.catalogTop();
        this.listRows = geometry.listRows();

        this.rebuildFilteredCatalog();

        // 控件矩形由 AstrolabeControls 纯计算（可自测）；这里只按矩形创建原版控件并绑定回调
        AstrolabeControls.Layout controls = AstrolabeControls.layout(this.width, geometry);
        this.modeButton = this.addButton(this.modeText(), button -> this.toggleMode(), controls.mode());
        this.depthButton = this.addButton(this.depthText(), button -> this.toggleDepth(), controls.depth());

        this.filter = new EditBox(this.font, controls.filter().x(), controls.filter().y(),
                controls.filter().width(), controls.filter().height(), this.filterHint());
        this.filter.setMaxLength(48);
        this.filter.setValue(this.ui.filterText());
        // 占位提示随模式变化：结构模式“过滤结构”、群系模式“过滤群系”
        this.filter.setHint(this.filterHint());
        this.filter.setResponder(this::onFilterChanged);
        this.addRenderableWidget(this.filter);

        // 右上角一排：关闭按钮最靠右，“最近查看”“最近搜索”依次排到它左边
        this.addButton(Component.translatable("screen.starwardhearth.astrolabe.close"),
                button -> this.onClose(), controls.close());
        // 右上角第二、三格：“最近查看”“最近搜索”（点击后右栏直接跳到对应目标的历史坐标）
        this.recentViewButton = this.addButton(
                Component.translatable("screen.starwardhearth.astrolabe.recent_view"),
                button -> this.jumpToRecent(recentViewed), controls.recentView());
        this.recentSearchButton = this.addButton(
                Component.translatable("screen.starwardhearth.astrolabe.recent_search"),
                button -> this.jumpToRecent(recentSearched), controls.recentSearch());
        this.historyMoreButton = this.addButton(
                Component.translatable("screen.starwardhearth.astrolabe.history_more"),
                button -> this.loadMoreHistory(), controls.historyMore());

        // 底部一排：搜索最靠右，引路星、落点依次排到它左边
        this.searchButton = this.addButton(
                Component.translatable("screen.starwardhearth.astrolabe.start"),
                button -> this.onSearchButton(), controls.search());
        this.guidingButton = this.addButton(
                Component.translatable("screen.starwardhearth.astrolabe.set_guiding"),
                button -> this.onSetGuidingStar(), controls.guiding());
        this.landingButton = this.addButton(this.landingText(),
                button -> this.toggleLandingMode(), controls.landing());
        if (controls.algorithm().width() > 0) {
            this.algorithmButton = this.addButton(this.algorithmText(),
                    button -> this.toggleAlgorithm(), controls.algorithm());
        }

        this.refreshWidgets();
    }

    /**
     * 按纯计算好的矩形创建一个原版按钮并加入可渲染控件（所有按钮共用，避免各处手抄坐标）。
     *
     * @param text    按钮文案
     * @param onPress 点击回调
     * @param rect    矩形（由 {@link AstrolabeControls#layout} 计算）
     * @return 创建的按钮
     */
    private Button addButton(Component text, Button.OnPress onPress, AstrolabeControls.Rect rect) {
        return this.addRenderableWidget(Button.builder(text, onPress)
                .bounds(rect.x(), rect.y(), rect.width(), rect.height())
                .build());
    }

    /**
     * 刷新按钮文本与启用状态（每帧调用，避免维护“状态变化 → 手动刷新控件”的索引）。
     */
    private void refreshWidgets() {
        // 两条引路星状态先读出来：按钮文案与启用/可点由同一份组合快照推导，避免两处判断走偏
        boolean alreadyGuiding = this.isCurrentGuiding();
        boolean landingPending = this.isLandingPending();
        AstrolabeInput.WidgetStates states = AstrolabeInput.widgetStates(this.ui.mode(),
                this.taskState.searching(), this.ui.selectedTarget() != null,
                this.ui.selectedDiscovery() != null, alreadyGuiding, landingPending,
                recentViewed != null, recentSearched != null);
        this.modeButton.setMessage(this.modeText());
        this.depthButton.setMessage(this.depthText());
        // 结构模式没有“采样高度”的概念：按钮整块隐藏（过滤框宽度固定，不重建控件）
        this.depthButton.visible = states.depthVisible();
        this.depthButton.active = states.depthVisible();
        this.searchButton.setMessage(Component.translatable(
                AstrolabeControls.searchKey(this.taskState.searching())));
        // 两种模式都是“选中目标即可搜”，不再区分
        this.searchButton.active = states.searchActive();
        // “设为引路星”必须有右栏选中的坐标；落点按钮始终可点（只影响下一次生成）
        // 切了落点就等于“这颗引路星还没用上新落点”：按钮重新变亮，玩家点一下即可重设，
        // 不必记得原先选的落点。成功同步后引路星记录的落点跟上，按钮才会再次变暗
        this.guidingButton.setMessage(Component.translatable(AstrolabeControls.guidingKey(states.guidingAlready())));
        this.guidingButton.active = states.guidingActive();
        this.landingButton.setMessage(this.landingText());
        // 两个“最近”快捷按钮：本会话记下过目标才可点
        this.recentSearchButton.active = states.recentSearchActive();
        this.recentViewButton.active = states.recentViewActive();
        // 右栏底部“加载更早记录”：有选中目标且当前目标还没到底时显示，请求在途时禁用
        this.historyMoreButton.visible = this.ui.selectedTarget() != null && !this.ui.historyExhausted();
        this.historyMoreButton.active = this.historyMoreButton.visible && !this.historyLoading;
        // 算法按钮：只列出服务端下发的候选；没有按钮（窗口太窄）或只有一个候选时不可点
        if (this.algorithmButton != null) {
            this.algorithmButton.setMessage(this.algorithmText());
            this.algorithmButton.active = this.currentAlgorithms().size() > 1;
        }
    }

    /**
     * 落点方式按钮文本（“落点：触地 / 高空”）。
     *
     * @return 按钮文本
     */
    private Component landingText() {
        return this.ui.landingMode().displayName();
    }

    /**
     * 模式按钮文本。
     *
     * @return 形如“模式：结构模式”的文本
     */
    private Component modeText() {
        Component modeName = Component.translatable(AstrolabeControls.modeNameKey(this.ui.mode()));
        return Component.translatable("screen.starwardhearth.astrolabe.mode", modeName);
    }

    /**
     * 过滤框的提示文本（随模式变化）。
     *
     * @return 提示组件
     */
    private Component filterHint() {
        return Component.translatable(AstrolabeControls.filterHintKey(this.ui.mode()));
    }

    /**
     * 档位按钮文本。
     *
     * @return 形如“高度：地表”的文本
     */
    private Component depthText() {
        return Component.translatable(AstrolabeControls.depthKey(this.ui.searchDepth()));
    }

    /**
     * 当前模式对应的算法候选（服务端打开包下发，第一项为服务端默认）。
     *
     * @return 算法候选列表
     */
    private List<OpenAstrolabeMessage.AlgorithmEntry> currentAlgorithms() {
        return this.ui.mode() == SearchKind.BIOME ? this.biomeAlgorithms : this.structureAlgorithms;
    }

    /**
     * 当前模式选中的算法下标（按列表长度夹取，避免服务端候选变化后越界）。
     *
     * @param algorithms 当前模式的候选列表
     * @return 合法下标；列表为空时返回 0
     */
    private int currentAlgorithmIndex(List<OpenAstrolabeMessage.AlgorithmEntry> algorithms) {
        if (algorithms.isEmpty()) {
            return 0;
        }
        int raw = this.ui.mode() == SearchKind.BIOME ? this.biomeAlgorithmIndex : this.structureAlgorithmIndex;
        return Math.max(0, Math.min(raw, algorithms.size() - 1));
    }

    /**
     * 当前选中的算法 ID；候选为空（理论上不会发生）时返回 {@code null}，由服务端默认处理。
     *
     * @return 算法 ID 或 {@code null}
     */
    @Nullable
    private ResourceLocation selectedAlgorithmId() {
        List<OpenAstrolabeMessage.AlgorithmEntry> algorithms = this.currentAlgorithms();
        if (algorithms.isEmpty()) {
            return null;
        }
        return algorithms.get(this.currentAlgorithmIndex(algorithms)).id();
    }

    /**
     * 算法按钮文案（“算法：当前算法名”）。
     *
     * @return 按钮文本
     */
    private Component algorithmText() {
        List<OpenAstrolabeMessage.AlgorithmEntry> algorithms = this.currentAlgorithms();
        if (algorithms.isEmpty()) {
            return Component.translatable("screen.starwardhearth.astrolabe.algorithm", "-");
        }
        Component name = algorithms.get(this.currentAlgorithmIndex(algorithms)).displayName();
        return Component.translatable("screen.starwardhearth.astrolabe.algorithm", name);
    }

    /**
     * 切换算法：在当前模式的服务端候选里循环，只影响下一次开始搜索。
     */
    private void toggleAlgorithm() {
        List<OpenAstrolabeMessage.AlgorithmEntry> algorithms = this.currentAlgorithms();
        if (algorithms.size() <= 1) {
            return;
        }
        if (this.ui.mode() == SearchKind.BIOME) {
            this.biomeAlgorithmIndex = (this.currentAlgorithmIndex(algorithms) + 1) % algorithms.size();
        } else {
            this.structureAlgorithmIndex = (this.currentAlgorithmIndex(algorithms) + 1) % algorithms.size();
        }
    }

    /**
     * 切换群系采样高度档位：地表（海平面 1 层，与原版 {@code /locate biome} 一致）/ 深层（4 层，能搜到地下群系）。
     *
     * <p>只影响“下一次开始搜索”：已经在跑的任务用启动时快照的层列表，中途改档位不会被改写。</p>
     */
    private void toggleDepth() {
        this.ui.toggleDepth();
        lastDepth = this.ui.searchDepth();
    }

    /**
     * 切换搜索模式：两种模式目录都已在打开包中下发，切换是纯客户端行为。
     */
    private void toggleMode() {
        // 换模式后旧目标不再属于当前目录：状态里会清空选中与右栏坐标
        this.ui.toggleMode();
        this.rebuildFilteredCatalog();
        this.filter.setHint(this.filterHint());
    }

    /**
     * 过滤文本变化：本地按显示名 / 命名空间做大小写不敏感的包含匹配，不向服务端发包。
     *
     * @param text 新文本
     */
    private void onFilterChanged(String text) {
        this.ui.applyFilterText(text);
        this.rebuildFilteredCatalog();
    }

    /** 按当前过滤文本重建目录（只看当前模式的那一份列表）。 */
    private void rebuildFilteredCatalog() {
        this.ui.rebuildCatalog(this.currentCatalog(),
                id -> this.displayName(this.ui.mode(), id).getString(), this.listRows);
    }

    /**
     * 当前模式的完整目录。
     *
     * @return 目标 ID 列表
     */
    private List<ResourceLocation> currentCatalog() {
        return this.ui.mode() == SearchKind.STRUCTURE ? this.structureIds : this.biomeIds;
    }

    /**
     * 当前字段值组成的布局几何（绘制调度与自测共用同一份计算口径）。
     *
     * @return 主布局几何
     */
    private AstrolabeLayout.Geometry geometry() {
        return new AstrolabeLayout.Geometry(this.leftX, this.leftWidth, this.rightX, this.rightWidth,
                this.contentTop, this.contentBottom, this.bottomTop, this.catalogTop, this.listRows);
    }

    /**
     * 绘制界面。
     *
     * @param graphics    绘制入口
     * @param mouseX      鼠标 X
     * @param mouseY      鼠标 Y
     * @param partialTick 帧插值
     */
    @Override
    public void render(@Nonnull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        this.refreshWidgets();

        AstrolabeRender.Surface surface = AstrolabeRender.ofGui(graphics, this.font);
        this.renderHeader(surface);
        // 左右栏之间的细分隔线
        AstrolabeRender.drawSeparator(surface, this.geometry());

        this.renderCatalog(surface, mouseX, mouseY);
        this.renderHistory(surface, mouseX, mouseY);
        this.renderBottomBar(surface);

        // 按钮 / 输入框最后画，保证盖在列表之上
        super.render(graphics, mouseX, mouseY, partialTick);
        // 悬停说明最后画：保证盖在按钮与列表之上
        this.renderDepthTooltip(surface, mouseX, mouseY);
        this.renderLandingTooltip(surface, mouseX, mouseY);
        this.renderRecentTooltip(surface, mouseX, mouseY);
        this.renderGuidingTooltip(surface, mouseX, mouseY);
    }

    /**
     * 画“设为引路星”按钮的悬停说明。
     *
     * <p>变暗后按钮看起来像禁用，实际仍可点（按当前落点方式重设同一坐标）；不写清楚玩家
     * 会以为卡住了。还没选中坐标时也说明要先去右栏选一条。</p>
     *
     * @param surface  绘制接口
     * @param mouseX   鼠标 X
     * @param mouseY   鼠标 Y
     */
    private void renderGuidingTooltip(AstrolabeRender.Surface surface, int mouseX, int mouseY) {
        if (!this.guidingButton.isMouseOver(mouseX, mouseY)) {
            return;
        }
        Component hint;
        if (this.isLandingPending()) {
            hint = Component.translatable(
                    "screen.starwardhearth.astrolabe.guiding_landing_changed",
                    this.ui.landingMode().shortName());
        } else if (this.isCurrentGuiding()) {
            hint = Component.translatable(
                    "screen.starwardhearth.astrolabe.guiding_already.tooltip");
        } else if (this.ui.selectedDiscovery() == null) {
            hint = Component.translatable("screen.starwardhearth.astrolabe.guiding_pick");
        } else {
            return;
        }
        AstrolabeRender.drawTooltip(surface, hint, mouseX, mouseY);
    }

    /**
     * 画两个“最近”快捷按钮的悬停说明。
     *
     * <p>按钮上只有四个字，玩家看不出“最近”指哪一个目标；说明里把目标显示名写清楚。
     * 还没有记录时也明说“还没有搜索过 / 查看过”，避免点了没反应像坏掉。</p>
     *
     * @param surface  绘制接口
     * @param mouseX   鼠标 X
     * @param mouseY   鼠标 Y
     */
    private void renderRecentTooltip(AstrolabeRender.Surface surface, int mouseX, int mouseY) {
        if (this.recentSearchButton.isMouseOver(mouseX, mouseY)) {
            this.drawRecentTooltip(surface, mouseX, mouseY, recentSearched,
                    "screen.starwardhearth.astrolabe.recent_search.tooltip",
                    "screen.starwardhearth.astrolabe.recent_search.none");
            return;
        }
        if (this.recentViewButton.isMouseOver(mouseX, mouseY)) {
            this.drawRecentTooltip(surface, mouseX, mouseY, recentViewed,
                    "screen.starwardhearth.astrolabe.recent_view.tooltip",
                    "screen.starwardhearth.astrolabe.recent_view.none");
        }
    }

    /**
     * 画一条“最近”按钮的悬停说明。
     *
     * @param surface    绘制接口
     * @param mouseX     鼠标 X
     * @param mouseY     鼠标 Y
     * @param target     最近目标，可为 {@code null}
     * @param tooltipKey 有目标时的翻译键（参数为显示名）
     * @param noneKey    没有目标时的翻译键
     */
    private void drawRecentTooltip(AstrolabeRender.Surface surface, int mouseX, int mouseY,
                                   @Nullable RecentTarget target, String tooltipKey, String noneKey) {
        Component text = target == null
                ? Component.translatable(noneKey)
                : Component.translatable(tooltipKey, this.displayName(target.kind(), target.targetId()));
        AstrolabeRender.drawTooltip(surface, text, mouseX, mouseY);
    }

    /**
     * 画落点方式按钮的悬停说明：两种落法差别很大，光看“触地 / 高空”猜不出会发生什么。
     *
     * @param surface  绘制接口
     * @param mouseX   鼠标 X
     * @param mouseY   鼠标 Y
     */
    private void renderLandingTooltip(AstrolabeRender.Surface surface, int mouseX, int mouseY) {
        if (!this.landingButton.visible || !this.landingButton.isMouseOver(mouseX, mouseY)) {
            return;
        }
        AstrolabeRender.drawTooltip(surface, this.ui.landingMode().tooltip(), mouseX, mouseY);
    }

    /**
     * 画高度档位按钮的悬停说明（只在群系模式、鼠标停在按钮上时）。
     *
     * <p>“当前 / 全高”这两个词玩家未必看得懂，而这一档直接决定耗时——说明必须写清楚
     * “能看见哪一层世界”和“大概要花多久”。折行自己做：1.20.1 的
     * {@code renderTooltip(Font, Component, int, int)} 既不认 {@code \n} 也不按宽度换行。</p>
     *
     * @param surface  绘制接口
     * @param mouseX   鼠标 X
     * @param mouseY   鼠标 Y
     */
    private void renderDepthTooltip(AstrolabeRender.Surface surface, int mouseX, int mouseY) {
        if (!this.depthButton.visible || !this.depthButton.isMouseOver(mouseX, mouseY)) {
            return;
        }
        Component hint = Component.translatable(this.ui.searchDepth() == SearchDepth.FULL
                ? "screen.starwardhearth.astrolabe.depth.full.tooltip"
                : "screen.starwardhearth.astrolabe.depth.current.tooltip");
        AstrolabeRender.drawTooltip(surface, hint, mouseX, mouseY);
    }

    /**
     * 顶部：标题 + 星引等级 / 搜索半径。
     *
     * <p>两者都靠左：右上角整行留给了“最近搜索 / 最近查看 / 关闭”三个按钮，
     * 标题居中会和小窗口里的按钮撞上。</p>
     *
     * @param surface  绘制接口
     */
    private void renderHeader(AstrolabeRender.Surface surface) {
        String level = Component.translatable("screen.starwardhearth.astrolabe.level",
                this.starLevel, this.radiusBlocks).getString();
        AstrolabeRender.drawHeader(surface, this.geometry(), this.title.getString(), level);
    }

    /**
     * 绘制左栏：当前模式的可搜索目标（名字 + 命名空间小字），点击只选中、不搜索。
     *
     * @param surface  绘制接口
     * @param mouseX   鼠标 X
     * @param mouseY   鼠标 Y
     */
    private void renderCatalog(AstrolabeRender.Surface surface, int mouseX, int mouseY) {
        String emptyText = Component.translatable(this.ui.mode() == SearchKind.STRUCTURE
                ? "screen.starwardhearth.astrolabe.empty_catalog"
                : "screen.starwardhearth.astrolabe.empty_catalog_biome").getString();
        List<ResourceLocation> catalog = this.ui.filteredCatalog();
        if (catalog.isEmpty()) {
            AstrolabeRender.drawCatalog(surface, this.geometry(), List.of(), -1,
                    this.ui.catalogScroll(), mouseX, mouseY, emptyText);
            return;
        }

        this.ui.setCatalogScroll(AstrolabeLayout.clampScroll(this.ui.catalogScroll(),
                catalog.size(), this.listRows));
        List<AstrolabeRender.CatalogRow> rows = new ArrayList<>(catalog.size());
        for (ResourceLocation id : catalog) {
            rows.add(new AstrolabeRender.CatalogRow(
                    this.displayName(this.ui.mode(), id).getString(), id.getNamespace()));
        }
        int selectedIndex = catalog.indexOf(this.ui.selectedTarget());
        AstrolabeRender.drawCatalog(surface, this.geometry(), rows, selectedIndex,
                this.ui.catalogScroll(), mouseX, mouseY, emptyText);
    }

    /**
     * 绘制右栏：只在左栏选中某个目标时，列出**该目标**的历史搜寻结果（坐标 + 维度）。
     *
     * @param surface  绘制接口
     * @param mouseX   鼠标 X
     * @param mouseY   鼠标 Y
     */
    private void renderHistory(AstrolabeRender.Surface surface, int mouseX, int mouseY) {
        ResourceLocation selectedTarget = this.ui.selectedTarget();
        String title = (selectedTarget == null
                ? Component.translatable("screen.starwardhearth.astrolabe.history_coords_none")
                : Component.translatable("screen.starwardhearth.astrolabe.history_of",
                this.displayName(this.ui.mode(), selectedTarget))).getString();

        List<DiscoveryEntry> entries = this.currentCoordEntries();
        if (entries.isEmpty()) {
            String hint = (selectedTarget == null
                    ? Component.translatable("screen.starwardhearth.astrolabe.empty_coords_none")
                    : Component.translatable("screen.starwardhearth.astrolabe.empty_coords")).getString();
            AstrolabeRender.drawHistory(surface, this.geometry(), title, List.of(), -1,
                    this.ui.historyScroll(), mouseX, mouseY, hint);
            return;
        }
        this.ui.setHistoryScroll(AstrolabeLayout.clampScroll(this.ui.historyScroll(),
                entries.size(), this.listRows));
        List<AstrolabeRender.HistoryRow> rows = new ArrayList<>(entries.size());
        for (DiscoveryEntry entry : entries) {
            rows.add(new AstrolabeRender.HistoryRow(
                    "X " + entry.pos().getX() + ", Z " + entry.pos().getZ(),
                    DimensionColors.displayName(entry.dimension()).getString()));
        }
        int selectedIndex = entries.indexOf(this.ui.selectedDiscovery());
        AstrolabeRender.drawHistory(surface, this.geometry(), title, rows, selectedIndex,
                this.ui.historyScroll(), mouseX, mouseY, "");
    }

    /**
     * 绘制底栏：进度 + 预计时间 + 最近结果（右下角按钮由 Screen 统一渲染）。
     *
     * @param surface  绘制接口
     */
    private void renderBottomBar(AstrolabeRender.Surface surface) {
        Component status;
        if (this.taskState.searching()) {
            String targetName = this.displayName(this.taskState.taskKind(),
                    this.taskState.taskTarget()).getString();
            status = this.taskState.taskEta() > 0
                    ? Component.translatable("screen.starwardhearth.astrolabe.bottom_progress",
                    targetName, this.taskState.taskPercent(), this.taskState.taskEta())
                    : Component.translatable("screen.starwardhearth.astrolabe.bottom_progress_no_eta",
                    targetName, this.taskState.taskPercent());
            if (this.taskState.taskElsewhere()) {
                status = status.copy().append(Component.literal(" · "))
                        .append(Component.translatable("screen.starwardhearth.astrolabe.elsewhere"));
            }
        } else {
            status = Component.translatable("screen.starwardhearth.astrolabe.bottom_idle");
        }
        AstrolabeRender.drawBottomBar(surface, this.geometry(), this.width, status.getString(),
                this.taskState.searching(), this.taskState.progressPercent(),
                this.recentText().getString(), this.taskState.resultStatus());
    }

    /**
     * 最近一次搜索结果的文本。
     *
     * @return 结果文本（永不为 {@code null}）
     */
    private Component recentText() {
        int resultStatus = this.taskState.resultStatus();
        String key = AstrolabeControls.recentResultKey(resultStatus);
        if (resultStatus != AstrolabeSearchResultMessage.STATUS_FOUND) {
            return Component.translatable(key);
        }
        return Component.translatable(key,
                this.displayName(this.taskState.resultKind(),
                        this.taskState.resultTarget()).getString(),
                    this.taskState.resultPos() == null ? 0 : this.taskState.resultPos().getX(),
                    this.taskState.resultPos() == null ? 0 : this.taskState.resultPos().getZ(),
                    this.taskState.resultDistance());
    }

    /**
     * 鼠标点击：先交给原版控件，再处理两栏列表。
     *
     * <p>列表行按下时不立即选中：若接着拖动就用于滚动列表，松开且位移没超过阈值才真的选中；
     * 列表空白处按下也进入拖动候选，所以空白处也能按住滑动。</p>
     *
     * @param mouseX 鼠标 X
     * @param mouseY 鼠标 Y
     * @param button 按键
     * @return 是否已消费
     */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // 新一次按下开启新手势：先丢掉可能残留的上一次拖动状态
        this.resetDrag();
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            // 滚动条优先于列表行：拖滑块 / 点轨道空白不该顺带选中行
            Scrollbar.Track catalogBar = this.catalogScrollbar();
            if (catalogBar != null && catalogBar.hits(mouseX, mouseY)) {
                this.beginScrollbarDrag(AstrolabeInput.ScrollRegion.CATALOG, catalogBar, mouseY);
                return true;
            }
            Scrollbar.Track historyBar = this.historyScrollbar();
            if (historyBar != null && historyBar.hits(mouseX, mouseY)) {
                this.beginScrollbarDrag(AstrolabeInput.ScrollRegion.HISTORY, historyBar, mouseY);
                return true;
            }
        }
        // 点击分发由 AstrolabeInput 纯计算（顺序：变暗引路星重设 → 左栏目录行 → 右栏坐标行）；
        // 变暗的“已设为引路星”仍允许点击：同一坐标可以按「落点」按钮当前的选择重设
        // （服务端会顶替同一位置的旧引路星，落点方式随之更新）
        boolean leftButton = button == GLFW.GLFW_MOUSE_BUTTON_LEFT;
        AstrolabeInput.ClickAction action = AstrolabeInput.clickAction(
                leftButton,
                AstrolabeInput.resetsGuidingOnDisabledClick(this.guidingButton.active,
                        this.ui.selectedDiscovery() != null, mouseX, mouseY,
                        this.guidingButton.getX(), this.guidingButton.getY(),
                        this.guidingButton.getWidth(), this.guidingButton.getHeight()),
                mouseX, mouseY, this.geometry(),
                this.ui.catalogScroll(), this.ui.filteredCatalog().size(),
                this.ui.historyScroll(), this.currentCoordEntries().size());
        if (action.kind() == AstrolabeInput.ClickKind.RESET_GUIDING) {
            this.onSetGuidingStar();
            return true;
        }
        if (!leftButton) {
            return false;
        }
        AstrolabeInput.ScrollRegion region = AstrolabeInput.listRegion(mouseX, mouseY, this.geometry(),
                this.currentCoordEntries().size());
        if (action.kind() == AstrolabeInput.ClickKind.SELECT_TARGET) {
            region = AstrolabeInput.ScrollRegion.CATALOG;
        } else if (action.kind() == AstrolabeInput.ClickKind.SELECT_DISCOVERY) {
            region = AstrolabeInput.ScrollRegion.HISTORY;
        }
        if (region == AstrolabeInput.ScrollRegion.NONE) {
            return false;
        }
        this.dragRegion = region;
        this.dragScroll.begin(mouseY, region == AstrolabeInput.ScrollRegion.CATALOG
                ? this.ui.catalogScroll() : this.ui.historyScroll());
        this.pendingClick = action.kind() == AstrolabeInput.ClickKind.SELECT_TARGET
                || action.kind() == AstrolabeInput.ClickKind.SELECT_DISCOVERY ? action : null;
        return true;
    }

    /**
     * 拖动：列表手势按住后移过阈值就滚动；位移没超过阈值前保持“可能是点击”的状态。
     *
     * @param mouseX 鼠标 X
     * @param mouseY 鼠标 Y
     * @param button 按键
     * @param dragX  水平拖动量
     * @param dragY  垂直拖动量
     * @return 是否已消费
     */
    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (super.mouseDragged(mouseX, mouseY, button, dragX, dragY)) {
            return true;
        }
        if (this.scrollbarDrag != AstrolabeInput.ScrollRegion.NONE
                && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            this.applyScrollbarDrag(mouseY);
            return true;
        }
        if (this.dragRegion == AstrolabeInput.ScrollRegion.NONE || !this.dragScroll.pressed()) {
            return false;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && this.dragScroll.moved(mouseY)) {
            // 已经是在拖列表，按下时记下的那次选中作废
            this.pendingClick = null;
            this.applyDragScroll(mouseY);
        }
        return true;
    }

    /**
     * 松开：本次列表手势若没拖动过，就补执行按下时记下的选中。
     *
     * @param mouseX 鼠标 X
     * @param mouseY 鼠标 Y
     * @param button 按键
     * @return 是否已消费
     */
    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (this.scrollbarDrag != AstrolabeInput.ScrollRegion.NONE) {
            this.scrollbarDrag = AstrolabeInput.ScrollRegion.NONE;
            return true;
        }
        if (this.dragRegion != AstrolabeInput.ScrollRegion.NONE && this.dragScroll.pressed()) {
            boolean dragged = this.dragScroll.release();
            AstrolabeInput.ClickAction click = this.pendingClick;
            this.pendingClick = null;
            this.dragRegion = AstrolabeInput.ScrollRegion.NONE;
            if (!dragged && click != null) {
                this.applyListClick(click);
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    /**
     * 按当前拖动位置更新对应栏的滚动偏移（占星仪按行滚动，每移过一个行高滚一行）。
     *
     * @param mouseY 当前鼠标 Y
     */
    private void applyDragScroll(double mouseY) {
        switch (this.dragRegion) {
            case CATALOG -> this.ui.setCatalogScroll(this.dragScroll.rowScroll(mouseY,
                    this.ui.filteredCatalog().size(), this.listRows, ROW_HEIGHT));
            case HISTORY -> this.ui.setHistoryScroll(this.dragScroll.rowScroll(mouseY,
                    this.currentCoordEntries().size(), this.listRows, ROW_HEIGHT));
            default -> {
            }
        }
    }

    /**
     * 执行按下时记下的列表点击（只在松开且没拖动过时调用）。
     *
     * <p>按下到松开之间列表内容可能异步变化（例如右栏追加了更早记录），所以下标再校验一次，
     * 越界就当作这次点击已失效，不抛异常。</p>
     *
     * @param action 纯逻辑层给出的点击动作
     */
    private void applyListClick(AstrolabeInput.ClickAction action) {
        switch (action.kind()) {
            case SELECT_TARGET -> {
                List<ResourceLocation> catalog = this.ui.filteredCatalog();
                if (action.index() < 0 || action.index() >= catalog.size()) {
                    return;
                }
                // 左栏目标行：只选中、不搜索；换到另一个目标时清掉右栏的坐标选中
                ResourceLocation id = catalog.get(action.index());
                this.ui.selectTarget(id);
                // 只有手动点左栏才更新“最近查看”：两个快捷按钮自己的跳转不算，
                // 否则点一下“最近搜索”就会把“最近查看”也改成同一个目标，两个按钮失去区分度
                recentViewed = new RecentTarget(this.ui.mode(), id);
            }
            case SELECT_DISCOVERY -> {
                List<DiscoveryEntry> entries = this.currentCoordEntries();
                if (action.index() < 0 || action.index() >= entries.size()) {
                    return;
                }
                // 右栏坐标行：选中该坐标（“设为引路星”按钮随之启用）
                this.ui.selectDiscovery(entries.get(action.index()));
            }
            default -> {
            }
        }
    }

    /**
     * 复位列表拖动状态：重建界面时调用，丢掉未完成的手势。
     */
    private void resetDrag() {
        this.dragScroll.cancel();
        this.dragRegion = AstrolabeInput.ScrollRegion.NONE;
        this.pendingClick = null;
        this.scrollbarDrag = AstrolabeInput.ScrollRegion.NONE;
    }

    /**
     * 左栏目录滚动条几何（不可滚动时为 {@code null}，此时不绘制也不可拖）。
     *
     * <p>与 {@link AstrolabeRender#drawCatalog} 画的滚动条同一份几何，画在哪就能在哪抓。</p>
     *
     * @return 几何；内容不足一屏时为 {@code null}
     */
    @Nullable
    private Scrollbar.Track catalogScrollbar() {
        return Scrollbar.track(this.leftX + this.leftWidth - 3, 2, this.catalogTop,
                this.listRows * ROW_HEIGHT, this.listRows, this.ui.filteredCatalog().size(),
                this.ui.catalogScroll(), 12);
    }

    /**
     * 右栏历史滚动条几何（不可滚动时为 {@code null}）。
     *
     * @return 几何；内容不足一屏时为 {@code null}
     */
    @Nullable
    private Scrollbar.Track historyScrollbar() {
        return Scrollbar.track(this.rightX + this.rightWidth - 3, 2, this.catalogTop,
                this.listRows * ROW_HEIGHT, this.listRows, this.currentCoordEntries().size(),
                this.ui.historyScroll(), 12);
    }

    /**
     * 开始拖动滚动条：记下抓取偏移，并立刻按点击位置定位一次（点轨道空白也会跳过去）。
     *
     * @param region 滚动条所在栏
     * @param track  按下时的滚动条几何
     * @param mouseY 按下时的鼠标 Y
     */
    private void beginScrollbarDrag(AstrolabeInput.ScrollRegion region, Scrollbar.Track track,
                                    double mouseY) {
        this.scrollbarDrag = region;
        this.scrollbarGrab = Scrollbar.grabOffset(track, mouseY);
        // 按下即跳转：按在滑块外时滑块中心对齐指针，接着拖就从这个位置继续
        this.applyScrollbarDrag(mouseY);
    }

    /**
     * 按当前鼠标 Y 更新对应栏的滚动偏移：滑块顶部 = 鼠标 Y - 抓取偏移。
     *
     * @param mouseY 当前鼠标 Y
     */
    private void applyScrollbarDrag(double mouseY) {
        switch (this.scrollbarDrag) {
            case CATALOG -> {
                Scrollbar.Track track = this.catalogScrollbar();
                if (track != null) {
                    this.ui.setCatalogScroll(Scrollbar.scrollForThumbTop(track, mouseY - this.scrollbarGrab));
                }
            }
            case HISTORY -> {
                Scrollbar.Track track = this.historyScrollbar();
                if (track != null) {
                    this.ui.setHistoryScroll(Scrollbar.scrollForThumbTop(track, mouseY - this.scrollbarGrab));
                }
            }
            default -> {
            }
        }
    }

    /**
     * 滚轮：在左栏 / 右栏列表上滚动（每次一行），超出屏幕的条目靠它翻看。
     *
     * @param mouseX 鼠标 X
     * @param mouseY 鼠标 Y
     * @param delta  滚轮方向（正数 = 向上滚）
     * @return 是否已消费
     */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (super.mouseScrolled(mouseX, mouseY, delta)) {
            return true;
        }
        int direction = AstrolabeLayout.wheelDirection(delta);
        AstrolabeInput.ScrollRegion region = AstrolabeInput.scrollRegion(mouseX, mouseY, direction,
                this.geometry(), this.currentCoordEntries().size());
        switch (region) {
            case CATALOG -> {
                this.ui.setCatalogScroll(AstrolabeLayout.clampScroll(this.ui.catalogScroll() + direction,
                        this.ui.filteredCatalog().size(), this.listRows));
                return true;
            }
            case HISTORY -> {
                List<DiscoveryEntry> entries = this.currentCoordEntries();
                this.ui.setHistoryScroll(AstrolabeLayout.clampScroll(this.ui.historyScroll() + direction,
                        entries.size(), this.listRows));
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /**
     * 右下角搜索按钮：空闲时开始搜索，搜索中终止搜索。
     */
    private void onSearchButton() {
        switch (AstrolabeInput.searchAction(this.taskState.searching(), this.ui.selectedTarget() != null)) {
            case CANCEL -> {
                ModNetwork.sendToServer(new AstrolabeCancelMessage());
                // 不等服务端回包就恢复按钮，网络抖动时也不会卡在“终止搜索”上
                this.taskState.cancelLocally();
            }
            case START -> this.startSearch(this.ui.mode(), this.ui.selectedTarget());
            default -> {
            }
        }
    }

    /**
     * 右栏底部“加载更早记录”：按当前目标已加载的条数请求下一页。
     *
     * <p>服务端按「类型 + 目标」过滤后按时间倒序切页；客户端把返回条目追加到历史末尾，
     * 大多数目标历史不足一页，点一次就会收到 hasMore=false 并隐藏按钮。</p>
     */
    private void loadMoreHistory() {
        ResourceLocation target = this.ui.selectedTarget();
        if (target == null || this.historyLoading) {
            return;
        }
        int offset = this.currentCoordEntries().size();
        this.historyLoading = true;
        ModNetwork.sendToServer(new AstrolabeHistoryRequestMessage(this.astrolabePos, this.ui.mode(), target, offset));
    }

    /**
     * 发起一次搜索：本地先显示进度条，服务端随后回进度 / 结果。
     *
     * <p><b>不重置「最近结果」</b>：底栏那一行保留上一次搜索的结果，直到这次搜索真正回包
     * （成功 / 未找到 / 被拒）才被覆盖，连续搜索时不会闪成“暂无”。</p>
     *
     * @param kind     目标类型
     * @param targetId 目标 ID
     */
    private void startSearch(SearchKind kind, ResourceLocation targetId) {
        this.taskState.beginSearch(kind, targetId);
        // 记下“最近搜索”：即使这次没找到 / 被拒绝，按钮也能把玩家带回同一个目标（有记录时）
        recentSearched = new RecentTarget(kind, targetId);
        ModNetwork.sendToServer(new AstrolabeSearchRequestMessage(this.astrolabePos, kind, targetId,
                AstrolabeInput.requestedDepth(kind, this.ui.searchDepth()), this.selectedAlgorithmId()));
    }

    /**
     * “设为引路星”：把右栏选中的历史坐标变成本玩家的引路星。
     *
     * <p>落点方式取当前按钮上的选择，随请求一起发给服务端并记录下来。
     * 服务端会重新校验这条记录确实在玩家的已发现列表里，成功后回
     * {@code SyncGuidingStarMessage}，客户端缓存与星空随即更新。</p>
     */
    private void onSetGuidingStar() {
        DiscoveryEntry selected = this.ui.selectedDiscovery();
        if (selected == null) {
            return;
        }
        ModNetwork.sendToServer(new SetGuidingStarMessage(this.astrolabePos,
                selected.kind(),
                selected.structureSet(),
                selected.dimension(),
                selected.pos(),
                this.ui.landingMode()));
    }

    /**
     * 右栏选中的那条记录是否已经是当前引路星（成功设置后按钮据此变暗）。
     *
     * <p>不额外维护“设置成功”标记：{@code SyncGuidingStarMessage} 已经把服务端承认的引路星
     * 写进 {@link ClientGuidingStar}，比对维度 / 坐标 / 类型 / 目标四个字段比维护 flag 更可靠
     * ——重开界面、引路星被其它界面流程换掉时都不会显示错。失败时服务端不同步，按钮保持可点。</p>
     *
     * @return 已经是当前引路星返回 {@code true}
     */
    private boolean isCurrentGuiding() {
        DiscoveryEntry selected = this.ui.selectedDiscovery();
        if (selected == null) {
            return false;
        }
        return ClientGuidingStar.matches(selected.dimension(),
                selected.pos(), selected.kind(), selected.structureSet());
    }

    /**
     * 界面当前选的落点方式是否还没应用到当前引路星。
     *
     * <p>落点方式记在每颗引路星自己的记录里（生成时写入），切换界面按钮不会改它。所以
     * “引路星记录的落点 ≠ 界面当前选择”就等于“这颗星还没用上新落点”——按钮立刻恢复可点，
     * 玩家点一下即可重设，不必记得原先选了什么。成功同步后记录跟上，按钮才会再次变暗。</p>
     *
     * @return 需要按当前落点重设返回 {@code true}
     */
    private boolean isLandingPending() {
        return AstrolabeInput.landingPending(this.isCurrentGuiding(), ClientGuidingStar.mode(),
                this.ui.landingMode());
    }

    /**
     * 切换落点方式：触地 ↔ 高空。
     *
     * <p>只影响“下一次设为引路星”，不会改动已经生成的那颗——落点方式记在每颗引路星自己的
     * 记录里，要换就得重新生成一颗（新的顶替旧的）。</p>
     */
    private void toggleLandingMode() {
        this.ui.toggleLandingMode();
        lastLandingMode = this.ui.landingMode();
    }

    /**
     * 跳到某个“最近”目标：切模式、清掉过滤、选中它，右栏随之变成它的历史坐标。
     *
     * <p>目标可能已经不在当前维度的目录里（换维度、数据包改过结构 / 群系）：此时左栏没有对应
     * 行可高亮，但右栏仍按“类型 + 目标”过滤本维度历史，照样会显示该目标在本维度的记录；
     * 一条都没有时右栏自己会提示“这个目标还没有搜寻记录”。不为此弹对话框，动作栏说明即可。</p>
     *
     * @param target 最近目标；为 {@code null}（还没有记录）时什么都不做
     */
    private void jumpToRecent(@Nullable RecentTarget target) {
        if (target == null) {
            return;
        }
        // 先切模式：过滤提示与目录都按模式取值
        if (this.ui.mode() != target.kind()) {
            this.ui.setMode(target.kind());
            this.filter.setHint(this.filterHint());
        }
        // 过滤会把目标藏起来，先清空（setValue 会触发 onFilterChanged 重建目录）
        if (!this.ui.filterText().isEmpty()) {
            this.filter.setValue("");
        }
        // 与手动点左栏一致：换目标就清掉右栏坐标选中、滚动回顶部
        this.ui.focusTarget(target.targetId());
        this.rebuildFilteredCatalog();
        int index = this.ui.filteredCatalog().indexOf(target.targetId());
        if (index >= 0) {
            // 把目标滚到可视区中间，玩家一眼就能看到左栏高亮在哪
            this.ui.setCatalogScroll(AstrolabeInput.centerScroll(index, this.listRows,
                    this.ui.filteredCatalog().size()));
        } else {
            this.ui.setCatalogScroll(0);
            this.notifyRecentMissing(target);
        }
    }

    /**
     * 动作栏提示：最近目标不在当前维度的可搜索目录里。
     *
     * @param target 最近目标
     */
    private void notifyRecentMissing(RecentTarget target) {
        if (this.minecraft == null || this.minecraft.player == null) {
            return;
        }
        this.minecraft.player.displayClientMessage(Component.translatable(
                "message.starwardhearth.astrolabe.recent_missing",
                this.displayName(target.kind(), target.targetId())), true);
    }

    /**
     * 关闭界面：搜索任务仍在服务端继续，不取消。
     */
    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(null);
        }
    }

    /**
     * 不暂停世界：单人游戏里关闭界面后搜索仍要能继续跑。
     *
     * @return 恒为 {@code false}
     */
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /**
     * 当前左栏选中目标的历史搜寻结果（时间倒序，随服务端历史下发的顺序）。
     *
     * <p>按「类型 + 目标」双重过滤：结构记录与群系记录共用同一份历史，不能让平原的历史
     * 出现在村庄的右栏里。</p>
     *
     * @return 记录列表（未选中目标时为空）
     */
    private List<DiscoveryEntry> currentCoordEntries() {
        return AstrolabeCatalog.coordsFor(this.history, this.ui.selectedTarget(), this.ui.mode());
    }

    /**
     * 搜索目标的显示名。
     *
     * <p>结构模式按顺序尝试三种翻译键：</p>
     * <ol>
     *     <li>{@code structure_set.<命名空间>.<路径>}——集合自己的名字（模组 / 数据包可能提供）；</li>
     *     <li>{@code structure.<命名空间>.<路径>}——集合内**实际结构**的名字。原版只提供这一种：
     *         {@code structure.minecraft.ancient_city} 有翻译，而
     *         {@code structure_set.minecraft.ancient_cities} 没有，缺了这一步左栏就会显示英文 ID；</li>
     *     <li>都没有时把路径美化成可读 ID。</li>
     * </ol>
     * <p>群系模式只有 {@code biome.<命名空间>.<路径>} 一种键（原版自带全量翻译），缺翻译时美化路径。</p>
     *
     * @param kind 目标类型
     * @param id   目标 ID（可为 {@code null}）
     * @return 显示名
     */
    private Component displayName(SearchKind kind, @Nullable ResourceLocation id) {
        if (id == null) {
            return Component.literal("-");
        }
        String key = AstrolabeCatalog.displayNameKey(kind, id,
                this.structureIdsBySet.getOrDefault(id, List.of()), I18n::exists);
        return key != null ? Component.translatable(key)
                : Component.literal(AstrolabeCatalog.prettify(id.getPath()));
    }

    /**
     * 一个“最近”目标的快照：类型 + 目标 ID。
     *
     * <p>只记这两样就够把界面还原成“选中该目标”的状态——显示名与历史坐标都由界面按当前维度
     * 现场查，缓存坐标列表反而会过期（记录可被别的占星仪 / 别的玩家共享进来）。</p>
     *
     * @param kind     目标类型（结构 / 群系）
     * @param targetId 目标 ID（结构集合 / 群系）
     */
    private record RecentTarget(SearchKind kind, ResourceLocation targetId) {
    }
}
