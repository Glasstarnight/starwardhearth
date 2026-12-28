package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.client.AstrolabeLayout.Geometry;
import com.glasstarnight.starwardhearth.network.AstrolabeSearchResultMessage;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * 占星仪界面的绘制调度（从 {@link AstrolabeScreen} 拆出）。
 *
 * <p>文字内容与显示名仍由界面决定（需要 {@code I18n} 与当前语言），这里只负责
 * “在哪画、用什么颜色、截断到多宽”。绘制走薄绘制接口 {@link Surface}：生产实现是包住
 * {@code GuiGraphics} 与字体的适配器，纯逻辑测试用记录型实现断言调用坐标、颜色与文本。</p>
 */
public final class AstrolabeRender {

    /** 小字（模组名 / 维度名）的缩放比例。 */
    private static final float SMALL_TEXT_SCALE = 0.7F;

    /** 悬停说明的折行宽度（像素）。 */
    private static final int TOOLTIP_WIDTH = 190;

    /** 行 hover 底色。 */
    private static final int ROW_HOVER = 0x30FFFFFF;

    /** 行选中底色。 */
    private static final int ROW_SELECTED = 0x509FC7FF;

    /** 标题颜色。 */
    private static final int TITLE_COLOR = 0xFFFFFF;

    /** 次要文字颜色。 */
    private static final int LABEL_COLOR = 0xA0A0A0;

    /** 提示文字颜色。 */
    private static final int HINT_COLOR = 0x808080;

    /** 进度 / 强调色（与配置界面的服务端组一致）。 */
    private static final int ACCENT_COLOR = 0x9FC7FF;

    /** 命中结果颜色。 */
    private static final int FOUND_COLOR = 0x7CFC9A;

    /** 错误颜色。 */
    private static final int ERROR_COLOR = 0xFF8080;

    /** 进度条填充色（搜索中）。 */
    private static final int BAR_ACTIVE_COLOR = 0xFF9FC7FF;

    /** 进度条填充色（已完成 / 空闲）。 */
    private static final int BAR_IDLE_COLOR = 0xFF6FA37A;

    /** 工具类，禁止实例化。 */
    private AstrolabeRender() {
    }

    /**
     * 目录里的一行：显示名 + 命名空间小字。
     *
     * @param name      当前语言的显示名
     * @param namespace 命名空间
     */
    public record CatalogRow(String name, String namespace) {
    }

    /**
     * 历史列表的一行：坐标 + 维度小字。
     *
     * @param coords    坐标文本（如 {@code X 100, Z 200}）
     * @param dimension 当前语言的维度显示名
     */
    public record HistoryRow(String coords, String dimension) {
    }

    /**
     * 薄绘制接口：把量宽 / 切行 / 绘制与渲染上下文隔开。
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
         * 按最大宽度切行。
         *
         * @param text     文本组件
         * @param maxWidth 每行最大宽度
         * @return 切好的可视行
         */
        List<FormattedCharSequence> split(Component text, int maxWidth);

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
         * 画一行带阴影文本。
         *
         * @param text  文本
         * @param x     x
         * @param y     y
         * @param color 颜色
         */
        void drawString(String text, int x, int y, int color);

        /**
         * 画一行缩放小字（无阴影）。
         *
         * @param text  文本
         * @param x     x
         * @param y     y
         * @param color 颜色
         */
        void drawSmall(String text, int x, int y, int color);

        /**
         * 画悬停说明。
         *
         * @param lines  已折好的行
         * @param mouseX 鼠标 X
         * @param mouseY 鼠标 Y
         */
        void renderTooltip(List<FormattedCharSequence> lines, int mouseX, int mouseY);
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
     * 画顶部标题与星引等级 / 搜索半径。
     *
     * @param surface  绘制接口
     * @param geometry 主布局几何
     * @param title    标题文本
     * @param level    等级 / 半径文本
     */
    public static void drawHeader(Surface surface, Geometry geometry, String title, String level) {
        surface.drawString(title, geometry.leftX(), 8, TITLE_COLOR);
        surface.drawString(level, geometry.leftX(), 26, LABEL_COLOR);
    }

