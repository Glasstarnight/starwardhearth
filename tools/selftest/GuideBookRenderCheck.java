import com.glasstarnight.starwardhearth.client.book.GuideBookLayout;
import com.glasstarnight.starwardhearth.client.book.GuideBookLayout.ChapterCell;
import com.glasstarnight.starwardhearth.client.book.GuideBookLayout.Geometry;
import com.glasstarnight.starwardhearth.client.book.GuideBookNavigation;
import com.glasstarnight.starwardhearth.client.book.GuideBookNavigation.NavRow;
import com.glasstarnight.starwardhearth.client.book.GuideBookNavigation.SectionRef;
import com.glasstarnight.starwardhearth.client.book.GuideBookRender;
import com.glasstarnight.starwardhearth.guide.GuideBookContent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 星引手记绘制调度（{@link GuideBookRender}）的纯逻辑断言：面板、首页、侧栏、正文、
 * 底栏、滚动条与 tooltip。测试用记录型绘制接口，只断言“画在哪、什么颜色、什么文本 / 顺序”，
 * 不启动 Minecraft，也不构造物品栈。
 */
final class GuideBookRenderCheck {

    private static final int COVER = 0xFF7A4E2E;
    private static final int COVER_DARK = 0xFF5E3A20;
    private static final int PAGE = 0xFFF0E2C2;
    private static final int PAGE_EDGE = 0xFFD6C49C;
    private static final int PAGE_LINE = 0x30A0783C;
    private static final int TITLE = 0xFF6B4A1E;
    private static final int CHAPTER = 0xFF6B4A1E;
    private static final int SECTION = 0xFF7A6444;
    private static final int CURRENT = 0xFF2E1F0C;
    private static final int CURRENT_BG = 0x40C8A050;
    private static final int CURRENT_MARKER = 0xFFB8862F;
    private static final int HOVER_BG = 0x1AA0783C;
    private static final int FOOTER_HINT = 0xFF8A6E48;
    private static final int LABEL = 0xFF8A6E48;
    private static final int SCROLLBAR = 0xFF8A6234;
    private static final int CELL_HOVER = 0x30C8A050;

    private static final GuideBookContent.Block INTRO_A = block("introA");
    private static final GuideBookContent.Block INTRO_B = block("introB");
    private static final GuideBookContent.Block INTRO_C = block("introC");
    private static final GuideBookContent.Block BODY_A = block("bodyA");
    private static final GuideBookContent.Block BODY_B = block("bodyB");

    private static final GuideBookRender.Texts TEXTS = new GuideBookRender.Texts(
            "星引手记", "空书", "章节", "‹ 目录", "滚轮滚动", "操作提示", "第 2 / 2 节", null);

