package com.glasstarnight.starwardhearth.client.config;

import com.glasstarnight.starwardhearth.client.Scrollbar;
import com.glasstarnight.starwardhearth.client.config.StarwardConfigLayout.GroupHeader;
import com.glasstarnight.starwardhearth.client.config.StarwardConfigLayout.Row;
import com.glasstarnight.starwardhearth.client.config.StarwardConfigLayout.WarningHint;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * 配置界面的绘制调度（从 {@link StarwardConfigScreen} 拆出）。
 *
 * <p>文字内容（翻译键 → 当前语言）仍由界面提供，这里只负责「画在哪、用什么颜色、截断到多宽」。
 * 绘制走薄绘制接口 {@link Surface}：生产实现包住 {@code GuiGraphics} 与字体，纯逻辑测试用记录型
 * 实现断言坐标、颜色与文本顺序。原版控件绘制、裁剪 / 平移与 tooltip 折行仍由界面负责。</p>
 */
public final class StarwardConfigRender {

    /** 标题文字颜色（原版白）。 */
    public static final int TITLE_COLOR = 0xFFFFFF;

    /** 配置项 / 二级栏目标题颜色（原版灰）。 */
    public static final int LABEL_COLOR = 0xA0A0A0;

    /** 说明文字颜色（比名称再深一档）。 */
    public static final int HINT_COLOR = 0x808080;

    /** 性能警告文字颜色（偏红，展开就看得见）。 */
    public static final int WARNING_COLOR = 0xFF8080;

    /** 内容区底板颜色（很淡的黑，让滑条不至于直接浮在世界画面上）。 */
    public static final int PANEL_COLOR = 0x33000000;

    /** 栏目行悬停时的底色（很淡的白，配合倒三角提示“这一行可以点”）。 */
    public static final int ROW_HOVER_COLOR = 0x24FFFFFF;

    /** 滚动条轨道颜色。 */
    public static final int SCROLL_TRACK_COLOR = 0x30FFFFFF;

    /** 滚动条滑块颜色。 */
    public static final int SCROLL_THUMB_COLOR = 0xA0FFFFFF;

    /** 标题文字距屏幕顶部的距离。 */
    private static final int TITLE_Y = 8;

    /** 底部提示距屏幕底部的距离（原版 `height - 26 + 6`）。 */
    private static final int FOOTER_HINT_OFFSET = 20;

    /** 悬停说明的最大绘制宽度（像素）：比这更长的说明按此宽度折行，避免横穿屏幕。 */
    private static final int TOOLTIP_WIDTH = 190;

    /** 工具类，禁止实例化。 */
    private StarwardConfigRender() {
    }

    /**
     * 薄绘制接口：把量宽 / 截断与绘制上下文隔开。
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
         * 画一行带阴影文本。
         *
         * @param text  文本
         * @param x     左边界
         * @param y     上边界
         * @param color 颜色
         */
        void drawString(String text, int x, int y, int color);

        /**
         * 画一行居中文本。
         *
         * @param text    文本
         * @param centerX 中心 X
         * @param y       上边界
         * @param color   颜色
         */
        void drawCenteredString(String text, int centerX, int y, int color);

        /**
         * 按最大宽度切行。
         *
         * @param text     文本组件
         * @param maxWidth 每行最大宽度
         * @return 切好的可视行
         */
        List<FormattedCharSequence> split(Component text, int maxWidth);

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
     * 屏幕顶部的固定布局（标题 / 标签页说明 / 底部提示 / 内容底板）。
     *
     * @param screenWidth     屏幕宽
     * @param screenHeight    屏幕高
     * @param listLeft        内容区左边界
     * @param listWidth       内容区宽度
     * @param listTop         内容区上边界
     * @param listBottom      内容区下边界
     * @param sideHintY       标签页说明那一行的 Y
     * @param footerHintWidth 底部提示可用的最大宽度
     */
    public record Frame(int screenWidth, int screenHeight, int listLeft, int listWidth,
                        int listTop, int listBottom, int sideHintY, int footerHintWidth) {
    }

    /**
     * 画标题、两侧说明、底部保存提示与内容区底板（原版控件与内容区之前的部分）。
     *
     * @param surface     绘制接口
     * @param frame       固定布局
     * @param title       标题文本
     * @param sideHint    当前标签页的说明文本
     * @param footerHint  底部保存提示文本
     */
    public static void drawChrome(Surface surface, Frame frame, String title, String sideHint, String footerHint) {
        surface.drawCenteredString(title, frame.screenWidth() / 2, TITLE_Y, TITLE_COLOR);
        // 标签页下面这行说明是“严格区分”的口头部分：讲清这一侧改了到底谁生效
        surface.drawCenteredString(ellipsize(surface, sideHint, frame.listWidth()),
                frame.screenWidth() / 2, frame.sideHintY(), HINT_COLOR);
        // 底部两个按钮之间：一条很短的落盘提示（“即时生效，关闭时保存”）
        surface.drawCenteredString(ellipsize(surface, footerHint, frame.footerHintWidth()),
                frame.listLeft() + frame.listWidth() / 2, frame.screenHeight() - FOOTER_HINT_OFFSET, HINT_COLOR);
        // 内容区底板：一层很淡的黑色，列表因此不会直接浮在世界上
        surface.fill(frame.listLeft() - 5, frame.listTop(),
                frame.listLeft() + frame.listWidth() + 9, frame.listBottom(), PANEL_COLOR);
    }

