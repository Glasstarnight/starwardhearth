package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.client.StarCoreHoverContent.Row;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 悬停框的排版 / 限高 / 定位纯计算（从 {@link StarCoreHoverHud} 拆出）。
 *
 * <p>这里不调用 {@code GuiGraphics}，也不持有 Minecraft 实例：字体切行通过
 * {@link TextWrapper} 注入，行高、预算与窗口尺寸都由调用方传入。这样“折在哪、
 * 限高后剩几行、框放哪”可以脱离渲染做纯逻辑断言，HUD 只剩绘制与缓存。</p>
 */
public final class StarCoreHoverLayout {

    /** 工具类，禁止实例化。 */
    private StarCoreHoverLayout() {
    }

    /**
     * 把一段文本按可用宽度切成若干可视行的回调。
     *
     * <p>生产实现传 {@code font::split}，纯逻辑测试传假实现，避免断言依赖真实字体度量。</p>
     */
    @FunctionalInterface
    public interface TextWrapper {

        /**
         * 按最大宽度切行。
         *
         * @param text     待切文本
         * @param maxWidth 每行最大宽度（像素）
         * @return 切好的可视行；空列表表示没有可显示的片段
         */
        List<FormattedCharSequence> split(Component text, int maxWidth);
    }

    /**
     * 一条可绘制的物理行（已按宽度切好）。
     *
     * @param icon      行首图标；{@code null} 表示没有
     * @param text      已切好的文本片段
     * @param color     文本颜色（ARGB）
     * @param tail      行尾提示；{@code null} 表示没有
     * @param tailColor 行尾提示颜色（ARGB）
     * @param indent    左缩进（续行对齐到图标之后）
     */
    public record Line(@Nullable ItemStack icon, FormattedCharSequence text, int color,
                       @Nullable Component tail, int tailColor, int indent) {
    }

    /**
     * 限高后的结果。
     *
     * @param visible 可见行数
     * @param hidden  被折叠掉的行数（0 = 没折叠）
     * @param used    可见行占用的高度（含行间距，不含“还有 N 行”提示行）
     */
    public record Fit(int visible, int hidden, int used) {
    }

    /**
     * 框的左上角坐标。
     *
     * @param x 横向位置
     * @param y 纵向位置
     */
    public record Placed(int x, int y) {
    }

    /**
     * 把行列表按宽度拆成可绘制的物理行。
     *
     * <p>带行尾提示的行（标题）不拆：它本身是固定短文本，拆开后右对齐的提示会跑位。
     * 图标行拆开后，续行按图标宽度缩进，视觉上仍归在这颗星核下。</p>
     *
     * @param rows       逻辑行
     * @param innerWidth 正文可用宽度（已扣掉内边距与图标）
     * @param iconIndent 图标行续行的缩进（图标尺寸 + 间距）
     * @param wrapper    文本切行回调
     * @return 物理行
     */
    public static List<Line> splitRows(List<Row> rows, int innerWidth, int iconIndent,
                                       TextWrapper wrapper) {
        List<Line> lines = new ArrayList<>();
        for (Row row : rows) {
            int indent = continuationIndent(row.icon() != null, iconIndent);
            List<FormattedCharSequence> segments = row.tail() != null
                    ? List.of(row.text().getVisualOrderText())
                    : wrapper.split(row.text(), Math.max(1, innerWidth - indent));
            if (segments.isEmpty()) {
                segments = List.of(FormattedCharSequence.EMPTY);
            }
            for (int i = 0; i < segments.size(); i++) {
                boolean first = i == 0;
                lines.add(new Line(first ? row.icon() : null, segments.get(i), row.color(),
                        first ? row.tail() : null, first ? row.tailColor() : 0,
                        first ? 0 : indent));
            }
        }
        return lines;
    }

