import com.glasstarnight.starwardhearth.client.AstrolabeCatalog;
import com.glasstarnight.starwardhearth.client.AstrolabeLayout;
import com.glasstarnight.starwardhearth.client.AstrolabeTaskState;
import com.glasstarnight.starwardhearth.client.AstrolabeUiState;
import com.glasstarnight.starwardhearth.network.AstrolabeSearchResultMessage;
import com.glasstarnight.starwardhearth.api.SearchDepth;
import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.star.DiscoveryEntry;
import com.glasstarnight.starwardhearth.teleport.LandingMode;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 占星仪界面的纯逻辑断言：主布局几何、任务 / 进度 / 结果状态迁移、历史过滤与插入、路径美化。
 *
 * <p>这些逻辑从 {@code AstrolabeScreen} 拆出后不依赖 Screen / 控件 / 字体；断言锁住
 * “进度失败不清空”“状态码按低 8 位存”“重复坐标只留最新一条”等不会编译报错的边界。</p>
 */
final class AstrolabeScreenCheck {

    private static final ResourceLocation VILLAGE = new ResourceLocation("minecraft", "village");
    private static final ResourceLocation PLAINS = new ResourceLocation("minecraft", "plains");
    private static final ResourceLocation ANCIENT_CITY = new ResourceLocation("minecraft", "ancient_city");
    private static final ResourceLocation OVERWORLD = new ResourceLocation("minecraft", "overworld");
    private static final UUID PLAYER = UUID.fromString("11111111-2222-3333-4444-555555555555");

    private AstrolabeScreenCheck() {
    }

    static void run() {
        geometry();
        taskState();
        uiState();
        historyAndPrettify();
    }

    private static void geometry() {
        Check.eq("布局常量与界面同源", AstrolabeLayout.MARGIN, 16);
        Check.eq("行高常量与界面同源", AstrolabeLayout.ROW_HEIGHT, 22);
        Check.eq("800x600 主布局", AstrolabeLayout.geometry(800, 600),
                new AstrolabeLayout.Geometry(16, 526, 558, 226, 44, 510, 516, 68, 19));
        Check.eq("320x200 小窗口主布局", AstrolabeLayout.geometry(320, 200),
                new AstrolabeLayout.Geometry(16, 190, 222, 96, 44, 110, 116, 68, 1));
        Check.eq("200x100 极窄窗口保底布局", AstrolabeLayout.geometry(200, 100),
                new AstrolabeLayout.Geometry(16, 72, 104, 96, 44, 108, 114, 68, 1));
    }