    /**
     * 画左右栏之间的细分隔线。
     *
     * @param surface  绘制接口
     * @param geometry 主布局几何
     */
    public static void drawSeparator(Surface surface, Geometry geometry) {
        int x = geometry.rightX() - AstrolabeLayout.MARGIN / 2;
        surface.fill(x, geometry.contentTop(), x + 1, geometry.contentBottom(), 0x30FFFFFF);
    }

    /**
     * 画左栏目录：列表、选中 / 悬停底色、命名空间小字与滚动条。
     *
     * @param surface       绘制接口
     * @param geometry      主布局几何
     * @param rows          已按当前模式与过滤文本排好的行
     * @param selectedIndex 选中行下标（没有选中为 -1）
     * @param scroll        滚动行偏移
     * @param mouseX        鼠标 X
     * @param mouseY        鼠标 Y
     * @param emptyText     空目录提示
     */
    public static void drawCatalog(Surface surface, Geometry geometry, List<CatalogRow> rows,
                                   int selectedIndex, int scroll, int mouseX, int mouseY,
                                   String emptyText) {
        if (rows.isEmpty()) {
            surface.drawString(emptyText, geometry.leftX() + 2, geometry.catalogTop() + 4, HINT_COLOR);
            return;
        }
        int listRows = geometry.listRows();
        for (int i = 0; i < listRows; i++) {
            int index = scroll + i;
            if (index >= rows.size()) {
                break;
            }
            CatalogRow row = rows.get(index);
            int rowY = geometry.catalogTop() + i * AstrolabeLayout.ROW_HEIGHT;
            boolean selected = index == selectedIndex;
            boolean hovered = AstrolabeLayout.inRect(mouseX, mouseY, geometry.leftX(), rowY,
                    geometry.leftWidth(), AstrolabeLayout.ROW_HEIGHT - 2);
            if (selected) {
                surface.fill(geometry.leftX(), rowY, geometry.leftX() + geometry.leftWidth(),
                        rowY + AstrolabeLayout.ROW_HEIGHT - 2, ROW_SELECTED);
            } else if (hovered) {
                surface.fill(geometry.leftX(), rowY, geometry.leftX() + geometry.leftWidth(),
                        rowY + AstrolabeLayout.ROW_HEIGHT - 2, ROW_HOVER);
            }
            int namespaceWidth = smallWidth(surface, row.namespace());
            String name = ellipsize(surface, row.name(),
                    Math.max(10, geometry.leftWidth() - namespaceWidth - 14));
            surface.drawString(name, geometry.leftX() + 4, rowY + 6,
                    selected ? ACCENT_COLOR : TITLE_COLOR);
            surface.drawSmall(row.namespace(),
                    geometry.leftX() + geometry.leftWidth() - namespaceWidth - 6, rowY + 8, HINT_COLOR);
        }
        drawScrollbar(surface, geometry.leftX() + geometry.leftWidth(), geometry.catalogTop(),
                listRows, rows.size(), scroll);
    }

