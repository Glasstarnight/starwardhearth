package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.client.StarCoreHoverContent.Row;
import com.glasstarnight.starwardhearth.client.StarCoreHoverLayout.Line;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 星核悬停框的绘制调度（从 {@link StarCoreHoverHud} 拆出）。
 *
 * <p>这里只依赖薄绘制接口 {@link Surface}：量文本宽度、切行、填充背景 / 边框、画物品图标、
 * 画文本。生产实现是包住 {@link GuiGraphics} 与 {@code Font} 的适配器；纯逻辑测试传入
 * 记录型实现，就能断言调用坐标、颜色与文本，而不启动游戏。排版算法与
 * {@link StarCoreHoverLayout} 一致，不在这里重新发明换行或限高规则。</p>
 */
public final class StarCoreHoverRender {

    /** 框与准星的间距。 */
    private static final int CURSOR_GAP = 12;

    /** 框内边距。 */
    private static final int PADDING = 4;

    /** 行间距。 */
    private static final int LINE_GAP = 1;

    /** 图标尺寸（原版物品图标 16×16）。 */
    private static final int ICON_SIZE = 16;

    /** 图标与名字的间距。 */
    private static final int ICON_GAP = 4;

    /** 行尾提示（如「风味玩法已停用」）与主文本的最小间距。 */
    private static final int TAIL_GAP = 8;

    /** 正文单行宽度上限：再长就换行，避免一句话把框拉出屏幕。 */
    private static final int MAX_TEXT_WIDTH = 240;

    /** 正文单行宽度下限：窗口再窄也至少留这么多，免得每行只剩两三个字。 */
    private static final int MIN_TEXT_WIDTH = 80;

    /** 背景色：原版 tooltip 的深紫黑半透明底。 */
    private static final int BACKGROUND_COLOR = 0xF0100010;

    /** 边框色：原版 tooltip 边框的蓝紫色（半透明）。 */
    private static final int BORDER_COLOR = 0x505000FF;

    /** 工具类，禁止实例化。 */
    private StarCoreHoverRender() {
    }

    /**
     * 薄绘制接口：把量宽 / 切行 / 绘制与 Minecraft 的渲染上下文隔开。
     *
     * <p>测试用的记录型实现只要照实记录调用，不必初始化字体或 GPU。</p>
     */
    public interface Surface {

        /**
         * 一行文本的高度。
         *
         * @return 字高（逻辑像素）
         */
        int textHeight();

        /**
         * 按最大宽度切行。
         *
         * @param text     文本
         * @param maxWidth 每行最大宽度
         * @return 切好的可视行
         */
        List<FormattedCharSequence> split(Component text, int maxWidth);

        /**
         * 已格式化文本的宽度。
         *
         * @param text 文本片段
         * @return 宽度（逻辑像素）
         */
        int width(FormattedCharSequence text);

        /**
         * 翻译组件的宽度（行尾提示用）。
         *
         * @param text 文本组件
         * @return 宽度（逻辑像素）
         */
        int width(Component text);

        /**
         * 填充矩形。
         *
         * @param x1    左边界
         * @param y1    上边界
         * @param x2    右边界（不含）
         * @param y2    下边界（不含）
         * @param color 颜色（ARGB）
         */
        void fill(int x1, int y1, int x2, int y2, int color);

        /**
         * 画物品图标。
         *
         * @param icon 物品栈
         * @param x    左上角 x
         * @param y    左上角 y
         */
        void renderItem(ItemStack icon, int x, int y);

        /**
         * 画已格式化文本。
         *
         * @param text   文本片段
         * @param x      x
         * @param y      y
         * @param color  颜色（ARGB）
         * @param shadow 是否带阴影
         */
        void drawText(FormattedCharSequence text, int x, int y, int color, boolean shadow);

        /**
         * 画翻译组件。
         *
         * @param text   文本组件
         * @param x      x
         * @param y      y
         * @param color  颜色（ARGB）
         * @param shadow 是否带阴影
         */
        void drawText(Component text, int x, int y, int color, boolean shadow);
    }

    /**
     * 用真实渲染上下文构造绘制接口。
     *
     * @param graphics 原版绘制上下文
     * @param font     字体（量宽与切行）
     * @return 绘制接口
     */
    public static Surface ofGui(GuiGraphics graphics, Font font) {
        return new GuiSurface(graphics, font);
    }