    /**
     * 画一行：栏目标题（带折叠箭头）、内部小标题、性能警告，或一条正常的配置项。
     *
     * @param surface        绘制接口
     * @param row            要画的行
     * @param hovered        指针是否停在这一行上
     * @param expanded       栏目是否已展开（仅栏目标题行有意义）
     * @param sideTitleColor 当前标签页顶层栏目标题的颜色
     * @param listLeft       内容区左边界
     * @param listWidth      内容区宽度
     * @param text           当前语言的显示文本（翻译由界面负责）
     */
    public static void drawRow(Surface surface, Row row, boolean hovered, boolean expanded,
                               int sideTitleColor, int listLeft, int listWidth, String text) {
        // ① 栏目标题：倒三角 + 名称，整行可点
        if (row.group() != null) {
            int x = listLeft + 2 + row.indent();
            int textY = row.y() + (StarwardConfigLayout.GROUP_HEIGHT - 8) / 2;
            // 悬停时整行铺一层很淡的白：这是“可以点”的第二个提示，比只变字色好找
            if (hovered) {
                surface.fill(listLeft, row.y(), listLeft + listWidth,
                        row.y() + StarwardConfigLayout.GROUP_HEIGHT, ROW_HOVER_COLOR);
            }
            // 顶层栏目用这一侧的主题色（服务端天青 / 客户端暖黄），子栏目用灰，
            // 层级靠颜色与缩进一起表达，扫一眼就知道谁在谁里面
            int color = hovered ? TITLE_COLOR : (row.indent() == 0 ? sideTitleColor : LABEL_COLOR);
            // 箭头比文字高 4 像素，垂直居中要再往下挪 2
            drawFoldArrow(surface, x, textY + 2, expanded, color);
            int textWidth = listLeft + listWidth - (x + 11) - 6;
            surface.drawString(ellipsize(surface, text, textWidth), x + 11, textY, color);
            return;
        }

        ConfigOption option = row.option();
        if (option == null) {
            return;
        }

        int x = listLeft + 8 + row.indent();
        // ② 组内小标题（维度配色那一串的抬头）：更暗的灰，明显区别于真正的配置行
        if (option instanceof GroupHeader) {
            surface.drawString(ellipsize(surface, text, listLeft + listWidth - x - 6),
                    x, row.y() + (StarwardConfigLayout.ROW_HEIGHT - 8) / 2, HINT_COLOR);
            return;
        }
        // ③ 性能警告行：红字，列宽内自动截断
        if (option instanceof WarningHint) {
            surface.drawString(ellipsize(surface, text, listLeft + listWidth - x - 6),
                    x, row.y() + (StarwardConfigLayout.WARNING_HEIGHT - 8) / 2 + 1, WARNING_COLOR);
            return;
        }
        // ④ 正常配置项：左侧名称（指针停上去刷白，暗示“这里可以看说明”）
        int labelWidth = listLeft + listWidth - StarwardConfigLayout.CONTROL_WIDTH - x - 6;
        int labelColor = hovered ? TITLE_COLOR : LABEL_COLOR;
        surface.drawString(ellipsize(surface, text, labelWidth),
                x, row.y() + (StarwardConfigLayout.ROW_HEIGHT - 8) / 2, labelColor);
    }