    /**
     * 画右栏历史：标题、坐标行、维度小字与滚动条。
     *
     * @param surface       绘制接口
     * @param geometry      主布局几何
     * @param title         右栏标题
     * @param rows          当前目标的历史行
     * @param selectedIndex 选中行下标（没有选中为 -1）
     * @param scroll        滚动行偏移
     * @param mouseX        鼠标 X
     * @param mouseY        鼠标 Y
     * @param emptyText     空历史提示
     */
    public static void drawHistory(Surface surface, Geometry geometry, String title,
                                   List<HistoryRow> rows, int selectedIndex, int scroll,
                                   int mouseX, int mouseY, String emptyText) {
        surface.drawString(ellipsize(surface, title, geometry.rightWidth() - 4),
                geometry.rightX(), geometry.contentTop(), LABEL_COLOR);
        if (rows.isEmpty()) {
            surface.drawString(ellipsize(surface, emptyText, geometry.rightWidth() - 4),
                    geometry.rightX() + 2, geometry.catalogTop() + 2, HINT_COLOR);
            return;
        }
        int listRows = geometry.listRows();
        for (int i = 0; i < listRows; i++) {
            int index = scroll + i;
            if (index >= rows.size()) {
                break;
            }
            HistoryRow row = rows.get(index);
            int rowY = geometry.catalogTop() + i * AstrolabeLayout.ROW_HEIGHT;
            boolean selected = index == selectedIndex;
            boolean hovered = AstrolabeLayout.inRect(mouseX, mouseY, geometry.rightX(), rowY,
                    geometry.rightWidth(), AstrolabeLayout.ROW_HEIGHT - 2);
            if (selected) {
                surface.fill(geometry.rightX(), rowY, geometry.rightX() + geometry.rightWidth(),
                        rowY + AstrolabeLayout.ROW_HEIGHT - 2, ROW_SELECTED);
            } else if (hovered) {
                surface.fill(geometry.rightX(), rowY, geometry.rightX() + geometry.rightWidth(),
                        rowY + AstrolabeLayout.ROW_HEIGHT - 2, ROW_HOVER);
            }
            surface.drawString(ellipsize(surface, row.coords(), geometry.rightWidth() - 8),
                    geometry.rightX() + 4, rowY + 3, selected ? ACCENT_COLOR : TITLE_COLOR);
            surface.drawSmall(ellipsizeSmall(surface, row.dimension(), geometry.rightWidth() - 8),
                    geometry.rightX() + 4, rowY + 13, HINT_COLOR);
        }
        drawScrollbar(surface, geometry.rightX() + geometry.rightWidth(), geometry.catalogTop(),
                listRows, rows.size(), scroll);
    }

    /**
     * 画底栏：状态文字、进度条与最近结果。
     *
     * @param surface         绘制接口
     * @param geometry        主布局几何
     * @param windowWidth     窗口逻辑宽度
     * @param status          搜索状态文本
     * @param searching       是否搜索中（决定状态色与进度条颜色）
     * @param progressPercent 进度条百分比
     * @param recentText      最近结果文本
     * @param resultStatus    最近结果状态（决定最近结果颜色）
     */
    public static void drawBottomBar(Surface surface, Geometry geometry, int windowWidth,
                                     String status, boolean searching, int progressPercent,
                                     String recentText, int resultStatus) {
        int leftX = geometry.leftX();
        int bottomTop = geometry.bottomTop();
        surface.fill(leftX, bottomTop - 3, windowWidth - AstrolabeLayout.MARGIN,
                bottomTop - 2, 0x40FFFFFF);

        int statusColor = searching ? ACCENT_COLOR : LABEL_COLOR;
        surface.drawString(ellipsize(surface, status, windowWidth - AstrolabeLayout.MARGIN * 2),
                leftX, bottomTop, statusColor);

        int barTop = bottomTop + 13;
        int barRight = windowWidth - AstrolabeLayout.MARGIN;
        surface.fill(leftX, barTop, barRight, barTop + 5, 0x40000000);
        int percent = Math.min(100, Math.max(0, progressPercent));
        if (percent > 0) {
            int filled = (barRight - leftX) * percent / 100;
            surface.fill(leftX, barTop, leftX + filled, barTop + 5,
                    searching ? BAR_ACTIVE_COLOR : BAR_IDLE_COLOR);
        }

        surface.drawString(ellipsize(surface, recentText, windowWidth - AstrolabeLayout.MARGIN * 2),
                leftX, bottomTop + 23, recentColor(resultStatus));
    }

    /**
     * 画折行悬停说明。
     *
     * @param surface 绘制接口
     * @param text    说明文本
     * @param mouseX  鼠标 X
     * @param mouseY  鼠标 Y
     */
    public static void drawTooltip(Surface surface, Component text, int mouseX, int mouseY) {
        List<FormattedCharSequence> lines = new ArrayList<>(surface.split(text, TOOLTIP_WIDTH));
        surface.renderTooltip(lines, mouseX, mouseY);
    }

    /**
     * 最近一次结果的颜色。
     *
     * @param resultStatus 结果状态（-1 = 还没搜过）
     * @return 颜色
     */
    public static int recentColor(int resultStatus) {
        if (resultStatus == AstrolabeSearchResultMessage.STATUS_FOUND) {
            return FOUND_COLOR;
        }
        if (resultStatus < 0
                || resultStatus == AstrolabeSearchResultMessage.STATUS_NOT_FOUND
                || resultStatus == AstrolabeSearchResultMessage.STATUS_CANCELLED) {
            return LABEL_COLOR;
        }
        return ERROR_COLOR;
    }

