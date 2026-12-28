import com.glasstarnight.starwardhearth.client.AstrolabeInput;
import com.glasstarnight.starwardhearth.client.AstrolabeLayout;
import com.glasstarnight.starwardhearth.api.SearchDepth;
import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.teleport.LandingMode;

/**
 * 占星仪界面输入与按钮状态决策（{@link AstrolabeInput}）的纯逻辑断言：搜索按钮动作、
 * 采样档位请求、变暗引路星按钮的重设点击、左键点击分发、滚轮命中栏、最近目标居中滚动、
 * 按钮启用 / 文案推导与控件状态组合。
 *
 * <p>这些判定原先内联在 {@code AstrolabeScreen} 里，属「写错不编译报错」的分支：搜索中取消
 * 优先、未选中不可开始、右栏空时不吞滚轮、落点改变后引路星按钮重新变亮。原版控件与 Screen
 * 生命周期仍在界面里，不在本组断言范围内。</p>
 */
final class AstrolabeInputCheck {

    /** 与 AstrolabeScreenCheck 的 800x600 布局断言同一份几何（左栏 16..542，右栏 558..784，列表顶部 68，19 行）。 */
    private static final AstrolabeLayout.Geometry GEOMETRY =
            new AstrolabeLayout.Geometry(16, 526, 558, 226, 44, 510, 516, 68, 19);

