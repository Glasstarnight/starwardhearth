import com.glasstarnight.starwardhearth.client.AstrolabeLayout;
import com.glasstarnight.starwardhearth.client.AstrolabeRender;
import com.glasstarnight.starwardhearth.network.AstrolabeSearchResultMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * 占星仪界面绘制调度的断言：用记录型绘制接口锁住坐标、颜色、文本、滚动条与 tooltip。
 *
 * <p>{@link AstrolabeRender} 不碰 {@code GuiGraphics} / 真实字体：测试里用固定每字宽度的
 * {@link RecordingSurface} 代替，只断言“画在哪、什么颜色、写了什么”。真实字体度量、
 * 控件绘制与最终观感仍需作者在 IDEA {@code runClient} 按 ManualQA 抽查。</p>
 */
final class AstrolabeRenderCheck {

    private static final int TITLE = 0xFFFFFF;
    private static final int LABEL = 0xA0A0A0;
    private static final int HINT = 0x808080;
    private static final int ACCENT = 0x9FC7FF;
    private static final int FOUND = 0x7CFC9A;
    private static final int ERROR = 0xFF8080;
    private static final int ROW_HOVER = 0x30FFFFFF;
    private static final int ROW_SELECTED = 0x509FC7FF;
    private static final int BAR_ACTIVE = 0xFF9FC7FF;
    private static final int BAR_IDLE = 0xFF6FA37A;

    private AstrolabeRenderCheck() {
    }

    static void run() {
        ellipsizeAndColor();
        headerAndSeparator();
        catalogRows();
        historyRows();
        bottomBar();
        tooltip();
    }

    private static void ellipsizeAndColor() {
        RecordingSurface surface = new RecordingSurface(6);
        Check.eq("ellipsize 宽够时原样返回",
                AstrolabeRender.ellipsize(surface, "abcdefghij", 60), "abcdefghij");
        Check.eq("ellipsize 超宽截断并加省略号",
                AstrolabeRender.ellipsize(surface, "abcdefghij", 36), "abc...");
        Check.eq("ellipsize 宽度非正时原样返回",
                AstrolabeRender.ellipsize(surface, "abcdefghij", 0), "abcdefghij");
        Check.eq("ellipsizeSmall 超宽按缩放后宽度截断",
                AstrolabeRender.ellipsizeSmall(surface, "abcdefghij", 30), "abcd...");
        Check.eq("ellipsizeSmall 宽够时原样返回",
                AstrolabeRender.ellipsizeSmall(surface, "abcd", 30), "abcd");

        Check.eq("recentColor 找到", AstrolabeRender.recentColor(
                AstrolabeSearchResultMessage.STATUS_FOUND), FOUND);
        Check.eq("recentColor 未找到", AstrolabeRender.recentColor(
                AstrolabeSearchResultMessage.STATUS_NOT_FOUND), LABEL);
        Check.eq("recentColor 取消", AstrolabeRender.recentColor(
                AstrolabeSearchResultMessage.STATUS_CANCELLED), LABEL);
        Check.eq("recentColor 还没搜过", AstrolabeRender.recentColor(-1), LABEL);
        Check.eq("recentColor 错误", AstrolabeRender.recentColor(
                AstrolabeSearchResultMessage.STATUS_ERROR), ERROR);
    }

    private static void headerAndSeparator() {
        RecordingSurface surface = new RecordingSurface(6);
        AstrolabeLayout.Geometry geometry = AstrolabeLayout.geometry(800, 600);
        AstrolabeRender.drawHeader(surface, geometry, "占星仪", "等级 2 · 半径 5000 格");
        AstrolabeRender.drawSeparator(surface, geometry);
        Check.eq("标题 / 等级 / 分隔线调用", surface.events, List.of(
                textEvent("占星仪", 16, 8, TITLE),
                textEvent("等级 2 · 半径 5000 格", 16, 26, LABEL),
                fillEvent(550, 44, 551, 510, 0x30FFFFFF)));
    }