    /**
     * 把行列表画成原版 tooltip 风格的小方框。
     *
     * <p>位置：准星**右侧、垂直居中**；右边放不下翻到左侧，上下越界时夹回屏幕内。
     * 宽度按 {@link #MAX_TEXT_WIDTH} 换行、高度按屏幕可用高度截断，保证框永远不出屏。</p>
     *
     * @param surface   绘制接口
     * @param rows      逻辑行
     * @param guiWidth  窗口逻辑宽度
     * @param guiHeight 窗口逻辑高度
     */
    public static void draw(Surface surface, List<Row> rows, int guiWidth, int guiHeight) {
        int textHeight = surface.textHeight();
        int iconHeight = Math.max(ICON_SIZE, textHeight);

        // 正文可用宽度：先扣掉准星间距与内边距，再夹在上下限之间
        int innerWidth = StarCoreHoverLayout.innerWidth(guiWidth, CURSOR_GAP, PADDING,
                MIN_TEXT_WIDTH, MAX_TEXT_WIDTH);
        List<Line> lines = StarCoreHoverLayout.splitRows(rows, innerWidth, ICON_SIZE + ICON_GAP,
                surface::split);
        int budget = StarCoreHoverLayout.heightBudget(guiHeight, PADDING, textHeight);
        VisibleLines limited = limitHeight(surface, lines, budget);

        // 先算宽度：图标行额外算图标与间距，续行算缩进，标题行算行尾提示
        int contentWidth = 0;
        for (Line line : limited.lines()) {
            int width = line.indent()
                    + (line.icon() == null ? 0 : ICON_SIZE + ICON_GAP)
                    + surface.width(line.text());
            if (line.tail() != null) {
                width += TAIL_GAP + surface.width(line.tail());
            }
            contentWidth = Math.max(contentWidth, width);
        }
        int logicalWidth = contentWidth + PADDING * 2;
        int logicalHeight = limited.contentHeight() + PADDING * 2
                + (limited.hidden() > 0 ? LINE_GAP + textHeight : 0);

        // 默认在准星右侧、垂直居中；右边放不下翻到左侧，再整体夹回屏幕内
        StarCoreHoverLayout.Placed placed = StarCoreHoverLayout.placeBox(guiWidth, guiHeight,
                logicalWidth, logicalHeight, CURSOR_GAP);
        int x = placed.x();
        int y = placed.y();

        // 原版 tooltip 底色 + 1px 蓝紫边框
        surface.fill(x, y, x + logicalWidth, y + logicalHeight, BACKGROUND_COLOR);
        surface.fill(x, y, x + logicalWidth, y + 1, BORDER_COLOR);
        surface.fill(x, y + logicalHeight - 1, x + logicalWidth, y + logicalHeight, BORDER_COLOR);
        surface.fill(x, y, x + 1, y + logicalHeight, BORDER_COLOR);
        surface.fill(x + logicalWidth - 1, y, x + logicalWidth, y + logicalHeight, BORDER_COLOR);

        int rowY = y + PADDING;
        for (Line line : limited.lines()) {
            int rowHeight = line.icon() != null ? iconHeight : textHeight;
            int textX = x + PADDING + line.indent();
            ItemStack icon = line.icon();
            if (icon != null) {
                surface.renderItem(icon, x + PADDING, rowY + (rowHeight - ICON_SIZE) / 2);
                textX = x + PADDING + ICON_SIZE + ICON_GAP;
            }
            int textY = rowY + (rowHeight - textHeight) / 2;
            surface.drawText(line.text(), textX, textY, line.color(), true);
            if (line.tail() != null) {
                // 行尾提示靠右对齐到框内右边界：视觉上就是“标题行右侧那一截提示”
                int tailX = x + logicalWidth - PADDING - surface.width(line.tail());
                surface.drawText(line.tail(), tailX, textY, line.tailColor(), true);
            }
            rowY += rowHeight + LINE_GAP;
        }
        if (limited.hidden() > 0) {
            surface.drawText(Component.translatable("hud.starwardhearth.core.more", limited.hidden()),
                    x + PADDING, rowY, StarCoreHoverContent.MUTED_COLOR, true);
        }
    }

    /**
     * 把行列表切成“屏幕放得下”的可见行，超出的部分折成一行提示。
     *
     * @param surface 绘制接口（取行高）
     * @param lines   物理行
     * @param budget  纵向可用高度（逻辑像素）
     * @return 可见行 + 被折叠的行数
     */
    private static VisibleLines limitHeight(Surface surface, List<Line> lines, int budget) {
        int textHeight = surface.textHeight();
        int iconHeight = Math.max(ICON_SIZE, textHeight);
        int[] heights = new int[lines.size()];
        for (int i = 0; i < lines.size(); i++) {
            heights[i] = lines.get(i).icon() != null ? iconHeight : textHeight;
        }
        StarCoreHoverLayout.Fit fit = StarCoreHoverLayout.fitHeights(heights, LINE_GAP, textHeight, budget);
        return new VisibleLines(new ArrayList<>(lines.subList(0, fit.visible())), fit.hidden(), fit.used());
    }

    /**
     * 限高后的结果。
     *
     * @param lines         可见行
     * @param hidden        被折叠掉的行数（0 = 没折叠）
     * @param contentHeight 可见行占用的高度（含行间距）
     */
    private record VisibleLines(List<Line> lines, int hidden, int contentHeight) {
    }

    /**
     * 原版渲染上下文适配器：只把 {@link Surface} 的调用转发给 {@link GuiGraphics} 与字体。
     */
    private static final class GuiSurface implements Surface {

        /** 原版绘制上下文。 */
        private final GuiGraphics graphics;

        /** 原版字体（量宽 / 切行）。 */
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

        /** 委托给原版字体行高。 */
        @Override
        public int textHeight() {
            return font.lineHeight;
        }

        /** 委托给原版字体切行（与 HUD 旧实现同源）。 */
        @Override
        public List<FormattedCharSequence> split(Component text, int maxWidth) {
            return font.split(text, maxWidth);
        }

        /** 委托给原版字体量宽（已格式化文本）。 */
        @Override
        public int width(FormattedCharSequence text) {
            return font.width(text);
        }

        /** 委托给原版字体量宽（翻译组件）。 */
        @Override
        public int width(Component text) {
            return font.width(text);
        }

        /** 委托给原版矩形填充。 */
        @Override
        public void fill(int x1, int y1, int x2, int y2, int color) {
            graphics.fill(x1, y1, x2, y2, color);
        }

        /** 委托给原版物品图标绘制。 */
        @Override
        public void renderItem(ItemStack icon, int x, int y) {
            graphics.renderItem(icon, x, y);
        }

        /** 委托给原版文本绘制（已格式化文本）。 */
        @Override
        public void drawText(FormattedCharSequence text, int x, int y, int color, boolean shadow) {
            graphics.drawString(font, text, x, y, color, shadow);
        }

        /** 委托给原版文本绘制（翻译组件）。 */
        @Override
        public void drawText(Component text, int x, int y, int color, boolean shadow) {
            graphics.drawString(font, text, x, y, color, shadow);
        }
    }
}