    /**
     * 按像素宽度截断文字。
     *
     * @param surface 绘制接口
     * @param text    原始文字
     * @param width   允许宽度
     * @return 截断后的文字
     */
    public static String ellipsize(Surface surface, String text, int width) {
        if (width <= 0 || surface.width(text) <= width) {
            return text;
        }
        String ellipsis = "...";
        return surface.substrByWidth(text, Math.max(0, width - surface.width(ellipsis))) + ellipsis;
    }

    /**
     * 按像素宽度截断小字（宽度按缩放后的显示宽度算）。
     *
     * @param surface    绘制接口
     * @param text       原始文字
     * @param pixelWidth 允许的显示宽度
     * @return 截断后的文字
     */
    public static String ellipsizeSmall(Surface surface, String text, int pixelWidth) {
        int allowed = Math.max(0, Math.round(pixelWidth / SMALL_TEXT_SCALE));
        if (surface.width(text) <= allowed) {
            return text;
        }
        return surface.substrByWidth(text, Math.max(0, allowed - surface.width("..."))) + "...";
    }

    /**
     * 小字在屏幕上的实际宽度。
     *
     * @param surface 绘制接口
     * @param text    文字
     * @return 像素宽度
     */
    private static int smallWidth(Surface surface, String text) {
        return Math.max(1, Math.round(surface.width(text) * SMALL_TEXT_SCALE));
    }

    /**
     * 画列表右缘的滚动条（一屏放得下时不画）。
     *
     * @param surface  绘制接口
     * @param right    栏右边界
     * @param top      列表顶部
     * @param listRows 一屏行数
     * @param total    条目总数
     * @param scroll   当前滚动行偏移
     */
    private static void drawScrollbar(Surface surface, int right, int top, int listRows,
                                      int total, int scroll) {
        // 几何交给 Scrollbar：界面命中滚动条时用的是同一套公式，画的位置与能拖的位置不会对不上
        Scrollbar.Track track = Scrollbar.track(right - 3, 2, top, listRows * AstrolabeLayout.ROW_HEIGHT,
                listRows, total, scroll, 12);
        if (track == null) {
            return;
        }
        surface.fill(track.x(), track.top(), track.x() + track.width(), track.top() + track.height(),
                0x40000000);
        surface.fill(track.x(), track.thumbY(), track.x() + track.width(),
                track.thumbY() + track.thumbHeight(), 0x80FFFFFF);
    }

    /**
     * 原版渲染上下文适配器：把 {@link Surface} 转发给 {@link GuiGraphics} 与字体。
     */
    private static final class GuiSurface implements Surface {

        /** 原版绘制上下文。 */
        private final GuiGraphics graphics;

        /** 原版字体。 */
        private final Font font;

        /**
         * 绑定一次渲染上下文的适配器。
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
            return font.width(text);
        }

        @Override
        public String substrByWidth(String text, int maxWidth) {
            return font.plainSubstrByWidth(text, maxWidth);
        }

        @Override
        public List<FormattedCharSequence> split(Component text, int maxWidth) {
            return font.split(text, maxWidth);
        }

        @Override
        public void fill(int x1, int y1, int x2, int y2, int color) {
            graphics.fill(x1, y1, x2, y2, color);
        }

        @Override
        public void drawString(String text, int x, int y, int color) {
            graphics.drawString(font, text, x, y, color);
        }

        @Override
        public void drawSmall(String text, int x, int y, int color) {
            graphics.pose().pushPose();
            graphics.pose().translate(x, y, 0.0F);
            graphics.pose().scale(SMALL_TEXT_SCALE, SMALL_TEXT_SCALE, 1.0F);
            graphics.drawString(font, text, 0, 0, color, false);
            graphics.pose().popPose();
        }

        @Override
        public void renderTooltip(List<FormattedCharSequence> lines, int mouseX, int mouseY) {
            graphics.renderTooltip(font, lines, mouseX, mouseY);
        }
    }
}
