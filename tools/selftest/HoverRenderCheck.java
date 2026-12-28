import com.glasstarnight.starwardhearth.client.StarCoreHoverContent;
import com.glasstarnight.starwardhearth.client.StarCoreHoverRender;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * 悬停框绘制调度的断言：用记录型绘制接口锁住坐标、颜色、文本与折叠提示。
 *
 * <p>{@link StarCoreHoverRender} 不碰 {@code GuiGraphics} / 真实字体：测试里用固定宽度的
 * {@link RecordingSurface} 代替，只断言「框画在哪、底色与边框颜色、文本 / 行尾坐标、折叠提示」。
 * 真实字体度量、图标像素与最终观感仍需作者在 IDEA {@code runClient} 按 ManualQA 抽查；
 * 带图标的渲染分支还要 {@link ItemStack}（会触发注册表初始化），纯逻辑层不构造它。</p>
 */
final class HoverRenderCheck {

    private static final int BACKGROUND = 0xF0100010;
    private static final int BORDER = 0x505000FF;
    private static final int MUTED = 0xFFAAAAAA;

    private HoverRenderCheck() {
    }

    static void run() {
        plainRowBoxAndText();
        tailRowAlignsRightWithoutSplitting();
        hiddenRowsShowMoreMarker();
    }

    private static void plainRowBoxAndText() {
        FormattedCharSequence seq = FormattedCharSequence.forward("hello", Style.EMPTY);
        RecordingSurface surface = new RecordingSurface(9, 30, List.of(seq));
        surface.textWidths.put(seq, 30);
        StarCoreHoverContent.Row row = StarCoreHoverContent.Row.ofText(
                Component.literal("hello"), 0xFF112233);

        StarCoreHoverRender.draw(surface, List.of(row), 400, 300);

        List<String> expected = List.of(
                fill(212, 142, 250, 159, BACKGROUND),
                fill(212, 142, 250, 143, BORDER),
                fill(212, 158, 250, 159, BORDER),
                fill(212, 142, 213, 159, BORDER),
                fill(249, 142, 250, 159, BORDER),
                text(216, 146, 0xFF112233));
        Check.eq("单行框与文本调用序列", surface.events, expected);
        Check.eq("无行尾提示时切行宽度为正文可用宽度", surface.splitMaxWidth, 240);
        Check.eq("无行尾提示时不走翻译组件绘制", surface.drawnComponents.size(), 0);
    }

    private static void tailRowAlignsRightWithoutSplitting() {
        FormattedCharSequence seq = FormattedCharSequence.forward("hello", Style.EMPTY);
        RecordingSurface surface = new RecordingSurface(9, 30, List.of(seq));
        surface.textWidths.put(seq, 30);
        Component tail = Component.literal("tail");
        surface.componentWidths.put(tail, 20);
        StarCoreHoverContent.Row row = StarCoreHoverContent.Row.ofText(
                Component.literal("hello"), 0xFF112233, tail, 0xFF445566);

        StarCoreHoverRender.draw(surface, List.of(row), 400, 300);

        Check.eq("带行尾提示的行不调用字体切行", surface.splitCalls, 0);
        List<String> expected = List.of(
                fill(212, 142, 278, 159, BACKGROUND),
                fill(212, 142, 278, 143, BORDER),
                fill(212, 158, 278, 159, BORDER),
                fill(212, 142, 213, 159, BORDER),
                fill(277, 142, 278, 159, BORDER),
                text(216, 146, 0xFF112233),
                ctext(254, 146, 0xFF445566));
        Check.eq("行尾提示靠右对齐且框宽含行尾宽度", surface.events, expected);
    }

