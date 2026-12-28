package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.api.SearchDepth;
import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.teleport.LandingMode;

import javax.annotation.Nullable;

/**
 * 占星仪界面的输入与按钮状态决策（纯逻辑，从 {@link AstrolabeScreen} 拆出）。
 *
 * <p>原版控件（{@code Button} / {@code EditBox}）的实例创建与 {@code Screen} 生命周期仍留在界面里；这里只收
 * 「鼠标 / 滚轮落到哪一块」「这一下点下去该做什么（含左键点击分发）」「按钮此刻该不该亮、显示哪句文案」这些不需要
 * Minecraft 的判定，便于在纯逻辑自测里锁住不会编译报错的边界（搜索中取消优先、未选中不可开始、
 * 变暗的引路星按钮仍可重设、右栏空时不吞滚轮等）。</p>
 */
public final class AstrolabeInput {

    /** 右下角搜索按钮要执行的动作。 */
    public enum SearchAction {

        /** 空闲且没选中目标：什么都不做。 */
        NONE,

        /** 开始搜索。 */
        START,

        /** 终止当前搜索（搜索中优先，不受选中目标影响）。 */
        CANCEL
    }

    /** 滚轮落到的列表区域。 */
    public enum ScrollRegion {

        /** 没有落到可滚动列表上（或滚动量为 0）：不消费滚轮。 */
        NONE,

        /** 左栏目录。 */
        CATALOG,

        /** 右栏历史坐标。 */
        HISTORY
    }

    /** 工具类，禁止实例化。 */
    private AstrolabeInput() {
    }

    /**
     * 搜索按钮此刻的动作：搜索中一律取消；空闲时只有选中目标才能开始。
     *
     * @param searching         是否正在搜索
     * @param hasSelectedTarget 左栏是否选中了目标
     * @return 动作
     */
    public static SearchAction searchAction(boolean searching, boolean hasSelectedTarget) {
        if (searching) {
            return SearchAction.CANCEL;
        }
        return hasSelectedTarget ? SearchAction.START : SearchAction.NONE;
    }

    /**
     * 开始搜索时发给服务端的采样高度档位：结构模式恒为当前高度（忽略界面按钮），群系用界面选择。
     *
     * @param kind   目标类型
     * @param uiDepth 界面当前的采样高度档位
     * @return 请求档位
     */
    public static SearchDepth requestedDepth(SearchKind kind, SearchDepth uiDepth) {
        return kind == SearchKind.BIOME ? uiDepth : SearchDepth.CURRENT;
    }

    /**
     * 变暗（不可用）的「已设为引路星」按钮是否仍应按点击处理。
     *
     * <p>原版按钮在 {@code active = false} 时不会响应点击，但同一坐标允许按「落点」按钮当前的选择
     * 重设；界面在 {@code super.mouseClicked} 之后补这一段判定。要求已经选中了一条坐标，避免把空白
     * 点击误当重设。</p>
     *
     * @param guidingActive        按钮当前是否可用
     * @param hasSelectedDiscovery 右栏是否选中了坐标
     * @param mouseX               鼠标 X
     * @param mouseY               鼠标 Y
     * @param x                    按钮左边界
     * @param y                    按钮上边界
     * @param width                按钮宽
     * @param height               按钮高
     * @return 应当执行「设为引路星」返回 {@code true}
     */
    public static boolean resetsGuidingOnDisabledClick(boolean guidingActive, boolean hasSelectedDiscovery,
                                                      double mouseX, double mouseY,
                                                      int x, int y, int width, int height) {
        return !guidingActive && hasSelectedDiscovery
                && AstrolabeLayout.inRect(mouseX, mouseY, x, y, width, height);
    }

    /** 左键点击命中的处理分支。 */
    public enum ClickKind {

        /** 没有命中列表：不消费，交回原版。 */
        NONE,

        /** 变暗的「已设为引路星」按钮仍可重设引路星。 */
        RESET_GUIDING,

        /** 左栏目录行：选中目标。 */
        SELECT_TARGET,

        /** 右栏历史坐标行：选中坐标。 */
        SELECT_DISCOVERY
    }

    /**
     * 一次左键点击的处理分支与行下标。
     *
     * @param kind  处理分支
     * @param index 命中行下标；仅列表分支有效，其余为 {@code -1}
     */
    public record ClickAction(ClickKind kind, int index) {

        /** 不消费点击。 */
        public static ClickAction none() {
            return new ClickAction(ClickKind.NONE, -1);
        }

        /** 按落点重设引路星。 */
        public static ClickAction resetGuiding() {
            return new ClickAction(ClickKind.RESET_GUIDING, -1);
        }

