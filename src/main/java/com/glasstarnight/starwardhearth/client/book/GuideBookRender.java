package com.glasstarnight.starwardhearth.client.book;

import com.glasstarnight.starwardhearth.guide.GuideBookContent;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import javax.annotation.Nullable;
import java.util.List;

import static com.glasstarnight.starwardhearth.client.book.GuideBookLayout.BACK_HEIGHT;
import static com.glasstarnight.starwardhearth.client.book.GuideBookLayout.BACK_WIDTH;
import static com.glasstarnight.starwardhearth.client.book.GuideBookLayout.COLUMN_GAP;
import static com.glasstarnight.starwardhearth.client.book.GuideBookLayout.NAV_ROW_HEIGHT;
import static com.glasstarnight.starwardhearth.client.book.GuideBookLayout.PADDING;

/**
 * 星引手记的绘制调度（从 {@link GuideBookScreen} 拆出）。
 *
 * <p>只负责「画在哪、用什么颜色、截断到多宽、哪些内容因裁剪 / 滚动而跳过」；翻译文本由界面
 * 预先算好放进 {@link Texts}。绘制走薄绘制接口 {@link Surface}：生产实现包住 {@code GuiGraphics}
 * 与字体，纯逻辑测试用记录型实现断言坐标、颜色、文本与调用顺序。正文块的测量与绘制仍走
 * {@link GuideBookRenderer}（依赖字体 / 物品栈，不在这里重算）。</p>
 */
public final class GuideBookRender {

    /** 书皮棕色（最外层边框，对应原版书 GUI 的书皮）。 */
    public static final int COVER_COLOR = 0xFF7A4E2E;

    /** 书脊 / 书皮内侧的深棕色（左侧装订线）。 */
    public static final int COVER_DARK = 0xFF5E3A20;

    /** 书页底色（原版成书界面的米黄纸色）。 */
    public static final int PAGE_COLOR = 0xFFF0E2C2;

    /** 书页内缘阴影（纸页与书皮交界的浅棕线）。 */
    public static final int PAGE_EDGE = 0xFFD6C49C;

    /** 分隔线 / 滚动条轨道等“浅棕半透明”的统一色。 */
    public static final int PAGE_LINE = 0x30A0783C;

    /** 标题颜色（暗金棕）。 */
    public static final int TITLE_COLOR = 0xFF6B4A1E;

    /** 章标题颜色（暗金棕）。 */
    public static final int CHAPTER_COLOR = 0xFF6B4A1E;

    /** 节标题颜色（中棕）。 */
    public static final int SECTION_COLOR = 0xFF7A6444;

    /** 当前节文字颜色（深棕近黑）。 */
    public static final int CURRENT_COLOR = 0xFF2E1F0C;

    /** 当前节高亮底色（金褐半透明，叠在书页上）。 */
    public static final int CURRENT_BACKGROUND = 0x40C8A050;

    /** 当前节左侧的强调竖线（金褐）。 */
    public static final int CURRENT_MARKER = 0xFFB8862F;

    /** 目录悬停底色（棕色半透明）。 */
    public static final int HOVER_BACKGROUND = 0x1AA0783C;

    /** 页脚提示颜色（中棕）。 */
    public static final int FOOTER_HINT_COLOR = 0xFF8A6E48;

    /** 小标题 / 标签颜色（中棕）。 */
    public static final int LABEL_COLOR = 0xFF8A6E48;

    /** 滚动条滑块颜色（棕）。 */
    public static final int SCROLLBAR_COLOR = 0xFF8A6234;

    /** 章按钮的悬停底色（无常态底色：平时只有物品图标本身）。 */
    public static final int CHAPTER_CELL_HOVER = 0x30C8A050;

    /** 工具类，禁止实例化。 */
    private GuideBookRender() {
    }

