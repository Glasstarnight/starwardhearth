package com.glasstarnight.starwardhearth.client.book;

import com.glasstarnight.starwardhearth.client.ClientFlavorDefinitions;
import com.glasstarnight.starwardhearth.client.ClientGuideRules;
import com.glasstarnight.starwardhearth.guide.GuideBookContent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;

import static com.glasstarnight.starwardhearth.client.book.GuideBookLayout.*;

/**
 * 星引手记的界面（客户端）。
 *
 * <p><b>两级导航</b>（作者 2026-11-14 反馈：44 节靠滚轮翻太麻烦）：</p>
 * <ol>
 *     <li><b>首页</b>：像翻开的书一样左右各占一半。左页直接呈现第 0 章「一览」（当封面 / 序言，
 *         可滚动），右页是 4 列章按钮——按钮上只写章号，鼠标悬停用 tooltip 显示章名；</li>
 *     <li><b>章内</b>：左栏只列**当前章**的小节（标题保留全书编号，如 {@code 1.5}），
 *         左上角「‹ 目录」返回首页；右栏正文可滚动，底栏页码改为**本章内序号**。</li>
 * </ol>
 *
 * <p><b>交互</b>：首页点击章按钮进入该章；章内左键点小节切换、滚动条滚正文 / 目录、
 * {@code ←/→} 在本章内翻节（到本章首节 / 末节就停，跨章交给首页）、{@code Esc} 关闭。
 * 滚轮仍只负责滚动（到边界就停，不兼职翻节——2026-11-08 作者反馈），翻节入口是
 * 左栏小节、左右键与首页章按钮。</p>
 *
 * <p><b>内容加载</b>：打开界面时读 {@code assets/starwardhearth/guide/<语言>/book.json}，
 * 缺语言目录回退英文；随后追加两章代码现算的速查章——{@link GuideBookFlavorCatalog}
 * 的**风味图鉴**（服务端下发的风味定义）与 {@link GuideBookCatalog} 的**物品图鉴**
 * （注册表 + 配方表）。两章都不写进内容文件，整合包加风味 / 物品就会自动多一节。
 * 正文里的数值占位由 {@link GuideBookRenderer} 在渲染前替换——服务端权威值走
 * {@link ClientGuideRules} 快照，纯视觉项读本地配置，合成材料走客户端配方表。</p>
 *
 * <p><b>功能关闭时的整章替换</b>：内容文件里带 {@code disabledBy} 的章（流星 / 风味 / 星引领域）
 * 在对应功能被服务器关掉时，整章渲染成一页提示，而不是一页空章节；开关由
 * {@link ClientGuideRules} 与 {@link ClientFlavorDefinitions} 现查。</p>
 *
 * <p>只有客户端会加载本类（{@code item/GuideBookItem} 用 {@code DistExecutor} 隔开）。</p>
 */
public class GuideBookScreen extends Screen {

    // 面板与分栏尺寸、章按钮格子、滚动步长等常量由 GuideBookLayout 唯一维护（纯逻辑可测）；
    // 颜色常量与绘制调度在 GuideBookRender（薄绘制接口可断言）。

    /** 整本书的内容（教程正文 + 自动图鉴章）。 */
    private final GuideBookContent.Book book;

    /** 扁平化后的节列表（目录与翻节共用同一份顺序；始终是全书）。 */
    private final List<GuideBookNavigation.SectionRef> sections = new ArrayList<>();

    /** 目录的渲染行（章内只含当前章的节）。 */
    private final List<GuideBookNavigation.NavRow> navRows = new ArrayList<>();

    /** 首页右页的章按钮格子（不含第 0 章）。 */
    private final List<ChapterCell> chapterCells = new ArrayList<>();

    /** 是否停在首页（章目录页）。打开书默认是首页。 */
    private boolean homeView = true;

    /** 当前进入的章索引（首页时无意义）。 */
    private int currentChapter;

    /** 首页左页的滚动偏移（像素）。 */
    private int homeScroll;

    /** 首页左页内容总高（像素，滚动上限用）。 */
    private int homeHeight;

    /** 当前节的扁平索引。 */
    private int currentSection;