    private static void hiddenRowsShowMoreMarker() {
        FormattedCharSequence seq = FormattedCharSequence.forward("hello", Style.EMPTY);
        RecordingSurface surface = new RecordingSurface(9, 30, List.of(seq));
        surface.textWidths.put(seq, 30);
        StarCoreHoverContent.Row row = StarCoreHoverContent.Row.ofText(
                Component.literal("hello"), 0xFF112233);

        StarCoreHoverRender.draw(surface, List.of(row, row, row, row, row), 400, 30);

        List<String> expected = List.of(
                fill(212, 2, 250, 29, BACKGROUND),
                fill(212, 2, 250, 3, BORDER),
                fill(212, 28, 250, 29, BORDER),
                fill(212, 2, 213, 29, BORDER),
                fill(249, 2, 250, 29, BORDER),
                text(216, 6, 0xFF112233),
                ctext(216, 16, MUTED));
        Check.eq("限高后只画首行并追加折叠提示", surface.events, expected);
        Check.eq("折叠提示组件只画一次", surface.drawnComponents.size(), 1);
        if (surface.drawnComponents.size() == 1) {
            TranslatableContents contents =
                    (TranslatableContents) surface.drawnComponents.get(0).getContents();
            Check.eq("折叠提示 key", contents.getKey(), "hud.starwardhearth.core.more");
            Check.eq("折叠提示隐藏行数", contents.getArgs()[0], 4);
        }
    }

    /** 构造 fill 调用记录。 */
    private static String fill(int x1, int y1, int x2, int y2, int color) {
        return "fill(" + x1 + "," + y1 + "," + x2 + "," + y2 + "," + Integer.toHexString(color) + ")";
    }

    /** 构造已格式化文本调用记录。 */
    private static String text(int x, int y, int color) {
        return "text(" + x + "," + y + "," + Integer.toHexString(color) + ",true)";
    }

    /** 构造翻译组件调用记录。 */
    private static String ctext(int x, int y, int color) {
        return "ctext(" + x + "," + y + "," + Integer.toHexString(color) + ",true)";
    }

    /** 记录型绘制接口：只记调用，不碰 GPU / 字体。 */
    private static final class RecordingSurface implements StarCoreHoverRender.Surface {

        /** 模拟的一行字高。 */
        private final int textHeight;

        /** 每次切行固定返回的结果。 */
        private final List<FormattedCharSequence> splitResult;

        /** 未单独登记的已格式化文本宽度（行尾提示行的文本由原版重排成新片段，无法按实例查）。 */
        private final int defaultTextWidth;

        /** 已格式化文本 → 宽度。 */
        private final Map<FormattedCharSequence, Integer> textWidths = new IdentityHashMap<>();

        /** 翻译组件 → 宽度。 */
        private final Map<Component, Integer> componentWidths = new IdentityHashMap<>();

        /** 调用序列。 */
        private final List<String> events = new ArrayList<>();

        /** 收到的翻译组件（便于断言 key / 参数）。 */
        private final List<Component> drawnComponents = new ArrayList<>();

        /** split 调用次数。 */
        private int splitCalls;

        /** 最近一次 split 的最大宽度。 */
        private int splitMaxWidth = -1;

        RecordingSurface(int textHeight, int defaultTextWidth, List<FormattedCharSequence> splitResult) {
            this.textHeight = textHeight;
            this.defaultTextWidth = defaultTextWidth;
            this.splitResult = splitResult;
        }

        @Override
        public int textHeight() {
            return textHeight;
        }

        @Override
        public List<FormattedCharSequence> split(Component text, int maxWidth) {
            splitCalls++;
            splitMaxWidth = maxWidth;
            return splitResult;
        }

        @Override
        public int width(FormattedCharSequence text) {
            return textWidths.getOrDefault(text, defaultTextWidth);
        }

        @Override
        public int width(Component text) {
            return componentWidths.getOrDefault(text, 0);
        }

        @Override
        public void fill(int x1, int y1, int x2, int y2, int color) {
            events.add(HoverRenderCheck.fill(x1, y1, x2, y2, color));
        }

        @Override
        public void renderItem(ItemStack icon, int x, int y) {
            events.add("item(" + x + "," + y + ")");
        }

        @Override
        public void drawText(FormattedCharSequence text, int x, int y, int color, boolean shadow) {
            events.add("text(" + x + "," + y + "," + Integer.toHexString(color) + "," + shadow + ")");
        }

        @Override
        public void drawText(Component text, int x, int y, int color, boolean shadow) {
            drawnComponents.add(text);
            events.add("ctext(" + x + "," + y + "," + Integer.toHexString(color) + "," + shadow + ")");
        }
    }
}
