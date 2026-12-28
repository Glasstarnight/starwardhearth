package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.network.StructurePreviewMessage;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Supplier;

/**
 * 结构预览材料 HUD 的绘制调度（从 {@link StructurePreviewHud} 拆出）。
 *
 * <p>这里只依赖薄绘制接口 {@link Surface}：量文本宽度、截断、填充背景 / 边框、画图标、画文本。
 * 生产实现是包住 {@link GuiGraphics} 与 {@code Font} 的适配器；纯逻辑测试传入记录型实现，
 * 就能断言调用坐标、颜色、文本与进度条，而不启动游戏。面板数据的聚合（按配方判据分组、
 * 排序、折叠）与缓存仍在 {@link StructurePreviewHud}，这里不重新发明规则。</p>
 */
public final class StructurePreviewHudRender {

    /** 面板距屏幕边缘的留白（逻辑像素）。 */
    private static final int MARGIN = 4;

    /** 面板最大宽度：再长就截断，别让一块标签名把半个屏幕糊住。 */
    private static final int MAX_WIDTH = 190;

    /** 面板内边距与行距：沿用星核悬停框的那套数字，两框并排看是一路的。 */
    private static final int PADDING = 4;
    private static final int ICON_SIZE = 16;
    private static final int ICON_GAP = 4;
    private static final int LINE_GAP = 1;
    private static final int TAIL_GAP = 8;

    /** 进度条高度（逻辑像素）。 */
    private static final int BAR_HEIGHT = 3;

    /** 原版 tooltip 底色与 1px 蓝紫边框（与 {@link StarCoreHoverHud} 一致）。 */
    private static final int BACKGROUND_COLOR = 0xF0100010;
    private static final int BORDER_COLOR = 0x505000FF;

    private static final int TITLE_COLOR = 0xFFFFFFFF;
    private static final int ITEM_COLOR = 0xFFE0E0E0;
    private static final int MUTED_COLOR = 0xFFAAAAAA;
    private static final int POSITIVE_COLOR = 0xFF55FF55;
    private static final int NEGATIVE_COLOR = 0xFFFF5555;

    /** 进度条：半透明轨道 + 暖金填充（与线框 / 落星辰同一族色）。 */
    private static final int BAR_TRACK_COLOR = 0x40FFFFFF;
    private static final int BAR_FILL_COLOR = 0xFFFFD479;

    /** 超宽时截断用的省略号。 */
    private static final String ELLIPSIS = "…";

    /** 工具类，禁止实例化。 */
    private StructurePreviewHudRender() {
    }

    /**
     * 薄绘制接口：把量宽 / 截断 / 绘制与 Minecraft 的渲染上下文隔开。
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
         * 翻译组件的宽度。
         *
         * @param text 文本组件
         * @return 宽度（逻辑像素）
         */
        int width(Component text);

        /**
         * 把一段文字截断到指定宽度（超出时补省略号）。
         *
         * @param text     原始文字
         * @param maxWidth 允许的最大宽度（逻辑像素）
         * @return 截断后的文字（没超宽时原样返回）
         */
        Component fit(Component text, int maxWidth);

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
         * 画标题行的星核图标（位置由绘制调度算好；测试只记录坐标，不构造物品栈）。
         *
         * @param x 左上角 x
         * @param y 左上角 y
         */
        void renderTitleIcon(int x, int y);

        /**
         * 画材料行的方块图标（只有非空图标才会调用）。
         *
         * @param icon 方块图标
         * @param x    左上角 x
         * @param y    左上角 y
         */
        void renderItem(ItemStack icon, int x, int y);

        /**
         * 画文本。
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
     * 材料清单的一行。
     *
     * @param icon  方块图标；没有对应物品的方块为 {@code null}（绘制时跳过图标）
     * @param label 标签（方块名 / 标签名 + 数量）
     * @param count 还差几格
     */
    public record MaterialRow(@Nullable ItemStack icon, Component label, int count) {

        /**
         * 是否有可用图标。
         *
         * @return 有图标返回 {@code true}
         */
        public boolean hasIcon() {
            return this.icon != null;
        }
    }