    /** 右栏正文的滚动偏移（像素）。 */
    private int contentScroll;

    /** 左栏目录的滚动偏移（行）。 */
    private int sidebarScroll;

    /** 当前节的正文总高度（像素，滚动上限用）。 */
    private int contentHeight;

    /** 面板左边界。 */
    private int panelLeft;

    /** 面板上边界。 */
    private int panelTop;

    /** 面板右边界（不含）。 */
    private int panelRight;

    /** 面板下边界（不含）。 */
    private int panelBottom;

    /** 左栏左边界。 */
    private int sidebarX;

    /** 左栏宽度。 */
    private int sidebarWidth;

    /** 目录第一行的 y。 */
    private int sidebarTop;

    /** 右栏正文左边界。 */
    private int contentX;

    /** 右栏正文宽度。 */
    private int contentWidth;

    /** 右栏正文上边界。 */
    private int contentTop;

    /** 右栏正文下边界（不含）。 */
    private int contentBottom;

    /** 首页左页左边界与宽度。 */
    private int homeLeftX;
    private int homeLeftWidth;

    /** 首页右页左边界与宽度。 */
    private int homeRightX;
    private int homeRightWidth;

    /** 首页左右页内容 / 按钮的起始 y。 */
    private int homeLeftTop;
    private int homeRightTop;

    /** 当前窗口几何（由 GuideBookLayout 算出；滚动区域判定直接读它，避免界面再拼一遍边界）。 */
    private GuideBookLayout.Geometry geometry;

    /**
     * 构造界面：加载整本书。
     *
     * <p>加载放在构造器里（而不是每帧）：书本是静态资源，一次打开只读一次；
     * 语言切换后重新打开即可看到新语言（{@link GuideBookScreen#open()} 每次 new）。</p>
     */
    public GuideBookScreen() {
        super(Component.translatable("book.starwardhearth.ui.title"));
        Minecraft minecraft = Minecraft.getInstance();
        String language = minecraft.getLanguageManager().getSelected();
        // 顺序：教程正文 → 自动风味图鉴章 → 自动物品图鉴章。
        // 两章都是代码现算（风味定义来自服务端下发、物品来自注册表与配方表），不写进内容文件。
        GuideBookContent.Book tutorial = GuideBookContent.load(minecraft.getResourceManager(), language);
        GuideBookContent.Book withFlavors = GuideBookFlavorCatalog.withFlavorCatalog(tutorial, language);
        this.book = GuideBookCatalog.withCatalog(withFlavors, minecraft.getResourceManager(), language);
    }

    /**
     * 打开星引手记（仅客户端调用，必须在客户端主线程执行）。
     */
    public static void open() {
        Minecraft.getInstance().setScreen(new GuideBookScreen());
    }

    /**
     * 构建界面：算布局、按视图重建目录 / 章按钮、放关闭按钮。
     *
     * <p>{@link Screen#init} 在窗口尺寸变化时会被重新调用，因此这里每次都重建布局与按钮——
     * 书的内容不变，重建只是把同一份数据排到新位置。</p>
     */
    @Override
    protected void init() {
        this.layout();
        this.rebuildNavigation();
        this.buildChapterCells();
        if (!this.homeView && !this.sections.isEmpty()) {
            // 章内：恢复当前节；首页不预选任何节
            this.selectSection(GuideBookNavigation.clampSection(this.currentSection, this.sections.size()));
        }
        this.homeHeight = this.computeHomeHeight();
        // 窗口尺寸变化后首页内容可能变高 / 变矮：把滚动偏移夹回合法范围
        this.homeScroll = this.clampHomeScroll(this.homeScroll);

        // 关闭按钮固定在面板右下角（首页与章内都有）
        this.addRenderableWidget(Button
                .builder(Component.translatable("book.starwardhearth.ui.close"),
                        button -> this.onClose())
                .bounds(this.panelRight - PADDING - 44, this.panelBottom - PADDING - 16, 44, 16)
                .build());
    }

