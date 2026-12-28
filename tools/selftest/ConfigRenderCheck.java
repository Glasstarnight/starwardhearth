import com.glasstarnight.starwardhearth.client.config.ConfigGroup;
import com.glasstarnight.starwardhearth.client.config.ConfigOption;
import com.glasstarnight.starwardhearth.client.config.StarwardConfigLayout;
import com.glasstarnight.starwardhearth.client.config.StarwardConfigLayout.Row;
import com.glasstarnight.starwardhearth.client.config.StarwardConfigRender;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * 配置界面绘制调度（{@link StarwardConfigRender}）的纯逻辑断言：截断、折叠箭头、行绘制、
 * 滚动条、标题 / 说明 / 底板。测试用记录型绘制接口，只断言“画在哪、什么颜色、写了什么”。
 */
final class ConfigRenderCheck {

    private static final int TITLE = 0xFFFFFF;
    private static final int LABEL = 0xA0A0A0;
    private static final int HINT = 0x808080;
    private static final int WARNING = 0xFF8080;
    private static final int PANEL = 0x33000000;
    private static final int ROW_HOVER = 0x24FFFFFF;
    private static final int SCROLL_TRACK = 0x30FFFFFF;
    private static final int SCROLL_THUMB = 0xA0FFFFFF;
    private static final int SIDE = 0x9FC7FF;

    private static final int LIST_LEFT = 100;
    private static final int LIST_WIDTH = 400;
    private static final int LIST_TOP = 54;
    private static final int LIST_BOTTOM = 510;

    private static final ConfigGroup GROUP = ConfigGroup.group("g");
    private static final ConfigOption OPTION = new Stub("config.starwardhearth.a");

