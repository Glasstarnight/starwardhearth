import com.glasstarnight.starwardhearth.client.AstrolabeCatalog;
import com.glasstarnight.starwardhearth.client.AstrolabeControls;
import com.glasstarnight.starwardhearth.client.AstrolabeLayout;
import com.glasstarnight.starwardhearth.network.AstrolabeSearchResultMessage;
import com.glasstarnight.starwardhearth.api.SearchDepth;
import com.glasstarnight.starwardhearth.api.SearchKind;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 占星仪原版控件布局与文案选择（{@link AstrolabeControls}）及目标显示名翻译键回退
 * （{@link AstrolabeCatalog#displayNameKey}）的纯逻辑断言：控件矩形、按钮文案键、
 * 最近结果状态码 → 文案键、结构 / 群系显示名的翻译键链。
 *
 * <p>这些坐标与映射原先内联在 {@code AstrolabeScreen} 里：坐标写错只会画歪 / 点不到按钮，
 * 状态码选错文案只会静默显示另一条消息，都不会编译报错。原版控件实例创建、点击分发与
 * Screen 生命周期仍留在界面里，不在本组断言范围内。</p>
 */
final class AstrolabeControlsCheck {

    /** 结构目标：村庄。 */
    private static final ResourceLocation VILLAGE = new ResourceLocation("minecraft", "village");

    /** 结构目标：平原（也被拿来当“集合内结构”）。 */
    private static final ResourceLocation PLAINS = new ResourceLocation("minecraft", "plains");

    /** 其它命名空间的目标。 */
    private static final ResourceLocation ABYSS = new ResourceLocation("starwardhearth", "abyss");

    private AstrolabeControlsCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        layout();
        labels();
        resultKeys();
        displayNames();
    }

    /**
     * 控件矩形：800x600 与 320x200 两套完整坐标、按钮间距、过滤框最小宽度与按钮行位置。
     */
    private static void layout() {
        AstrolabeControls.Layout wide = AstrolabeControls.layout(800, AstrolabeLayout.geometry(800, 600));
        Check.eq("800x600 模式按钮", wide.mode(), new AstrolabeControls.Rect(16, 44, 96, 18));
        Check.eq("800x600 采样高度按钮", wide.depth(), new AstrolabeControls.Rect(466, 44, 76, 18));
        Check.eq("800x600 过滤框", wide.filter(), new AstrolabeControls.Rect(116, 44, 346, 18));
        Check.eq("800x600 关闭按钮", wide.close(), new AstrolabeControls.Rect(720, 6, 64, 18));
        Check.eq("800x600 最近查看按钮", wide.recentView(), new AstrolabeControls.Rect(644, 6, 72, 18));
        Check.eq("800x600 最近搜索按钮", wide.recentSearch(), new AstrolabeControls.Rect(568, 6, 72, 18));
        Check.eq("800x600 搜索按钮", wide.search(), new AstrolabeControls.Rect(680, 560, 104, 20));
        Check.eq("800x600 引路星按钮", wide.guiding(), new AstrolabeControls.Rect(578, 560, 96, 20));
        Check.eq("800x600 落点按钮", wide.landing(), new AstrolabeControls.Rect(494, 560, 78, 20));
        Check.eq("800x600 右栏加载更早按钮", wide.historyMore(),
                new AstrolabeControls.Rect(558, 486, 226, 18));
        Check.eq("800x600 算法选择按钮在底部左侧", wide.algorithm(),
                new AstrolabeControls.Rect(16, 560, 140, 20));

        AstrolabeControls.Layout small = AstrolabeControls.layout(320, AstrolabeLayout.geometry(320, 200));
        Check.eq("320x200 模式按钮", small.mode(), new AstrolabeControls.Rect(16, 44, 96, 18));
        Check.eq("320x200 采样高度按钮", small.depth(), new AstrolabeControls.Rect(130, 44, 76, 18));
        Check.eq("320x200 过滤框（宽度夹到 50）", small.filter(), new AstrolabeControls.Rect(116, 44, 50, 18));
        Check.eq("320x200 关闭按钮", small.close(), new AstrolabeControls.Rect(240, 6, 64, 18));
        Check.eq("320x200 最近查看按钮", small.recentView(), new AstrolabeControls.Rect(164, 6, 72, 18));
        Check.eq("320x200 最近搜索按钮", small.recentSearch(), new AstrolabeControls.Rect(88, 6, 72, 18));
        Check.eq("320x200 搜索按钮", small.search(), new AstrolabeControls.Rect(200, 160, 104, 20));
        Check.eq("320x200 引路星按钮", small.guiding(), new AstrolabeControls.Rect(98, 160, 96, 20));
        Check.eq("320x200 落点按钮", small.landing(), new AstrolabeControls.Rect(14, 160, 78, 20));
        Check.eq("320x200 右栏加载更早按钮", small.historyMore(),
                new AstrolabeControls.Rect(222, 90, 96, 18));
        Check.eq("320x200 算法选择按钮放不下（宽度 0，界面隐藏）", small.algorithm(),
                new AstrolabeControls.Rect(16, 160, 0, 20));

        // 底部三个按钮同一行、相邻间隔 6 像素；按钮尺寸不同但都贴底栏
        Check.eq("底部按钮同一行（引路星 / 搜索）", small.search().y(), small.guiding().y());
        Check.eq("底部按钮同一行（落点 / 搜索）", small.search().y(), small.landing().y());
        Check.eq("引路星与搜索间隔 6 像素",
                small.search().x() - (small.guiding().x() + small.guiding().width()), 6);
        Check.eq("落点与引路星间隔 6 像素",
                small.guiding().x() - (small.landing().x() + small.landing().width()), 6);

        AstrolabeControls.Layout narrow = AstrolabeControls.layout(200, AstrolabeLayout.geometry(200, 100));
        Check.eq("200x100 过滤框最小宽度保底", narrow.filter().width(), 50);
        Check.eq("200x100 按钮行位置 = 底栏顶部 + 44",
                narrow.search().y(), AstrolabeLayout.geometry(200, 100).bottomTop() + 44);
    }

    /**
     * 按钮 / 输入框文案键：模式名、过滤提示、采样档位、搜索开始 / 终止、引路星两态。
     */
    private static void labels() {
        Check.eq("结构模式名键", AstrolabeControls.modeNameKey(SearchKind.STRUCTURE),
                "screen.starwardhearth.astrolabe.mode.structure");
        Check.eq("群系模式名键", AstrolabeControls.modeNameKey(SearchKind.BIOME),
                "screen.starwardhearth.astrolabe.mode.biome");
        Check.eq("结构过滤提示键", AstrolabeControls.filterHintKey(SearchKind.STRUCTURE),
                "screen.starwardhearth.astrolabe.filter");
        Check.eq("群系过滤提示键", AstrolabeControls.filterHintKey(SearchKind.BIOME),
                "screen.starwardhearth.astrolabe.filter_biome");
        Check.eq("当前高度键", AstrolabeControls.depthKey(SearchDepth.CURRENT),
                "screen.starwardhearth.astrolabe.depth.current");
        Check.eq("全高键", AstrolabeControls.depthKey(SearchDepth.FULL),
                "screen.starwardhearth.astrolabe.depth.full");
        Check.eq("空闲搜索按钮键", AstrolabeControls.searchKey(false),
                "screen.starwardhearth.astrolabe.start");
        Check.eq("搜索中按钮键", AstrolabeControls.searchKey(true),
                "screen.starwardhearth.astrolabe.stop");
        Check.eq("引路星按钮键", AstrolabeControls.guidingKey(false),
                "screen.starwardhearth.astrolabe.set_guiding");
        Check.eq("已设引路星按钮键", AstrolabeControls.guidingKey(true),
                "screen.starwardhearth.astrolabe.guiding_already");
    }

    /**
     * 底栏最近结果：未搜过 + 每个状态码对应的文案键（含落回通用错误的未知状态）。
     */
    private static void resultKeys() {
        Check.eq("最近结果：未搜过", AstrolabeControls.recentResultKey(-1),
                "screen.starwardhearth.astrolabe.recent_none");
        Check.eq("最近结果：找到", AstrolabeControls.recentResultKey(AstrolabeSearchResultMessage.STATUS_FOUND),
                "screen.starwardhearth.astrolabe.recent_found");
        Check.eq("最近结果：未找到", AstrolabeControls.recentResultKey(AstrolabeSearchResultMessage.STATUS_NOT_FOUND),
                "screen.starwardhearth.astrolabe.recent_not_found");
        Check.eq("最近结果：取消", AstrolabeControls.recentResultKey(AstrolabeSearchResultMessage.STATUS_CANCELLED),
                "screen.starwardhearth.astrolabe.recent_cancelled");
        Check.eq("最近结果：没有星引", AstrolabeControls.recentResultKey(AstrolabeSearchResultMessage.STATUS_NO_STAR),
                "message.starwardhearth.astrolabe.no_star");
        Check.eq("最近结果：不可见", AstrolabeControls.recentResultKey(AstrolabeSearchResultMessage.STATUS_NOT_VISIBLE),
                "message.starwardhearth.astrolabe.not_visible");
        Check.eq("最近结果：太远", AstrolabeControls.recentResultKey(AstrolabeSearchResultMessage.STATUS_TOO_FAR),
                "message.starwardhearth.astrolabe.too_far");
        Check.eq("最近结果：任务占用", AstrolabeControls.recentResultKey(AstrolabeSearchResultMessage.STATUS_BUSY),
                "message.starwardhearth.astrolabe.busy");
        Check.eq("最近结果：总开关关闭", AstrolabeControls.recentResultKey(AstrolabeSearchResultMessage.STATUS_DISABLED),
                "message.starwardhearth.astrolabe.disabled");
        Check.eq("最近结果：目标非法", AstrolabeControls.recentResultKey(AstrolabeSearchResultMessage.STATUS_INVALID_SET),
                "message.starwardhearth.astrolabe.invalid_target");
        Check.eq("最近结果：半径过大",
                AstrolabeControls.recentResultKey(AstrolabeSearchResultMessage.STATUS_RADIUS_TOO_LARGE),
                "message.starwardhearth.astrolabe.radius_too_large");
        Check.eq("最近结果：冷却", AstrolabeControls.recentResultKey(AstrolabeSearchResultMessage.STATUS_COOLDOWN),
                "message.starwardhearth.astrolabe.cooldown_short");
        Check.eq("最近结果：占星仪不在",
                AstrolabeControls.recentResultKey(AstrolabeSearchResultMessage.STATUS_UNAVAILABLE),
                "message.starwardhearth.astrolabe.unavailable");
        Check.eq("最近结果：定位出错落回通用错误",
                AstrolabeControls.recentResultKey(AstrolabeSearchResultMessage.STATUS_ERROR),
                "message.starwardhearth.astrolabe.error");
        Check.eq("最近结果：经验不足落回通用错误（界面未单列）",
                AstrolabeControls.recentResultKey(AstrolabeSearchResultMessage.STATUS_NO_EXPERIENCE),
                "message.starwardhearth.astrolabe.error");
        Check.eq("最近结果：未知状态码落回通用错误", AstrolabeControls.recentResultKey(99),
                "message.starwardhearth.astrolabe.error");

        boolean allKeyed = true;
        for (int status = -1; status <= 20; status++) {
            String key = AstrolabeControls.recentResultKey(status);
            if (key == null || !(key.startsWith("screen.starwardhearth.astrolabe.")
                    || key.startsWith("message.starwardhearth.astrolabe."))) {
                allKeyed = false;
            }
        }
        Check.isTrue("最近结果 -1~20 状态码都落到既定翻译键前缀", allKeyed);
    }

    /**
     * 目标显示名的翻译键回退：群系单键、结构集合键 → 集合内结构键 → 自身结构键 → null。
     */
    private static void displayNames() {
        Check.eq("群系：有 biome 翻译键", AstrolabeCatalog.displayNameKey(SearchKind.BIOME, PLAINS,
                List.of(), key -> true), "biome.minecraft.plains");
        Check.eq("群系：没有翻译键返回 null", AstrolabeCatalog.displayNameKey(SearchKind.BIOME, ABYSS,
                List.of(), key -> false), null);
        Check.eq("结构：集合键优先于集合内结构键", AstrolabeCatalog.displayNameKey(SearchKind.STRUCTURE, VILLAGE,
                List.of(PLAINS), keys("structure_set.minecraft.village", "structure.minecraft.plains")),
                "structure_set.minecraft.village");
        Check.eq("结构：集合键缺失时退回集合内第一个有翻译的结构键",
                AstrolabeCatalog.displayNameKey(SearchKind.STRUCTURE, VILLAGE, List.of(PLAINS, ABYSS),
                        keys("structure.minecraft.plains", "structure.starwardhearth.abyss")),
                "structure.minecraft.plains");
        Check.eq("结构：集合内前一个无翻译时取后一个有翻译的",
                AstrolabeCatalog.displayNameKey(SearchKind.STRUCTURE, VILLAGE, List.of(PLAINS, ABYSS),
                        keys("structure.starwardhearth.abyss")),
                "structure.starwardhearth.abyss");
        Check.eq("结构：集合内无翻译时用自身结构键兜底",
                AstrolabeCatalog.displayNameKey(SearchKind.STRUCTURE, VILLAGE, List.of(PLAINS),
                        keys("structure.minecraft.village")),
                "structure.minecraft.village");
        Check.eq("结构：什么翻译都没有返回 null", AstrolabeCatalog.displayNameKey(SearchKind.STRUCTURE, VILLAGE,
                List.of(PLAINS), key -> false), null);
        Check.eq("结构：不会误用 biome 键", AstrolabeCatalog.displayNameKey(SearchKind.STRUCTURE, VILLAGE,
                List.of(), keys("biome.minecraft.village")), null);
    }

    /**
     * 构造一个“只在这些键存在时返回真”的翻译键查询（与 {@code I18n::exists} 同形状）。
     *
     * @param keys 存在的翻译键
     * @return 存在性谓词
     */
    private static Predicate<String> keys(String... keys) {
        Set<String> present = Set.of(keys);
        return present::contains;
    }
}