    private static void taskState() {
        AstrolabeTaskState state = new AstrolabeTaskState();
        Check.isTrue("初始不在搜索", !state.searching());
        Check.eq("初始结果状态为 -1", state.resultStatus(), -1);
        Check.isTrue("初始没有任务目标", state.taskTarget() == null);
        Check.isTrue("初始没有结果目标", state.resultTarget() == null);

        state.beginSearch(SearchKind.BIOME, PLAINS);
        Check.isTrue("beginSearch 进入搜索", state.searching());
        Check.isTrue("beginSearch 任务类型", state.taskKind() == SearchKind.BIOME);
        Check.eq("beginSearch 任务目标", state.taskTarget(), PLAINS);
        Check.eq("beginSearch 进度归零", state.progressPercent(), 0);
        Check.eq("beginSearch ETA 归零", state.taskEta(), 0);
        Check.isTrue("beginSearch 清掉另一台占星仪标记", !state.taskElsewhere());

        state.acceptProgress(SearchKind.STRUCTURE, VILLAGE, 37, 12);
        Check.isTrue("acceptProgress 仍在搜索", state.searching());
        Check.isTrue("acceptProgress 更新任务类型", state.taskKind() == SearchKind.STRUCTURE);
        Check.eq("acceptProgress 更新任务目标", state.taskTarget(), VILLAGE);
        Check.eq("acceptProgress 任务百分比", state.taskPercent(), 37);
        Check.eq("acceptProgress 进度条百分比", state.progressPercent(), 37);
        Check.eq("acceptProgress ETA", state.taskEta(), 12);
        Check.isTrue("acceptProgress 清掉另一台占星仪标记", !state.taskElsewhere());

        state.restoreTask(SearchKind.BIOME, PLAINS, 60, 5, true);
        Check.eq("restoreTask 恢复进度", state.progressPercent(), 60);
        Check.eq("restoreTask 恢复 ETA", state.taskEta(), 5);
        Check.isTrue("restoreTask 恢复 elsewhere", state.taskElsewhere());

        Check.isTrue("失败结果不返回 found", !state.acceptResult(
                AstrolabeSearchResultMessage.STATUS_ERROR, SearchKind.BIOME, PLAINS, null, 0));
        Check.isTrue("失败结果结束搜索", !state.searching());
        Check.isTrue("失败结果清掉任务目标", state.taskTarget() == null);
        Check.eq("失败结果不清空进度", state.progressPercent(), 60);
        Check.eq("失败结果状态存入", state.resultStatus(), AstrolabeSearchResultMessage.STATUS_ERROR);

        Check.isTrue("未找到不返回 found", !state.acceptResult(
                AstrolabeSearchResultMessage.STATUS_NOT_FOUND, SearchKind.BIOME, PLAINS, null, 0));
        Check.eq("未找到把进度补满", state.progressPercent(), 100);

        BlockPos hit = new BlockPos(12, 64, -3);
        Check.isTrue("找到返回 found", state.acceptResult(
                AstrolabeSearchResultMessage.STATUS_FOUND, SearchKind.STRUCTURE, VILLAGE, hit, 123));
        Check.eq("找到记录结果类型", state.resultKind(), SearchKind.STRUCTURE);
        Check.eq("找到记录结果目标", state.resultTarget(), VILLAGE);
        Check.eq("找到记录坐标", state.resultPos(), hit);
        Check.eq("找到记录距离", state.resultDistance(), 123);
        Check.eq("找到把进度补满", state.progressPercent(), 100);

        AstrolabeTaskState highBit = new AstrolabeTaskState();
        highBit.acceptResult(256 | AstrolabeSearchResultMessage.STATUS_NOT_FOUND,
                SearchKind.BIOME, PLAINS, null, 0);
        Check.eq("状态码只取低 8 位", highBit.resultStatus(),
                AstrolabeSearchResultMessage.STATUS_NOT_FOUND);

        AstrolabeTaskState cancelled = new AstrolabeTaskState();
        cancelled.acceptProgress(SearchKind.BIOME, PLAINS, 40, 9);
        cancelled.cancelLocally();
        Check.isTrue("cancelLocally 结束搜索", !cancelled.searching());
        Check.isTrue("cancelLocally 清掉任务目标", cancelled.taskTarget() == null);
        Check.eq("cancelLocally 清掉 ETA", cancelled.taskEta(), 0);
        Check.eq("cancelLocally 保留进度", cancelled.progressPercent(), 40);

        AstrolabeSearchResultMessage cached = new AstrolabeSearchResultMessage(
                SearchKind.BIOME, PLAINS, AstrolabeSearchResultMessage.STATUS_FOUND,
                hit, 321, null, OVERWORLD);
        AstrolabeTaskState restored = new AstrolabeTaskState();
        restored.restoreResult(cached);
        Check.eq("restoreResult 恢复状态", restored.resultStatus(),
                AstrolabeSearchResultMessage.STATUS_FOUND);
        Check.eq("restoreResult 恢复目标", restored.resultTarget(), PLAINS);
        Check.eq("restoreResult 恢复坐标", restored.resultPos(), hit);
        Check.eq("restoreResult 恢复距离", restored.resultDistance(), 321);
        Check.eq("restoreResult 进度补满", restored.progressPercent(), 100);
        restored.restoreResult(null);
        Check.eq("restoreResult(null) 不清掉已有结果", restored.resultTarget(), PLAINS);

        AstrolabeTaskState restoredNotFound = new AstrolabeTaskState();
        restoredNotFound.restoreResult(new AstrolabeSearchResultMessage(
                SearchKind.BIOME, PLAINS, AstrolabeSearchResultMessage.STATUS_NOT_FOUND,
                null, 0, null, OVERWORLD));
        Check.eq("restoreResult 未找到补满进度", restoredNotFound.progressPercent(), 100);

        AstrolabeTaskState restoredCancelled = new AstrolabeTaskState();
        restoredCancelled.restoreResult(new AstrolabeSearchResultMessage(
                SearchKind.BIOME, PLAINS, AstrolabeSearchResultMessage.STATUS_CANCELLED,
                null, 0, null, OVERWORLD));
        Check.eq("restoreResult 取消不补满进度", restoredCancelled.progressPercent(), 0);
        Check.eq("restoreResult 取消状态存入", restoredCancelled.resultStatus(),
                AstrolabeSearchResultMessage.STATUS_CANCELLED);
    }