    /**
     * 一帧绘制所需的全部视图数据（由界面当前状态组装）。
     *
     * @param book           整本书
     * @param sections       扁平化后的全书节列表
     * @param navRows        当前目录行（首页为空）
     * @param chapterCells   首页右页的章按钮格子
     * @param homeView       是否停在首页
     * @param currentChapter 当前章索引（首页时无意义）
     * @param currentSection 当前节扁平索引
     * @param homeScroll     首页左页滚动偏移（像素）
     * @param contentScroll  右栏正文滚动偏移（像素）
     * @param sidebarScroll  左栏目录滚动偏移（行）
     * @param homeHeight     首页左页内容总高（像素）
     * @param contentHeight  当前节正文总高（像素）
     */
    public record Scene(GuideBookContent.Book book,
                        List<GuideBookNavigation.SectionRef> sections,
                        List<GuideBookNavigation.NavRow> navRows,
                        List<GuideBookLayout.ChapterCell> chapterCells,
                        boolean homeView, int currentChapter, int currentSection,
                        int homeScroll, int contentScroll, int sidebarScroll,
                        int homeHeight, int contentHeight) {
    }

    /**
     * 当前帧的界面文本（翻译由界面负责；纯逻辑测试直接传普通字符串）。
     *
     * @param bookTitle       书名
     * @param empty           空书 / 空目录提示
     * @param chapters        首页右页「章节」标题
     * @param back            「‹ 目录」返回按钮文字
     * @param homeHint        首页底栏提示
     * @param hint            章内底栏提示
     * @param page            章内页码（已拼好本章内序号）
     * @param disabledMessage 整章替换提示页的正文；当前节没有替换时为 {@code null}
     */
    public record Texts(String bookTitle, String empty, String chapters, String back,
                        String homeHint, String hint, String page,
                        @Nullable String disabledMessage) {
    }

    /**
     * 薄绘制接口：把量宽 / 截断、块测量与绘制上下文隔开。
     */
    public interface Surface {

        /**
         * 文本宽度。
         *
         * @param text 文本
         * @return 宽度（逻辑像素）
         */
        int width(String text);

        /**
         * 按像素宽度截取文本前缀。
         *
         * @param text     文本
         * @param maxWidth 最大宽度
         * @return 截取后的前缀
         */
        String substrByWidth(String text, int maxWidth);

        /**
         * 填充矩形。
         *
         * @param x1    左边界
         * @param y1    上边界
         * @param x2    右边界（不含）
         * @param y2    下边界（不含）
         * @param color 颜色
         */
        void fill(int x1, int y1, int x2, int y2, int color);

        /**
         * 画一行普通文本（无阴影）。
         *
         * @param text  文本
         * @param x     左边界
         * @param y     上边界
         * @param color 颜色
         */
        void drawString(String text, int x, int y, int color);

        /**
         * 画一行粗体文本（无阴影）。
         *
         * @param text  文本
         * @param x     左边界
         * @param y     上边界
         * @param color 颜色
         */
        void drawBoldString(String text, int x, int y, int color);

        /**
         * 开启矩形裁剪。
         *
         * @param x1 左边界
         * @param y1 上边界
         * @param x2 右边界（不含）
         * @param y2 下边界（不含）
         */
        void enableScissor(int x1, int y1, int x2, int y2);

        /**
         * 关闭裁剪。
         */
        void disableScissor();

        /**
         * 量一个内容块的高度。
         *
         * @param block    内容块
         * @param maxWidth 可用宽度
         * @return 高度（逻辑像素）
         */
        int blockHeight(GuideBookContent.Block block, int maxWidth);

        /**
         * 画一个内容块。
         *
         * @param block    内容块
         * @param x        左边界
         * @param y        上边界
         * @param maxWidth 可用宽度
         */
        void drawBlock(GuideBookContent.Block block, int x, int y, int maxWidth);

        /**
         * 按宽度切行。
         *
         * @param text     文本
         * @param maxWidth 每行最大宽度
         * @return 切好的可视行
         */
        List<FormattedCharSequence> split(String text, int maxWidth);

        /**
         * 画一行已切好的文本。
         *
         * @param line  文本行
         * @param x     左边界
         * @param y     上边界
         * @param color 颜色
         */
        void drawLine(FormattedCharSequence line, int x, int y, int color);

        /**
         * 该章图标是否能画成物品（物品 ID 为空或注册表里没有时为 {@code false}）。
         *
         * @param itemId 图标物品 ID
         * @return 可以画图标返回 {@code true}
         */
        boolean hasIcon(String itemId);

