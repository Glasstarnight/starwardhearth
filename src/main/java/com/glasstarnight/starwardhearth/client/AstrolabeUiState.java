package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.api.SearchDepth;
import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.star.DiscoveryEntry;
import com.glasstarnight.starwardhearth.teleport.LandingMode;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Function;

/**
 * 占星仪界面的模式 / 选择 / 过滤 / 滚动状态（纯数据，从 {@link AstrolabeScreen} 拆出）。
 *
 * <p>只记录玩家在界面里选了什么、滚到了哪里；不碰控件、不发包、不画界面。
 * 状态迁移集中在这里，避免“切模式忘了清选中 / 清滚动”这类不会编译报错的漏改。</p>
 */
public final class AstrolabeUiState {

    /** 当前搜索模式（结构 / 群系）。 */
    private SearchKind mode = SearchKind.STRUCTURE;

    /** 当前群系采样高度档位（只在群系模式生效）。 */
    private SearchDepth searchDepth = SearchDepth.CURRENT;

    /** 当前选择的落点方式（只作用于“下一次设为引路星”的那颗星）。 */
    private LandingMode landingMode = LandingMode.GROUND;

    /** 当前模式的过滤后目录。 */
    private List<ResourceLocation> filteredCatalog = List.of();

    /** 目录过滤文本。 */
    private String filterText = "";

    /** 目录滚动行偏移（0 起）。 */
    private int catalogScroll;

    /** 左栏当前选中的目标（只选中，不搜索）。 */
    @Nullable
    private ResourceLocation selectedTarget;

    /** 右栏选中的历史坐标。 */
    @Nullable
    private DiscoveryEntry selectedDiscovery;

    /** 右栏坐标列表滚动行偏移（0 起）。 */
    private int historyScroll;

    /** 当前目标的历史是否已经到底（加载过 hasMore=false 的页后不再显示“加载更早记录”）。 */
    private boolean historyExhausted;

    /**
     * 当前搜索模式。
     *
     * @return 目标类型（结构 / 群系）
     */
    public SearchKind mode() {
        return this.mode;
    }

    /**
     * 直接设定模式（不清滚动 / 选中；“最近”快捷按钮切模式时用）。
     *
     * @param mode 目标类型
     */
    public void setMode(SearchKind mode) {
        this.mode = mode;
    }

    /**
     * 切换搜索模式，并清掉旧模式下的滚动与选中（旧目标不再属于新目录）。
     */
    public void toggleMode() {
        this.mode = this.mode == SearchKind.STRUCTURE ? SearchKind.BIOME : SearchKind.STRUCTURE;
        this.catalogScroll = 0;
        this.selectedTarget = null;
        this.selectedDiscovery = null;
        this.historyScroll = 0;
        this.historyExhausted = false;
    }

    /**
     * 当前群系采样高度档位。
     *
     * @return 档位
     */
    public SearchDepth searchDepth() {
        return this.searchDepth;
    }

    /**
     * 设定采样高度档位。
     *
     * @param searchDepth 档位
     */
    public void setSearchDepth(SearchDepth searchDepth) {
        this.searchDepth = searchDepth;
    }

    /**
     * 切换采样高度档位：当前 ↔ 全高。
     */
    public void toggleDepth() {
        this.searchDepth = this.searchDepth == SearchDepth.FULL ? SearchDepth.CURRENT : SearchDepth.FULL;
    }

    /**
     * 当前选择的落点方式。
     *
     * @return 落点方式
     */
    public LandingMode landingMode() {
        return this.landingMode;
    }

    /**
     * 设定落点方式。
     *
     * @param landingMode 落点方式
     */
    public void setLandingMode(LandingMode landingMode) {
        this.landingMode = landingMode;
    }

    /**
     * 切换落点方式：触地 ↔ 高空。
     */
    public void toggleLandingMode() {
        this.landingMode = this.landingMode.next();
    }

    /**
     * 目录过滤文本。
     *
     * @return 过滤文本
     */
    public String filterText() {
        return this.filterText;
    }