    private static void catalogRows() {
        RecordingSurface surface = new RecordingSurface(6);
        AstrolabeLayout.Geometry geometry = AstrolabeLayout.geometry(800, 600);
        List<AstrolabeRender.CatalogRow> rows = List.of(
                new AstrolabeRender.CatalogRow("Ancient City", "minecraft"),
                new AstrolabeRender.CatalogRow("Abandoned Mineshaft", "minecraft"),
                new AstrolabeRender.CatalogRow("Village", "mod"));
        // 鼠标停在第一行；第二行被选中
        AstrolabeRender.drawCatalog(surface, geometry, rows, 1, 0, 20, 70, "空目录");
        Check.eq("目录行 hover / 选中 / 名称 / 命名空间位置", surface.events, List.of(
                fillEvent(16, 68, 542, 88, ROW_HOVER),
                textEvent("Ancient City", 20, 74, TITLE),
                smallEvent("minecraft", 498, 76, HINT),
                fillEvent(16, 90, 542, 110, ROW_SELECTED),
                textEvent("Abandoned Mineshaft", 20, 96, ACCENT),
                smallEvent("minecraft", 498, 98, HINT),
                textEvent("Village", 20, 118, TITLE),
                smallEvent("mod", 523, 120, HINT)));

        RecordingSurface empty = new RecordingSurface(6);
        AstrolabeRender.drawCatalog(empty, geometry, List.of(), -1, 0, 0, 0, "空目录");
        Check.eq("目录为空时画提示", empty.events, List.of(textEvent("空目录", 18, 72, HINT)));

        RecordingSurface bar = new RecordingSurface(6);
        AstrolabeLayout.Geometry smallHeight = AstrolabeLayout.geometry(800, 200);
        List<AstrolabeRender.CatalogRow> three = List.of(
                new AstrolabeRender.CatalogRow("A", "minecraft"),
                new AstrolabeRender.CatalogRow("B", "minecraft"),
                new AstrolabeRender.CatalogRow("C", "minecraft"));
        AstrolabeRender.drawCatalog(bar, smallHeight, three, -1, 1, 0, 0, "空目录");
        Check.eq("目录滚动条按滚动偏移定位滑块", bar.events, List.of(
                textEvent("B", 20, 74, TITLE),
                smallEvent("minecraft", 498, 76, HINT),
                fillEvent(539, 68, 541, 90, 0x40000000),
                fillEvent(539, 73, 541, 85, 0x80FFFFFF)));
    }

    private static void historyRows() {
        RecordingSurface surface = new RecordingSurface(6);
        AstrolabeLayout.Geometry geometry = AstrolabeLayout.geometry(800, 600);
        List<AstrolabeRender.HistoryRow> rows = List.of(
                new AstrolabeRender.HistoryRow("X 100, Z 200", "主世界"),
                new AstrolabeRender.HistoryRow("X -30, Z 40", "下界"));
        // 第一行选中，鼠标停在第二行
        AstrolabeRender.drawHistory(surface, geometry, "历史", rows, 0, 0, 560, 95, "还没有记录");
        Check.eq("历史标题 / 选中 / hover / 坐标 / 维度位置", surface.events, List.of(
                textEvent("历史", 558, 44, LABEL),
                fillEvent(558, 68, 784, 88, ROW_SELECTED),
                textEvent("X 100, Z 200", 562, 71, ACCENT),
                smallEvent("主世界", 562, 81, HINT),
                fillEvent(558, 90, 784, 110, ROW_HOVER),
                textEvent("X -30, Z 40", 562, 93, TITLE),
                smallEvent("下界", 562, 103, HINT)));

        RecordingSurface empty = new RecordingSurface(6);
        AstrolabeRender.drawHistory(empty, geometry, "历史", List.of(), -1, 0, 0, 0, "还没有记录");
        Check.eq("历史为空时画标题与提示", empty.events, List.of(
                textEvent("历史", 558, 44, LABEL),
                textEvent("还没有记录", 560, 70, HINT)));
    }