        /**
         * 画一个物品图标。
         *
         * @param itemId 图标物品 ID
         * @param x      左边界
         * @param y      上边界
         */
        void drawIcon(String itemId, int x, int y);

        /**
         * 画悬停提示。
         *
         * @param text   提示文本
         * @param mouseX 鼠标 X
         * @param mouseY 鼠标 Y
         */
        void renderTooltip(String text, int mouseX, int mouseY);
    }

    /**
     * 用真实渲染上下文构造绘制接口。
     *
     * @param graphics 原版绘制上下文
     * @param font     字体
     * @return 绘制接口
     */
    public static Surface ofGui(GuiGraphics graphics, Font font) {
        return new GuiSurface(graphics, font);
    }

    /**
     * 按像素宽度截断文字（放不下时补省略号）。
     *
     * @param surface 绘制接口（提供量宽 / 截取前缀）
     * @param text    原始文字
     * @param width   允许宽度
     * @return 截断后的文字
     */
    public static String ellipsize(Surface surface, String text, int width) {
        if (width <= 0 || surface.width(text) <= width) {
            return text;
        }
        return surface.substrByWidth(text, Math.max(0, width - surface.width("..."))) + "...";
    }

    /**
     * 画书页面板：最外层是棕色书皮，里面是原版书页的米黄纸色。
     *
     * <p>首页在面板正中画一条书脊式分隔线（左右各半），章内在左栏与正文之间画一条细线。</p>
     *
     * @param surface  绘制接口
     * @param geometry 当前窗口几何
     * @param homeView 是否停在首页
     */
    public static void drawPanel(Surface surface, GuideBookLayout.Geometry geometry, boolean homeView) {
        int cover = 4;
        // 书皮：从面板向外扩 4px，形成一圈明显的棕色边框
        surface.fill(geometry.panelLeft() - cover, geometry.panelTop() - cover,
                geometry.panelRight() + cover, geometry.panelBottom() + cover, COVER_COLOR);
        // 书脊：左侧书皮内侧压一条深棕竖线
        surface.fill(geometry.panelLeft() - cover, geometry.panelTop() - cover,
                geometry.panelLeft() - cover + 2, geometry.panelBottom() + cover, COVER_DARK);
        // 书页
        surface.fill(geometry.panelLeft(), geometry.panelTop(),
                geometry.panelRight(), geometry.panelBottom(), PAGE_COLOR);
        // 书页内缘 1px 浅棕阴影（四条细线，压在纸色上）
        surface.fill(geometry.panelLeft(), geometry.panelTop(),
                geometry.panelLeft() + 1, geometry.panelBottom(), PAGE_EDGE);
        surface.fill(geometry.panelRight() - 1, geometry.panelTop(),
                geometry.panelRight(), geometry.panelBottom(), PAGE_EDGE);
        surface.fill(geometry.panelLeft(), geometry.panelTop(),
                geometry.panelRight(), geometry.panelTop() + 1, PAGE_EDGE);
        surface.fill(geometry.panelLeft(), geometry.panelBottom() - 1,
                geometry.panelRight(), geometry.panelBottom(), PAGE_EDGE);
        // 分隔线：首页是书脊（面板正中），章内是左栏 / 正文之间的细线
        int separator = homeView
                ? geometry.panelLeft() + (geometry.panelRight() - geometry.panelLeft()) / 2
                : geometry.contentX() - COLUMN_GAP / 2;
        surface.fill(separator, geometry.contentTop(), separator + 1, geometry.contentBottom(), PAGE_LINE);
    }