        /** 选中左栏目录行。 */
        public static ClickAction selectTarget(int index) {
            return new ClickAction(ClickKind.SELECT_TARGET, index);
        }

        /** 选中右栏历史坐标行。 */
        public static ClickAction selectDiscovery(int index) {
            return new ClickAction(ClickKind.SELECT_DISCOVERY, index);
        }
    }

    /**
     * 左键点击的分发：先处理变暗的引路星按钮重设，再判左栏目录行，最后判右栏历史坐标行。
     *
     * <p>顺序与原界面逐项一致，单独抽出来是为了让「点了哪里、该走哪条分支」能在纯逻辑自测里
     * 锁住：引路星重设必须排在列表命中之前（它的判定已含选中坐标，不会把空白点击误当重设），
     * 左栏再优先于右栏；非左键或没有命中任何分支都返回 {@link ClickKind#NONE}，交回原版控件。</p>
     *
     * @param leftButton    是否左键
     * @param resetsGuiding {@link #resetsGuidingOnDisabledClick} 的判定结果
     * @param mouseX        鼠标 X
     * @param mouseY        鼠标 Y
     * @param geometry      主布局几何
     * @param catalogScroll 左栏滚动偏移
     * @param catalogSize   左栏过滤后条目数
     * @param historyScroll 右栏滚动偏移
     * @param historySize   右栏条目数
     * @return 处理分支
     */
    public static ClickAction clickAction(boolean leftButton, boolean resetsGuiding,
                                          double mouseX, double mouseY,
                                          AstrolabeLayout.Geometry geometry,
                                          int catalogScroll, int catalogSize,
                                          int historyScroll, int historySize) {
        if (!leftButton) {
            return ClickAction.none();
        }
        if (resetsGuiding) {
            return ClickAction.resetGuiding();
        }
        int targetIndex = AstrolabeLayout.clickedRow(mouseX, mouseY, geometry.leftX(), geometry.catalogTop(),
                geometry.leftWidth(), AstrolabeLayout.ROW_HEIGHT, geometry.listRows(),
                catalogScroll, catalogSize);
        if (targetIndex >= 0) {
            return ClickAction.selectTarget(targetIndex);
        }
        int discoveryIndex = AstrolabeLayout.clickedRow(mouseX, mouseY, geometry.rightX(), geometry.catalogTop(),
                geometry.rightWidth(), AstrolabeLayout.ROW_HEIGHT, geometry.listRows(),
                historyScroll, historySize);
        if (discoveryIndex >= 0) {
            return ClickAction.selectDiscovery(discoveryIndex);
        }
        return ClickAction.none();
    }

    /**
     * 刷新界面控件时每个按钮的启用 / 可见状态组合。
     *
     * @param depthVisible         采样高度按钮是否显示
     * @param searchActive         搜索按钮是否可点
     * @param guidingAlready       引路星按钮是否显示「已设为引路星」
     * @param guidingActive        引路星按钮是否可点
     * @param recentViewActive     「最近查看」按钮是否可点
     * @param recentSearchActive   「最近搜索」按钮是否可点
     */
    public record WidgetStates(boolean depthVisible, boolean searchActive,
                               boolean guidingAlready, boolean guidingActive,
                               boolean recentViewActive, boolean recentSearchActive) {
    }

    /**
     * 汇总当前应刷新的控件状态：把原先分散在界面里的几条启用条件收敛成一处，
     * 避免逐个按钮手写条件时漏传参数（漏传不会编译报错，只会让按钮不该亮时亮着）。
     *
     * @param mode                  当前搜索模式
     * @param searching             是否正在搜索
     * @param hasSelectedTarget     左栏是否选中了目标
     * @param hasSelectedDiscovery  右栏是否选中了坐标
     * @param alreadyGuiding        选中的坐标是否已是当前引路星
     * @param landingPending        当前落点是否还没应用到该引路星
     * @param hasRecentView         本会话是否记过「最近查看」
     * @param hasRecentSearch       本会话是否记过「最近搜索」
     * @return 控件状态快照
     */
    public static WidgetStates widgetStates(SearchKind mode, boolean searching, boolean hasSelectedTarget,
                                            boolean hasSelectedDiscovery, boolean alreadyGuiding,
                                            boolean landingPending, boolean hasRecentView,
                                            boolean hasRecentSearch) {
        return new WidgetStates(
                depthVisible(mode),
                searchActive(searching, hasSelectedTarget),
                showGuidingAlready(alreadyGuiding, landingPending),
                guidingActive(hasSelectedDiscovery, alreadyGuiding, landingPending),
                hasRecentView,
                hasRecentSearch);
    }

