import com.glasstarnight.starwardhearth.client.book.GuideBookLayout;
import com.glasstarnight.starwardhearth.client.book.GuideBookLayout.ChapterCell;
import com.glasstarnight.starwardhearth.client.book.GuideBookLayout.Geometry;

import java.util.List;

/**
 * 星引手记布局、章按钮命中与滚动计算（{@link GuideBookLayout}）的纯逻辑断言。
 *
 * <p>这些判定原先内联在 {@code GuideBookScreen} 里，写错不会编译报错、只会让章按钮
 * 跑出右页、点错章节或滚动越界。测试不启动 Minecraft，也不创建原版控件。</p>
 */
final class GuideBookLayoutCheck {

    private GuideBookLayoutCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        geometry();
        narrowGeometry();
        tinyGeometry();
        chapterCells();
        chapterHit();
        navRowAt();
        scrollClamp();
        ensureSidebarScroll();
        scrollDirection();
    }

    private static void geometry() {
        Geometry g = GuideBookLayout.build(427, 240);
        Check.eq("427x240 面板左边界", g.panelLeft(), 13);
        Check.eq("427x240 面板上边界", g.panelTop(), 20);
        Check.eq("427x240 面板右边界", g.panelRight(), 413);
        Check.eq("427x240 面板下边界", g.panelBottom(), 220);
        Check.eq("427x240 左栏左边界", g.sidebarX(), 21);
        Check.eq("427x240 左栏宽度（面板宽 1/3 四舍五入）", g.sidebarWidth(), 133);
        Check.eq("427x240 目录起点 Y", g.sidebarTop(), 42);
        Check.eq("427x240 正文左边界", g.contentX(), 162);
        Check.eq("427x240 正文宽度（右留 6 给滚动条）", g.contentWidth(), 237);
        Check.eq("427x240 正文上边界与目录同高", g.contentTop(), g.sidebarTop());
        Check.eq("427x240 正文下边界扣底栏", g.contentBottom(), 192);
        Check.eq("427x240 首页左页左边界", g.homeLeftX(), 21);
        Check.eq("427x240 首页左页宽度", g.homeLeftWidth(), 188);
        Check.eq("427x240 首页右页左边界", g.homeRightX(), 217);
        Check.eq("427x240 首页右页宽度与左页相等", g.homeRightWidth(), g.homeLeftWidth());
        Check.eq("427x240 首页内容起始 Y", g.homeLeftTop(), 42);
        Check.eq("427x240 首页右页按钮起始 Y 与左页相同", g.homeRightTop(), g.homeLeftTop());

        Geometry big = GuideBookLayout.build(1000, 800);
        Check.eq("大窗口面板宽封顶 400", big.panelRight() - big.panelLeft(), 400);
        Check.eq("大窗口面板高封顶 200", big.panelBottom() - big.panelTop(), 200);
        Check.eq("大窗口面板水平居中", big.panelLeft(), 300);
        Check.eq("大窗口面板垂直居中", big.panelTop(), 300);
        Check.eq("大窗口正文下边界", big.contentBottom(), 472);
    }

    private static void narrowGeometry() {
        Geometry g = GuideBookLayout.build(160, 120);
        Check.eq("160x120 面板左边界", g.panelLeft(), 10);
        Check.eq("160x120 面板上边界", g.panelTop(), 10);
        Check.eq("160x120 面板右边界", g.panelRight(), 150);
        Check.eq("160x120 面板下边界", g.panelBottom(), 110);
        Check.eq("160x120 左栏宽度下限 64", g.sidebarWidth(), 64);
        Check.eq("160x120 目录起点 Y", g.sidebarTop(), 32);
        Check.eq("160x120 正文左边界", g.contentX(), 90);
        Check.eq("160x120 正文宽度", g.contentWidth(), 46);
        Check.eq("160x120 正文下边界", g.contentBottom(), 82);
        Check.eq("160x120 首页左页左边界", g.homeLeftX(), 18);
        Check.eq("160x120 首页左页宽度", g.homeLeftWidth(), 58);
        Check.eq("160x120 首页右页左边界", g.homeRightX(), 84);
        Check.eq("160x120 首页内容起始 Y", g.homeLeftTop(), 32);
    }

    private static void tinyGeometry() {
        Geometry g = GuideBookLayout.build(100, 80);
        Check.eq("100x80 面板左边界（窄于最小宽度时居中）", g.panelLeft(), -10);
        Check.eq("100x80 面板上边界（矮于最小高度时居中）", g.panelTop(), -10);
        Check.eq("100x80 面板右边界", g.panelRight(), 110);
        Check.eq("100x80 面板下边界", g.panelBottom(), 90);
        Check.eq("100x80 左栏左边界", g.sidebarX(), -2);
        Check.eq("100x80 左栏宽度下限 64", g.sidebarWidth(), 64);
        Check.eq("100x80 正文左边界", g.contentX(), 70);
        Check.eq("100x80 正文宽度下限 40", g.contentWidth(), 40);
        Check.eq("100x80 正文下边界", g.contentBottom(), 62);
        Check.eq("100x80 首页左页宽度下限 40", g.homeLeftWidth(), 48);
        Check.eq("100x80 首页右页左边界", g.homeRightX(), 54);
    }

    private static void chapterCells() {
        Geometry g = GuideBookLayout.build(427, 240);
        List<ChapterCell> cells = GuideBookLayout.buildChapterCells(6,
                g.homeRightX(), g.homeRightWidth(), g.homeRightTop(), g.contentBottom());
        Check.eq("6 章时章按钮 5 个（跳过第 0 章）", cells.size(), 5);
        Check.eq("6 章时第 1 个按钮 = 第 1 章", cells.get(0).chapterIndex(), 1);
        Check.eq("宽右页按 4 列居中：x = 257", cells.get(0).x(), 257);
        Check.eq("宽右页纵向居中：y = 91", cells.get(0).y(), 91);
        Check.eq("第 2 个按钮在右一格", cells.get(1).x(), 285);
        Check.eq("第 4 个按钮仍在第一行", cells.get(3).x(), 341);
        Check.eq("第 4 个按钮 y 不变", cells.get(3).y(), 91);
        Check.eq("第 5 个按钮换到第二行第一列", cells.get(4).x(), 257);
        Check.eq("第 5 个按钮 y 下移一格", cells.get(4).y(), 119);
        Check.eq("按钮宽 24", cells.get(0).width(), 24);
        Check.eq("按钮高 24", cells.get(0).height(), 24);

        Geometry n = GuideBookLayout.build(160, 120);
        List<ChapterCell> narrow = GuideBookLayout.buildChapterCells(6,
                n.homeRightX(), n.homeRightWidth(), n.homeRightTop(), n.contentBottom());
        Check.eq("窄右页（<150）退回 2 列：x = 87", narrow.get(0).x(), 87);
        Check.eq("窄右页首按钮放不下时贴顶", narrow.get(0).y(), 32);
        Check.eq("窄右页第 3 个按钮换行", narrow.get(2).x(), 87);
        Check.eq("窄右页第 3 个按钮 y 下移", narrow.get(2).y(), 60);
        Check.eq("窄右页第 5 个按钮 x", narrow.get(4).x(), 87);
        Check.eq("窄右页第 5 个按钮 y", narrow.get(4).y(), 88);

        Check.isTrue("只有 1 章时没有章按钮",
                GuideBookLayout.buildChapterCells(1, 217, 188, 42, 192).isEmpty());
        Check.isTrue("0 章时没有章按钮",
                GuideBookLayout.buildChapterCells(0, 217, 188, 42, 192).isEmpty());
        List<ChapterCell> two = GuideBookLayout.buildChapterCells(2, 217, 188, 42, 192);
        Check.eq("2 章时只有一个按钮", two.size(), 1);
        Check.eq("2 章按钮横向居中 x = 257", two.get(0).x(), 257);
        Check.eq("2 章按钮纵向居中 y = 105", two.get(0).y(), 105);

        Geometry tight = new Geometry(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 20,
                0, 0, 10, 40, 0, 0);
        List<ChapterCell> tightCells = GuideBookLayout.buildChapterCells(4,
                tight.homeRightX(), tight.homeRightWidth(), tight.homeRightTop(), tight.contentBottom());
        Check.eq("格子比右页宽时贴左边（homeRightX）", tightCells.get(0).x(), 10);
        Check.eq("格子比可视区高时贴顶（homeRightTop）", tightCells.get(0).y(), 0);
        Check.eq("窄页 4 章排 2 行：第 3 个按钮 y = 28", tightCells.get(2).y(), 28);
    }

    private static void chapterHit() {
        Geometry g = GuideBookLayout.build(427, 240);
        List<ChapterCell> cells = GuideBookLayout.buildChapterCells(6,
                g.homeRightX(), g.homeRightWidth(), g.homeRightTop(), g.contentBottom());
        Check.eq("命中第 1 个按钮左边界", GuideBookLayout.chapterAt(cells, 257, 91), 1);
        Check.eq("左边界前一像素不命中", GuideBookLayout.chapterAt(cells, 256.9, 91), -1);
        Check.eq("命中第 2 个按钮左边界", GuideBookLayout.chapterAt(cells, 285, 91), 2);
        Check.eq("按钮右边界不命中", GuideBookLayout.chapterAt(cells, 281, 91), -1);
        Check.eq("按钮下边界不命中", GuideBookLayout.chapterAt(cells, 257, 115), -1);
        Check.isTrue("按钮下边界前一像素仍命中",
                GuideBookLayout.chapterAt(cells, 257, 114.999) == 1);
        Check.eq("命中第二行第 5 个按钮", GuideBookLayout.chapterAt(cells, 257, 119), 5);
        Check.eq("第 4 个按钮右边界外不命中", GuideBookLayout.chapterAt(cells, 365, 91), -1);
        Check.eq("空列表不命中", GuideBookLayout.chapterAt(List.of(), 257, 91), -1);

        Check.isTrue("矩形左上角包含", GuideBookLayout.inside(10, 20, 10, 20, 30, 40));
        Check.isTrue("矩形左边界前一像素不包含",
                !GuideBookLayout.inside(9.999, 20, 10, 20, 30, 40));
        Check.isTrue("矩形上边界前一像素不包含",
                !GuideBookLayout.inside(10, 19.999, 10, 20, 30, 40));
        Check.isTrue("矩形右边界不包含（右开）",
                !GuideBookLayout.inside(40, 20, 10, 20, 30, 40));
        Check.isTrue("矩形右边界前一像素包含",
                GuideBookLayout.inside(39.999, 20, 10, 20, 30, 40));
        Check.isTrue("矩形下边界不包含（下开）",
                !GuideBookLayout.inside(10, 60, 10, 20, 30, 40));
        Check.isTrue("矩形下边界前一像素包含",
                GuideBookLayout.inside(10, 59.999, 10, 20, 30, 40));
    }

    private static void navRowAt() {
        Check.eq("目录左留白 2 像素内命中",
                GuideBookLayout.navRowAt(19, 42, 21, 133, 42, 192, 2, 18), 2);
        Check.eq("目录左边界再左一像素不命中",
                GuideBookLayout.navRowAt(18.9, 42, 21, 133, 42, 192, 2, 18), -1);
        Check.eq("目录右边界不命中（右开）",
                GuideBookLayout.navRowAt(154, 42, 21, 133, 42, 192, 2, 18), -1);
        Check.isTrue("目录右边界前一像素命中",
                GuideBookLayout.navRowAt(153.9, 42, 21, 133, 42, 192, 2, 18) == 2);
        Check.eq("目录上边界包含",
                GuideBookLayout.navRowAt(30, 42, 21, 133, 42, 192, 2, 18), 2);
        Check.eq("目录上边界前一像素不命中",
                GuideBookLayout.navRowAt(30, 41.9, 21, 133, 42, 192, 2, 18), -1);
        Check.eq("目录下边界不命中（下开）",
                GuideBookLayout.navRowAt(30, 192, 21, 133, 42, 192, 2, 18), -1);
        Check.eq("目录下边界前一像素命中最后一行",
                GuideBookLayout.navRowAt(30, 191.9, 21, 133, 42, 192, 0, 15), 14);
        Check.eq("行高边界：y=52 进入第二行",
                GuideBookLayout.navRowAt(30, 52, 21, 133, 42, 192, 2, 18), 3);
        Check.eq("滚动为负且 row 为负 → 不命中",
                GuideBookLayout.navRowAt(30, 42, 21, 133, 42, 192, -1, 18), -1);
        Check.eq("滚动为负但 row 有效 → 命中 0",
                GuideBookLayout.navRowAt(30, 52, 21, 133, 42, 192, -1, 18), 0);
        Check.eq("滚动后超出目录行数 → 不命中",
                GuideBookLayout.navRowAt(30, 191.9, 21, 133, 42, 192, 2, 16), -1);
    }

    private static void scrollClamp() {
        Check.eq("标准窗口目录一屏 15 行", GuideBookLayout.visibleNavRows(42, 192), 15);
        Check.eq("目录可视高度不足一行时按 1 行算", GuideBookLayout.visibleNavRows(42, 45), 1);
        Check.eq("目录可视高度为负也按 1 行算", GuideBookLayout.visibleNavRows(42, 32), 1);
        Check.eq("目录滚动负值夹到 0", GuideBookLayout.clampSidebarScroll(-3, 30, 15), 0);
        Check.eq("目录滚动超上限夹到上限", GuideBookLayout.clampSidebarScroll(99, 30, 15), 15);
        Check.eq("目录滚动在上限内保持不变", GuideBookLayout.clampSidebarScroll(12, 30, 15), 12);
        Check.eq("目录行数不足一屏 → 上限 0", GuideBookLayout.clampSidebarScroll(20, 10, 15), 0);
        Check.eq("可见行数 0 按 1 行算（上限 29）", GuideBookLayout.clampSidebarScroll(50, 30, 0), 29);
        Check.eq("正文滚动超上限夹到上限", GuideBookLayout.clampContentScroll(999, 300, 42, 192), 150);
        Check.eq("正文滚动负值夹到 0", GuideBookLayout.clampContentScroll(-5, 300, 42, 192), 0);
        Check.eq("正文滚动未越界保持不变", GuideBookLayout.clampContentScroll(80, 300, 42, 192), 80);
        Check.eq("正文不足一屏 → 上限 0", GuideBookLayout.clampContentScroll(80, 100, 42, 192), 0);
        Check.eq("首页滚动超上限夹到上限", GuideBookLayout.clampHomeScroll(999, 300, 192, 42), 150);
        Check.eq("首页滚动负值夹到 0", GuideBookLayout.clampHomeScroll(-1, 300, 192, 42), 0);
        Check.eq("首页不足一屏 → 上限 0", GuideBookLayout.clampHomeScroll(80, 100, 192, 42), 0);
    }

    private static void ensureSidebarScroll() {
        Check.eq("当前行在滚动区上方 → 滚到该行", GuideBookLayout.ensureSidebarScroll(4, 2, 5, 20), 2);
        Check.eq("当前行正好在滚动区顶部 → 不动", GuideBookLayout.ensureSidebarScroll(4, 4, 5, 20), 4);
        Check.eq("当前行是可见区最后一行 → 不动", GuideBookLayout.ensureSidebarScroll(4, 8, 5, 20), 4);
        Check.eq("当前行在可见区下方 → 只滚到刚露出", GuideBookLayout.ensureSidebarScroll(4, 9, 5, 20), 5);
        Check.eq("当前行找不到（-1）→ 不动", GuideBookLayout.ensureSidebarScroll(4, -1, 5, 20), 4);
        Check.eq("下翻超上限 → 夹到上限", GuideBookLayout.ensureSidebarScroll(0, 50, 5, 20), 15);
        Check.eq("上翻到 0 → 夹到 0", GuideBookLayout.ensureSidebarScroll(15, 0, 5, 20), 0);
        Check.eq("滚动量原本越界 → 上翻时归 0", GuideBookLayout.ensureSidebarScroll(100, 0, 5, 20), 0);
        Check.eq("可见行数 0 按 1 行算，当前行照常露出",
                GuideBookLayout.ensureSidebarScroll(5, 8, 0, 20), 8);
    }

    private static void scrollDirection() {
        Check.eq("向上滚一格 → 方向 -1", GuideBookLayout.scrollDirection(1.0), -1);
        Check.eq("向上的小数增量也 → -1", GuideBookLayout.scrollDirection(0.01), -1);
        Check.eq("向下滚一格 → 方向 1", GuideBookLayout.scrollDirection(-1.0), 1);
        Check.eq("无滚动 → 0", GuideBookLayout.scrollDirection(0.0), 0);
    }
}