    /**
     * 画栏目左侧的折叠三角：**收起时朝下的倒三角 ▼**（提示“这里可以展开”）、展开时朝上的正三角 ▲。
     *
     * <p>为什么收起用倒三角：折叠面板最通用的暗示就是“底下还有东西，往下拉”，
     * 朝右的三角容易被读成“进入子菜单”；展开后翻成朝上，表示“点一下收回去”。
     * 尺寸 7×4，比正文略宽一点，扫一眼就能找到所有可点的栏目。</p>
     *
     * <p><b>颜色必须补 alpha</b>：调用方传进来的是 RGB（主题色 / 灰 / 白，如 {@code 0x9FC7FF}），
     * 而 {@link GuiGraphics#fill} 收的是 ARGB——不补 {@code 0xFF000000} 的话 alpha 为 0，
     * 三角会被画成完全透明（第一版就这么踩坑：代码在画、屏幕上什么都没有）。</p>
     *
     * @param surface  绘制接口
     * @param x        左边界
     * @param y        上边界
     * @param expanded 展开返回 {@code true}
     * @param color    颜色（RGB，本方法内部补 alpha）
     */
    public static void drawFoldArrow(Surface surface, int x, int y, boolean expanded, int color) {
        int argb = color | 0xFF000000;
        if (expanded) {
            // 展开 ▲：从 1 像素宽往两边铺开
            surface.fill(x + 3, y, x + 4, y + 1, argb);
            surface.fill(x + 2, y + 1, x + 5, y + 2, argb);
            surface.fill(x + 1, y + 2, x + 6, y + 3, argb);
            surface.fill(x, y + 3, x + 7, y + 4, argb);
        } else {
            // 收起 ▼：倒三角，一眼看出“可以往下展开”
            surface.fill(x, y, x + 7, y + 1, argb);
            surface.fill(x + 1, y + 1, x + 6, y + 2, argb);
            surface.fill(x + 2, y + 2, x + 5, y + 3, argb);
            surface.fill(x + 3, y + 3, x + 4, y + 4, argb);
        }
    }

    /**
     * 画滚动条（内容放得下时不画）。
     *
     * @param surface       绘制接口
     * @param listLeft      内容区左边界
     * @param listWidth     内容区宽度
     * @param listTop       内容区上边界
     * @param listBottom    内容区下边界
     * @param contentHeight 内容总高
     * @param scroll        当前滚动量
     */
    public static void renderScrollbar(Surface surface, int listLeft, int listWidth,
                                       int listTop, int listBottom, int contentHeight, int scroll) {
        int listHeight = StarwardConfigInput.listHeight(listTop, listBottom);
        // 几何交给 Scrollbar：界面命中滚动条时用的是同一套公式，画的位置与能拖的位置不会对不上
        Scrollbar.Track track = Scrollbar.track(listLeft + listWidth + 4, 3, listTop, listHeight,
                listHeight, contentHeight, scroll, 16);
        if (track == null) {
            return;
        }
        surface.fill(track.x(), track.top(), track.x() + track.width(), track.top() + track.height(),
                SCROLL_TRACK_COLOR);
        surface.fill(track.x(), track.thumbY(), track.x() + track.width(),
                track.thumbY() + track.thumbHeight(), SCROLL_THUMB_COLOR);
    }

    /**
     * 画某一行的悬停说明：白色标题 + 空行 + 灰色说明，按 {@link #TOOLTIP_WIDTH} 折行。
     *
     * <p>折行必须自己拼：1.20.1 的 {@code renderTooltip(Font, Component, int, int)} 既不认
     * {@code "\n"}、也不按宽度换行。标题、空白与说明分别切行再交给按行渲染的重载。</p>
     *
     * @param surface     绘制接口
     * @param row         要说明的行
     * @param label       标题（当前语言）
     * @param description 说明（当前语言）
     * @param mouseX      鼠标 X
     * @param mouseY      鼠标 Y
     */
    public static void drawTooltip(Surface surface, Row row, Component label, Component description,
                                   int mouseX, int mouseY) {
        if (row.group() == null && row.option() == null) {
            return;
        }
        List<FormattedCharSequence> lines = new ArrayList<>();
        lines.addAll(surface.split(label.copy().withStyle(ChatFormatting.WHITE), TOOLTIP_WIDTH));
        // 一行空白 = 一个行高的间隔，把标题与说明分开
        lines.addAll(surface.split(Component.literal(" "), TOOLTIP_WIDTH));
        lines.addAll(surface.split(description.copy().withStyle(ChatFormatting.GRAY), TOOLTIP_WIDTH));
        surface.renderTooltip(lines, mouseX, mouseY);
    }

    /**
     * 按像素宽度截断文字，超出部分用省略号替代（长名称、超长说明行都不会横穿界面）。
     *
     * @param surface 绘制接口
     * @param text    原始文字
     * @param width   允许的像素宽度
     * @return 不超宽的文字
     */
    public static String ellipsize(Surface surface, String text, int width) {
        if (width <= 0 || surface.width(text) <= width) {
            return text;
        }
        String ellipsis = "...";
        return surface.substrByWidth(text, Math.max(0, width - surface.width(ellipsis))) + ellipsis;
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
            this.graphics.drawString(this.font, text, x, y, color);
        }

        @Override
        public void drawCenteredString(String text, int centerX, int y, int color) {
            this.graphics.drawCenteredString(this.font, text, centerX, y, color);
        }

        @Override
        public List<FormattedCharSequence> split(Component text, int maxWidth) {
            return this.font.split(text, maxWidth);
        }

        @Override
        public void renderTooltip(List<FormattedCharSequence> lines, int mouseX, int mouseY) {
            this.graphics.renderTooltip(this.font, lines, mouseX, mouseY);
        }
    }
}
