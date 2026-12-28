import com.glasstarnight.starwardhearth.client.Scrollbar;

/**
 * 可拖动滚动条（{@link Scrollbar}）的纯逻辑断言：几何与滑块尺寸、越界夹取、命中热区、
 * 抓取偏移与「滑块顶部 → 滚动量」换算。
 *
 * <p>这些判定是占星仪两栏滚动条与配置界面滚动条共用的核心：写错不会编译报错，
 * 只会让画出来的滑块和鼠标能抓的位置差几像素、点击轨道后滚动量跳错，或者拖到两端越界。
 * 界面接入（mouseClicked / mouseDragged / mouseReleased）只能 runClient 手测。</p>
 */
final class ScrollbarCheck {

    private ScrollbarCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        geometry();
        hits();
        grabOffset();
        scrollForThumbTop();
    }

    private static void geometry() {
        Check.isTrue("内容放得下 → 不需要滚动条（null）",
                Scrollbar.track(0, 3, 10, 100, 100, 100, 0, 16) == null);
        Check.isTrue("内容不足一屏 → null",
                Scrollbar.track(0, 3, 10, 100, 100, 80, 0, 16) == null);
        Check.isTrue("可视区为 0 → null",
                Scrollbar.track(0, 3, 10, 100, 0, 200, 0, 16) == null);
        Check.isTrue("轨道高度为 0 → null",
                Scrollbar.track(0, 3, 10, 0, 20, 60, 0, 16) == null);

        // 占星仪式：轨道 418 高、可视 19 行、内容 60 行、最小滑块 12
        Scrollbar.Track bar = Scrollbar.track(500, 2, 68, 418, 19, 60, 0, 12);
        Check.isTrue("可滚动时返回几何", bar != null);
        Check.eq("轨道 X", bar.x(), 500);
        Check.eq("最大滚动量 = 内容 - 可视", bar.maxScroll(), 41);
        Check.eq("滑块高度 = 轨道高 × 可视 / 内容", bar.thumbHeight(), 132);
        Check.eq("滚动量 0 → 滑块贴顶", bar.thumbY(), 68);
        Check.eq("滚动量越界（负）→ 滑块仍贴顶",
                Scrollbar.track(500, 2, 68, 418, 19, 60, -5, 12).thumbY(), 68);
        Check.eq("滚到底 → 滑块贴底",
                Scrollbar.track(500, 2, 68, 418, 19, 60, 41, 12).thumbY(), 68 + 418 - 132);
        Check.eq("滚动量越界（超上限）→ 滑块仍贴底",
                Scrollbar.track(500, 2, 68, 418, 19, 60, 999, 12).thumbY(), 68 + 418 - 132);

        Scrollbar.Track tiny = Scrollbar.track(0, 3, 0, 100, 10, 1000, 0, 12);
        Check.eq("内容很多时滑块不小于最小高度", tiny.thumbHeight(), 12);
        Check.isTrue("最小高度不超过轨道本身",
                Scrollbar.track(0, 3, 0, 8, 1, 10, 0, 12).thumbHeight() <= 8);

        // 配置界面式：像素单位，可视 100、内容 200、最小滑块 16
        Scrollbar.Track pixels = Scrollbar.track(304, 3, 54, 100, 100, 200, 50, 16);
        Check.eq("像素滚动：最大滚动量 100", pixels.maxScroll(), 100);
        Check.eq("像素滚动：滑块高度 50", pixels.thumbHeight(), 50);
        Check.eq("像素滚动：滚动一半 → 滑块在中间", pixels.thumbY(), 54 + 25);
    }

    private static void hits() {
        Scrollbar.Track bar = Scrollbar.track(500, 2, 68, 418, 19, 60, 0, 12);
        Check.isTrue("水平热区左扩 4 像素包含",
                bar.hits(500 - Scrollbar.HIT_PADDING, 100));
        Check.isTrue("水平热区左扩再移 1 像素不算",
                !bar.hits(500 - Scrollbar.HIT_PADDING - 1, 100));
        Check.isTrue("水平热区右扩 4 像素包含",
                bar.hits(500 + 2 + Scrollbar.HIT_PADDING, 100));
        Check.isTrue("水平热区右扩再移 1 像素不算",
                !bar.hits(500 + 2 + Scrollbar.HIT_PADDING + 1, 100));
        Check.isTrue("轨道顶部包含", bar.hits(501, 68));
        Check.isTrue("轨道顶部上一像素不算", !bar.hits(501, 67));
        Check.isTrue("轨道底部包含", bar.hits(501, 68 + 418));
        Check.isTrue("轨道底部下一像素不算", !bar.hits(501, 68 + 418 + 1));
        Check.isTrue("轨道中间命中", bar.hits(501, 200));
    }

    private static void grabOffset() {
        // thumbY = 68，thumbHeight = 132 → 滑块范围 [68, 200)
        Scrollbar.Track bar = Scrollbar.track(500, 2, 68, 418, 19, 60, 0, 12);
        Check.eq("按在滑块内 → 保留抓取点偏移", Scrollbar.grabOffset(bar, 80), 12.0);
        Check.eq("按在滑块顶边 → 偏移 0", Scrollbar.grabOffset(bar, 68), 0.0);
        Check.eq("按在轨道空白处 → 滑块中心对齐（高/2）",
                Scrollbar.grabOffset(bar, 250), 66.0);
        Check.eq("按在滑块底边之外 → 中心对齐",
                Scrollbar.grabOffset(bar, 200), 66.0);
    }

    private static void scrollForThumbTop() {
        // height=100、viewport=20、content=60 → thumbHeight=33、maxScroll=40、可移动范围 67
        Scrollbar.Track bar = Scrollbar.track(0, 3, 10, 100, 20, 60, 0, 12);
        Check.eq("滑块贴顶 → 滚动 0", Scrollbar.scrollForThumbTop(bar, 10), 0);
        Check.eq("滑块贴底 → 滚动到上限",
                Scrollbar.scrollForThumbTop(bar, 10 + 67), 40);
        Check.eq("拖到轨道上方 → 夹到 0", Scrollbar.scrollForThumbTop(bar, -50), 0);
        Check.eq("拖到轨道下方 → 夹到上限", Scrollbar.scrollForThumbTop(bar, 500), 40);
        Check.eq("滑块在中间 → 滚动一半", Scrollbar.scrollForThumbTop(bar, 10 + 33.5), 20);
        Scrollbar.Track full = Scrollbar.track(0, 3, 0, 8, 1, 10, 0, 12);
        Check.eq("滑块占满轨道（不可动）→ 滚动 0",
                Scrollbar.scrollForThumbTop(full, 0), 0);
    }
}