    private static void historyAndPrettify() {
        DiscoveryEntry first = entry(VILLAGE, ANCIENT_CITY, new BlockPos(100, 64, 200), 10L,
                SearchKind.STRUCTURE);
        DiscoveryEntry second = entry(VILLAGE, ANCIENT_CITY, new BlockPos(300, 64, 400), 20L,
                SearchKind.STRUCTURE);
        DiscoveryEntry biome = entry(PLAINS, PLAINS, new BlockPos(1, 64, 2), 30L, SearchKind.BIOME);
        List<DiscoveryEntry> history = List.of(first, biome, second);

        Check.eq("coordsFor 按目标与类型过滤并保持顺序",
                AstrolabeCatalog.coordsFor(history, VILLAGE, SearchKind.STRUCTURE),
                List.of(first, second));
        Check.eq("coordsFor 群系目标",
                AstrolabeCatalog.coordsFor(history, PLAINS, SearchKind.BIOME), List.of(biome));
        Check.eq("coordsFor 同目标不同类型不混入",
                AstrolabeCatalog.coordsFor(history, VILLAGE, SearchKind.BIOME), List.of());
        Check.eq("coordsFor 未选中目标为空",
                AstrolabeCatalog.coordsFor(history, null, SearchKind.STRUCTURE), List.of());

        List<DiscoveryEntry> local = new ArrayList<>(List.of(first, biome));
        DiscoveryEntry newest = entry(VILLAGE, ANCIENT_CITY, new BlockPos(100, 64, 200), 99L,
                SearchKind.STRUCTURE);
        AstrolabeCatalog.upsertHistory(local, newest);
        Check.eq("upsertHistory 同键替换后插到最前", local.size(), 2);
        Check.isTrue("upsertHistory 新条目在最前", local.get(0) == newest);
        Check.isTrue("upsertHistory 保留其它条目", local.get(1) == biome);

        DiscoveryEntry samePosOtherKind = entry(PLAINS, PLAINS, new BlockPos(100, 64, 200), 100L,
                SearchKind.BIOME);
        AstrolabeCatalog.upsertHistory(local, samePosOtherKind);
        Check.eq("upsertHistory 不同类型同坐标不合并", local.size(), 3);
        Check.isTrue("upsertHistory 不同类型同坐标置顶", local.get(0) == samePosOtherKind);

        Check.eq("prettify 下划线转标题", AstrolabeCatalog.prettify("ancient_city"), "Ancient City");
        Check.eq("prettify 单词", AstrolabeCatalog.prettify("abyss"), "Abyss");
        Check.eq("prettify 连续下划线", AstrolabeCatalog.prettify("foo__bar_baz"), "Foo Bar Baz");
        Check.eq("prettify 空串", AstrolabeCatalog.prettify(""), "");

        // 追加更早一页：已有条目按去重键跳过，新条目按服务端返回顺序接在末尾
        List<DiscoveryEntry> paged = new ArrayList<>(List.of(first, biome));
        DiscoveryEntry older = entry(VILLAGE, ANCIENT_CITY, new BlockPos(700, 64, 800), 5L,
                SearchKind.STRUCTURE);
        AstrolabeCatalog.appendHistory(paged, List.of(first, older));
        Check.eq("appendHistory 不重复已有条目", paged.size(), 3);
        Check.isTrue("appendHistory 已有条目仍在原位置", paged.get(0) == first);
        Check.isTrue("appendHistory 新条目接在末尾", paged.get(2) == older);
        AstrolabeCatalog.appendHistory(paged, List.of(older));
        Check.eq("appendHistory 重复追加无变化", paged.size(), 3);
    }