    private ConfigRenderCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        ellipsize();
        foldArrow();
        groupRows();
        optionRows();
        scrollbar();
        chrome();
        tooltip();
    }

    private static void ellipsize() {
        RecordingSurface surface = new RecordingSurface(6);
        Check.eq("宽度够时原样返回",
                StarwardConfigRender.ellipsize(surface, "abcdefghij", 60), "abcdefghij");
        Check.eq("超宽截断并加省略号",
                StarwardConfigRender.ellipsize(surface, "abcdefghij", 36), "abc...");
        Check.eq("宽度非正时原样返回",
                StarwardConfigRender.ellipsize(surface, "abcdefghij", 0), "abcdefghij");
        Check.eq("放不下省略号时只剩省略号",
                StarwardConfigRender.ellipsize(surface, "abcdefghij", 15), "...");
    }

    private static void foldArrow() {
        RecordingSurface expanded = new RecordingSurface(6);
        StarwardConfigRender.drawFoldArrow(expanded, 100, 0, true, SIDE);
        Check.eq("展开箭头四个像素层（补满 alpha）", expanded.events, List.of(
                fill(103, 0, 104, 1, 0xFF9FC7FF),
                fill(102, 1, 105, 2, 0xFF9FC7FF),
                fill(101, 2, 106, 3, 0xFF9FC7FF),
                fill(100, 3, 107, 4, 0xFF9FC7FF)));

        RecordingSurface collapsed = new RecordingSurface(6);
        StarwardConfigRender.drawFoldArrow(collapsed, 100, 0, false, SIDE);
        Check.eq("收起箭头四个像素层", collapsed.events, List.of(
                fill(100, 0, 107, 1, 0xFF9FC7FF),
                fill(101, 1, 106, 2, 0xFF9FC7FF),
                fill(102, 2, 105, 3, 0xFF9FC7FF),
                fill(103, 3, 104, 4, 0xFF9FC7FF)));
    }

    private static void groupRows() {
        Row row = new Row(null, GROUP, 0, 0, StarwardConfigLayout.GROUP_HEIGHT);
        RecordingSurface hovered = new RecordingSurface(6);
        StarwardConfigRender.drawRow(hovered, row, true, true, SIDE, LIST_LEFT, LIST_WIDTH, "标题");
        Check.eq("悬停标题行：hover 底 + 展开箭头 + 白色标题", hovered.events, List.of(
                fill(LIST_LEFT, 0, LIST_LEFT + LIST_WIDTH, 20, ROW_HOVER),
                fill(LIST_LEFT + 5, 8, LIST_LEFT + 6, 9, 0xFFFFFFFF),
                fill(LIST_LEFT + 4, 9, LIST_LEFT + 7, 10, 0xFFFFFFFF),
                fill(LIST_LEFT + 3, 10, LIST_LEFT + 8, 11, 0xFFFFFFFF),
                fill(LIST_LEFT + 2, 11, LIST_LEFT + 9, 12, 0xFFFFFFFF),
                text("标题", LIST_LEFT + 13, 6, TITLE)));

        RecordingSurface top = new RecordingSurface(6);
        StarwardConfigRender.drawRow(top, row, false, false, SIDE, LIST_LEFT, LIST_WIDTH, "标题");
        Check.eq("非悬停顶层标题用侧主题色（无 hover 底）", top.events, List.of(
                fill(LIST_LEFT + 2, 8, LIST_LEFT + 9, 9, 0xFF9FC7FF),
                fill(LIST_LEFT + 3, 9, LIST_LEFT + 8, 10, 0xFF9FC7FF),
                fill(LIST_LEFT + 4, 10, LIST_LEFT + 7, 11, 0xFF9FC7FF),
                fill(LIST_LEFT + 5, 11, LIST_LEFT + 6, 12, 0xFF9FC7FF),
                text("标题", LIST_LEFT + 13, 6, SIDE)));

        Row nested = new Row(null, GROUP, 8, 0, StarwardConfigLayout.GROUP_HEIGHT);
        RecordingSurface sub = new RecordingSurface(6);
        StarwardConfigRender.drawRow(sub, nested, false, false, SIDE, LIST_LEFT, LIST_WIDTH, "子栏目");
        Check.eq("非悬停子栏目用 8 像素缩进与灰字", sub.events, List.of(
                fill(LIST_LEFT + 10, 8, LIST_LEFT + 17, 9, 0xFFA0A0A0),
                fill(LIST_LEFT + 11, 9, LIST_LEFT + 16, 10, 0xFFA0A0A0),
                fill(LIST_LEFT + 12, 10, LIST_LEFT + 15, 11, 0xFFA0A0A0),
                fill(LIST_LEFT + 13, 11, LIST_LEFT + 14, 12, 0xFFA0A0A0),
                text("子栏目", LIST_LEFT + 21, 6, LABEL)));
    }

    private static void optionRows() {
        Row row = new Row(OPTION, null, 8, 20, StarwardConfigLayout.ROW_HEIGHT);
        RecordingSurface normal = new RecordingSurface(6);
        StarwardConfigRender.drawRow(normal, row, false, false, SIDE, LIST_LEFT, LIST_WIDTH, "选项");
        Check.eq("普通配置项：缩进 8 起点 + 灰字", normal.events, List.of(
                text("选项", LIST_LEFT + 16, 26, LABEL)));

        RecordingSurface hovered = new RecordingSurface(6);
        StarwardConfigRender.drawRow(hovered, row, true, false, SIDE, LIST_LEFT, LIST_WIDTH, "选项");
        Check.eq("悬停配置项刷白", hovered.events, List.of(
                text("选项", LIST_LEFT + 16, 26, TITLE)));

        Row header = new Row(new StarwardConfigLayout.GroupHeader("g.group"), null, 8, 40, 20);
        RecordingSurface headerSurface = new RecordingSurface(6);
        StarwardConfigRender.drawRow(headerSurface, header, false, false, SIDE, LIST_LEFT, LIST_WIDTH, "分组");
        Check.eq("分组小标题用更暗的灰", headerSurface.events, List.of(
                text("分组", LIST_LEFT + 16, 46, HINT)));

        Row warning = new Row(new StarwardConfigLayout.WarningHint("w.key"), null, 8, 60, 14);
        RecordingSurface warningSurface = new RecordingSurface(6);
        StarwardConfigRender.drawRow(warningSurface, warning, false, false, SIDE, LIST_LEFT, LIST_WIDTH, "警告");
        Check.eq("性能警告行用红字并下移 1 像素", warningSurface.events, List.of(
                text("警告", LIST_LEFT + 16, 64, WARNING)));

        Row empty = new Row(null, null, 0, 0, 20);
        RecordingSurface emptySurface = new RecordingSurface(6);
        StarwardConfigRender.drawRow(emptySurface, empty, false, false, SIDE, LIST_LEFT, LIST_WIDTH, "x");
        Check.eq("空行什么都不画", emptySurface.events, List.of());

        String longText = "abcdefghijklmnopqrstuvwxyz0123456789";
        RecordingSurface clip = new RecordingSurface(6);
        StarwardConfigRender.drawRow(clip, row, false, false, SIDE, LIST_LEFT, 300, longText);
        Check.eq("配置项按左侧标签区宽度截断", clip.events, List.of(
                text("abcdefghijklmnopqrstu...", LIST_LEFT + 16, 26, LABEL)));
    }

    private static void scrollbar() {
        RecordingSurface none = new RecordingSurface(6);
        StarwardConfigRender.renderScrollbar(none, LIST_LEFT, LIST_WIDTH, LIST_TOP, LIST_BOTTOM, 456, 0);
        Check.eq("内容一屏放得下时不画滚动条", none.events, List.of());

        RecordingSurface top = new RecordingSurface(6);
        StarwardConfigRender.renderScrollbar(top, LIST_LEFT, LIST_WIDTH, LIST_TOP, LIST_BOTTOM, 912, 0);
        Check.eq("滚动条在顶部：轨道与滑块", top.events, List.of(
                fill(LIST_LEFT + LIST_WIDTH + 4, LIST_TOP, LIST_LEFT + LIST_WIDTH + 7, LIST_BOTTOM, SCROLL_TRACK),
                fill(LIST_LEFT + LIST_WIDTH + 4, LIST_TOP, LIST_LEFT + LIST_WIDTH + 7, LIST_TOP + 228, SCROLL_THUMB)));

        RecordingSurface scrolled = new RecordingSurface(6);
        StarwardConfigRender.renderScrollbar(scrolled, LIST_LEFT, LIST_WIDTH, LIST_TOP, LIST_BOTTOM, 912, 228);
        Check.eq("滚动到中间滑块下移", scrolled.events, List.of(
                fill(LIST_LEFT + LIST_WIDTH + 4, LIST_TOP, LIST_LEFT + LIST_WIDTH + 7, LIST_BOTTOM, SCROLL_TRACK),
                fill(LIST_LEFT + LIST_WIDTH + 4, 168, LIST_LEFT + LIST_WIDTH + 7, 396, SCROLL_THUMB)));
    }

    private static void chrome() {
        StarwardConfigRender.Frame frame = new StarwardConfigRender.Frame(
                800, 600, LIST_LEFT, LIST_WIDTH, LIST_TOP, LIST_BOTTOM, 47, 188);
        RecordingSurface surface = new RecordingSurface(6);
        StarwardConfigRender.drawChrome(surface, frame, "配置", "本侧说明", "关闭时保存");
        Check.eq("标题 / 侧说明 / 底部提示 / 底板", surface.events, List.of(
                centered("配置", 400, 8, TITLE),
                centered("本侧说明", 400, 47, HINT),
                centered("关闭时保存", LIST_LEFT + LIST_WIDTH / 2, 580, HINT),
                fill(LIST_LEFT - 5, LIST_TOP, LIST_LEFT + LIST_WIDTH + 9, LIST_BOTTOM, PANEL)));

        String longText = "abcdefghijklmnopqrstuvwxyz0123456789abcdefghijklmnopqrstuvwxyz0123456789abcdefghijklmnopqrst";
        RecordingSurface clip = new RecordingSurface(6);
        StarwardConfigRender.drawChrome(clip, frame, "配置", longText, longText);
        Check.eq("侧说明与底部提示分别按各自宽度截断", clip.events, List.of(
                centered("配置", 400, 8, TITLE),
                centered("abcdefghijklmnopqrstuvwxyz0123456789abcdefghijklmnopqrstuvwxyz0...", 400, 47, HINT),
                centered("abcdefghijklmnopqrstuvwxyz01...", LIST_LEFT + LIST_WIDTH / 2, 580, HINT),
                fill(LIST_LEFT - 5, LIST_TOP, LIST_LEFT + LIST_WIDTH + 9, LIST_BOTTOM, PANEL)));
    }

    private static void tooltip() {
        RecordingSurface surface = new RecordingSurface(6);
        surface.splitLines = List.of(
                FormattedCharSequence.forward("a", Style.EMPTY),
                FormattedCharSequence.forward("b", Style.EMPTY));
        Row groupRow = new Row(null, GROUP, 0, 0, 20);
        StarwardConfigRender.drawTooltip(surface, groupRow,
                Component.literal("标题"), Component.literal("说明"), 20, 30);
        Check.eq("tooltip 按 标题(白) / 空白 / 说明(灰) 折行", surface.events, List.of(
                "split(标题,190,ffffff)",
                "split( ,190,none)",
                "split(说明,190,aaaaaa)",
                "tooltip(6,20,30)"));

        RecordingSurface empty = new RecordingSurface(6);
        Row emptyRow = new Row(null, null, 0, 0, 20);
        StarwardConfigRender.drawTooltip(empty, emptyRow,
                Component.literal("x"), Component.literal("y"), 1, 2);
        Check.eq("空行不弹 tooltip", empty.events, List.of());
    }

    private static String fill(int x1, int y1, int x2, int y2, int color) {
        return "fill(" + x1 + "," + y1 + "," + x2 + "," + y2 + "," + Integer.toHexString(color) + ")";
    }

    private static String text(String text, int x, int y, int color) {
        return "text(" + text + "," + x + "," + y + "," + Integer.toHexString(color) + ")";
    }

    private static String centered(String text, int centerX, int y, int color) {
        return "centered(" + text + "," + centerX + "," + y + "," + Integer.toHexString(color) + ")";
    }

    /** 固定每字宽度的记录型绘制接口。 */
    private static final class RecordingSurface implements StarwardConfigRender.Surface {

        private final int charWidth;
        private final List<String> events = new ArrayList<>();
        private List<FormattedCharSequence> splitLines = List.of(
                FormattedCharSequence.forward("line", Style.EMPTY));

        private RecordingSurface(int charWidth) {
            this.charWidth = charWidth;
        }

        @Override
        public int width(String text) {
            return text.length() * this.charWidth;
        }

        @Override
        public String substrByWidth(String text, int maxWidth) {
            int count = Math.max(0, maxWidth / this.charWidth);
            return text.length() <= count ? text : text.substring(0, count);
        }

        @Override
        public void fill(int x1, int y1, int x2, int y2, int color) {
            this.events.add("fill(" + x1 + "," + y1 + "," + x2 + "," + y2 + "," + Integer.toHexString(color) + ")");
        }

        @Override
        public void drawString(String text, int x, int y, int color) {
            this.events.add("text(" + text + "," + x + "," + y + "," + Integer.toHexString(color) + ")");
        }

        @Override
        public void drawCenteredString(String text, int centerX, int y, int color) {
            this.events.add("centered(" + text + "," + centerX + "," + y + "," + Integer.toHexString(color) + ")");
        }

        @Override
        public List<FormattedCharSequence> split(Component text, int maxWidth) {
            String color = text.getStyle().getColor() == null
                    ? "none" : Integer.toHexString(text.getStyle().getColor().getValue());
            this.events.add("split(" + text.getString() + "," + maxWidth + "," + color + ")");
            return this.splitLines;
        }

        @Override
        public void renderTooltip(List<FormattedCharSequence> lines, int mouseX, int mouseY) {
            this.events.add("tooltip(" + lines.size() + "," + mouseX + "," + mouseY + ")");
        }
    }

    /** 只提供翻译键的最小配置项桩。 */
    private record Stub(String key) implements ConfigOption {

        @Override
        public String labelKey() {
            return this.key;
        }

        @Override
        public String descriptionKey() {
            return this.key + ".tooltip";
        }

        @Override
        public AbstractWidget createWidget(int x, int y, int width, int height) {
            return null;
        }
    }
}
