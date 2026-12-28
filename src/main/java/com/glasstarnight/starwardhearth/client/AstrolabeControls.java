package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.network.AstrolabeSearchResultMessage;
import com.glasstarnight.starwardhearth.api.SearchDepth;
import com.glasstarnight.starwardhearth.api.SearchKind;

/**
 * 占星仪界面的原版控件布局与文案选择（纯逻辑，从 {@link AstrolabeScreen} 拆出）。
 *
 * <p>原版 {@code Button} / {@code EditBox} 的实例创建与 {@code Screen} 生命周期仍留在
 * {@link AstrolabeScreen}（点击分发由 {@link AstrolabeInput#clickAction} 覆盖）；这里只收「每个控件摆在哪儿、多大」与「按钮此刻显示哪条翻译键」这些
 * 不需要 Minecraft 的算术和映射，便于纯逻辑断言锁住——控件坐标写错不会编译报错，只会画歪或
 * 点到隔壁按钮；文案键选错也只会静默显示成原始键名。</p>
 */
public final class AstrolabeControls {

    /** 顶部一排控件（模式 / 过滤 / 关闭等）的高度（像素）。 */
    private static final int FIELD_HEIGHT = 18;

    /** 底部一排按钮的高度（像素）。 */
    private static final int BUTTON_HEIGHT = 20;

    /** 模式按钮宽度（像素）。 */
    private static final int MODE_WIDTH = 96;

    /** 采样高度按钮宽度（像素）。 */
    private static final int DEPTH_WIDTH = 76;

    /** 关闭按钮宽度（像素）。 */
    private static final int CLOSE_WIDTH = 64;

    /** “最近查看 / 最近搜索”快捷按钮宽度（像素）。 */
    private static final int RECENT_BUTTON_WIDTH = 72;

    /** 右上角一排按钮的顶部坐标（像素）。 */
    private static final int TOP_BUTTON_Y = 6;

    /** 搜索按钮宽度（像素）。 */
    private static final int SEARCH_WIDTH = 104;

    /** “设为引路星”按钮宽度（像素）。 */
    private static final int GUIDING_WIDTH = 96;

    /** 落点按钮宽度（像素）。 */
    private static final int LANDING_WIDTH = 78;

    /** 算法选择按钮宽度（像素）。 */
    private static final int ALGORITHM_WIDTH = 140;

    /** 算法选择按钮可用空间小于该值时隐藏（像素）：放不下就不画，避免压住落点按钮。 */
    private static final int ALGORITHM_MIN_WIDTH = 60;

    /** 底部按钮行相对底栏顶部的偏移（像素）。 */
    private static final int BOTTOM_BUTTON_OFFSET = 44;

    /** 过滤框左边界相对左栏左边界的偏移（像素）。 */
    private static final int FILTER_LEFT_OFFSET = 100;

    /** 过滤框最小宽度（像素）。 */
    private static final int MIN_FILTER_WIDTH = 50;

    /** 过滤框与右侧采样高度按钮之间的间隔（像素）。 */
    private static final int FILTER_GAP = 4;

    /** 相邻按钮的间隔（像素）。 */
    private static final int BUTTON_GAP = 6;

    /** 关闭按钮与“最近查看”的间隔（像素）。 */
    private static final int CLOSE_TO_RECENT_GAP = 4;

    /** “最近查看”与“最近搜索”的间隔（像素）。 */
    private static final int RECENT_GAP = 4;

    /** 工具类，禁止实例化。 */
    private AstrolabeControls() {
    }

    /**
     * 一个控件在原版界面里的矩形（左 / 上边界 + 宽高，像素）。
     *
     * @param x      左边界
     * @param y      上边界
     * @param width  宽
     * @param height 高
     */
    public record Rect(int x, int y, int width, int height) {
    }

    /**
     * 占星仪界面全部原版控件的矩形布局。
     *
     * @param mode         模式按钮
     * @param depth        采样高度按钮
     * @param filter       过滤输入框
     * @param close        关闭按钮
     * @param recentView   “最近查看”按钮
     * @param recentSearch “最近搜索”按钮
     * @param search       搜索 / 终止按钮
     * @param guiding      “设为引路星”按钮
     * @param landing      落点方式按钮
     * @param historyMore  右栏“加载更早记录”按钮
     * @param algorithm    算法选择按钮（窗口过窄时宽度为 0，界面据此隐藏）
     */
    public record Layout(Rect mode, Rect depth, Rect filter, Rect close, Rect recentView,
                         Rect recentSearch, Rect search, Rect guiding, Rect landing, Rect historyMore,
                         Rect algorithm) {
    }

