package com.glasstarnight.starwardhearth.client.book;

import com.glasstarnight.starwardhearth.guide.GuideBookContent;

import java.util.ArrayList;
import java.util.List;

/**
 * 星引手记的导航与视图纯逻辑（从 {@link GuideBookScreen} 拆出）。
 *
 * <p>只收「节怎么拍平、当前章的小节目录怎么生成、翻节怎么夹取、滚轮落在哪一栏、
 * 功能关闭时整章是否替换成提示页」这些不碰字体 / 控件 / 渲染的判定；原版控件、绘制与
 * 内容加载仍在界面里。这些地方写错不会编译报错，只会点错章、翻节越界或滚动落错栏，
 * 因此抽出来供纯逻辑断言锁定。</p>
 *
 * <p>编号口径与原界面保持一致：目录与标题里的章号用<b>章索引（从 0 起）</b>，
 * 页码用本章内节序号（从 1 起）。</p>
 */
public final class GuideBookNavigation {

    /** 工具类，禁止实例化。 */
    private GuideBookNavigation() {
    }

    /**
     * 一节及其所属章（目录行只记扁平索引，渲染时靠它取原文）。
     *
     * @param chapter 所属章
     * @param section 节
     */
    public record SectionRef(GuideBookContent.Chapter chapter, GuideBookContent.Section section) {
    }

    /**
     * 目录里的一行（章内视图只有节行）。
     *
     * @param text         显示文字（已含章号与节号）
     * @param sectionIndex 节行对应的全书扁平索引
     */
    public record NavRow(String text, int sectionIndex) {
    }

    /**
     * 滚轮落点所在的滚动区。
     *
     * <p>首页只滚左页；章内左栏滚目录、右栏滚正文，落点都不在可滚动区时返回 {@link #NONE}。</p>
     */
    public enum ScrollTarget {
        /** 不在任何可滚动区域。 */
        NONE,
        /** 首页左页（序言正文）。 */
        HOME,
        /** 章内左栏小节目录。 */
        SIDEBAR,
        /** 章内右栏正文。 */
        CONTENT
    }

    /**
     * 全书节列表按阅读顺序拍平。
     *
     * @param book 整本书
     * @return 不可变的节引用列表（章内顺序 = 章顺序、节顺序）
     */
    public static List<SectionRef> flatten(GuideBookContent.Book book) {
        List<SectionRef> refs = new ArrayList<>();
        for (GuideBookContent.Chapter chapter : book.chapters()) {
            for (GuideBookContent.Section section : chapter.sections()) {
                refs.add(new SectionRef(chapter, section));
            }
        }
        return List.copyOf(refs);
    }

    /**
     * 生成当前视图的目录行：首页不列节，章内只列当前章的节。
     *
     * @param book           整本书
     * @param homeView       是否停在首页
     * @param currentChapter 当前章索引（首页时无意义）
     * @return 目录行；首页 / 章索引越界 / 该章没有节时为空列表
     */
    public static List<NavRow> buildNavRows(GuideBookContent.Book book, boolean homeView, int currentChapter) {
        if (homeView || currentChapter < 0 || currentChapter >= book.chapters().size()) {
            return List.of();
        }
        GuideBookContent.Chapter chapter = book.chapters().get(currentChapter);
        int firstFlat = firstSectionOfChapter(book, currentChapter);
        List<NavRow> rows = new ArrayList<>(chapter.sections().size());
        for (int sectionIndex = 0; sectionIndex < chapter.sections().size(); sectionIndex++) {
            // 节标题保留全书编号（1.5 这类），章号由左上角的章名承担；章号沿用章索引口径
            rows.add(new NavRow(currentChapter + "." + (sectionIndex + 1) + " "
                    + chapter.sections().get(sectionIndex).title(), firstFlat + sectionIndex));
        }
        return List.copyOf(rows);
    }

    /**
     * 找某一章的第一节在全书节列表里的扁平索引。
     *
     * <p>空章返回 -1：原实现按节引用扫描，空章没有节可命中；这里保持同语义，
     * 避免把下一章的第一节误当成这一章的入口。</p>
     *
     * @param book         整本书
     * @param chapterIndex 章索引
     * @return 扁平索引；章越界或该章没有节时返回 -1
     */
    public static int firstSectionOfChapter(GuideBookContent.Book book, int chapterIndex) {
        if (chapterIndex < 0 || chapterIndex >= book.chapters().size()) {
            return -1;
        }
        if (book.chapters().get(chapterIndex).sections().isEmpty()) {
            return -1;
        }
        int first = 0;
        for (int i = 0; i < chapterIndex; i++) {
            first += book.chapters().get(i).sections().size();
        }
        return first;
    }