    /**
     * 画首页：左页书名 + 第 0 章正文（可滚动），右页「章节」标题 + 章按钮。
     *
     * @param surface  绘制接口
     * @param geometry 当前窗口几何
     * @param scene    视图数据
     * @param mouseX   鼠标 X
     * @param mouseY   鼠标 Y
     * @param texts    界面文本
     */
    public static void drawHome(Surface surface, GuideBookLayout.Geometry geometry, Scene scene,
                                int mouseX, int mouseY, Texts texts) {
        // ---- 左页：书名 + 第 0 章（一览）----
        String title = ellipsize(surface, texts.bookTitle(), geometry.homeLeftWidth());
        surface.drawBoldString(title, geometry.homeLeftX(), geometry.panelTop() + PADDING, TITLE_COLOR);
        if (scene.book().chapters().isEmpty()) {
            surface.drawString(texts.empty(), geometry.homeLeftX(), geometry.homeLeftTop(), FOOTER_HINT_COLOR);
        } else {
            surface.enableScissor(geometry.homeLeftX(), geometry.homeLeftTop(),
                    geometry.homeLeftX() + geometry.homeLeftWidth(), geometry.contentBottom());
            int y = geometry.homeLeftTop() - scene.homeScroll();
            for (GuideBookContent.Block block : GuideBookNavigation.homeIntroBlocks(scene.book())) {
                int height = surface.blockHeight(block, geometry.homeLeftWidth());
                if (y + height >= geometry.homeLeftTop() && y <= geometry.contentBottom()) {
                    surface.drawBlock(block, geometry.homeLeftX(), y, geometry.homeLeftWidth());
                }
                y += height;
            }
            surface.disableScissor();
            drawHomeScrollbar(surface, geometry, scene.homeHeight(), scene.homeScroll());
        }

        // ---- 右页：章节标题 + 章按钮 ----
        surface.drawString(texts.chapters(), geometry.homeRightX(), geometry.panelTop() + PADDING, LABEL_COLOR);
        int hovered = GuideBookLayout.chapterAt(scene.chapterCells(), mouseX, mouseY);
        for (GuideBookLayout.ChapterCell cell : scene.chapterCells()) {
            boolean hover = cell.chapterIndex() == hovered;
            // 平时不画方框：只有图标本身；悬停时垫一层淡金底作为点击反馈
            if (hover) {
                surface.fill(cell.x(), cell.y(),
                        cell.x() + cell.width(), cell.y() + cell.height(), CHAPTER_CELL_HOVER);
            }
            // 章按钮 = 该章的 16×16 物品图标（居中）；章名靠悬停 tooltip
            String iconId = GuideBookNavigation.chapterIcon(scene.book(), cell.chapterIndex());
            String label = Integer.toString(cell.chapterIndex());
            if (surface.hasIcon(iconId)) {
                surface.drawIcon(iconId, cell.x() + (cell.width() - 16) / 2,
                        cell.y() + (cell.height() - 16) / 2);
            } else {
                // 这一章没写 icon：回退成大号章号居中，不当成空按钮
                surface.drawString(label,
                        cell.x() + (cell.width() - surface.width(label)) / 2,
                        cell.y() + (cell.height() - 8) / 2,
                        hover ? CURRENT_COLOR : CHAPTER_COLOR);
            }
        }
        if (scene.chapterCells().isEmpty()) {
            surface.drawString(texts.empty(), geometry.homeRightX(), geometry.homeRightTop(), FOOTER_HINT_COLOR);
        }
    }

    /**
     * 画首页左页的滚动条（内容不足一屏时不画）。
     *
     * @param surface    绘制接口
     * @param geometry   当前窗口几何
     * @param homeHeight 首页左页内容总高
     * @param homeScroll 首页左页滚动偏移
     */
    private static void drawHomeScrollbar(Surface surface, GuideBookLayout.Geometry geometry,
                                          int homeHeight, int homeScroll) {
        int visible = geometry.contentBottom() - geometry.homeLeftTop();
        if (homeHeight <= visible) {
            return;
        }
        int trackX = geometry.homeLeftX() + geometry.homeLeftWidth() - 3;
        surface.fill(trackX, geometry.homeLeftTop(), trackX + 2, geometry.contentBottom(), PAGE_LINE);
        int barHeight = Math.max(12, visible * visible / Math.max(1, homeHeight));
        int maxScroll = Math.max(1, homeHeight - visible);
        int barY = geometry.homeLeftTop() + (visible - barHeight) * homeScroll / maxScroll;
        surface.fill(trackX, barY, trackX + 2, barY + barHeight, SCROLLBAR_COLOR);
    }