    /**
     * 按窗口尺寸计算面板、左右栏与首页两页的边界。
     */
    private void layout() {
        // 几何计算已抽到 GuideBookLayout（纯逻辑可测）；这里只把结果落进原字段，绘制代码不改
        GuideBookLayout.Geometry geometry = GuideBookLayout.build(this.width, this.height);
        this.geometry = geometry;
        this.panelLeft = geometry.panelLeft();
        this.panelTop = geometry.panelTop();
        this.panelRight = geometry.panelRight();
        this.panelBottom = geometry.panelBottom();
        this.sidebarX = geometry.sidebarX();
        this.sidebarWidth = geometry.sidebarWidth();
        this.sidebarTop = geometry.sidebarTop();
        this.contentX = geometry.contentX();
        this.contentWidth = geometry.contentWidth();
        this.contentTop = geometry.contentTop();
        this.contentBottom = geometry.contentBottom();
        this.homeLeftX = geometry.homeLeftX();
        this.homeLeftWidth = geometry.homeLeftWidth();
        this.homeRightX = geometry.homeRightX();
        this.homeRightWidth = geometry.homeRightWidth();
        this.homeLeftTop = geometry.homeLeftTop();
        this.homeRightTop = geometry.homeRightTop();
    }

    /**
     * 把书拍平成节索引；目录行按视图生成——首页不生成目录，章内只生成当前章的节。
     *
     * <p>{@link #sections} 始终是**全书**节列表（索引稳定，返回首页再进章也不会错位），
     * 只有 {@link #navRows} 随视图变化。</p>
     */
    private void rebuildNavigation() {
        this.sections.clear();
        this.navRows.clear();
        this.sections.addAll(GuideBookNavigation.flatten(this.book));
        // 章内视图只列出当前章；首页不列节（首页是章按钮页）
        this.navRows.addAll(GuideBookNavigation.buildNavRows(this.book, this.homeView, this.currentChapter));
    }

    /**
     * 生成首页右页的章按钮格子：跳过第 0 章（它已经在左页展示），正方形格子横竖都居中。
     *
     * <p>标准窗口下右页约 188px，按 4 列排；窗口很窄时自动退成 2 列，保证按钮不溢出右页。</p>
     */
    private void buildChapterCells() {
        this.chapterCells.clear();
        this.chapterCells.addAll(GuideBookLayout.buildChapterCells(this.book.chapters().size(),
                this.homeRightX, this.homeRightWidth, this.homeRightTop, this.contentBottom));
    }

    /**
     * 切到某一节：重置正文滚动、重算正文高度、让目录滚到该节可见。
     *
     * @param index 节的扁平索引（越界时自动夹取）
     */
    private void selectSection(int index) {
        if (this.sections.isEmpty()) {
            return;
        }
        this.currentSection = GuideBookNavigation.clampSection(index, this.sections.size());
        this.contentScroll = 0;
        this.contentHeight = this.computeContentHeight();
        this.ensureCurrentVisible();
    }

    /**
     * 进入某一章：显示该章的小节目录，并选中第一节。
     *
     * @param chapterIndex 章索引（第 0 章是首页左页的内容，不允许从按钮进入）
     */
    private void enterChapter(int chapterIndex) {
        if (!GuideBookNavigation.canEnterChapter(this.book, chapterIndex)) {
            return;
        }
        this.homeView = false;
        this.currentChapter = chapterIndex;
        this.rebuildNavigation();
        this.buildChapterCells();
        int first = GuideBookNavigation.firstSectionOfChapter(this.book, chapterIndex);
        if (first >= 0) {
            this.selectSection(first);
        }
    }

    /**
     * 返回首页：显示章按钮页，并把左页滚回顶部。
     */
    private void goHome() {
        this.homeView = true;
        this.homeScroll = 0;
        this.rebuildNavigation();
        this.buildChapterCells();
        this.homeHeight = this.computeHomeHeight();
    }

    /**
     * 计算首页左页（第 0 章第一节）的内容总高度。
     *
     * @return 高度（像素）
     */
    private int computeHomeHeight() {
        int height = 0;
        for (GuideBookContent.Block block : GuideBookNavigation.homeIntroBlocks(this.book)) {
            height += GuideBookRenderer.measure(this.font, block, this.homeLeftWidth);
        }
        return height;
    }