    /**
     * 取某一章的节数。
     *
     * @param book         整本书
     * @param chapterIndex 章索引
     * @return 节数；章越界时返回 0
     */
    public static int sectionCountOfChapter(GuideBookContent.Book book, int chapterIndex) {
        if (chapterIndex < 0 || chapterIndex >= book.chapters().size()) {
            return 0;
        }
        return book.chapters().get(chapterIndex).sections().size();
    }

    /**
     * 进入某个章是否合法：第 0 章在首页左页展示，不能从章按钮进入。
     *
     * @param book         整本书
     * @param chapterIndex 目标章索引
     * @return 可以进入返回 {@code true}
     */
    public static boolean canEnterChapter(GuideBookContent.Book book, int chapterIndex) {
        return chapterIndex > 0 && chapterIndex < book.chapters().size();
    }

    /**
     * 把节索引夹到全书节列表的合法范围。
     *
     * @param index        目标节索引
     * @param sectionCount 全书节数
     * @return 合法索引；没有节时返回 -1
     */
    public static int clampSection(int index, int sectionCount) {
        if (sectionCount <= 0) {
            return -1;
        }
        return Math.max(0, Math.min(index, sectionCount - 1));
    }

    /**
     * 在本章内翻一节：到本章首 / 末节就停，不跨章。
     *
     * @param current   当前节扁平索引
     * @param first     本章第一节扁平索引（小于 0 表示本章没有节）
     * @param last      本章最后一节扁平索引
     * @param direction -1 向左 / 1 向右 / 0 不翻
     * @return 翻节后的扁平索引
     */
    public static int stepSection(int current, int first, int last, int direction) {
        if (first < 0 || last < first) {
            return current;
        }
        if (direction < 0) {
            return Math.max(first, current - 1);
        }
        if (direction > 0) {
            return Math.min(last, current + 1);
        }
        return current;
    }

    /**
     * 把扁平节索引换算成所属章索引。
     *
     * @param book      整本书
     * @param flatIndex 扁平节索引
     * @return 章索引；越界返回 -1
     */
    public static int chapterIndexAtFlat(GuideBookContent.Book book, int flatIndex) {
        if (flatIndex < 0) {
            return -1;
        }
        int offset = 0;
        for (int chapterIndex = 0; chapterIndex < book.chapters().size(); chapterIndex++) {
            int size = book.chapters().get(chapterIndex).sections().size();
            if (flatIndex < offset + size) {
                return chapterIndex;
            }
            offset += size;
        }
        return -1;
    }

    /**
     * 把扁平节索引换算成章内节序号（从 0 起）。
     *
     * @param book      整本书
     * @param flatIndex 扁平节索引
     * @return 章内序号；越界返回 -1
     */
    public static int sectionIndexInChapter(GuideBookContent.Book book, int flatIndex) {
        int chapterIndex = chapterIndexAtFlat(book, flatIndex);
        if (chapterIndex < 0) {
            return -1;
        }
        int first = 0;
        for (int i = 0; i < chapterIndex; i++) {
            first += book.chapters().get(i).sections().size();
        }
        return flatIndex - first;
    }

    /**
     * 当前节的完整标题（"章索引.章内节号 节标题"），目录与右栏标题共用。
     *
     * @param book      整本书
     * @param flatIndex 扁平节索引
     * @return 标题；越界返回空串
     */
    public static String navTitle(GuideBookContent.Book book, int flatIndex) {
        int chapterIndex = chapterIndexAtFlat(book, flatIndex);
        if (chapterIndex < 0) {
            return "";
        }
        int sectionIndex = sectionIndexInChapter(book, flatIndex);
        return chapterIndex + "." + (sectionIndex + 1) + " "
                + book.chapters().get(chapterIndex).sections().get(sectionIndex).title();
    }

    /**
     * 取某一章的标题（越界返回空串）。
     *
     * @param book         整本书
     * @param chapterIndex 章索引
     * @return 章标题
     */
    public static String chapterTitle(GuideBookContent.Book book, int chapterIndex) {
        if (chapterIndex < 0 || chapterIndex >= book.chapters().size()) {
            return "";
        }
        return book.chapters().get(chapterIndex).title();
    }