    /**
     * 画章内左栏：左上角「‹ 目录」返回按钮 + 章名，下方只列当前章的小节。
     *
     * @param surface  绘制接口
     * @param geometry 当前窗口几何
     * @param scene    视图数据
     * @param mouseX   鼠标 X（悬停高亮）
     * @param mouseY   鼠标 Y
     * @param texts    界面文本
     */
    public static void drawSidebar(Surface surface, GuideBookLayout.Geometry geometry, Scene scene,
                                   int mouseX, int mouseY, Texts texts) {
        int backX = geometry.panelLeft() + PADDING;
        int backY = geometry.panelTop() + PADDING;
        boolean backHover = GuideBookLayout.inside(mouseX, mouseY, backX, backY, BACK_WIDTH, BACK_HEIGHT);
        if (backHover) {
            surface.fill(backX - 2, backY - 2, backX + BACK_WIDTH - 2, backY + BACK_HEIGHT,
                    HOVER_BACKGROUND);
        }
        surface.drawString(texts.back(), backX, backY + 2, TITLE_COLOR);
        // 章名紧跟返回按钮；宽度不够时截断，不压到右栏
        String chapterName = ellipsize(surface,
                GuideBookNavigation.chapterTitle(scene.book(), scene.currentChapter()),
                Math.max(20, geometry.sidebarWidth() - BACK_WIDTH));
        surface.drawBoldString(chapterName, backX + BACK_WIDTH + 4, backY + 2, CHAPTER_COLOR);

        if (scene.navRows().isEmpty()) {
            return;
        }
        int visibleRows = GuideBookLayout.visibleNavRows(geometry.sidebarTop(), geometry.contentBottom());
        int hoveredRow = GuideBookLayout.navRowAt(mouseX, mouseY, geometry.sidebarX(), geometry.sidebarWidth(),
                geometry.sidebarTop(), geometry.contentBottom(), scene.sidebarScroll(), scene.navRows().size());
        for (int offset = 0; offset < visibleRows; offset++) {
            int rowIndex = scene.sidebarScroll() + offset;
            if (rowIndex < 0 || rowIndex >= scene.navRows().size()) {
                continue;
            }
            GuideBookNavigation.NavRow row = scene.navRows().get(rowIndex);
            int rowY = geometry.sidebarTop() + offset * NAV_ROW_HEIGHT;
            boolean current = row.sectionIndex() == scene.currentSection();
            if (current) {
                surface.fill(geometry.sidebarX() - 2, rowY - 1,
                        geometry.sidebarX() + geometry.sidebarWidth(), rowY + NAV_ROW_HEIGHT - 1,
                        CURRENT_BACKGROUND);
                // 左侧金褐竖线：浅色纸底上只靠底色区分不够醒目
                surface.fill(geometry.sidebarX() - 2, rowY - 1, geometry.sidebarX(),
                        rowY + NAV_ROW_HEIGHT - 1, CURRENT_MARKER);
            } else if (rowIndex == hoveredRow) {
                surface.fill(geometry.sidebarX() - 2, rowY - 1,
                        geometry.sidebarX() + geometry.sidebarWidth(), rowY + NAV_ROW_HEIGHT - 1,
                        HOVER_BACKGROUND);
            }
            int indent = 8;
            int color = current ? CURRENT_COLOR : SECTION_COLOR;
            String text = ellipsize(surface, row.text(), geometry.sidebarWidth() - indent - 2);
            surface.drawString(text, geometry.sidebarX() + indent, rowY, color);
        }
    }