    private GuideBookRenderCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        ellipsize();
        panel();
        home();
        homeEmpty();
        sidebar();
        content();
        contentDisabled();
        contentEmpty();
        footer();
        tooltip();
    }

    private static GuideBookContent.Block block(String text) {
        return new GuideBookContent.Block("text", text, List.of(), List.of(), false,
                List.of(), List.of(), "");
    }

    private static GuideBookContent.Book sampleBook() {
        GuideBookContent.Chapter intro = new GuideBookContent.Chapter("intro", "book", "序章",
                List.of(new GuideBookContent.Section("s0", "卷首", List.of(INTRO_A, INTRO_B, INTRO_C))), "");
        GuideBookContent.Chapter start = new GuideBookContent.Chapter("start", "star_icon", "起步",
                List.of(new GuideBookContent.Section("s1", "第一节", List.of(BODY_A, BODY_B)),
                        new GuideBookContent.Section("s2", "第二节", List.of(BODY_B))), "");
        GuideBookContent.Chapter plain = new GuideBookContent.Chapter("plain", "", "无图",
                List.of(new GuideBookContent.Section("s3", "第三节", List.of())), "");
        return new GuideBookContent.Book(List.of(intro, start, plain));
    }

    private static GuideBookContent.Book emptyBook() {
        return new GuideBookContent.Book(List.of());
    }

    private static Geometry geometry() {
        return GuideBookLayout.build(427, 240);
    }

    private static GuideBookRender.Scene scene(GuideBookContent.Book book, List<SectionRef> sections,
                                               List<NavRow> navRows, List<ChapterCell> cells,
                                               boolean homeView, int chapter, int section,
                                               int homeScroll, int contentScroll, int sidebarScroll,
                                               int homeHeight, int contentHeight) {
        return new GuideBookRender.Scene(book, sections, navRows, cells, homeView, chapter, section,
                homeScroll, contentScroll, sidebarScroll, homeHeight, contentHeight);
    }

    private static void ellipsize() {
        RecordingSurface surface = new RecordingSurface(6);
        Check.eq("宽度够时原样返回",
                GuideBookRender.ellipsize(surface, "abcdefghij", 60), "abcdefghij");
        Check.eq("超宽截断并加省略号",
                GuideBookRender.ellipsize(surface, "abcdefghij", 36), "abc...");
        Check.eq("宽度非正时原样返回",
                GuideBookRender.ellipsize(surface, "abcdefghij", 0), "abcdefghij");
        Check.eq("放不下省略号时只剩省略号",
                GuideBookRender.ellipsize(surface, "abcdefghij", 15), "...");
    }

    private static void panel() {
        Geometry g = geometry();

        RecordingSurface home = new RecordingSurface(6);
        GuideBookRender.drawPanel(home, g, true);
        Check.eq("首页面板：书皮 / 书脊 / 书页 / 四边 / 书脊分隔线", home.events, List.of(
                fill(9, 16, 417, 224, COVER),
                fill(9, 16, 11, 224, COVER_DARK),
                fill(13, 20, 413, 220, PAGE),
                fill(13, 20, 14, 220, PAGE_EDGE),
                fill(412, 20, 413, 220, PAGE_EDGE),
                fill(13, 20, 413, 21, PAGE_EDGE),
                fill(13, 219, 413, 220, PAGE_EDGE),
                fill(213, 42, 214, 192, PAGE_LINE)));

        RecordingSurface chapter = new RecordingSurface(6);
        GuideBookRender.drawPanel(chapter, g, false);
        Check.eq("章内面板分隔线落在左栏与正文之间", chapter.events.get(7), fill(158, 42, 159, 192, PAGE_LINE));
    }

    private static void home() {
        Geometry g = geometry();
        GuideBookContent.Book book = sampleBook();
        List<SectionRef> sections = GuideBookNavigation.flatten(book);
        List<ChapterCell> cells = GuideBookLayout.buildChapterCells(3,
                g.homeRightX(), g.homeRightWidth(), g.homeRightTop(), g.contentBottom());
        GuideBookRender.Scene scene = scene(book, sections, List.of(), cells, true, 0, 0,
                50, 0, 0, 300, 0);
        RecordingSurface surface = new RecordingSurface(6);
        surface.blockHeights.put(INTRO_A, 100);
        surface.blockHeights.put(INTRO_B, 160);
        surface.blockHeights.put(INTRO_C, 200);
        surface.icons.add("star_icon");
        // 鼠标落在第 2 个章按钮（无图标，章号回退）
        GuideBookRender.drawHome(surface, g, scene, 290, 110, TEXTS);
        Check.eq("首页：书名 / 左页块裁剪 / 滚动条 / 章按钮悬停与图标回退", surface.events, List.of(
                bold("星引手记", 21, 28, TITLE),
                scissorOn(21, 42, 209, 192),
                blockEvent("introA", 21, -8, 188),
                blockEvent("introB", 21, 92, 188),
                "scissorOff",
                fill(206, 42, 208, 192, PAGE_LINE),
                fill(206, 67, 208, 142, SCROLLBAR),
                text("章节", 217, 28, LABEL),
                "icon(star_icon,261,109)",
                fill(285, 105, 309, 129, CELL_HOVER),
                text("2", 294, 113, CURRENT)));

        // 下拉滚动到首页底部：第三块进入可视区
        GuideBookRender.Scene bottom = scene(book, sections, List.of(), cells, true, 0, 0,
                150, 0, 0, 300, 0);
        RecordingSurface scrolled = new RecordingSurface(6);
        scrolled.blockHeights.put(INTRO_A, 100);
        scrolled.blockHeights.put(INTRO_B, 160);
        scrolled.blockHeights.put(INTRO_C, 200);
        GuideBookRender.drawHome(scrolled, g, bottom, -100, -100, TEXTS);
        Check.eq("首页滚到底：只画与可视区相交的块（第二块 y=-8、第三块 y=152 被画）",
                scrolled.events.stream().filter(event -> event.startsWith("block(")).toList(),
                List.of(blockEvent("introB", 21, -8, 188), blockEvent("introC", 21, 152, 188)));

        // 首页内容不足一屏：不画滚动条、不启用裁剪（内容较少）
        GuideBookRender.Scene shortContent = scene(book, sections, List.of(), cells, true, 0, 0,
                0, 0, 0, 50, 0);
        RecordingSurface noScroll = new RecordingSurface(6);
        noScroll.blockHeights.put(INTRO_A, 10);
        noScroll.blockHeights.put(INTRO_B, 10);
        noScroll.blockHeights.put(INTRO_C, 10);
        GuideBookRender.drawHome(noScroll, g, shortContent, -100, -100, TEXTS);
        Check.isTrue("首页内容不足一屏不画滚动条",
                noScroll.events.stream().noneMatch(event -> event.endsWith(Integer.toHexString(SCROLLBAR))));
    }

    private static void homeEmpty() {
        Geometry g = geometry();
        GuideBookContent.Book book = emptyBook();
        GuideBookRender.Scene scene = scene(book, List.of(), List.of(), List.of(), true, 0, 0,
                0, 0, 0, 0, 0);
        RecordingSurface surface = new RecordingSurface(6);
        GuideBookRender.drawHome(surface, g, scene, -100, -100, TEXTS);
        Check.eq("空书首页：书名 + 左页空提示 + 章节标题 + 右页空提示", surface.events, List.of(
                bold("星引手记", 21, 28, TITLE),
                text("空书", 21, 42, FOOTER_HINT),
                text("章节", 217, 28, LABEL),
                text("空书", 217, 42, FOOTER_HINT)));
    }

    private static void sidebar() {
        Geometry g = geometry();
        GuideBookContent.Book book = sampleBook();
        List<SectionRef> sections = GuideBookNavigation.flatten(book);
        List<NavRow> navRows = GuideBookNavigation.buildNavRows(book, false, 1);
        GuideBookRender.Scene scene = scene(book, sections, navRows, List.of(), false, 1, 2,
                0, 0, 0, 0, 0);
        RecordingSurface surface = new RecordingSurface(6);
        // 鼠标停在目录第 0 行（不是返回按钮）
        GuideBookRender.drawSidebar(surface, g, scene, 30, 45, TEXTS);
        Check.eq("侧栏：返回按钮 / 章名 / 悬停行 / 当前行高亮与竖线", surface.events, List.of(
                text("‹ 目录", 21, 30, TITLE),
                bold("起步", 65, 30, CHAPTER),
                fill(19, 41, 154, 51, HOVER_BG),
                text("1.1 第一节", 29, 42, SECTION),
                fill(19, 51, 154, 61, CURRENT_BG),
                fill(19, 51, 21, 61, CURRENT_MARKER),
                text("1.2 第二节", 29, 52, CURRENT)));

        RecordingSurface backHover = new RecordingSurface(6);
        GuideBookRender.drawSidebar(backHover, g, scene, 25, 30, TEXTS);
        Check.eq("侧栏返回按钮悬停底色", backHover.events.get(0), fill(19, 26, 59, 40, HOVER_BG));

        GuideBookRender.Scene noRows = scene(book, sections, List.of(), List.of(), false, 1, 1,
                0, 0, 0, 0, 0);
        RecordingSurface empty = new RecordingSurface(6);
        GuideBookRender.drawSidebar(empty, g, noRows, -100, -100, TEXTS);
        Check.eq("空目录只画返回按钮与章名", empty.events.size(), 2);
    }

    private static void content() {
        Geometry g = geometry();
        GuideBookContent.Book book = sampleBook();
        List<SectionRef> sections = GuideBookNavigation.flatten(book);
        GuideBookRender.Scene scene = scene(book, sections, List.of(), List.of(), false, 1, 1,
                0, 10, 0, 0, 200);
        RecordingSurface surface = new RecordingSurface(6);
        surface.blockHeights.put(BODY_A, 20);
        surface.blockHeights.put(BODY_B, 30);
        GuideBookRender.drawContent(surface, g, scene, TEXTS);
        Check.eq("正文：节标题 / 裁剪 / 块绘制 / 滚动条", surface.events, List.of(
                bold("1.1 第一节", 162, 28, TITLE),
                scissorOn(162, 42, 399, 192),
                blockEvent("bodyA", 162, 32, 237),
                blockEvent("bodyB", 162, 52, 237),
                "scissorOff",
                fill(405, 42, 407, 192, PAGE_LINE),
                fill(405, 49, 407, 161, SCROLLBAR)));

        // 滚太深：两个块都离开可视区，只保留裁剪与滚动条
        GuideBookRender.Scene deep = scene(book, sections, List.of(), List.of(), false, 1, 1,
                0, 180, 0, 0, 200);
        RecordingSurface culled = new RecordingSurface(6);
        culled.blockHeights.put(BODY_A, 20);
        culled.blockHeights.put(BODY_B, 30);
        GuideBookRender.drawContent(culled, g, deep, TEXTS);
        Check.isTrue("正文滚过可视区后不画任何块",
                culled.events.stream().noneMatch(event -> event.startsWith("block(")));
    }

    private static void contentDisabled() {
        Geometry g = geometry();
        GuideBookContent.Book book = sampleBook();
        List<SectionRef> sections = GuideBookNavigation.flatten(book);
        GuideBookRender.Texts texts = new GuideBookRender.Texts(
                "星引手记", "空书", "章节", "‹ 目录", "滚轮滚动", "操作提示", "第 1 / 2 节", "功能关闭提示");
        GuideBookRender.Scene scene = scene(book, sections, List.of(), List.of(), false, 1, 1,
                0, 5, 0, 0, 200);
        RecordingSurface surface = new RecordingSurface(6);
        surface.splitLines = List.of(
                FormattedCharSequence.forward("line1", Style.EMPTY),
                FormattedCharSequence.forward("line2", Style.EMPTY));
        surface.blockHeights.put(BODY_A, 20);
        surface.blockHeights.put(BODY_B, 30);
        GuideBookRender.drawContent(surface, g, scene, texts);
        Check.eq("整章替换：按行高逐行绘制提示页", surface.events, List.of(
                bold("1.1 第一节", 162, 28, TITLE),
                scissorOn(162, 42, 399, 192),
                "line(162,37," + Integer.toHexString(0xFF3A2A16) + ")",
                "line(162,46," + Integer.toHexString(0xFF3A2A16) + ")",
                "scissorOff",
                fill(405, 42, 407, 192, PAGE_LINE),
                fill(405, 45, 407, 157, SCROLLBAR)));
        Check.eq("整章替换的折行宽度 = 正文宽", surface.splitMaxWidth, 237);
        Check.eq("整章替换不画正文块",
                surface.events.stream().filter(event -> event.startsWith("block(")).count(), 0);
    }

    private static void contentEmpty() {
        Geometry g = geometry();
        GuideBookRender.Scene scene = scene(sampleBook(), List.of(), List.of(), List.of(),
                false, 1, 0, 0, 0, 0, 0, 0);
        RecordingSurface surface = new RecordingSurface(6);
        GuideBookRender.drawContent(surface, g, scene, TEXTS);
        Check.eq("空节列表只画空书提示", surface.events, List.of(text("空书", 162, 42, FOOTER_HINT)));
    }

    private static void footer() {
        Geometry g = geometry();
        GuideBookContent.Book book = sampleBook();
        List<SectionRef> sections = GuideBookNavigation.flatten(book);

        GuideBookRender.Scene homeScene = scene(book, sections, List.of(), List.of(), true, 0, 0,
                0, 0, 0, 0, 0);
        RecordingSurface home = new RecordingSurface(6);
        GuideBookRender.drawFooter(home, g, homeScene, TEXTS);
        Check.eq("首页底栏：分隔线 + 首页提示（无页码）", home.events, List.of(
                fill(162, 194, 405, 195, PAGE_LINE),
                text("滚轮滚动", 21, 196, FOOTER_HINT)));

        GuideBookRender.Scene chapterScene = scene(book, sections, List.of(), List.of(), false, 1, 2,
                0, 0, 0, 0, 0);
        RecordingSurface chapter = new RecordingSurface(6);
        GuideBookRender.drawFooter(chapter, g, chapterScene, TEXTS);
        Check.eq("章内底栏：提示 + 右对齐页码", chapter.events, List.of(
                fill(162, 194, 405, 195, PAGE_LINE),
                text("操作提示", 21, 196, FOOTER_HINT),
                text("第 2 / 2 节", 299, 196, TITLE)));

        GuideBookRender.Scene emptyBookScene = scene(emptyBook(), List.of(), List.of(), List.of(),
                true, 0, 0, 0, 0, 0, 0, 0);
        RecordingSurface emptyBook = new RecordingSurface(6);
        GuideBookRender.drawFooter(emptyBook, g, emptyBookScene, TEXTS);
        Check.eq("空书底栏给空提示", emptyBook.events, List.of(
                fill(162, 194, 405, 195, PAGE_LINE),
                text("空书", 21, 196, FOOTER_HINT)));

        GuideBookRender.Scene noSections = scene(book, List.of(), List.of(), List.of(), false, 1, 0,
                0, 0, 0, 0, 0);
        RecordingSurface noSectionsSurface = new RecordingSurface(6);
        GuideBookRender.drawFooter(noSectionsSurface, g, noSections, TEXTS);
        Check.eq("有章无节时底栏给空提示", noSectionsSurface.events, List.of(
                fill(162, 194, 405, 195, PAGE_LINE),
                text("空书", 21, 196, FOOTER_HINT)));
    }

    private static void tooltip() {
        RecordingSurface surface = new RecordingSurface(6);
        GuideBookRender.drawChapterTooltip(surface, sampleBook(), 1, 20, 30);
        Check.eq("悬停章按钮 tooltip = 章号 + 章名", surface.events, List.of("tooltip(1 起步,20,30)"));
        RecordingSurface none = new RecordingSurface(6);
        GuideBookRender.drawChapterTooltip(none, sampleBook(), 0, 20, 30);
        Check.eq("未悬停章按钮不画 tooltip", none.events.size(), 0);
    }

    private static String fill(int x1, int y1, int x2, int y2, int color) {
        return "fill(" + x1 + "," + y1 + "," + x2 + "," + y2 + "," + Integer.toHexString(color) + ")";
    }

    private static String text(String text, int x, int y, int color) {
        return "text(" + text + "," + x + "," + y + "," + Integer.toHexString(color) + ")";
    }

    private static String bold(String text, int x, int y, int color) {
        return "bold(" + text + "," + x + "," + y + "," + Integer.toHexString(color) + ")";
    }

    private static String scissorOn(int x1, int y1, int x2, int y2) {
        return "scissorOn(" + x1 + "," + y1 + "," + x2 + "," + y2 + ")";
    }

    private static String blockEvent(String text, int x, int y, int width) {
        return "block(" + text + "," + x + "," + y + "," + width + ")";
    }

    /** 记录型绘制接口：固定每字宽度，只记调用。 */
    private static final class RecordingSurface implements GuideBookRender.Surface {

        /** 每个字符的模拟宽度（逻辑像素）。 */
        private final int charWidth;

        /** 调用序列。 */
        private final List<String> events = new ArrayList<>();

        /** 块高度表（按内容块）。 */
        private final Map<GuideBookContent.Block, Integer> blockHeights = new HashMap<>();

        /** 能画成物品图标的物品 ID。 */
        private final Set<String> icons = new HashSet<>();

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
            return text.length() * this.charWidth;
        }

        @Override
        public String substrByWidth(String text, int maxWidth) {
            int chars = Math.max(0, maxWidth / this.charWidth);
            return text.substring(0, Math.min(text.length(), chars));
        }

        @Override
        public void fill(int x1, int y1, int x2, int y2, int color) {
            this.events.add(GuideBookRenderCheck.fill(x1, y1, x2, y2, color));
        }

        @Override
        public void drawString(String text, int x, int y, int color) {
            this.events.add(text(text, x, y, color));
        }

        @Override
        public void drawBoldString(String text, int x, int y, int color) {
            this.events.add(bold(text, x, y, color));
        }

        @Override
        public void enableScissor(int x1, int y1, int x2, int y2) {
            this.events.add(scissorOn(x1, y1, x2, y2));
        }

        @Override
        public void disableScissor() {
            this.events.add("scissorOff");
        }

        @Override
        public int blockHeight(GuideBookContent.Block block, int maxWidth) {
            return this.blockHeights.getOrDefault(block, 10);
        }

        @Override
        public void drawBlock(GuideBookContent.Block block, int x, int y, int maxWidth) {
            this.events.add(blockEvent(block.text(), x, y, maxWidth));
        }

        @Override
        public List<FormattedCharSequence> split(String text, int maxWidth) {
            this.splitMaxWidth = maxWidth;
            return this.splitLines;
        }

        @Override
        public void drawLine(FormattedCharSequence line, int x, int y, int color) {
            this.events.add("line(" + x + "," + y + "," + Integer.toHexString(color) + ")");
        }

        @Override
        public boolean hasIcon(String itemId) {
            return this.icons.contains(itemId);
        }

        @Override
        public void drawIcon(String itemId, int x, int y) {
            this.events.add("icon(" + itemId + "," + x + "," + y + ")");
        }

        @Override
        public void renderTooltip(String text, int mouseX, int mouseY) {
            this.events.add("tooltip(" + text + "," + mouseX + "," + mouseY + ")");
        }
    }
}