    /**
     * 整个面板的数据。
     *
     * @param rows        材料行（已按数量降序，最多 {@code preview.hudMaxRows} 行）
     * @param hidden      被折叠的分组数
     * @param hiddenCells 被折叠分组的格数
     * @param received    服务端下发的原始条目数
     * @param missing     还差几格（服务端精确值；无精确值时退回条目数）
     * @param truncated   服务端是否因为超过单包上限只发了一部分
     * @param unresolved  服务端发了条目、但客户端一个候选方块都还原不出来
     * @param header      服务端算好的身份 / 进度摘要
     */
    public record Panel(List<MaterialRow> rows, int hidden, int hiddenCells, int received,
                        int missing, boolean truncated, boolean unresolved,
                        StructurePreviewMessage.Header header) {
    }

    /**
     * 用真实渲染上下文构造绘制接口。
     *
     * @param graphics  原版绘制上下文
     * @param font      字体（量宽 / 截断 / 字高）
     * @param titleIcon 标题行星核图标（懒加载，首次绘制时才创建）
     * @return 绘制接口
     */
    public static Surface ofGui(GuiGraphics graphics, Font font, Supplier<ItemStack> titleIcon) {
        return new GuiSurface(graphics, font, titleIcon);
    }

    /**
     * 把面板画成原版 tooltip 风格的小方框（屏幕右侧垂直居中）。
     *
     * @param surface   绘制接口
     * @param panel     面板数据
     * @param guiWidth  窗口逻辑宽度
     * @param guiHeight 窗口逻辑高度
     * @param expanded  是否展开材料明细（玩家蹲下或配置强制展开）
     */
    public static void draw(Surface surface, Panel panel, int guiWidth, int guiHeight, boolean expanded) {
        int textHeight = surface.textHeight();
        int rowHeight = Math.max(ICON_SIZE, textHeight);

        StructurePreviewMessage.Header header = panel.header();
        boolean unresolved = panel.unresolved();
        boolean hasWork = panel.missing() > 0;
        int missing = panel.missing();
        boolean hasBar = header.parts() > 0;

        Component title = Component.translatable("hud.starwardhearth.preview.title");
        Component order = header.index() > 0 && header.total() > 0
                ? Component.literal(header.index() + "/" + header.total())
                : null;

        Component status;
        int statusColor;
        if (unresolved) {
            // 有缺失格，但候选方块在本客户端一个都还原不出来（整合包客户端缺方块）
            status = Component.translatable("hud.starwardhearth.preview.unresolved");
            statusColor = NEGATIVE_COLOR;
        } else if (!hasWork) {
            // 服务端下发的是空条目，或玩家刚好把最后一件摆上：这一份完成
            status = header.level() > 0
                    ? Component.translatable("hud.starwardhearth.preview.status_complete", header.level())
                    : Component.translatable("hud.starwardhearth.preview.complete");
            statusColor = POSITIVE_COLOR;
        } else {
            status = header.level() > 0
                    ? Component.translatable("hud.starwardhearth.preview.status", header.level(), missing)
                    : Component.translatable("hud.starwardhearth.preview.remaining", missing);
            statusColor = MUTED_COLOR;
        }

        // 服务端一次最多下发 128 条，超了线框就画不全：说清楚，别让人以为进度条和线框在打架
        Component truncatedNote = panel.truncated()
                ? Component.translatable("hud.starwardhearth.preview.truncated", panel.received())
                : null;

        // 站立时在副标题行尾给一句「蹲下看材料」，否则没人知道清单藏在蹲下里
        Component detailHint = expanded || panel.rows().isEmpty()
                ? null : Component.translatable("hud.starwardhearth.preview.detail_hint");

        // 先按未截断的内容算宽度，再加内边距；超宽的行在绘制时截断
        int contentWidth = ICON_SIZE + ICON_GAP + surface.width(title);
        if (order != null) {
            contentWidth += TAIL_GAP + surface.width(order);
        }
        contentWidth = Math.max(contentWidth, surface.width(status)
                + (detailHint == null ? 0 : TAIL_GAP + surface.width(detailHint)));
        if (truncatedNote != null) {
            contentWidth = Math.max(contentWidth, surface.width(truncatedNote));
        }
        if (expanded) {
            for (MaterialRow row : panel.rows()) {
                int width = (row.hasIcon() ? ICON_SIZE + ICON_GAP : 0) + surface.width(row.label());
                contentWidth = Math.max(contentWidth, width);
            }
            if (panel.hidden() > 0) {
                contentWidth = Math.max(contentWidth, surface.width(moreText(panel)));
            }
        }

        int available = Math.min(guiWidth - MARGIN * 2, MAX_WIDTH);
        int logicalWidth = Math.min(contentWidth + PADDING * 2, available);

        // 高度按实际绘制的行累加（进度条只有 3px 高，不能按行高算）
        int contentHeight = rowHeight + LINE_GAP + rowHeight + LINE_GAP;
        if (hasBar) {
            contentHeight += BAR_HEIGHT + LINE_GAP;
        }
        if (truncatedNote != null) {
            contentHeight += rowHeight + LINE_GAP;
        }
        if (expanded) {
            contentHeight += panel.rows().size() * (rowHeight + LINE_GAP);
            if (panel.hidden() > 0) {
                contentHeight += rowHeight + LINE_GAP;
            }
        }
        int logicalHeight = contentHeight - LINE_GAP + PADDING * 2;

        int x = Math.max(MARGIN, guiWidth - MARGIN - logicalWidth);
        int y = Math.max(MARGIN, (guiHeight - logicalHeight) / 2);
        surface.fill(x, y, x + logicalWidth, y + logicalHeight, BACKGROUND_COLOR);
        surface.fill(x, y, x + logicalWidth, y + 1, BORDER_COLOR);
        surface.fill(x, y + logicalHeight - 1, x + logicalWidth, y + logicalHeight, BORDER_COLOR);
        surface.fill(x, y, x + 1, y + logicalHeight, BORDER_COLOR);
        surface.fill(x + logicalWidth - 1, y, x + logicalWidth, y + logicalHeight, BORDER_COLOR);

        int iconX = x + PADDING;
        int rowY = y + PADDING;
        int textY = rowY + (rowHeight - textHeight) / 2;
        // 标题行：星核图标 + 「建造预览」+ 行尾序号（3/5）
        surface.renderTitleIcon(iconX, rowY + (rowHeight - ICON_SIZE) / 2);
        int titleX = iconX + ICON_SIZE + ICON_GAP;
        surface.drawText(title, titleX, textY, TITLE_COLOR, true);
        if (order != null) {
            int orderX = Math.max(titleX, x + logicalWidth - PADDING - surface.width(order));
            surface.drawText(order, orderX, textY, MUTED_COLOR, true);
        }
        rowY += rowHeight + LINE_GAP;

        // 副标题行：1 级星引 · 还差 8 格 / 已完成 / 认不出（右侧带「蹲下看材料」）
        int statusY = rowY + (rowHeight - textHeight) / 2;
        int statusMax = x + logicalWidth - PADDING - iconX
                - (detailHint == null ? 0 : TAIL_GAP + surface.width(detailHint));
        surface.drawText(surface.fit(status, statusMax), iconX, statusY, statusColor, true);
        if (detailHint != null) {
            surface.drawText(detailHint,
                    x + logicalWidth - PADDING - surface.width(detailHint), statusY, MUTED_COLOR, true);
        }
        rowY += rowHeight + LINE_GAP;

        if (hasBar) {
            int barX = x + PADDING;
            int barWidth = Math.max(1, logicalWidth - PADDING * 2);
            surface.fill(barX, rowY, barX + barWidth, rowY + BAR_HEIGHT, BAR_TRACK_COLOR);
            float ratio = header.parts() <= 0 ? 0.0F
                    : Math.max(0.0F, Math.min(1.0F, header.matched() / (float) header.parts()));
            int filled = Math.round(barWidth * ratio);
            if (filled > 0) {
                surface.fill(barX, rowY, barX + filled, rowY + BAR_HEIGHT, BAR_FILL_COLOR);
            }
            rowY += BAR_HEIGHT + LINE_GAP;
        }

        if (truncatedNote != null) {
            // 截断时进度条和线框对不上，这一行负责解释原因（站立也显示，不是明细）
            surface.drawText(surface.fit(truncatedNote, x + logicalWidth - PADDING - iconX),
                    iconX, rowY + (rowHeight - textHeight) / 2, MUTED_COLOR, true);
            rowY += rowHeight + LINE_GAP;
        }

        if (expanded) {
            for (MaterialRow row : panel.rows()) {
                int labelX = iconX;
                if (row.hasIcon()) {
                    surface.renderItem(row.icon(), iconX, rowY + (rowHeight - ICON_SIZE) / 2);
                    labelX = iconX + ICON_SIZE + ICON_GAP;
                }
                int maxLabelWidth = x + logicalWidth - PADDING - labelX;
                int labelY = rowY + (rowHeight - textHeight) / 2;
                surface.drawText(surface.fit(row.label(), maxLabelWidth), labelX, labelY, ITEM_COLOR, true);
                rowY += rowHeight + LINE_GAP;
            }
            if (panel.hidden() > 0) {
                surface.drawText(moreText(panel),
                        iconX, rowY + (rowHeight - textHeight) / 2, MUTED_COLOR, true);
            }
        }
    }

