package com.glasstarnight.starwardhearth.client.book;

import java.util.ArrayList;
import java.util.List;

/**
 * 星引手记的布局、命中与滚动计算（纯逻辑，从 {@link GuideBookScreen} 拆出）。
 *
 * <p>只收「面板与左右栏摆在哪」「首页章按钮格子摆在哪、点到了哪一格」「目录行命中」
 * 「三处滚动量怎么夹取、如何保证当前节可见」这些不需要 Minecraft 的判定；原版控件、
 * 绘制与内容加载仍在界面里。尺寸或边界写错不会编译报错，只会让按钮跑到面板外或
 * 点错章节，因此抽出来供纯逻辑断言锁定。</p>
 */
public final class GuideBookLayout {
    /** 面板最大宽度（GUI 像素）。2026-11-14 从 320 加宽到 400：首页右页需要放 4 列章按钮。 */
    public static final int PANEL_MAX_WIDTH = 400;

    /** 面板最大高度（GUI 像素）。 */
    public static final int PANEL_MAX_HEIGHT = 200;

    /** 面板内边距。 */
    public static final int PADDING = 8;

    /** 顶部标题行高度（书名 / 返回按钮 / 章内节标题共用）。 */
    public static final int HEADER_HEIGHT = 14;

    /** 底栏高度（含按钮与页码）。 */
    public static final int FOOTER_HEIGHT = 20;

    /** 左右栏之间的间距。 */
    public static final int COLUMN_GAP = 8;

    /** 目录行高。 */
    public static final int NAV_ROW_HEIGHT = 10;

    /** 正文滚动步长（像素 / 一次滚轮）。 */
    public static final int SCROLL_STEP = 18;

    /** 章内左上角「‹ 目录」按钮的宽度与高度。 */
    public static final int BACK_WIDTH = 40;
    public static final int BACK_HEIGHT = 12;

    /** 首页右页章按钮的列数、间距与边长（正方形，只有图标本身的空间）。 */
    public static final int CHAPTER_COLUMNS = 4;
    public static final int CHAPTER_GAP = 4;
    public static final int CHAPTER_SIZE = 24;

    /** 右页窄于这个宽度时章按钮退回两列，避免按钮溢出右页。 */
    public static final int WIDE_PAGE_MIN_WIDTH = 150;

    /** 窄右页使用的章按钮列数。 */
    public static final int NARROW_CHAPTER_COLUMNS = 2;

    /** 工具类，禁止实例化。 */
    private GuideBookLayout() {
    }

    /**
     * 按窗口尺寸算出的面板与分栏边界。
     *
     * @param panelLeft      面板左边界
     * @param panelTop       面板上边界
     * @param panelRight     面板右边界（不含）
     * @param panelBottom    面板下边界（不含）
     * @param sidebarX       左栏左边界
     * @param sidebarWidth   左栏宽度
     * @param sidebarTop     目录第一行的 Y
     * @param contentX       右栏正文左边界
     * @param contentWidth   右栏正文宽度
     * @param contentTop     右栏正文上边界
     * @param contentBottom  右栏正文下边界（不含）
     * @param homeLeftX      首页左页左边界
     * @param homeLeftWidth  首页左页宽度
     * @param homeRightX     首页右页左边界
     * @param homeRightWidth 首页右页宽度
     * @param homeLeftTop    首页左页内容起始 Y
     * @param homeRightTop   首页右页按钮起始 Y
     */
    public record Geometry(int panelLeft, int panelTop, int panelRight, int panelBottom,
                           int sidebarX, int sidebarWidth, int sidebarTop,
                           int contentX, int contentWidth, int contentTop, int contentBottom,
                           int homeLeftX, int homeLeftWidth, int homeRightX, int homeRightWidth,
                           int homeLeftTop, int homeRightTop) {
    }

    /**
     * 首页右页的一个章按钮格子。
     *
     * @param chapterIndex 章索引（从 1 开始，第 0 章在左页）
     * @param x            左边界
     * @param y            上边界
     * @param width        宽
     * @param height       高
     */
    public record ChapterCell(int chapterIndex, int x, int y, int width, int height) {
    }