    /**
     * 首页左页要展示的块（第 0 章第一节的正文）。
     *
     * @return 块列表；没有内容时为空
     */
    private List<GuideBookContent.Block> introBlocks() {
        return GuideBookNavigation.homeIntroBlocks(this.book);
    }

    /**
     * 计算当前节的正文总高度。
     *
     * @return 高度（像素）
     */
    private int computeContentHeight() {
        if (this.sections.isEmpty()) {
            return 0;
        }
        GuideBookNavigation.SectionRef ref = this.sections.get(this.currentSection);
        if (this.isChapterDisabled(ref)) {
            // 功能被关掉时整章换成一句话：高度按那一句算，别让滚动条以为还有几十行
            // 用和绘制同一套折行（GuideBookRenderer.splitLines），否则中文折行会与画面差行
            return GuideBookRenderer.splitLines(this.font,
                    Component.translatable(this.disabledMessageKey(ref)).getString(),
                    this.contentWidth).size()
                    * GuideBookRenderer.LINE_HEIGHT;
        }
        int height = 0;
        for (GuideBookContent.Block block : ref.section().blocks()) {
            height += GuideBookRenderer.measure(this.font, block, this.contentWidth);
        }
        return height;
    }

    /**
     * 当前节是否处于"整章替换为一页提示"的状态。
     *
     * <p>条件键来自内容文件的 {@code disabledBy}（{@code meteor} / {@code flavor} / {@code domain}）：
     * 功能被服务器关掉时，整章留下一页说明，而不是一页空章节。开没开由客户端的
     * {@link ClientGuideRules} 快照现查——书的内容层不认识这些开关。</p>
     *
     * @param ref 节
     * @return 需要替换成提示页返回 {@code true}
     */
    private boolean isChapterDisabled(GuideBookNavigation.SectionRef ref) {
        return GuideBookNavigation.isChapterDisabled(ref.chapter().disabledBy(),
                ClientGuideRules.meteorEnabled(), ClientGuideRules.flavorEnabled(),
                ClientFlavorDefinitions.serverEnabled(), ClientGuideRules.domainEnabled());
    }

    /**
     * 取"功能关闭"提示页的翻译键。
     *
     * @param ref 节
     * @return 翻译键
     */
    private String disabledMessageKey(GuideBookNavigation.SectionRef ref) {
        return GuideBookNavigation.disabledMessageKey(ref.chapter().disabledBy());
    }

    /**
     * 让目录滚动到"当前节"那一行可见的位置。
     */
    private void ensureCurrentVisible() {
        int row = this.currentNavRow();
        if (row < 0) {
            return;
        }
        int visibleRows = GuideBookLayout.visibleNavRows(this.sidebarTop, this.contentBottom);
        this.sidebarScroll = GuideBookLayout.ensureSidebarScroll(this.sidebarScroll, row, visibleRows,
                this.navRows.size());
    }

    /**
     * 找出当前节对应的目录行索引。
     *
     * @return 行索引；找不到返回 -1
     */
    private int currentNavRow() {
        return GuideBookNavigation.currentNavRow(this.navRows, this.currentSection);
    }

    /**
     * 把目录滚动偏移夹到合法范围。
     *
     * @param scroll 偏移（行）
     * @return 合法偏移
     */
    private int clampSidebarScroll(int scroll) {
        int visibleRows = GuideBookLayout.visibleNavRows(this.sidebarTop, this.contentBottom);
        return GuideBookLayout.clampSidebarScroll(scroll, this.navRows.size(), visibleRows);
    }

    /**
     * 把右栏滚动偏移夹到合法范围。
     *
     * @param scroll 偏移（像素）
     * @return 合法偏移
     */
    private int clampContentScroll(int scroll) {
        return GuideBookLayout.clampContentScroll(scroll, this.contentHeight, this.contentTop, this.contentBottom);
    }

    /**
     * 把首页左页滚动偏移夹到合法范围。
     *
     * @param scroll 偏移（像素）
     * @return 合法偏移
     */
    private int clampHomeScroll(int scroll) {
        return GuideBookLayout.clampHomeScroll(scroll, this.homeHeight, this.contentBottom, this.homeLeftTop);
    }