    /**
     * 画右栏：固定节标题 + 可滚动正文（或功能关闭时的整章提示页）。
     *
     * @param surface  绘制接口
     * @param geometry 当前窗口几何
     * @param scene    视图数据
     * @param texts    界面文本
     */
    public static void drawContent(Surface surface, GuideBookLayout.Geometry geometry, Scene scene, Texts texts) {
        if (scene.sections().isEmpty()) {
            // 内容文件缺失：给一句明确的空书提示，而不是一块黑面板
            surface.drawString(texts.empty(), geometry.contentX(), geometry.contentTop(), FOOTER_HINT_COLOR);
            return;
        }
        GuideBookNavigation.SectionRef ref = scene.sections().get(scene.currentSection());
        // 固定节标题（不随正文滚走），玩家翻到深处也知道自己在哪一节
        String header = ellipsize(surface,
                GuideBookNavigation.navTitle(scene.book(), scene.currentSection()), geometry.contentWidth());
        surface.drawBoldString(header, geometry.contentX(), geometry.panelTop() + PADDING, TITLE_COLOR);

        surface.enableScissor(geometry.contentX(), geometry.contentTop(),
                geometry.contentX() + geometry.contentWidth(), geometry.contentBottom());
        if (texts.disabledMessage() != null) {
            // 功能关闭：本章整体替换为一页说明，不留空章节；提示较长时同样可滚
            int lineY = geometry.contentTop() - scene.contentScroll();
            for (FormattedCharSequence line : surface.split(texts.disabledMessage(), geometry.contentWidth())) {
                surface.drawLine(line, geometry.contentX(), lineY, GuideBookRenderer.TEXT_COLOR);
                lineY += GuideBookRenderer.LINE_HEIGHT;
            }
        } else {
            int y = geometry.contentTop() - scene.contentScroll();
            for (GuideBookContent.Block block : ref.section().blocks()) {
                int height = surface.blockHeight(block, geometry.contentWidth());
                // 只画与可视区相交的块；不相交的块只累加高度（内容可能上百行）
                if (y + height >= geometry.contentTop() && y <= geometry.contentBottom()) {
                    surface.drawBlock(block, geometry.contentX(), y, geometry.contentWidth());
                }
                y += height;
            }
        }
        surface.disableScissor();
        drawScrollbar(surface, geometry, scene.contentHeight(), scene.contentScroll());
    }

    /**
     * 画右栏滚动条（内容不足一屏时不画）。
     *
     * @param surface       绘制接口
     * @param geometry      当前窗口几何
     * @param contentHeight 当前节正文总高
     * @param contentScroll 右栏滚动偏移
     */
    private static void drawScrollbar(Surface surface, GuideBookLayout.Geometry geometry,
                                      int contentHeight, int contentScroll) {
        int visible = geometry.contentBottom() - geometry.contentTop();
        if (contentHeight <= visible) {
            return;
        }
        int trackX = geometry.panelRight() - PADDING;
        surface.fill(trackX, geometry.contentTop(), trackX + 2, geometry.contentBottom(), PAGE_LINE);
        int barHeight = Math.max(12, visible * visible / Math.max(1, contentHeight));
        int maxScroll = Math.max(1, contentHeight - visible);
        int barY = geometry.contentTop() + (visible - barHeight) * contentScroll / maxScroll;
        surface.fill(trackX, barY, trackX + 2, barY + barHeight, SCROLLBAR_COLOR);
    }

    /**
     * 画底栏：首页是「滚轮滚动 · 点击章节进入」，章内是操作提示 + 本章内页码。
     *
     * @param surface  绘制接口
     * @param geometry 当前窗口几何
     * @param scene    视图数据
     * @param texts    界面文本
     */
    public static void drawFooter(Surface surface, GuideBookLayout.Geometry geometry, Scene scene, Texts texts) {
        int footerY = geometry.contentBottom() + 4;
        surface.fill(geometry.contentX(), geometry.contentBottom() + 2,
                geometry.panelRight() - PADDING, geometry.contentBottom() + 3, PAGE_LINE);

        int hintX = geometry.panelLeft() + PADDING;
        // 关闭按钮在右下；页码贴在按钮左侧右对齐，提示占用剩下的左段
        int buttonX = geometry.panelRight() - PADDING - 44;
        if (scene.book().chapters().isEmpty()) {
            surface.drawString(ellipsize(surface, texts.empty(), Math.max(20, buttonX - 8 - hintX)),
                    hintX, footerY, FOOTER_HINT_COLOR);
            return;
        }
        if (!scene.homeView() && scene.sections().isEmpty()) {
            // 书有章但没有可显示的节（内容被资源包改坏）：底栏同样给空书提示，别让页码越界
            surface.drawString(ellipsize(surface, texts.empty(), Math.max(20, buttonX - 8 - hintX)),
                    hintX, footerY, FOOTER_HINT_COLOR);
            return;
        }
        if (scene.homeView()) {
            // 首页没有页码，提示占满到关闭按钮左侧
            surface.drawString(ellipsize(surface, texts.homeHint(), Math.max(20, buttonX - 8 - hintX)),
                    hintX, footerY, FOOTER_HINT_COLOR);
            return;
        }
        // 章内：页码是本章内序号（第 3 / 8 节），不再显示全书节数
        int pageWidth = surface.width(texts.page());
        int pageX = Math.max(hintX, buttonX - 8 - pageWidth);
        int hintWidth = Math.max(20, pageX - 8 - hintX);
        surface.drawString(ellipsize(surface, texts.hint(), hintWidth), hintX, footerY, FOOTER_HINT_COLOR);
        surface.drawString(texts.page(), pageX, footerY, TITLE_COLOR);
    }