    /**
     * 按窗口尺寸计算面板、左右栏与首页两页的边界。
     *
     * @param width  窗口宽（GUI 像素）
     * @param height 窗口高（GUI 像素）
     * @return 全部几何边界
     */
    public static Geometry build(int width, int height) {
        int panelWidth = Math.min(PANEL_MAX_WIDTH, Math.max(120, width - 20));
        int panelHeight = Math.min(PANEL_MAX_HEIGHT, Math.max(100, height - 20));
        int panelLeft = (width - panelWidth) / 2;
        int panelTop = (height - panelHeight) / 2;
        int panelRight = panelLeft + panelWidth;
        int panelBottom = panelTop + panelHeight;

        int sidebarX = panelLeft + PADDING;
        int sidebarWidth = Math.max(64, Math.round(panelWidth / 3.0F));
        int sidebarTop = panelTop + PADDING + HEADER_HEIGHT;
        int contentX = sidebarX + sidebarWidth + COLUMN_GAP;
        // 右侧留 6px 给滚动条，正文不会压到条上
        int contentWidth = Math.max(40, panelRight - PADDING - 6 - contentX);
        int contentTop = sidebarTop;
        int contentBottom = panelBottom - PADDING - FOOTER_HEIGHT;

        // 首页：左右各占一半（像翻开的书），中间是书脊分隔线
        int homeLeftX = panelLeft + PADDING;
        int homeLeftWidth = Math.max(40, (panelWidth - PADDING * 2 - COLUMN_GAP) / 2);
        int homeRightX = homeLeftX + homeLeftWidth + COLUMN_GAP;
        int homeRightWidth = homeLeftWidth;
        int homeLeftTop = panelTop + PADDING + HEADER_HEIGHT;
        int homeRightTop = homeLeftTop;

        return new Geometry(panelLeft, panelTop, panelRight, panelBottom,
                sidebarX, sidebarWidth, sidebarTop,
                contentX, contentWidth, contentTop, contentBottom,
                homeLeftX, homeLeftWidth, homeRightX, homeRightWidth,
                homeLeftTop, homeRightTop);
    }

    /**
     * 生成首页右页的章按钮格子：跳过第 0 章（它已经在左页展示），正方形格子横竖都居中。
     *
     * @param chapterCount    全书章数
     * @param homeRightX      首页右页左边界
     * @param homeRightWidth  首页右页宽度
     * @param homeRightTop    首页右页内容起始 Y
     * @param contentBottom   右栏正文下边界（不含；首页右页也以它作为可视区底部）
     * @return 章按钮格子（按章索引升序；没有可进入的章时为空）
     */
    public static List<ChapterCell> buildChapterCells(int chapterCount, int homeRightX,
                                                      int homeRightWidth, int homeRightTop,
                                                      int contentBottom) {
        if (chapterCount <= 1) {
            return List.of();
        }
        int columns = homeRightWidth >= WIDE_PAGE_MIN_WIDTH ? CHAPTER_COLUMNS : NARROW_CHAPTER_COLUMNS;
        int rows = (chapterCount - 1 + columns - 1) / columns;
        // 正方形格子：4 列 24px + 3 个 4px 间距 = 108px，横向在右页居中
        int gridWidth = columns * CHAPTER_SIZE + (columns - 1) * CHAPTER_GAP;
        int gridHeight = rows * CHAPTER_SIZE + (rows - 1) * CHAPTER_GAP;
        int startX = homeRightX + Math.max(0, (homeRightWidth - gridWidth) / 2);
        // 纵向也在右页可视区内居中（标题固定在顶部，按钮组居中，上下留白对称）
        int availableHeight = contentBottom - homeRightTop;
        int startY = homeRightTop + Math.max(0, (availableHeight - gridHeight) / 2);
        List<ChapterCell> cells = new ArrayList<>();
        for (int index = 1; index < chapterCount; index++) {
            int column = (index - 1) % columns;
            int row = (index - 1) / columns;
            int x = startX + column * (CHAPTER_SIZE + CHAPTER_GAP);
            int y = startY + row * (CHAPTER_SIZE + CHAPTER_GAP);
            cells.add(new ChapterCell(index, x, y, CHAPTER_SIZE, CHAPTER_SIZE));
        }
        return List.copyOf(cells);
    }