    /**
     * 记录新的过滤文本并回到目录顶部（{@code null} 按空串处理）。
     *
     * @param text 新文本
     */
    public void applyFilterText(@Nullable String text) {
        this.filterText = text == null ? "" : text;
        this.catalogScroll = 0;
    }

    /**
     * 当前模式的过滤后目录。
     *
     * @return 目标 ID 列表
     */
    public List<ResourceLocation> filteredCatalog() {
        return this.filteredCatalog;
    }

    /**
     * 直接设定过滤后的目录（构造时用）。
     *
     * @param filteredCatalog 目标 ID 列表
     */
    public void setFilteredCatalog(List<ResourceLocation> filteredCatalog) {
        this.filteredCatalog = filteredCatalog;
    }

    /**
     * 目录滚动行偏移。
     *
     * @return 偏移（行）
     */
    public int catalogScroll() {
        return this.catalogScroll;
    }

    /**
     * 设定目录滚动行偏移。
     *
     * @param catalogScroll 偏移（行）
     */
    public void setCatalogScroll(int catalogScroll) {
        this.catalogScroll = catalogScroll;
    }

    /**
     * 按当前过滤文本重建目录，并把滚动夹回合法范围。
     *
     * @param baseCatalog 当前模式的完整目录
     * @param displayName 目标 ID → 当前语言的显示名
     * @param listRows    一屏可见行数
     */
    public void rebuildCatalog(List<ResourceLocation> baseCatalog,
                               Function<ResourceLocation, String> displayName, int listRows) {
        List<ResourceLocation> result = AstrolabeCatalog.filter(baseCatalog, this.filterText, displayName);
        this.filteredCatalog = result;
        this.catalogScroll = AstrolabeLayout.clampScroll(this.catalogScroll, result.size(), listRows);
    }

    /**
     * 左栏当前选中的目标。
     *
     * @return 目标 ID；未选中时为 {@code null}
     */
    @Nullable
    public ResourceLocation selectedTarget() {
        return this.selectedTarget;
    }

    /**
     * 点选左栏目标：换到另一个目标时清掉右栏坐标选中并回到历史顶部。
     *
     * @param target 目标 ID
     */
    public void selectTarget(ResourceLocation target) {
        if (!target.equals(this.selectedTarget)) {
            this.selectedDiscovery = null;
            this.historyScroll = 0;
            this.historyExhausted = false;
        }
        this.selectedTarget = target;
    }

    /**
     * 跳到某个目标（“最近”快捷按钮）：无论是否同一个目标，都清掉右栏坐标选中并回到顶部。
     *
     * @param target 目标 ID
     */
    public void focusTarget(ResourceLocation target) {
        this.selectedTarget = target;
        this.selectedDiscovery = null;
        this.historyScroll = 0;
        this.historyExhausted = false;
    }

    /**
     * 右栏选中的历史坐标。
     *
     * @return 记录；未选中时为 {@code null}
     */
    @Nullable
    public DiscoveryEntry selectedDiscovery() {
        return this.selectedDiscovery;
    }

    /**
     * 点选右栏历史坐标。
     *
     * @param entry 历史记录
     */
    public void selectDiscovery(DiscoveryEntry entry) {
        this.selectedDiscovery = entry;
    }

    /**
     * 右栏坐标列表滚动行偏移。
     *
     * @return 偏移（行）
     */
    public int historyScroll() {
        return this.historyScroll;
    }

    /**
     * 设定右栏坐标列表滚动行偏移。
     *
     * @param historyScroll 偏移（行）
     */
    public void setHistoryScroll(int historyScroll) {
        this.historyScroll = historyScroll;
    }

    /**
     * 当前目标的历史是否已经到底。
     *
     * @return 已经加载完全部更早记录返回 {@code true}
     */
    public boolean historyExhausted() {
        return this.historyExhausted;
    }

    /**
     * 设置当前目标的历史是否已经到底（换目标 / 换模式时自动复位）。
     *
     * @param historyExhausted 是否已到底
     */
    public void setHistoryExhausted(boolean historyExhausted) {
        this.historyExhausted = historyExhausted;
    }
}