    /**
     * 按窗口宽度与主布局几何算出全部控件矩形（与拆分前 {@code init} 的坐标逐项一致）。
     *
     * <p>按钮位置都由主布局几何派生：模式 / 过滤 / 采样高度贴着内容区顶部，关闭与两个“最近”
     * 按钮挂在右上角，底部三个按钮贴着底栏顶部再下移固定像素并自右向左排开。</p>
     *
     * @param width    窗口逻辑宽度
     * @param geometry 主布局几何
     * @return 控件矩形布局
     */
    public static Layout layout(int width, AstrolabeLayout.Geometry geometry) {
        int contentTop = geometry.contentTop();
        Rect mode = new Rect(geometry.leftX(), contentTop, MODE_WIDTH, FIELD_HEIGHT);
        Rect depth = new Rect(geometry.leftX() + geometry.leftWidth() - DEPTH_WIDTH, contentTop,
                DEPTH_WIDTH, FIELD_HEIGHT);
        Rect filter = new Rect(geometry.leftX() + FILTER_LEFT_OFFSET, contentTop,
                Math.max(MIN_FILTER_WIDTH, geometry.leftWidth() - FILTER_LEFT_OFFSET - DEPTH_WIDTH - FILTER_GAP),
                FIELD_HEIGHT);

        // 右上角一排：关闭按钮最靠右，“最近查看”“最近搜索”依次排到它左边
        int closeX = width - AstrolabeLayout.MARGIN - CLOSE_WIDTH;
        Rect close = new Rect(closeX, TOP_BUTTON_Y, CLOSE_WIDTH, FIELD_HEIGHT);
        Rect recentView = new Rect(closeX - CLOSE_TO_RECENT_GAP - RECENT_BUTTON_WIDTH, TOP_BUTTON_Y,
                RECENT_BUTTON_WIDTH, FIELD_HEIGHT);
        Rect recentSearch = new Rect(closeX - CLOSE_TO_RECENT_GAP - RECENT_GAP - RECENT_BUTTON_WIDTH * 2,
                TOP_BUTTON_Y, RECENT_BUTTON_WIDTH, FIELD_HEIGHT);

        // 底部一排：搜索最靠右，引路星、落点依次排到它左边
        int buttonRowY = geometry.bottomTop() + BOTTOM_BUTTON_OFFSET;
        Rect search = new Rect(width - AstrolabeLayout.MARGIN - SEARCH_WIDTH, buttonRowY,
                SEARCH_WIDTH, BUTTON_HEIGHT);
        Rect guiding = new Rect(search.x() - BUTTON_GAP - GUIDING_WIDTH, buttonRowY,
                GUIDING_WIDTH, BUTTON_HEIGHT);
        Rect landing = new Rect(guiding.x() - BUTTON_GAP - LANDING_WIDTH, buttonRowY,
                LANDING_WIDTH, BUTTON_HEIGHT);
        // 右栏列表下方固定一条“加载更早记录”按钮；几何已为这个高度预留空间
        Rect historyMore = new Rect(geometry.rightX(),
                geometry.catalogTop() + geometry.listRows() * AstrolabeLayout.ROW_HEIGHT,
                geometry.rightWidth(), AstrolabeLayout.HISTORY_MORE_HEIGHT);
        // 底部按钮行左侧空位：宽度受落点按钮左边界约束，空间不足（小窗口）时给 0 宽度隐藏
        int algorithmSpace = landing.x() - BUTTON_GAP - geometry.leftX();
        int algorithmWidth = algorithmSpace < ALGORITHM_MIN_WIDTH
                ? 0 : Math.min(ALGORITHM_WIDTH, algorithmSpace);
        Rect algorithm = new Rect(geometry.leftX(), buttonRowY, algorithmWidth, BUTTON_HEIGHT);
        return new Layout(mode, depth, filter, close, recentView, recentSearch, search, guiding, landing,
                historyMore, algorithm);
    }