    private static void uiState() {
        AstrolabeUiState state = new AstrolabeUiState();
        Check.isTrue("ui 初始结构模式", state.mode() == SearchKind.STRUCTURE);
        Check.isTrue("ui 初始当前高度档", state.searchDepth() == SearchDepth.CURRENT);
        Check.isTrue("ui 初始触地落点", state.landingMode() == LandingMode.GROUND);
        Check.eq("ui 初始过滤文本为空", state.filterText(), "");
        Check.isTrue("ui 初始目录为空", state.filteredCatalog().isEmpty());
        Check.eq("ui 初始目录滚动", state.catalogScroll(), 0);
        Check.isTrue("ui 初始未选目标", state.selectedTarget() == null);
        Check.isTrue("ui 初始未选坐标", state.selectedDiscovery() == null);
        Check.eq("ui 初始历史滚动", state.historyScroll(), 0);

        DiscoveryEntry selected = entry(VILLAGE, ANCIENT_CITY, new BlockPos(100, 64, 200), 10L,
                SearchKind.STRUCTURE);
        state.setCatalogScroll(3);
        state.selectTarget(VILLAGE);
        state.selectDiscovery(selected);
        state.setHistoryScroll(2);
        state.setMode(SearchKind.BIOME);
        Check.isTrue("setMode 直接切模式", state.mode() == SearchKind.BIOME);
        Check.eq("setMode 不清目录滚动", state.catalogScroll(), 3);
        Check.eq("setMode 不清选中目标", state.selectedTarget(), VILLAGE);
        Check.isTrue("setMode 不清选中坐标", state.selectedDiscovery() == selected);
        Check.eq("setMode 不清历史滚动", state.historyScroll(), 2);

        state.applyFilterText("keep");
        state.setCatalogScroll(3);
        state.toggleMode();
        Check.isTrue("toggleMode 切回结构模式", state.mode() == SearchKind.STRUCTURE);
        Check.eq("toggleMode 保留过滤文本", state.filterText(), "keep");
        Check.eq("toggleMode 清目录滚动", state.catalogScroll(), 0);
        Check.isTrue("toggleMode 清选中目标", state.selectedTarget() == null);
        Check.isTrue("toggleMode 清选中坐标", state.selectedDiscovery() == null);
        Check.eq("toggleMode 清历史滚动", state.historyScroll(), 0);

        state.toggleDepth();
        Check.isTrue("toggleDepth 切到全高", state.searchDepth() == SearchDepth.FULL);
        state.toggleDepth();
        Check.isTrue("toggleDepth 切回当前", state.searchDepth() == SearchDepth.CURRENT);
        state.toggleLandingMode();
        Check.isTrue("toggleLandingMode 切到高空", state.landingMode() == LandingMode.SKY);
        state.toggleLandingMode();
        Check.isTrue("toggleLandingMode 切回触地", state.landingMode() == LandingMode.GROUND);

        state.applyFilterText(null);
        Check.eq("applyFilterText null 按空串", state.filterText(), "");
        state.setCatalogScroll(4);
        state.applyFilterText("v");
        Check.eq("applyFilterText 改文本", state.filterText(), "v");
        Check.eq("applyFilterText 归零滚动", state.catalogScroll(), 0);

        List<ResourceLocation> catalog = List.of(VILLAGE, PLAINS, ANCIENT_CITY);
        state.applyFilterText("");
        state.setCatalogScroll(9);
        state.rebuildCatalog(catalog, id -> id.getPath().replace('_', ' '), 2);
        Check.eq("rebuildCatalog 空过滤保留全部", state.filteredCatalog().size(), 3);
        Check.eq("rebuildCatalog 滚动夹到上限", state.catalogScroll(), 1);
        state.applyFilterText("plain");
        state.rebuildCatalog(catalog, id -> id.getPath().replace('_', ' '), 2);
        Check.eq("rebuildCatalog 按注入的显示名过滤", state.filteredCatalog(), List.of(PLAINS));
        Check.eq("rebuildCatalog 过滤后滚动归零", state.catalogScroll(), 0);

        state.selectTarget(VILLAGE);
        state.selectDiscovery(selected);
        state.setHistoryScroll(2);
        state.selectTarget(VILLAGE);
        Check.isTrue("selectTarget 同目标保留选中坐标", state.selectedDiscovery() == selected);
        Check.eq("selectTarget 同目标保留历史滚动", state.historyScroll(), 2);
        state.selectTarget(PLAINS);
        Check.eq("selectTarget 换目标后更新", state.selectedTarget(), PLAINS);
        Check.isTrue("selectTarget 换目标清选中坐标", state.selectedDiscovery() == null);
        Check.eq("selectTarget 换目标清历史滚动", state.historyScroll(), 0);

        state.selectDiscovery(selected);
        state.setHistoryScroll(2);
        state.focusTarget(PLAINS);
        Check.eq("focusTarget 设置目标", state.selectedTarget(), PLAINS);
        Check.isTrue("focusTarget 同目标也清选中坐标", state.selectedDiscovery() == null);
        Check.eq("focusTarget 同目标也清历史滚动", state.historyScroll(), 0);

        state.setSearchDepth(SearchDepth.FULL);
        state.setLandingMode(LandingMode.SKY);
        state.setFilteredCatalog(List.of(PLAINS));
        Check.isTrue("setSearchDepth 生效", state.searchDepth() == SearchDepth.FULL);
        Check.isTrue("setLandingMode 生效", state.landingMode() == LandingMode.SKY);
        Check.eq("setFilteredCatalog 生效", state.filteredCatalog(), List.of(PLAINS));

        // 历史“已经到底”标记：换目标 / 换模式时复位
        AstrolabeUiState paging = new AstrolabeUiState();
        paging.setHistoryExhausted(true);
        Check.isTrue("historyExhausted 可设置", paging.historyExhausted());
        paging.selectTarget(PLAINS);
        Check.isTrue("selectTarget 选目标复位 historyExhausted", !paging.historyExhausted());
        paging.setHistoryExhausted(true);
        paging.selectTarget(VILLAGE);
        Check.isTrue("selectTarget 换目标复位 historyExhausted", !paging.historyExhausted());
        paging.setHistoryExhausted(true);
        paging.toggleMode();
        Check.isTrue("toggleMode 复位 historyExhausted", !paging.historyExhausted());
    }

    /** 构造一条历史记录。 */
    private static DiscoveryEntry entry(ResourceLocation target, ResourceLocation structure,
                                        BlockPos pos, long gameTime, SearchKind kind) {
        return new DiscoveryEntry(PLAYER, "Alice", OVERWORLD, target, structure, pos, gameTime, kind);
    }
}