    private static void bottomBar() {
        RecordingSurface surface = new RecordingSurface(6);
        AstrolabeLayout.Geometry geometry = AstrolabeLayout.geometry(400, 300);
        AstrolabeRender.drawBottomBar(surface, geometry, 400, "搜索中 50%", true, 50,
                "找到 X 1, Z 2", AstrolabeSearchResultMessage.STATUS_FOUND);
        Check.eq("底栏搜索中状态 / 进度条 / 最近结果", surface.events, List.of(
                fillEvent(16, 213, 384, 214, 0x40FFFFFF),
                textEvent("搜索中 50%", 16, 216, ACCENT),
                fillEvent(16, 229, 384, 234, 0x40000000),
                fillEvent(16, 229, 200, 234, BAR_ACTIVE),
                textEvent("找到 X 1, Z 2", 16, 239, FOUND)));

        RecordingSurface idle = new RecordingSurface(6);
        AstrolabeRender.drawBottomBar(idle, geometry, 400, "空闲", false, 150,
                "出错", AstrolabeSearchResultMessage.STATUS_ERROR);
        Check.eq("底栏空闲状态 / 进度夹到 100 / 错误颜色", idle.events, List.of(
                fillEvent(16, 213, 384, 214, 0x40FFFFFF),
                textEvent("空闲", 16, 216, LABEL),
                fillEvent(16, 229, 384, 234, 0x40000000),
                fillEvent(16, 229, 384, 234, BAR_IDLE),
                textEvent("出错", 16, 239, ERROR)));
    }

    private static void tooltip() {
        RecordingSurface surface = new RecordingSurface(6);
        surface.splitLines = List.of(
                FormattedCharSequence.forward("line1", Style.EMPTY),
                FormattedCharSequence.forward("line2", Style.EMPTY));
        Component hint = Component.literal("说明");
        AstrolabeRender.drawTooltip(surface, hint, 20, 30);
        Check.eq("tooltip 折行宽度", surface.splitMaxWidth, 190);
        Check.eq("tooltip 绘制调用", surface.events,
                List.of("tooltip(2,20,30)"));
    }

    /** 构造 fill 调用记录。 */
    private static String fillEvent(int x1, int y1, int x2, int y2, int color) {
        return "fill(" + x1 + "," + y1 + "," + x2 + "," + y2 + "," + Integer.toHexString(color) + ")";
    }

    /** 构造普通文本调用记录。 */
    private static String textEvent(String text, int x, int y, int color) {
        return "text(" + text + "," + x + "," + y + "," + Integer.toHexString(color) + ")";
    }

    /** 构造小字调用记录。 */
    private static String smallEvent(String text, int x, int y, int color) {
        return "small(" + text + "," + x + "," + y + "," + Integer.toHexString(color) + ")";
    }

    /** 记录型绘制接口：固定每字宽度，只记调用。 */
    private static final class RecordingSurface implements AstrolabeRender.Surface {

        /** 每个字符的模拟宽度（逻辑像素）。 */
        private final int charWidth;

        /** 调用序列。 */
        private final List<String> events = new ArrayList<>();

        /** split 返回的行。 */
        private List<FormattedCharSequence> splitLines = List.of(
                FormattedCharSequence.forward("line", Style.EMPTY));

        /** 最近一次 split 的最大宽度。 */
        private int splitMaxWidth = -1;

        RecordingSurface(int charWidth) {
            this.charWidth = charWidth;
        }

        @Override
        public int width(String text) {
            return text.length() * charWidth;
        }

        @Override
        public String substrByWidth(String text, int maxWidth) {
            int chars = Math.max(0, maxWidth / charWidth);
            return text.substring(0, Math.min(text.length(), chars));
        }

        @Override
        public List<FormattedCharSequence> split(Component text, int maxWidth) {
            splitMaxWidth = maxWidth;
            return splitLines;
        }

        @Override
        public void fill(int x1, int y1, int x2, int y2, int color) {
            events.add(fillEvent(x1, y1, x2, y2, color));
        }

        @Override
        public void drawString(String text, int x, int y, int color) {
            events.add(textEvent(text, x, y, color));
        }

        @Override
        public void drawSmall(String text, int x, int y, int color) {
            events.add(smallEvent(text, x, y, color));
        }

        @Override
        public void renderTooltip(List<FormattedCharSequence> lines, int mouseX, int mouseY) {
            events.add("tooltip(" + lines.size() + "," + mouseX + "," + mouseY + ")");
        }
    }
}