    /**
     * 折叠行的「…还有 N 种（M 格）」文字。
     *
     * @param panel 面板数据
     * @return 文字
     */
    private static Component moreText(Panel panel) {
        return Component.translatable("hud.starwardhearth.preview.more", panel.hidden(), panel.hiddenCells());
    }

    /**
     * 把一段文字截断到指定宽度（超出时补省略号）。
     *
     * <p>只做整行截断、不做换行：材料清单是一行一件事，折行反而更难扫。</p>
     *
     * @param font     字体
     * @param text     原始文字
     * @param maxWidth 允许的最大宽度（逻辑像素）
     * @return 截断后的文字（没超宽时原样返回）
     */
    private static Component fit(Font font, Component text, int maxWidth) {
        if (maxWidth <= 0 || font.width(text) <= maxWidth) {
            return text;
        }
        // 用 plainSubstrByWidth 而不是 substrByWidth：材料行是纯文本（颜色由 drawString 的
        // color 参数给），不需要保留样式，也与界面里其它截断处（占星仪 / 改名界面）同一路
        String clipped = font.plainSubstrByWidth(text.getString(),
                Math.max(0, maxWidth - font.width(ELLIPSIS)));
        return Component.literal(clipped + ELLIPSIS);
    }

    /**
     * 原版渲染上下文适配器：只把 {@link Surface} 的调用转发给 {@link GuiGraphics} 与字体。
     */
    private static final class GuiSurface implements Surface {