    /**
     * 模式按钮里“当前模式名”的翻译键（外层还包着 {@code screen.starwardhearth.astrolabe.mode} 模板）。
     *
     * @param mode 当前搜索模式
     * @return 翻译键
     */
    public static String modeNameKey(SearchKind mode) {
        return mode == SearchKind.BIOME
                ? "screen.starwardhearth.astrolabe.mode.biome"
                : "screen.starwardhearth.astrolabe.mode.structure";
    }

    /**
     * 过滤输入框占位提示的翻译键（随模式变化）。
     *
     * @param mode 当前搜索模式
     * @return 翻译键
     */
    public static String filterHintKey(SearchKind mode) {
        return mode == SearchKind.STRUCTURE
                ? "screen.starwardhearth.astrolabe.filter"
                : "screen.starwardhearth.astrolabe.filter_biome";
    }

    /**
     * 采样高度按钮文案的翻译键。
     *
     * @param depth 界面当前选择的高度档位
     * @return 翻译键
     */
    public static String depthKey(SearchDepth depth) {
        return depth == SearchDepth.FULL
                ? "screen.starwardhearth.astrolabe.depth.full"
                : "screen.starwardhearth.astrolabe.depth.current";
    }

    /**
     * 搜索按钮文案的翻译键（搜索中显示“终止”，空闲显示“开始”）。
     *
     * @param searching 是否正在搜索
     * @return 翻译键
     */
    public static String searchKey(boolean searching) {
        return searching
                ? "screen.starwardhearth.astrolabe.stop"
                : "screen.starwardhearth.astrolabe.start";
    }

    /**
     * “设为引路星”按钮文案的翻译键（已是当前引路星且落点未变时显示“已设为引路星”）。
     *
     * @param showAlready 是否显示“已设为引路星”
     * @return 翻译键
     */
    public static String guidingKey(boolean showAlready) {
        return showAlready
                ? "screen.starwardhearth.astrolabe.guiding_already"
                : "screen.starwardhearth.astrolabe.set_guiding";
    }

    /**
     * 底栏“最近结果”一行文案的翻译键（按结果状态码选；{@code -1} = 还没搜过）。
     *
     * <p>状态码与文案的对应关系原先写在 {@code AstrolabeScreen#recentText} 的 switch 里；
     * 抽出后一个漏掉的分支、一个写错的状态码都能被纯逻辑断言抓到。认不出的状态码（含定位出错）
     * 一律落回通用错误文案。</p>
     *
     * @param status 结果状态码
     * @return 翻译键
     */
    public static String recentResultKey(int status) {
        if (status < 0) {
            return "screen.starwardhearth.astrolabe.recent_none";
        }
        return switch (status) {
            case AstrolabeSearchResultMessage.STATUS_FOUND ->
                    "screen.starwardhearth.astrolabe.recent_found";
            case AstrolabeSearchResultMessage.STATUS_NOT_FOUND ->
                    "screen.starwardhearth.astrolabe.recent_not_found";
            case AstrolabeSearchResultMessage.STATUS_CANCELLED ->
                    "screen.starwardhearth.astrolabe.recent_cancelled";
            case AstrolabeSearchResultMessage.STATUS_NO_STAR ->
                    "message.starwardhearth.astrolabe.no_star";
            case AstrolabeSearchResultMessage.STATUS_NOT_VISIBLE ->
                    "message.starwardhearth.astrolabe.not_visible";
            case AstrolabeSearchResultMessage.STATUS_TOO_FAR ->
                    "message.starwardhearth.astrolabe.too_far";
            case AstrolabeSearchResultMessage.STATUS_BUSY ->
                    "message.starwardhearth.astrolabe.busy";
            case AstrolabeSearchResultMessage.STATUS_DISABLED ->
                    "message.starwardhearth.astrolabe.disabled";
            case AstrolabeSearchResultMessage.STATUS_INVALID_SET ->
                    "message.starwardhearth.astrolabe.invalid_target";
            case AstrolabeSearchResultMessage.STATUS_RADIUS_TOO_LARGE ->
                    "message.starwardhearth.astrolabe.radius_too_large";
            case AstrolabeSearchResultMessage.STATUS_COOLDOWN ->
                    "message.starwardhearth.astrolabe.cooldown_short";
            case AstrolabeSearchResultMessage.STATUS_UNAVAILABLE ->
                    "message.starwardhearth.astrolabe.unavailable";
            default -> "message.starwardhearth.astrolabe.error";
        };
    }
}
