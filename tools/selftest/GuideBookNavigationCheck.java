import com.glasstarnight.starwardhearth.client.book.GuideBookLayout;
import com.glasstarnight.starwardhearth.client.book.GuideBookLayout.Geometry;
import com.glasstarnight.starwardhearth.client.book.GuideBookNavigation;
import com.glasstarnight.starwardhearth.client.book.GuideBookNavigation.NavRow;
import com.glasstarnight.starwardhearth.client.book.GuideBookNavigation.ScrollTarget;
import com.glasstarnight.starwardhearth.client.book.GuideBookNavigation.SectionRef;
import com.glasstarnight.starwardhearth.guide.GuideBookContent;

import java.util.List;

/**
 * 星引手记导航与视图纯逻辑（{@link GuideBookNavigation}）的断言。
 *
 * <p>这些判定原先内联在 {@code GuideBookScreen} 里：节拍平、目录行编号、章内翻节夹取、
 * 滚轮落栏、功能关闭时整章替换。写错不会编译报错，只会翻错章 / 越界 / 滚错栏，
 * 所以抽出来在裸 JVM 里锁定。不启动 Minecraft，也不创建原版控件。</p>
 */
final class GuideBookNavigationCheck {

    private GuideBookNavigationCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        flattenAndIndex();
        navRows();
        chapterAccess();
        clampAndStep();
        titles();
        homeIntro();
        currentRow();
        scrollAims();
        disabledChapters();
    }

    /** 6 章样例书：第 0 章 1 节、第 1 章 2 节、第 2 章空章、第 3/4/5 章各 1 节。 */
    private static GuideBookContent.Book sampleBook() {
        GuideBookContent.Chapter intro = new GuideBookContent.Chapter("intro", "book", "序章",
                List.of(section("s0", "卷首", "intro")), "");
        GuideBookContent.Chapter start = new GuideBookContent.Chapter("start", "star_key", "起步",
                List.of(section("s1", "第一节", "a"), section("s2", "第二节", "b")), "");
        GuideBookContent.Chapter empty = new GuideBookContent.Chapter("empty", "", "空章",
                List.of(), "");
        GuideBookContent.Chapter flavor = new GuideBookContent.Chapter("flavor", "flame", "风味",
                List.of(section("s3", "风味节", "f")), "flavor");
        GuideBookContent.Chapter domain = new GuideBookContent.Chapter("domain", "", "领域",
                List.of(section("s4", "领域节", "d")), "domain");
        GuideBookContent.Chapter plain = new GuideBookContent.Chapter("plain", "", "普通",
                List.of(section("s5", "普通节", "p")), "meteor");
        return new GuideBookContent.Book(List.of(intro, start, empty, flavor, domain, plain));
    }

    private static GuideBookContent.Section section(String id, String title, String blockText) {
        return new GuideBookContent.Section(id, title, List.of(block(blockText)));
    }

    private static GuideBookContent.Block block(String text) {
        return new GuideBookContent.Block("text", text, List.of(), List.of(), false,
                List.of(), List.of(), "");
    }

    private static void flattenAndIndex() {
        GuideBookContent.Book book = sampleBook();
        List<SectionRef> refs = GuideBookNavigation.flatten(book);
        Check.eq("拍平后全书 6 节", refs.size(), 6);
        Check.eq("第 0 节属于第 0 章", refs.get(0).chapter().id(), "intro");
        Check.eq("第 0 节是卷首", refs.get(0).section().id(), "s0");
        Check.eq("第 1 节属于第 1 章", refs.get(1).chapter().id(), "start");
        Check.eq("第 2 节是起步第二节", refs.get(2).section().id(), "s2");
        Check.eq("空章被跳过：第 3 节属于风味章", refs.get(3).chapter().id(), "flavor");
        Check.eq("第 5 节是普通章第一节", refs.get(5).section().id(), "s5");
        Check.eq("扁平索引 -1 没有章", GuideBookNavigation.chapterIndexAtFlat(book, -1), -1);
        Check.eq("扁平索引 0 属于第 0 章", GuideBookNavigation.chapterIndexAtFlat(book, 0), 0);
        Check.eq("扁平索引 1 属于第 1 章", GuideBookNavigation.chapterIndexAtFlat(book, 1), 1);
        Check.eq("扁平索引 2 属于第 1 章", GuideBookNavigation.chapterIndexAtFlat(book, 2), 1);
        Check.eq("空章无节：扁平索引 3 属于第 3 章", GuideBookNavigation.chapterIndexAtFlat(book, 3), 3);
        Check.eq("扁平索引 4 属于第 4 章", GuideBookNavigation.chapterIndexAtFlat(book, 4), 4);
        Check.eq("扁平索引 5 属于第 5 章", GuideBookNavigation.chapterIndexAtFlat(book, 5), 5);
        Check.eq("扁平索引 6 越界", GuideBookNavigation.chapterIndexAtFlat(book, 6), -1);
        Check.eq("节 0 的章内序号 0", GuideBookNavigation.sectionIndexInChapter(book, 0), 0);
        Check.eq("节 1 的章内序号 0", GuideBookNavigation.sectionIndexInChapter(book, 1), 0);
        Check.eq("节 2 的章内序号 1", GuideBookNavigation.sectionIndexInChapter(book, 2), 1);
        Check.eq("节 3 的章内序号 0", GuideBookNavigation.sectionIndexInChapter(book, 3), 0);
        Check.eq("节 5 的章内序号 0", GuideBookNavigation.sectionIndexInChapter(book, 5), 0);
        Check.eq("章内序号：越界 -1", GuideBookNavigation.sectionIndexInChapter(book, -1), -1);
        Check.eq("章内序号：越界 6", GuideBookNavigation.sectionIndexInChapter(book, 6), -1);
    }

    private static void navRows() {
        GuideBookContent.Book book = sampleBook();
        Check.eq("首页不列目录行", GuideBookNavigation.buildNavRows(book, true, 1).size(), 0);
        List<NavRow> rows = GuideBookNavigation.buildNavRows(book, false, 1);
        Check.eq("第 1 章目录 2 行", rows.size(), 2);
        Check.eq("第 1 章第 1 行文字（章号用章索引）", rows.get(0).text(), "1.1 第一节");
        Check.eq("第 1 章第 1 行扁平索引", rows.get(0).sectionIndex(), 1);
        Check.eq("第 1 章第 2 行文字", rows.get(1).text(), "1.2 第二节");
        Check.eq("第 1 章第 2 行扁平索引", rows.get(1).sectionIndex(), 2);
        List<NavRow> emptyChapter = GuideBookNavigation.buildNavRows(book, false, 2);
        Check.eq("空章目录为空", emptyChapter.size(), 0);
        Check.eq("章索引越界 -1 目录为空", GuideBookNavigation.buildNavRows(book, false, -1).size(), 0);
        Check.eq("章索引越界 6 目录为空", GuideBookNavigation.buildNavRows(book, false, 6).size(), 0);
        List<NavRow> introRows = GuideBookNavigation.buildNavRows(book, false, 0);
        Check.eq("第 0 章目录 1 行", introRows.size(), 1);
        Check.eq("第 0 章目录行文字", introRows.get(0).text(), "0.1 卷首");
        Check.eq("第 0 章目录行扁平索引", introRows.get(0).sectionIndex(), 0);
    }

    private static void chapterAccess() {
        GuideBookContent.Book book = sampleBook();
        Check.isTrue("第 0 章不能从章按钮进入", !GuideBookNavigation.canEnterChapter(book, 0));
        Check.isTrue("第 1 章可以进入", GuideBookNavigation.canEnterChapter(book, 1));
        Check.isTrue("第 5 章可以进入", GuideBookNavigation.canEnterChapter(book, 5));
        Check.isTrue("第 6 章越界", !GuideBookNavigation.canEnterChapter(book, 6));
        Check.isTrue("第 -1 章越界", !GuideBookNavigation.canEnterChapter(book, -1));

        Check.eq("首节：越界 -1", GuideBookNavigation.firstSectionOfChapter(book, -1), -1);
        Check.eq("首节：第 0 章", GuideBookNavigation.firstSectionOfChapter(book, 0), 0);
        Check.eq("首节：第 1 章", GuideBookNavigation.firstSectionOfChapter(book, 1), 1);
        Check.eq("首节：空章返回 -1", GuideBookNavigation.firstSectionOfChapter(book, 2), -1);
        Check.eq("首节：第 3 章", GuideBookNavigation.firstSectionOfChapter(book, 3), 3);
        Check.eq("首节：第 4 章", GuideBookNavigation.firstSectionOfChapter(book, 4), 4);
        Check.eq("首节：第 5 章", GuideBookNavigation.firstSectionOfChapter(book, 5), 5);
        Check.eq("首节：越界 6", GuideBookNavigation.firstSectionOfChapter(book, 6), -1);

        Check.eq("节数：越界 -1", GuideBookNavigation.sectionCountOfChapter(book, -1), 0);
        Check.eq("节数：第 0 章", GuideBookNavigation.sectionCountOfChapter(book, 0), 1);
        Check.eq("节数：第 1 章", GuideBookNavigation.sectionCountOfChapter(book, 1), 2);
        Check.eq("节数：空章", GuideBookNavigation.sectionCountOfChapter(book, 2), 0);
        Check.eq("节数：第 5 章", GuideBookNavigation.sectionCountOfChapter(book, 5), 1);
        Check.eq("节数：越界 6", GuideBookNavigation.sectionCountOfChapter(book, 6), 0);
    }

    private static void clampAndStep() {
        Check.eq("节索引夹取：正常值", GuideBookNavigation.clampSection(3, 6), 3);
        Check.eq("节索引夹取：负值归 0", GuideBookNavigation.clampSection(-5, 6), 0);
        Check.eq("节索引夹取：超上限归末节", GuideBookNavigation.clampSection(99, 6), 5);
        Check.eq("节索引夹取：没有节返回 -1", GuideBookNavigation.clampSection(0, 0), -1);
        Check.eq("节索引夹取：负总数返回 -1", GuideBookNavigation.clampSection(5, -3), -1);

        Check.eq("向左：在首节就地停", GuideBookNavigation.stepSection(1, 1, 2, -1), 1);
        Check.eq("向右：从首节到次节", GuideBookNavigation.stepSection(1, 1, 2, 1), 2);
        Check.eq("向右：在末节就地停", GuideBookNavigation.stepSection(2, 1, 2, 1), 2);
        Check.eq("向左：从末节回次首", GuideBookNavigation.stepSection(2, 1, 2, -1), 1);
        Check.eq("向右：当前在章前也夹进本章", GuideBookNavigation.stepSection(0, 1, 2, 1), 1);
        Check.eq("向左：当前在章前仍夹到首节", GuideBookNavigation.stepSection(0, 1, 2, -1), 1);
        Check.eq("单节章：向右仍停在本节", GuideBookNavigation.stepSection(3, 3, 3, 1), 3);
        Check.eq("方向 0：不变", GuideBookNavigation.stepSection(2, 1, 2, 0), 2);
        Check.eq("空章（first=-1）：不变", GuideBookNavigation.stepSection(3, -1, 2, 1), 3);
        Check.eq("非法区间（last<first）：不变", GuideBookNavigation.stepSection(3, 5, 4, 1), 3);
    }

    private static void titles() {
        GuideBookContent.Book book = sampleBook();
        Check.eq("完整标题：第 0 节", GuideBookNavigation.navTitle(book, 0), "0.1 卷首");
        Check.eq("完整标题：第 2 节", GuideBookNavigation.navTitle(book, 2), "1.2 第二节");
        Check.eq("完整标题：第 5 节", GuideBookNavigation.navTitle(book, 5), "5.1 普通节");
        Check.eq("完整标题：越界 -1", GuideBookNavigation.navTitle(book, -1), "");
        Check.eq("完整标题：越界 6", GuideBookNavigation.navTitle(book, 6), "");

        Check.eq("章标题：第 0 章", GuideBookNavigation.chapterTitle(book, 0), "序章");
        Check.eq("章标题：第 1 章", GuideBookNavigation.chapterTitle(book, 1), "起步");
        Check.eq("章标题：第 5 章", GuideBookNavigation.chapterTitle(book, 5), "普通");
        Check.eq("章标题：越界 -1", GuideBookNavigation.chapterTitle(book, -1), "");
        Check.eq("章标题：越界 6", GuideBookNavigation.chapterTitle(book, 6), "");
        Check.eq("章图标：第 0 章", GuideBookNavigation.chapterIcon(book, 0), "book");
        Check.eq("章图标：第 1 章", GuideBookNavigation.chapterIcon(book, 1), "star_key");
        Check.eq("章图标：未写返回空串", GuideBookNavigation.chapterIcon(book, 2), "");
        Check.eq("章图标：第 3 章", GuideBookNavigation.chapterIcon(book, 3), "flame");
        Check.eq("章图标：越界 -1", GuideBookNavigation.chapterIcon(book, -1), "");
        Check.eq("章图标：越界 6", GuideBookNavigation.chapterIcon(book, 6), "");
    }

    private static void homeIntro() {
        List<GuideBookContent.Block> blocks = GuideBookNavigation.homeIntroBlocks(sampleBook());
        Check.eq("首页左页取第 0 章第一节的正文", blocks.size(), 1);
        Check.eq("首页左页正文块文字", blocks.get(0).text(), "intro");
        GuideBookContent.Book noChapters = new GuideBookContent.Book(List.of());
        Check.eq("空书首页无正文", GuideBookNavigation.homeIntroBlocks(noChapters).size(), 0);
        GuideBookContent.Book noSections = new GuideBookContent.Book(List.of(
                new GuideBookContent.Chapter("x", "", "空", List.of(), "")));
        Check.eq("第 0 章没有节时首页无正文", GuideBookNavigation.homeIntroBlocks(noSections).size(), 0);
        GuideBookContent.Book noBlocks = new GuideBookContent.Book(List.of(
                new GuideBookContent.Chapter("x", "", "无块", List.of(
                        new GuideBookContent.Section("s", "空节", List.of())), "")));
        Check.eq("第 0 章第一节没有块时首页无正文", GuideBookNavigation.homeIntroBlocks(noBlocks).size(), 0);
    }

    private static void currentRow() {
        List<NavRow> rows = GuideBookNavigation.buildNavRows(sampleBook(), false, 1);
        Check.eq("当前节 1 对应第 0 行", GuideBookNavigation.currentNavRow(rows, 1), 0);
        Check.eq("当前节 2 对应第 1 行", GuideBookNavigation.currentNavRow(rows, 2), 1);
        Check.eq("当前节不在目录里返回 -1", GuideBookNavigation.currentNavRow(rows, 0), -1);
        Check.eq("空目录返回 -1", GuideBookNavigation.currentNavRow(List.of(), 1), -1);
    }

    private static void scrollAims() {
        Geometry g = GuideBookLayout.build(427, 240);
        Check.eq("首页：左页左上角命中左页", GuideBookNavigation.scrollTarget(21, 42, true, g),
                ScrollTarget.HOME);
        Check.eq("首页：左页右下内侧命中左页", GuideBookNavigation.scrollTarget(208, 191, true, g),
                ScrollTarget.HOME);
        Check.eq("首页：左页左边界外 1 像素", GuideBookNavigation.scrollTarget(20, 42, true, g),
                ScrollTarget.NONE);
        Check.eq("首页：左页上边界外 1 像素", GuideBookNavigation.scrollTarget(21, 41, true, g),
                ScrollTarget.NONE);
        Check.eq("首页：左页右边界（不含）", GuideBookNavigation.scrollTarget(209, 42, true, g),
                ScrollTarget.NONE);
        Check.eq("首页：左页下边界（不含）", GuideBookNavigation.scrollTarget(21, 192, true, g),
                ScrollTarget.NONE);
        Check.eq("首页：右页不滚动", GuideBookNavigation.scrollTarget(300, 42, true, g),
                ScrollTarget.NONE);

        Check.eq("章内：目录左扩 2px 命中", GuideBookNavigation.scrollTarget(19, 42, false, g),
                ScrollTarget.SIDEBAR);
        Check.eq("章内：目录左扩外 1 像素", GuideBookNavigation.scrollTarget(18, 42, false, g),
                ScrollTarget.NONE);
        Check.eq("章内：目录右边界内 1 像素", GuideBookNavigation.scrollTarget(153, 42, false, g),
                ScrollTarget.SIDEBAR);
        Check.eq("章内：目录右边界（不含）", GuideBookNavigation.scrollTarget(154, 42, false, g),
                ScrollTarget.NONE);
        Check.eq("章内：目录下边界内 1 像素", GuideBookNavigation.scrollTarget(20, 191, false, g),
                ScrollTarget.SIDEBAR);
        Check.eq("章内：目录下边界（不含）", GuideBookNavigation.scrollTarget(20, 192, false, g),
                ScrollTarget.NONE);
        Check.eq("章内：正文左上角命中正文", GuideBookNavigation.scrollTarget(162, 42, false, g),
                ScrollTarget.CONTENT);
        Check.eq("章内：正文右下内侧命中正文", GuideBookNavigation.scrollTarget(398, 191, false, g),
                ScrollTarget.CONTENT);
        Check.eq("章内：正文右边界（不含）", GuideBookNavigation.scrollTarget(399, 42, false, g),
                ScrollTarget.NONE);
        Check.eq("章内：正文下边界（不含）", GuideBookNavigation.scrollTarget(162, 192, false, g),
                ScrollTarget.NONE);
        Check.eq("章内：正文上边界外 1 像素", GuideBookNavigation.scrollTarget(162, 41, false, g),
                ScrollTarget.NONE);
        Check.eq("章内：两栏之间空隙", GuideBookNavigation.scrollTarget(161, 42, false, g),
                ScrollTarget.NONE);
        Check.eq("章内：面板上方空白", GuideBookNavigation.scrollTarget(20, 20, false, g),
                ScrollTarget.NONE);
    }

    private static void disabledChapters() {
        Check.isTrue("空条件：功能全关也不替换",
                !GuideBookNavigation.isChapterDisabled("", false, false, false, false));
        Check.isTrue("流星关闭：整章替换",
                GuideBookNavigation.isChapterDisabled("meteor", false, true, true, true));
        Check.isTrue("流星开启：不替换",
                !GuideBookNavigation.isChapterDisabled("meteor", true, false, false, false));
        Check.isTrue("风味规则关闭：整章替换",
                GuideBookNavigation.isChapterDisabled("flavor", true, false, true, true));
        Check.isTrue("风味定义关闭：整章替换",
                GuideBookNavigation.isChapterDisabled("flavor", true, true, false, true));
        Check.isTrue("风味规则与定义都开：不替换",
                !GuideBookNavigation.isChapterDisabled("flavor", true, true, true, true));
        Check.isTrue("领域关闭：整章替换",
                GuideBookNavigation.isChapterDisabled("domain", true, true, true, false));
        Check.isTrue("领域开启：不替换",
                !GuideBookNavigation.isChapterDisabled("domain", true, true, true, true));
        Check.isTrue("未知条件键：不替换",
                !GuideBookNavigation.isChapterDisabled("unknown", false, false, false, false));

        Check.eq("提示键：风味", GuideBookNavigation.disabledMessageKey("flavor"),
                "book.starwardhearth.ui.flavor_disabled");
        Check.eq("提示键：领域", GuideBookNavigation.disabledMessageKey("domain"),
                "book.starwardhearth.ui.domain_disabled");
        Check.eq("提示键：流星", GuideBookNavigation.disabledMessageKey("meteor"),
                "book.starwardhearth.ui.meteor_disabled");
        Check.eq("提示键：未知回退流星", GuideBookNavigation.disabledMessageKey("unknown"),
                "book.starwardhearth.ui.meteor_disabled");
        Check.eq("提示键：空串回退流星", GuideBookNavigation.disabledMessageKey(""),
                "book.starwardhearth.ui.meteor_disabled");
    }
}