        /** 原版绘制上下文。 */
        private final GuiGraphics graphics;

        /** 原版字体（量宽 / 截断 / 字高）。 */
        private final Font font;

        /** 标题行星核图标（懒加载）。 */
        private final Supplier<ItemStack> titleIcon;

        /**
         * 绑定一次渲染上下文的适配器。
         *
         * @param graphics  原版绘制上下文
         * @param font      字体
         * @param titleIcon 标题行星核图标
         */
        private GuiSurface(GuiGraphics graphics, Font font, Supplier<ItemStack> titleIcon) {
            this.graphics = graphics;
            this.font = font;
            this.titleIcon = titleIcon;
        }

        @Override
        public int textHeight() {
            return this.font.lineHeight;
        }

        @Override
        public int width(Component text) {
            return this.font.width(text);
        }

        @Override
        public Component fit(Component text, int maxWidth) {
            return StructurePreviewHudRender.fit(this.font, text, maxWidth);
        }

        @Override
        public void fill(int x1, int y1, int x2, int y2, int color) {
            this.graphics.fill(x1, y1, x2, y2, color);
        }

        @Override
        public void renderTitleIcon(int x, int y) {
            this.graphics.renderItem(this.titleIcon.get(), x, y);
        }

        @Override
        public void renderItem(ItemStack icon, int x, int y) {
            this.graphics.renderItem(icon, x, y);
        }

        @Override
        public void drawText(Component text, int x, int y, int color, boolean shadow) {
            this.graphics.drawString(this.font, text, x, y, color, shadow);
        }
    }
}