    /**
     * 取某一章的图标物品 ID（越界或没写返回空串）。
     *
     * @param book         整本书
     * @param chapterIndex 章索引
     * @return 物品 ID（可省略命名空间）
     */
    public static String chapterIcon(GuideBookContent.Book book, int chapterIndex) {
        if (chapterIndex < 0 || chapterIndex >= book.chapters().size()) {
            return "";
        }
        return book.chapters().get(chapterIndex).icon();
    }

    /**
     * 首页左页要展示的块（第 0 章第一节的正文）。
     *
     * @param book 整本书
     * @return 块列表；没有内容时为空
     */
    public static List<GuideBookContent.Block> homeIntroBlocks(GuideBookContent.Book book) {
        if (book.chapters().isEmpty() || book.chapters().get(0).sections().isEmpty()) {
            return List.of();
        }
        return book.chapters().get(0).sections().get(0).blocks();
    }

    /**
     * 找出当前节对应的目录行索引。
     *
     * @param navRows        当前目录行
     * @param currentSection 当前节扁平索引
     * @return 行索引；找不到返回 -1
     */
    public static int currentNavRow(List<NavRow> navRows, int currentSection) {
        for (int i = 0; i < navRows.size(); i++) {
            if (navRows.get(i).sectionIndex() == currentSection) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 判断滚轮落点落在哪一栏：首页左页 / 章内左栏 / 章内右栏。
     *
     * @param mouseX   鼠标 X
     * @param mouseY   鼠标 Y
     * @param homeView 是否停在首页
     * @param geometry 当前窗口几何
     * @return 滚动目标
     */
    public static ScrollTarget scrollTarget(double mouseX, double mouseY, boolean homeView,
                                            GuideBookLayout.Geometry geometry) {
        if (homeView) {
            // 首页只滚左页正文；右页章按钮一屏放得下，不滚
            boolean insideHome = GuideBookLayout.inside(mouseX, mouseY,
                    geometry.homeLeftX(), geometry.homeLeftTop(),
                    geometry.homeLeftWidth(), geometry.contentBottom() - geometry.homeLeftTop());
            return insideHome ? ScrollTarget.HOME : ScrollTarget.NONE;
        }
        // 左栏比目录文字多留 2px 命中边（当前节金线画在 sidebarX - 2）
        boolean insideSidebar = GuideBookLayout.inside(mouseX, mouseY,
                geometry.sidebarX() - 2, geometry.sidebarTop(),
                geometry.sidebarWidth() + 2, geometry.contentBottom() - geometry.sidebarTop());
        if (insideSidebar) {
            return ScrollTarget.SIDEBAR;
        }
        boolean insideContent = GuideBookLayout.inside(mouseX, mouseY,
                geometry.contentX(), geometry.contentTop(),
                geometry.contentWidth(), geometry.contentBottom() - geometry.contentTop());
        return insideContent ? ScrollTarget.CONTENT : ScrollTarget.NONE;
    }

    /**
     * 当前章是否处于「功能被服务器关掉，整章替换为一页提示」的状态。
     *
     * @param disabledBy              内容文件里的条件键（meteor / flavor / domain；空串表示永不替换）
     * @param meteorEnabled           流星功能是否开启
     * @param flavorRulesEnabled      风味玩法规则是否开启
     * @param flavorDefinitionsEnabled 服务端风味定义是否启用（定义包尾的权威值）
     * @param domainEnabled           星引领域是否开启
     * @return 需要整章替换返回 {@code true}
     */
    public static boolean isChapterDisabled(String disabledBy, boolean meteorEnabled,
                                            boolean flavorRulesEnabled, boolean flavorDefinitionsEnabled,
                                            boolean domainEnabled) {
        return switch (disabledBy) {
            case "meteor" -> !meteorEnabled;
            // 风味两个来源都要看：快照是权威值，定义包尾也带一份；任一关掉都按整章提示处理
            case "flavor" -> !flavorRulesEnabled || !flavorDefinitionsEnabled;
            case "domain" -> !domainEnabled;
            default -> false;
        };
    }

    /**
     * 取「功能关闭」提示页的翻译键（未知条件键回退流星提示，与原界面 switch default 一致）。
     *
     * @param disabledBy 内容文件里的条件键
     * @return 翻译键
     */
    public static String disabledMessageKey(String disabledBy) {
        return switch (disabledBy) {
            case "flavor" -> "book.starwardhearth.ui.flavor_disabled";
            case "domain" -> "book.starwardhearth.ui.domain_disabled";
            default -> "book.starwardhearth.ui.meteor_disabled";
        };
    }
}