    private AstrolabeInputCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        searchButton();
        requestedDepth();
        guidingClick();
        clickAction();
        scroll();
        centerScroll();
        widgetState();
        widgetStates();
        landingPending();
    }

    private static void searchButton() {
        Check.eq("空闲 + 无选中目标 → NONE",
                AstrolabeInput.searchAction(false, false), AstrolabeInput.SearchAction.NONE);
        Check.eq("空闲 + 有选中目标 → START",
                AstrolabeInput.searchAction(false, true), AstrolabeInput.SearchAction.START);
        Check.eq("搜索中 + 无选中目标 → CANCEL（取消优先）",
                AstrolabeInput.searchAction(true, false), AstrolabeInput.SearchAction.CANCEL);
        Check.eq("搜索中 + 有选中目标 → CANCEL",
                AstrolabeInput.searchAction(true, true), AstrolabeInput.SearchAction.CANCEL);
    }

    private static void requestedDepth() {
        Check.eq("结构模式忽略界面档位（FULL → CURRENT）",
                AstrolabeInput.requestedDepth(SearchKind.STRUCTURE, SearchDepth.FULL), SearchDepth.CURRENT);
        Check.eq("结构模式 CURRENT → CURRENT",
                AstrolabeInput.requestedDepth(SearchKind.STRUCTURE, SearchDepth.CURRENT), SearchDepth.CURRENT);
        Check.eq("群系模式按界面档位（FULL）",
                AstrolabeInput.requestedDepth(SearchKind.BIOME, SearchDepth.FULL), SearchDepth.FULL);
        Check.eq("群系模式按界面档位（CURRENT）",
                AstrolabeInput.requestedDepth(SearchKind.BIOME, SearchDepth.CURRENT), SearchDepth.CURRENT);
    }

    private static void guidingClick() {
        Check.isTrue("按钮可用时点击交给原版控件（不补处理）",
                !AstrolabeInput.resetsGuidingOnDisabledClick(true, true, 20, 25, 10, 20, 96, 20));
        Check.isTrue("未选中坐标时变暗按钮不响应",
                !AstrolabeInput.resetsGuidingOnDisabledClick(false, false, 20, 25, 10, 20, 96, 20));
        Check.isTrue("变暗 + 已选中坐标 + 点中按钮 → 重设",
                AstrolabeInput.resetsGuidingOnDisabledClick(false, true, 20, 25, 10, 20, 96, 20));
        Check.isTrue("左上边界包含", AstrolabeInput.resetsGuidingOnDisabledClick(false, true, 10, 20, 10, 20, 96, 20));
        Check.isTrue("右边界不包含", !AstrolabeInput.resetsGuidingOnDisabledClick(false, true, 106, 25, 10, 20, 96, 20));
        Check.isTrue("下边界不包含", !AstrolabeInput.resetsGuidingOnDisabledClick(false, true, 20, 40, 10, 20, 96, 20));
        Check.isTrue("按钮外不响应", !AstrolabeInput.resetsGuidingOnDisabledClick(false, true, 5, 5, 10, 20, 96, 20));
    }

    private static void clickAction() {
        Check.eq("非左键点击不消费（引路星重设也不触发）",
                AstrolabeInput.clickAction(false, true, 20, 70, GEOMETRY, 0, 10, 0, 10),
                AstrolabeInput.ClickAction.none());
        Check.eq("左键 + 引路星重设优先于列表行",
                AstrolabeInput.clickAction(true, true, 20, 70, GEOMETRY, 0, 10, 0, 10),
                AstrolabeInput.ClickAction.resetGuiding());
        Check.eq("左键点左栏第一行 → 选中目标 0",
                AstrolabeInput.clickAction(true, false, 20, 70, GEOMETRY, 0, 10, 0, 10),
                AstrolabeInput.ClickAction.selectTarget(0));
        Check.eq("左栏滚动 3 后同一坐标命中第 4 条",
                AstrolabeInput.clickAction(true, false, 20, 70, GEOMETRY, 3, 10, 0, 10).index(), 3);
        Check.eq("左栏列表为空 → 不消费",
                AstrolabeInput.clickAction(true, false, 20, 70, GEOMETRY, 0, 0, 0, 0),
                AstrolabeInput.ClickAction.none());
        Check.eq("左栏行号越过总数 → 不消费",
                AstrolabeInput.clickAction(true, false, 20, 70, GEOMETRY, 5, 3, 0, 0),
                AstrolabeInput.ClickAction.none());
        Check.eq("左栏左边界包含",
                AstrolabeInput.clickAction(true, false, 16, 68, GEOMETRY, 0, 10, 0, 10),
                AstrolabeInput.ClickAction.selectTarget(0));
        Check.eq("左栏顶部上一像素不包含",
                AstrolabeInput.clickAction(true, false, 16, 67, GEOMETRY, 0, 10, 0, 10),
                AstrolabeInput.ClickAction.none());
        Check.eq("左栏右边界不包含",
                AstrolabeInput.clickAction(true, false, 542, 70, GEOMETRY, 0, 10, 0, 10),
                AstrolabeInput.ClickAction.none());
        Check.eq("列表底边前一像素命中最后一行",
                AstrolabeInput.clickAction(true, false, 20, 485, GEOMETRY, 0, 19, 0, 0).index(), 18);
        Check.eq("列表底边不包含",
                AstrolabeInput.clickAction(true, false, 20, 486, GEOMETRY, 0, 19, 0, 0),
                AstrolabeInput.ClickAction.none());
        Check.eq("右栏第一行 → 选中坐标 0",
                AstrolabeInput.clickAction(true, false, 560, 70, GEOMETRY, 0, 10, 0, 2),
                AstrolabeInput.ClickAction.selectDiscovery(0));
        Check.eq("右栏滚动 1 后同一坐标命中第 2 条",
                AstrolabeInput.clickAction(true, false, 560, 70, GEOMETRY, 0, 10, 1, 2).index(), 1);
        Check.eq("右栏无记录 → 不消费",
                AstrolabeInput.clickAction(true, false, 560, 70, GEOMETRY, 0, 10, 0, 0),
                AstrolabeInput.ClickAction.none());
        Check.eq("两栏之外的空白 → 不消费",
                AstrolabeInput.clickAction(true, false, 800, 300, GEOMETRY, 0, 10, 0, 10),
                AstrolabeInput.ClickAction.none());
    }

    private static void scroll() {
        Check.eq("滚动量为 0 时左栏不消费",
                AstrolabeInput.scrollRegion(20, 70, 0, GEOMETRY, 1), AstrolabeInput.ScrollRegion.NONE);
        Check.eq("左栏内 → CATALOG",
                AstrolabeInput.scrollRegion(20, 70, 1, GEOMETRY, 0), AstrolabeInput.ScrollRegion.CATALOG);
        Check.eq("右栏内且有记录 → HISTORY",
                AstrolabeInput.scrollRegion(560, 70, -1, GEOMETRY, 3), AstrolabeInput.ScrollRegion.HISTORY);
        Check.eq("右栏内但无记录 → 不消费",
                AstrolabeInput.scrollRegion(560, 70, 1, GEOMETRY, 0), AstrolabeInput.ScrollRegion.NONE);
        Check.eq("两栏之外 → 不消费",
                AstrolabeInput.scrollRegion(800, 70, 1, GEOMETRY, 3), AstrolabeInput.ScrollRegion.NONE);
        Check.eq("列表底部之外（超出 listRows * 行高）→ 不消费",
                AstrolabeInput.scrollRegion(20, 490, 1, GEOMETRY, 3), AstrolabeInput.ScrollRegion.NONE);
        Check.eq("列表顶部边界包含",
                AstrolabeInput.scrollRegion(20, 68, 1, GEOMETRY, 0), AstrolabeInput.ScrollRegion.CATALOG);
        Check.eq("列表顶部上一像素不包含",
                AstrolabeInput.scrollRegion(20, 67, 1, GEOMETRY, 0), AstrolabeInput.ScrollRegion.NONE);
        Check.eq("左栏右边界不包含（右开区间）",
                AstrolabeInput.scrollRegion(542, 70, 1, GEOMETRY, 0), AstrolabeInput.ScrollRegion.NONE);
        Check.eq("列表命中（拖动用）：左栏不要求滚动方向",
                AstrolabeInput.listRegion(20, 70, GEOMETRY, 0), AstrolabeInput.ScrollRegion.CATALOG);
        Check.eq("列表命中（拖动用）：右栏有记录 → HISTORY",
                AstrolabeInput.listRegion(560, 70, GEOMETRY, 3), AstrolabeInput.ScrollRegion.HISTORY);
        Check.eq("列表命中（拖动用）：右栏无记录 → NONE",
                AstrolabeInput.listRegion(560, 70, GEOMETRY, 0), AstrolabeInput.ScrollRegion.NONE);
        Check.eq("列表命中（拖动用）：两栏之外 → NONE",
                AstrolabeInput.listRegion(800, 70, GEOMETRY, 3), AstrolabeInput.ScrollRegion.NONE);
    }

    private static void centerScroll() {
        Check.eq("目标在首行 → 0", AstrolabeInput.centerScroll(0, 19, 100), 0);
        Check.eq("目标居中：index - rows/2", AstrolabeInput.centerScroll(50, 19, 100), 41);
        Check.eq("接近末尾时夹到最大滚动", AstrolabeInput.centerScroll(99, 19, 100), 81);
        Check.eq("一屏行数为 1 时偏移 = index", AstrolabeInput.centerScroll(5, 1, 10), 5);
        Check.eq("总数少于一屏 → 0", AstrolabeInput.centerScroll(2, 19, 3), 0);
    }

    private static void widgetState() {
        Check.isTrue("结构模式隐藏采样高度按钮", !AstrolabeInput.depthVisible(SearchKind.STRUCTURE));
        Check.isTrue("群系模式显示采样高度按钮", AstrolabeInput.depthVisible(SearchKind.BIOME));

        Check.isTrue("搜索按钮：搜索中可点（即使无选中）", AstrolabeInput.searchActive(true, false));
        Check.isTrue("搜索按钮：搜索中可点", AstrolabeInput.searchActive(true, true));
        Check.isTrue("搜索按钮：空闲有选中可点", AstrolabeInput.searchActive(false, true));
        Check.isTrue("搜索按钮：空闲无选中不可点", !AstrolabeInput.searchActive(false, false));

        Check.isTrue("已当前引路星且落点未变 → 显示已设文案",
                AstrolabeInput.showGuidingAlready(true, false));
        Check.isTrue("落点待重设时不显示已设文案",
                !AstrolabeInput.showGuidingAlready(true, true));
        Check.isTrue("未设过引路星不显示已设文案",
                !AstrolabeInput.showGuidingAlready(false, false));

        Check.isTrue("引路星按钮：无选中坐标不可点",
                !AstrolabeInput.guidingActive(false, false, false));
        Check.isTrue("引路星按钮：无选中坐标（已当前）也不可点",
                !AstrolabeInput.guidingActive(false, true, true));
        Check.isTrue("引路星按钮：未设过且选中坐标可点",
                AstrolabeInput.guidingActive(true, false, false));
        Check.isTrue("引路星按钮：已是当前且落点未变不可点",
                !AstrolabeInput.guidingActive(true, true, false));
        Check.isTrue("引路星按钮：已是当前但落点待重设可点",
                AstrolabeInput.guidingActive(true, true, true));
    }

    private static void widgetStates() {
        Check.eq("结构模式空闲未选中：档位隐藏、全部按钮不可点",
                AstrolabeInput.widgetStates(SearchKind.STRUCTURE, false, false, false, false, false, false, false),
                new AstrolabeInput.WidgetStates(false, false, false, false, false, false));
        Check.eq("群系模式搜索中：档位显示、搜索可点（取消）",
                AstrolabeInput.widgetStates(SearchKind.BIOME, true, false, false, false, false, false, false),
                new AstrolabeInput.WidgetStates(true, true, false, false, false, false));
        Check.eq("已设引路星且落点未变：显示已设文案、按钮不可点",
                AstrolabeInput.widgetStates(SearchKind.STRUCTURE, false, true, true, true, false, false, false),
                new AstrolabeInput.WidgetStates(false, true, true, false, false, false));
        Check.eq("已设引路星但落点待重设：恢复可点、不显示已设文案",
                AstrolabeInput.widgetStates(SearchKind.STRUCTURE, false, true, true, true, true, false, false),
                new AstrolabeInput.WidgetStates(false, true, false, true, false, false));
        Check.eq("未设引路星且选中坐标：可点且不显示已设文案",
                AstrolabeInput.widgetStates(SearchKind.STRUCTURE, false, true, true, false, false, false, false),
                new AstrolabeInput.WidgetStates(false, true, false, true, false, false));
        Check.eq("有最近记录：对应快捷按钮可点",
                AstrolabeInput.widgetStates(SearchKind.BIOME, false, false, false, false, false, true, true),
                new AstrolabeInput.WidgetStates(true, false, false, false, true, true));
    }

    private static void landingPending() {
        Check.isTrue("非当前引路星不存在落点待重设",
                !AstrolabeInput.landingPending(false, LandingMode.GROUND, LandingMode.SKY));
        Check.isTrue("没有同步记录时不算落点待重设",
                !AstrolabeInput.landingPending(true, null, LandingMode.GROUND));
        Check.isTrue("记录与界面选择相同 → 不需重设",
                !AstrolabeInput.landingPending(true, LandingMode.GROUND, LandingMode.GROUND));
        Check.isTrue("记录触地、界面高空 → 需要重设",
                AstrolabeInput.landingPending(true, LandingMode.GROUND, LandingMode.SKY));
        Check.isTrue("记录高空、界面触地 → 需要重设",
                AstrolabeInput.landingPending(true, LandingMode.SKY, LandingMode.GROUND));
    }
}