    /**
     * 判断一个点是否落在某个矩形内（左 / 上包含，右 / 下不包含）。
     *
     * @param mouseX 鼠标 X
     * @param mouseY 鼠标 Y
     * @param x      矩形左边界
     * @param y      矩形上边界
     * @param width  宽
     * @param height 高
     * @return 命中返回 {@code true}
     */
    public static boolean inside(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    /**
     * 找鼠标命中的章按钮。
     *
     * @param cells  首页章按钮格子
     * @param mouseX 鼠标 X
     * @param mouseY 鼠标 Y
     * @return 章索引；没有命中返回 -1
     */
    public static int chapterAt(List<ChapterCell> cells, double mouseX, double mouseY) {
        for (ChapterCell cell : cells) {
            if (inside(mouseX, mouseY, cell.x(), cell.y(), cell.width(), cell.height())) {
                return cell.chapterIndex();
            }
        }
        return -1;
    }

    /**
     * 鼠标位置命中的目录行。
     *
     * @param mouseX       鼠标 X
     * @param mouseY       鼠标 Y
     * @param sidebarX     左栏左边界
     * @param sidebarWidth 左栏宽度
     * @param sidebarTop   目录第一行的 Y
     * @param contentBottom 右栏正文下边界（不含；目录也以它作为可视区底部）
     * @param sidebarScroll 目录滚动偏移（行）
     * @param navRowCount  当前目录总行数
     * @return 导航行索引；不在目录区 / 行越界时返回 -1
     */
    public static int navRowAt(double mouseX, double mouseY, int sidebarX, int sidebarWidth,
                               int sidebarTop, int contentBottom, int sidebarScroll, int navRowCount) {
        if (mouseX < sidebarX - 2 || mouseX >= sidebarX + sidebarWidth
                || mouseY < sidebarTop || mouseY >= contentBottom) {
            return -1;
        }
        int offset = (int) ((mouseY - sidebarTop) / NAV_ROW_HEIGHT);
        int rowIndex = sidebarScroll + offset;
        return rowIndex >= 0 && rowIndex < navRowCount ? rowIndex : -1;
    }

    /**
     * 目录区一屏能显示的行数（至少按 1 行算，避免除零 / 负数）。
     *
     * @param sidebarTop    目录第一行的 Y
     * @param contentBottom 可视区下边界（不含）
     * @return 可见行数
     */
    public static int visibleNavRows(int sidebarTop, int contentBottom) {
        return Math.max(1, (contentBottom - sidebarTop) / NAV_ROW_HEIGHT);
    }

    /**
     * 把目录滚动偏移夹到合法范围。
     *
     * @param scroll     偏移（行）
     * @param navRowCount 目录总行数
     * @param visibleRows 可见行数（小于 1 时按 1 行算）
     * @return 合法偏移
     */
    public static int clampSidebarScroll(int scroll, int navRowCount, int visibleRows) {
        int max = Math.max(0, navRowCount - Math.max(1, visibleRows));
        return Math.max(0, Math.min(scroll, max));
    }

    /**
     * 把右栏滚动偏移夹到合法范围。
     *
     * @param scroll        偏移（像素）
     * @param contentHeight 当前节正文总高度
     * @param contentTop    右栏正文上边界
     * @param contentBottom 右栏正文下边界（不含）
     * @return 合法偏移
     */
    public static int clampContentScroll(int scroll, int contentHeight, int contentTop, int contentBottom) {
        int visible = contentBottom - contentTop;
        int max = Math.max(0, contentHeight - visible);
        return Math.max(0, Math.min(scroll, max));
    }

    /**
     * 把首页左页滚动偏移夹到合法范围。
     *
     * @param scroll        偏移（像素）
     * @param homeHeight    首页左页内容总高度
     * @param contentBottom 可视区下边界（不含）
     * @param homeLeftTop   首页左页内容起始 Y
     * @return 合法偏移
     */
    public static int clampHomeScroll(int scroll, int homeHeight, int contentBottom, int homeLeftTop) {
        int visible = contentBottom - homeLeftTop;
        int max = Math.max(0, homeHeight - visible);
        return Math.max(0, Math.min(scroll, max));
    }

    /**
     * 让目录滚动到当前节那一行可见：先上 / 下翻页式调整，再夹到合法范围。
     *
     * @param sidebarScroll 当前目录滚动偏移（行）
     * @param row           当前节对应的目录行索引（小于 0 表示当前目录里没有它，不做调整）
     * @param visibleRows   可见行数
     * @param navRowCount   目录总行数
     * @return 调整后的合法滚动偏移
     */
    public static int ensureSidebarScroll(int sidebarScroll, int row, int visibleRows, int navRowCount) {
        if (row < 0) {
            return sidebarScroll;
        }
        int rows = Math.max(1, visibleRows);
        int next = sidebarScroll;
        if (row < next) {
            next = row;
        } else if (row >= next + rows) {
            next = row - rows + 1;
        }
        return clampSidebarScroll(next, navRowCount, rows);
    }

    /**
     * 滚轮增量换算成滚动方向：向上滚（正数）让内容往上滚（返回 -1），向下滚返回 1。
     *
     * @param delta 滚轮增量（正值向上）
     * @return -1 / 1 / 0
     */
    public static int scrollDirection(double delta) {
        return delta > 0 ? -1 : (delta < 0 ? 1 : 0);
    }
}