    /**
     * 图标行续行的左缩进：只有带图标的行才缩进，纯文本行不缩进。
     *
     * <p>单独成方法是为了让“有无图标”的分支能脱离 ItemStack 的注册表初始化做断言。</p>
     *
     * @param hasIcon    该逻辑行是否带行首图标
     * @param iconIndent 带图标时的续行缩进
     * @return 续行缩进
     */
    public static int continuationIndent(boolean hasIcon, int iconIndent) {
        return hasIcon ? iconIndent : 0;
    }

    /**
     * 把物理行高度按“屏幕放得下”裁出可见前缀，超出的部分留给折叠提示。
     *
     * <p>规则与原 HUD 逐行一致：第一行无论是否超预算都先收下（避免高度不够时一个框都画不出），
     * 后续行如果后面还有行，就要为“还有 N 行”提示预留一行高度；放不下就立即停止，
     * 不会跳到后面更矮的行。{@code used} 不计提示行（提示行由调用方按隐藏数决定是否追加）。</p>
     *
     * @param heights      每行实际高度（图标行与文本行可能不同）
     * @param gap          行间距
     * @param markerHeight 折叠提示行占用的文本行高
     * @param budget       纵向可用高度
     * @return 可见行数 / 隐藏行数 / 已用高度
     */
    public static Fit fitHeights(int[] heights, int gap, int markerHeight, int budget) {
        int used = 0;
        int visible = 0;
        for (int i = 0; i < heights.length; i++) {
            int add = (visible == 0 ? 0 : gap) + heights[i];
            // 如果后面还有行，就得预留一行给“…还有 N 行”
            boolean needMore = i < heights.length - 1;
            int reserve = needMore ? gap + markerHeight : 0;
            if (visible > 0 && used + add + reserve > budget) {
                return new Fit(visible, heights.length - visible, used);
            }
            visible++;
            used += add;
        }
        return new Fit(visible, 0, used);
    }

    /**
     * 正文可用宽度：扣掉准星间距、内边距与两侧余量后夹在上下限之间。
     *
     * @param guiWidth     窗口逻辑宽度
     * @param cursorGap    框与准星的间距
     * @param padding      框内边距
     * @param minTextWidth 单行宽度下限
     * @param maxTextWidth 单行宽度上限
     * @return 正文可用宽度
     */
    public static int innerWidth(int guiWidth, int cursorGap, int padding,
                                 int minTextWidth, int maxTextWidth) {
        int available = guiWidth - (cursorGap + padding) * 2 - 8;
        return Math.max(minTextWidth, Math.min(available, maxTextWidth));
    }

    /**
     * 纵向可用高度：屏幕高度扣掉上下内边距与固定余量，但不小于一行字高。
     *
     * @param guiHeight  窗口逻辑高度
     * @param padding    框内边距
     * @param textHeight 一行字高
     * @return 纵向可用高度
     */
    public static int heightBudget(int guiHeight, int padding, int textHeight) {
        return Math.max(textHeight, guiHeight - 2 * padding - 4);
    }

    /**
     * 算框的左上角：默认在准星右侧、垂直居中；右边放不下翻到左侧，再整体夹回屏幕内。
     *
     * @param guiWidth   窗口逻辑宽度
     * @param guiHeight  窗口逻辑高度
     * @param boxWidth   框宽
     * @param boxHeight  框高
     * @param cursorGap  框与准星的间距
     * @return 左上角坐标
     */
    public static Placed placeBox(int guiWidth, int guiHeight, int boxWidth, int boxHeight,
                                  int cursorGap) {
        int centerX = guiWidth / 2;
        int centerY = guiHeight / 2;
        int x = centerX + cursorGap;
        if (x + boxWidth > guiWidth - 2) {
            x = centerX - cursorGap - boxWidth;
        }
        x = Math.max(2, Math.min(x, Math.max(2, guiWidth - boxWidth - 2)));
        int y = Math.max(2, Math.min(centerY - boxHeight / 2,
                Math.max(2, guiHeight - boxHeight - 2)));
        return new Placed(x, y);
    }
}