    /**
     * 鼠标落在哪一栏列表上（滚轮与按住拖动共用）：左栏无条件算（列表为空也只是滚动被夹住）；
     * 右栏只在有记录时才算，未选目标 / 空历史时不抢事件。
     *
     * @param mouseX      鼠标 X
     * @param mouseY      鼠标 Y
     * @param geometry    主布局几何
     * @param historySize 右栏当前记录数
     * @return 命中的区域
     */
    public static ScrollRegion listRegion(double mouseX, double mouseY,
                                          AstrolabeLayout.Geometry geometry, int historySize) {
        int height = geometry.listRows() * AstrolabeLayout.ROW_HEIGHT;
        if (AstrolabeLayout.inRect(mouseX, mouseY, geometry.leftX(), geometry.catalogTop(),
                geometry.leftWidth(), height)) {
            return ScrollRegion.CATALOG;
        }
        if (historySize > 0 && AstrolabeLayout.inRect(mouseX, mouseY, geometry.rightX(), geometry.catalogTop(),
                geometry.rightWidth(), height)) {
            return ScrollRegion.HISTORY;
        }
        return ScrollRegion.NONE;
    }

    /**
     * 滚轮落在哪一栏：与 {@link #listRegion} 同口径，另把「滚动方向为 0」判成不消费。
     *
     * @param mouseX      鼠标 X
     * @param mouseY      鼠标 Y
     * @param direction   滚动方向（{@link AstrolabeLayout#wheelDirection} 的结果；0 = 不滚动）
     * @param geometry    主布局几何
     * @param historySize 右栏当前记录数
     * @return 命中的区域
     */
    public static ScrollRegion scrollRegion(double mouseX, double mouseY, int direction,
                                            AstrolabeLayout.Geometry geometry, int historySize) {
        if (direction == 0) {
            return ScrollRegion.NONE;
        }
        return listRegion(mouseX, mouseY, geometry, historySize);
    }

    /**
     * 把「最近」目标的目录行滚到可视区中间的滚动偏移。
     *
     * @param index     目标在过滤后目录里的下标
     * @param listRows  一屏可见行数
     * @param total     过滤后目录总数
     * @return 夹到合法范围的偏移
     */
    public static int centerScroll(int index, int listRows, int total) {
        return AstrolabeLayout.clampScroll(index - listRows / 2, total, listRows);
    }

    /**
     * 采样高度按钮是否显示（只在群系模式显示，结构模式没有这一概念）。
     *
     * @param mode 当前模式
     * @return 显示返回 {@code true}
     */
    public static boolean depthVisible(SearchKind mode) {
        return mode == SearchKind.BIOME;
    }

    /**
     * 搜索按钮此刻是否可点：搜索中可以点（取消），空闲时有选中目标才可点。
     *
     * @param searching         是否正在搜索
     * @param hasSelectedTarget 左栏是否选中了目标
     * @return 可点返回 {@code true}
     */
    public static boolean searchActive(boolean searching, boolean hasSelectedTarget) {
        return searching || hasSelectedTarget;
    }

    /**
     * 「设为引路星」按钮是否显示「已设为引路星」文案（当前引路星且落点不需要重设）。
     *
     * @param alreadyGuiding 右栏选中的坐标是否已是当前引路星
     * @param landingPending 当前落点选择是否还没应用到该引路星
     * @return 显示「已设为引路星」返回 {@code true}
     */
    public static boolean showGuidingAlready(boolean alreadyGuiding, boolean landingPending) {
        return alreadyGuiding && !landingPending;
    }

    /**
     * 「设为引路星」按钮是否可点：有选中坐标，且不是「已是当前引路星且落点未变」。
     *
     * @param hasSelectedDiscovery 右栏是否选中了坐标
     * @param alreadyGuiding       右栏选中的坐标是否已是当前引路星
     * @param landingPending       当前落点选择是否还没应用到该引路星
     * @return 可点返回 {@code true}
     */
    public static boolean guidingActive(boolean hasSelectedDiscovery, boolean alreadyGuiding,
                                        boolean landingPending) {
        return hasSelectedDiscovery && (!alreadyGuiding || landingPending);
    }

    /**
     * 当前引路星的落点是否需要按界面选择重设（记录的落点与界面当前选择不一致）。
     *
     * @param currentGuiding 右栏选中的坐标是否已是当前引路星
     * @param recordedMode   当前引路星记录的落点；没有同步记录时为 {@code null}
     * @param uiMode         界面当前选择的落点
     * @return 需要重设返回 {@code true}
     */
    public static boolean landingPending(boolean currentGuiding, @Nullable LandingMode recordedMode,
                                         LandingMode uiMode) {
        return currentGuiding && recordedMode != null && recordedMode != uiMode;
    }
}