    /**
     * 绘制界面：遮罩 → 面板 → 首页 / 章内 → 底栏 → 控件 → 悬停 tooltip。
     *
     * @param graphics    绘制入口
     * @param mouseX      鼠标 X
     * @param mouseY      鼠标 Y
     * @param partialTick 帧插值
     */
    @Override
    public void render(@Nonnull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        GuideBookRender.Scene scene = new GuideBookRender.Scene(this.book, this.sections, this.navRows,
                this.chapterCells, this.homeView, this.currentChapter, this.currentSection,
                this.homeScroll, this.contentScroll, this.sidebarScroll, this.homeHeight, this.contentHeight);
        GuideBookRender.Texts texts = this.renderTexts();
        GuideBookRender.Surface surface = GuideBookRender.ofGui(graphics, this.font);

        this.renderBackground(graphics);
        GuideBookRender.drawPanel(surface, this.geometry, this.homeView);
        if (this.homeView) {
            GuideBookRender.drawHome(surface, this.geometry, scene, mouseX, mouseY, texts);
        } else {
            GuideBookRender.drawSidebar(surface, this.geometry, scene, mouseX, mouseY, texts);
            GuideBookRender.drawContent(surface, this.geometry, scene, texts);
        }
        GuideBookRender.drawFooter(surface, this.geometry, scene, texts);
        // 关闭按钮最后画，保证盖在面板上
        super.render(graphics, mouseX, mouseY, partialTick);
        // 悬停章按钮：在控件之后画 tooltip，避免被其它内容盖住
        if (this.homeView) {
            GuideBookRender.drawChapterTooltip(surface, this.book, this.chapterAt(mouseX, mouseY),
                    mouseX, mouseY);
        }
    }

    /**
     * 组装当前帧的界面文本（所有翻译在这里解析，绘制调度只收已解析的字符串）。
     *
     * @return 当前帧文本
     */
    private GuideBookRender.Texts renderTexts() {
        String disabledMessage = null;
        String page = "";
        if (!this.homeView && !this.sections.isEmpty()) {
            GuideBookNavigation.SectionRef ref = this.sections.get(this.currentSection);
            if (this.isChapterDisabled(ref)) {
                disabledMessage = Component.translatable(this.disabledMessageKey(ref)).getString();
            }
            int sectionIndex = GuideBookNavigation.sectionIndexInChapter(this.book, this.currentSection);
            page = Component.translatable("book.starwardhearth.ui.page",
                    sectionIndex + 1, ref.chapter().sections().size()).getString();
        }
        return new GuideBookRender.Texts(
                this.title.getString(),
                Component.translatable("book.starwardhearth.ui.empty").getString(),
                Component.translatable("book.starwardhearth.ui.chapters").getString(),
                Component.translatable("book.starwardhearth.ui.back").getString(),
                Component.translatable("book.starwardhearth.ui.home_hint").getString(),
                Component.translatable("book.starwardhearth.ui.hint").getString(),
                page, disabledMessage);
    }