    /**
     * 首页悬停章按钮时画 tooltip（章号 + 章名）。
     *
     * @param surface  绘制接口
     * @param book     整本书
     * @param hovered  命中的章索引（小于等于 0 不画）
     * @param mouseX   鼠标 X
     * @param mouseY   鼠标 Y
     */
    public static void drawChapterTooltip(Surface surface, GuideBookContent.Book book, int hovered,
                                          int mouseX, int mouseY) {
        if (hovered <= 0) {
            return;
        }
        surface.renderTooltip(hovered + " " + GuideBookNavigation.chapterTitle(book, hovered), mouseX, mouseY);
    }

    /**
     * 真实渲染上下文适配器。
     */
    private static final class GuiSurface implements Surface {

        /** 原版绘制上下文。 */
        private final GuiGraphics graphics;

        /** 字体。 */
        private final Font font;

        /**
         * 构造适配器。
         *
         * @param graphics 原版绘制上下文
         * @param font     字体
         */
        private GuiSurface(GuiGraphics graphics, Font font) {
            this.graphics = graphics;
            this.font = font;
        }

        @Override
        public int width(String text) {
            return this.font.width(text);
        }

        @Override
        public String substrByWidth(String text, int maxWidth) {
            return this.font.plainSubstrByWidth(text, maxWidth);
        }

        @Override
        public void fill(int x1, int y1, int x2, int y2, int color) {
            this.graphics.fill(x1, y1, x2, y2, color);
        }

        @Override
        public void drawString(String text, int x, int y, int color) {
            this.graphics.drawString(this.font, text, x, y, color, false);
        }

        @Override
        public void drawBoldString(String text, int x, int y, int color) {
            this.graphics.drawString(this.font, Component.literal(text).withStyle(ChatFormatting.BOLD),
                    x, y, color, false);
        }

        @Override
        public void enableScissor(int x1, int y1, int x2, int y2) {
            this.graphics.enableScissor(x1, y1, x2, y2);
        }

        @Override
        public void disableScissor() {
            this.graphics.disableScissor();
        }

        @Override
        public int blockHeight(GuideBookContent.Block block, int maxWidth) {
            return GuideBookRenderer.measure(this.font, block, maxWidth);
        }

        @Override
        public void drawBlock(GuideBookContent.Block block, int x, int y, int maxWidth) {
            GuideBookRenderer.draw(this.graphics, this.font, block, x, y, maxWidth);
        }

        @Override
        public List<FormattedCharSequence> split(String text, int maxWidth) {
            // 整章替换提示同样走手记的折行，避免中文里数字 / 英文后的空格把前面挤成一行
            return GuideBookRenderer.splitLines(this.font, text, maxWidth);
        }

        @Override
        public void drawLine(FormattedCharSequence line, int x, int y, int color) {
            this.graphics.drawString(this.font, line, x, y, color, false);
        }

        @Override
        public boolean hasIcon(String itemId) {
            return !GuideBookRenderer.stackOf(itemId).isEmpty();
        }

        @Override
        public void drawIcon(String itemId, int x, int y) {
            this.graphics.renderItem(GuideBookRenderer.stackOf(itemId), x, y);
        }

        @Override
        public void renderTooltip(String text, int mouseX, int mouseY) {
            this.graphics.renderTooltip(this.font, Component.literal(text), mouseX, mouseY);
        }
    }
}
