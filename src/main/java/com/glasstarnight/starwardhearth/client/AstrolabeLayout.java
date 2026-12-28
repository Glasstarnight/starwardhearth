package com.glasstarnight.starwardhearth.client;

/**
 * 占星仪界面的纯布局 / 命中计算：主分栏几何、矩形命中、列表行号、滚动夹取与滚轮方向。
 *
 * <p>从 {@link AstrolabeScreen} 拆出：不依赖 {@code Screen}、字体或绘制上下文，
 * 行列换算与边界条件可以在纯逻辑自测里直接断言；界面只负责把结果套回状态。</p>
 */
public final class AstrolabeLayout {

    /** 四周留白（像素）。 */
    public static final int MARGIN = 16;

    /** 列表行高（像素）。 */
    public static final int ROW_HEIGHT = 22;

    /** 右栏“加载更早记录”按钮高度（像素）：几何为它预留底部空间。 */
    public static final int HISTORY_MORE_HEIGHT = 18;

    /** 底部状态栏占用的高度（像素）。 */
    private static final int BOTTOM_PANEL_HEIGHT = 84;

    /** 左栏占可用宽度的比例（需求：70%）。 */
    private static final double LEFT_COLUMN_RATIO = 0.70D;

    /** 工具类，禁止实例化。 */
    private AstrolabeLayout() {
    }

    /**
     * 占星仪主布局几何（不含按钮位置）。
     *
     * @param leftX         左栏左边界
     * @param leftWidth     左栏宽
     * @param rightX        右栏左边界
     * @param rightWidth    右栏宽
     * @param contentTop    内容区顶部
     * @param contentBottom 内容区底部
     * @param bottomTop     底栏顶部
     * @param catalogTop    列表第一行顶部
     * @param listRows      一屏可见行数（至少 1）
     */
    public record Geometry(int leftX, int leftWidth, int rightX, int rightWidth,
                           int contentTop, int contentBottom, int bottomTop,
                           int catalogTop, int listRows) {
    }

    /**
     * 按窗口逻辑宽高算出主布局几何。
     *
     * @param width  窗口逻辑宽度
     * @param height 窗口逻辑高度
     * @return 主布局几何
     */
    public static Geometry geometry(int width, int height) {
        int leftX = MARGIN;
        int usable = Math.max(220, width - MARGIN * 3);
        int left = (int) Math.round(usable * LEFT_COLUMN_RATIO);
        // 右栏至少留 96 像素，否则历史坐标会挤成一团
        int leftWidth = Math.min(left, width - MARGIN * 2 - 96);
        int rightX = leftX + leftWidth + MARGIN;
        int rightWidth = Math.max(96, width - MARGIN - rightX);

        int contentTop = 44;
        int bottomTop = Math.max(contentTop + 70, height - BOTTOM_PANEL_HEIGHT);
        int contentBottom = bottomTop - 6;
        int catalogTop = contentTop + 24;
        // 左栏目录与右栏历史第一行对齐、行数一致；列表铺满可用高度，底部为右栏
        // “加载更早记录”按钮预留空间，超出部分用滚轮滚动
        int listRows = Math.max(1, (contentBottom - 4 - catalogTop - HISTORY_MORE_HEIGHT) / ROW_HEIGHT);
        return new Geometry(leftX, leftWidth, rightX, rightWidth, contentTop, contentBottom,
                bottomTop, catalogTop, listRows);
    }

    /**
     * 判断点是否落在矩形内（左 / 上包含，右 / 下不包含，与原实现一致）。
     *
     * @param mouseX 鼠标 X
     * @param mouseY 鼠标 Y
     * @param x      矩形左边界
     * @param y      矩形上边界
     * @param width  宽
     * @param height 高
     * @return 命中返回 {@code true}
     */
    public static boolean inRect(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    /**
     * 点击落在等行高列表里的哪一行。
     *
     * <p>先判定鼠标是否在列表矩形内（宽 × 一屏行数 × 行高），再按
     * “滚动偏移 + 鼠标相对顶部的行号”换算成列表下标；越界或没点中返回 {@code -1}。
     * 这与界面原先“先 inRect、再加滚动偏移、再检查下标范围”的判定等价。</p>
     *
     * @param mouseX      鼠标 X
     * @param mouseY      鼠标 Y
     * @param x           列表左边界
     * @param top         列表上边界
     * @param width       列表宽
     * @param rowHeight   行高
     * @param visibleRows 一屏可见行数
     * @param scroll      当前滚动行偏移
     * @param total       条目总数
     * @return 命中的列表下标；没有命中返回 {@code -1}
     */
    public static int clickedRow(double mouseX, double mouseY, int x, int top, int width,
                                 int rowHeight, int visibleRows, int scroll, int total) {
        if (!inRect(mouseX, mouseY, x, top, width, visibleRows * rowHeight)) {
            return -1;
        }
        int index = scroll + (int) ((mouseY - top) / rowHeight);
        if (index < 0 || index >= total) {
            return -1;
        }
        return index;
    }

    /**
     * 滚轮方向 → 列表滚动方向（向上滚看更上面的条目，即偏移 -1）。
     *
     * @param delta 滚轮增量
     * @return -1 / 0 / 1
     */
    public static int wheelDirection(double delta) {
        return delta > 0 ? -1 : (delta < 0 ? 1 : 0);
    }

    /**
     * 把滚动行偏移夹到合法范围（0 ~ 总数减一屏行数）。
     *
     * @param scroll 偏移（行）
     * @param total  条目总数
     * @param rows   一屏行数
     * @return 合法偏移
     */
    public static int clampScroll(int scroll, int total, int rows) {
        int max = Math.max(0, total - Math.max(1, rows));
        return Math.max(0, Math.min(scroll, max));
    }
}