    /**
     * 左键：首页点章按钮进入该章；章内点「‹ 目录」返回首页、点小节切换。
     *
     * @param mouseX 鼠标 X
     * @param mouseY 鼠标 Y
     * @param button 按钮
     * @return 是否已消费
     */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return false;
        }
        if (this.homeView) {
            int chapter = this.chapterAt(mouseX, mouseY);
            if (chapter > 0) {
                this.enterChapter(chapter);
            }
            return chapter > 0;
        }
        if (this.isInside(mouseX, mouseY, this.panelLeft + PADDING, this.panelTop + PADDING,
                BACK_WIDTH, BACK_HEIGHT)) {
            this.goHome();
            return true;
        }
        int rowIndex = this.navRowAt(mouseX, mouseY);
        if (rowIndex < 0) {
            return false;
        }
        this.selectSection(this.navRows.get(rowIndex).sectionIndex());
        return true;
    }

    /**
     * 找鼠标命中的章按钮。
     *
     * @param mouseX 鼠标 X
     * @param mouseY 鼠标 Y
     * @return 章索引；没有命中返回 -1
     */
    private int chapterAt(double mouseX, double mouseY) {
        return GuideBookLayout.chapterAt(this.chapterCells, mouseX, mouseY);
    }

    /**
     * 判断一个点是否落在某个矩形内。
     *
     * @param mouseX 鼠标 X
     * @param mouseY 鼠标 Y
     * @param x      矩形左边界
     * @param y      矩形上边界
     * @param width  宽
     * @param height 高
     * @return 命中返回 {@code true}
     */
    private boolean isInside(double mouseX, double mouseY, int x, int y, int width, int height) {
        return GuideBookLayout.inside(mouseX, mouseY, x, y, width, height);
    }

    /**
     * 鼠标位置命中的目录行。
     *
     * @param mouseX 鼠标 X
     * @param mouseY 鼠标 Y
     * @return 导航行索引；不在目录区 / 行越界时返回 -1
     */
    private int navRowAt(double mouseX, double mouseY) {
        return GuideBookLayout.navRowAt(mouseX, mouseY, this.sidebarX, this.sidebarWidth,
                this.sidebarTop, this.contentBottom, this.sidebarScroll, this.navRows.size());
    }

    /**
     * 滚轮：**只负责滚动**——首页滚左页正文，章内滚右栏正文 / 左栏目录。
     *
     * <p>以前滚到边界再滚会翻节，但滚轮同时承担两栏的滚动，边界翻节会让
     * "我到底是在滚内容还是在换页"变得不可预测（作者反馈：语义重叠）。
     * 现在翻节交给 {@code ←/→}、左键目录与首页章按钮，滚轮永远只滚动、到边界就停。</p>
     *
     * @param mouseX 鼠标 X
     * @param mouseY 鼠标 Y
     * @param delta  滚轮方向（正数 = 向上）
     * @return 是否已消费
     */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (super.mouseScrolled(mouseX, mouseY, delta)) {
            return true;
        }
        int direction = GuideBookLayout.scrollDirection(delta);
        if (direction == 0) {
            return false;
        }
        GuideBookNavigation.ScrollTarget target =
                GuideBookNavigation.scrollTarget(mouseX, mouseY, this.homeView, this.geometry);
        if (this.homeView) {
            // 首页：只滚左页正文；右页 8 个章按钮一屏放得下，不滚
            if (target == GuideBookNavigation.ScrollTarget.HOME) {
                this.homeScroll = this.clampHomeScroll(this.homeScroll + direction * SCROLL_STEP);
                return true;
            }
            return false;
        }
        if (this.sections.isEmpty()) {
            return false;
        }
        // 左栏：滚动目录本身
        if (target == GuideBookNavigation.ScrollTarget.SIDEBAR) {
            this.sidebarScroll = this.clampSidebarScroll(this.sidebarScroll + direction);
            return true;
        }
        // 右栏：只滚正文，clamp 到 0 ~ 内容高度减一屏，绝不在这里切节
        if (target == GuideBookNavigation.ScrollTarget.CONTENT) {
            this.contentScroll = this.clampContentScroll(this.contentScroll + direction * SCROLL_STEP);
            return true;
        }
        return false;
    }

    /**
     * 键盘：章内 {@code ←/→} 在本章内翻节（到首 / 末节就停，跨章交给首页）；{@code Esc} 由父类关闭。
     *
     * @param keyCode   键码
     * @param scanCode  扫描码
     * @param modifiers 修饰键
     * @return 是否已消费
     */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.homeView || this.sections.isEmpty()) {
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        int first = GuideBookNavigation.firstSectionOfChapter(this.book, this.currentChapter);
        if (first < 0) {
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        int last = first + GuideBookNavigation.sectionCountOfChapter(this.book, this.currentChapter) - 1;
        if (keyCode == GLFW.GLFW_KEY_LEFT) {
            this.selectSection(GuideBookNavigation.stepSection(this.currentSection, first, last, -1));
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_RIGHT) {
            this.selectSection(GuideBookNavigation.stepSection(this.currentSection, first, last, 1));
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /**
     * 不暂停世界：多人游戏里翻书时世界照常运行（与占星仪一致）。
     *
     * @return 恒为 {@code false}
     */
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /**
     * 关闭界面。
     */
    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(null);
        }
    }

}
