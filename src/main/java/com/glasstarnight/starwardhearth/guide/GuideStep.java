package com.glasstarnight.starwardhearth.guide;

import com.glasstarnight.starwardhearth.StarwardHearth;
import net.minecraft.resources.ResourceLocation;

/**
 * 引导系统的步骤清单。
 *
 * <p>每个枚举常量对应 {@code data/starwardhearth/advancements/guide/} 下的一份
 * advancement JSON。这份 JSON 同时承担两件事：</p>
 * <ol>
 *     <li><b>进度树节点</b>——玩家在原版「进度」界面里能看到整条路线的标题与说明；</li>
 *     <li><b>引导文案</b>——{@code title} / {@code description} 就是"这一步是什么、下一步做什么"。</li>
 * </ol>
 *
 * <p>大多数步骤由代码在关键动作处调用 {@link GuideService#award} 授予；只有
 * {@link #DUST} 与 {@link #KEY}（获得物品）走原版 {@code minecraft:inventory_changed}
 * 触发器自动授予，{@link #CORE}（放置方块）由 {@link GuideService} 监听放置事件授予。</p>
 *
 * <p><b>步骤顺序</b>由 advancement JSON 的 {@code parent} 链决定，不在枚举里重复维护：
 * 新增一步时，除了在这里加常量，还要在 JSON 里给它指定父节点。</p>
 */
public enum GuideStep {

    /** 第一次捡到落星尘（流星产物）。 */
    DUST("dust"),

    /** 第一次拿到星引之钥（落星簇破坏 / 流星击中玩家时的小概率产物）。 */
    KEY("key"),

    /** 第一次放下星核。 */
    CORE("core"),

    /** 第一次激活星引结构（手持星引之钥右键星核）。 */
    ALTAR("altar"),

    /**
     * 「沐浴于星光」：建造并激活一座 2 级星引。
     *
     * <p>挂在 {@link #CORE} 下面；由 {@code StarCoreBlock#use} 在激活成功之后授予，
     * 本次激活匹配到的配方等级达到 2 级及以上都算。</p>
     */
    BATHED_IN_STARLIGHT("bathed_in_starlight"),

    /**
     * 「星空摇篮」：建造并激活一座 3 级星引。
     *
     * <p>挂在 {@link #BATHED_IN_STARLIGHT} 下面；由 {@code StarCoreBlock#use} 在激活成功之后授予，
     * 本次激活匹配到的配方等级达到 3 级及以上都算。</p>
     */
    STAR_CRADLE("star_cradle"),

    /**
     * 「丰满星阅」：同一台星核同时拥有 6 种不同的风味。
     *
     * <p>挂在 {@link #BATHED_IN_STARLIGHT} 下面；由
     * {@code FlavorOperations#postFlavorChanged} 触发 {@code GuideService#awardFullFlavors}，
     * 按星核拥有者授予（不是操作者）。</p>
     */
    FULL_FLAVORS("full_flavors"),

    /**
     * 「风味遍历者」：同一台星核同时拥有全部种类的风味。
     *
     * <p>挂在 {@link #FULL_FLAVORS} 下面；由
     * {@code FlavorOperations#postFlavorChanged} 触发 {@code GuideService#awardAllFlavors}，
     * 按星核拥有者授予（不是操作者）。“全部种类”取当前数据包加载的风味。</p>
     */
    FLAVOR_TRAVERSER("flavor_traverser"),

    /**
     * 第一次把观星镜绑定到已激活的星核。
     *
     * <p><b>不是主线的一步</b>：观星镜是可选的回家手段，不绑也照常能传送，对观星网络本身
     * 没有任何影响，所以它是与 {@link #DISSONANCE} 并列的一条支线，而不是必经之路。</p>
     *
     * <p>父节点取 {@link #ALTAR}：绑定的前置条件是「目标星核已激活」，这是满足该条件的最早
     * 节点，挂在更早的位置会出现「进度说可以了、实际还绑不上」的错位。</p>
     */
    MIRROR("mirror"),

    /** 第一次站上星核进入观星模式。 */
    STARGAZE("stargaze"),

    /**
     * 「开妆镜也」：夜空中可以传送的星星（不算引路星）达到 20 颗。
     *
     * <p>挂在 {@link #STARGAZE} 下面：进入观星时服务端数一遍玩家夜空中可传送的星核，
     * 达到 20 颗就授予。</p>
     */
    MAKEUP_MIRROR("makeup_mirror"),

    /** 第一次完成观星传送（普通星核或引路星，任一条都算）。 */
    TELEPORT("teleport"),

    /**
     * 第一次经历引星失谐（不规范传送：出发 / 目标星核不露天，或头顶三格被堵）。
     *
     * <p>不是主线的一步，而是挂在「与星共鸣」（{@link #ALTAR}）下面的一条支线——它描述的是
     * “传送出了差错”，不属于“按顺序学会这个模组”的必经之路。</p>
     */
    DISSONANCE("dissonance"),

    /**
     * 「星空回响」：往星核投入共鸣粉尘，并成功赋予 / 升级了风味。
     *
     * <p>挂在 {@link #DISSONANCE} 下面的一条支线；由 {@code FlavorOperations#applyFlavor}
     * 在实际附加成功之后授予（满级 / 无权限 / 风味关闭没投入成功都不算）。</p>
     */
    STARRY_ECHO("starry_echo"),

    /**
     * 「灼尽者」：「失谐余温」达到 10 级。
     *
     * <p>挂在 {@link #DISSONANCE} 下面的一条支线；由
     * {@code DissonanceAfterglowHandler#onEffectAdded} 在余温效果达到 10 级时授予
     * （含命令等其它途径添加的高等级余温）。</p>
     */
    SCORCHED("scorched"),

    /** 第一次记录别人的星引（右键非公有星核）。 */
    DISCOVER("discover"),

    /** 第一次打开占星仪界面。 */
    ASTROLABE("astrolabe"),

    /** 第一次把一条已发现坐标设为引路星。 */
    GUIDING("guiding"),

    /**
     * 「星光追随者」：使用引路星传送 100 次。
     *
     * <p>挂在 {@link #GUIDING} 下面；每次引路星传送成功后由
     * {@code GuideService#onTeleportCompleted} 累加计数，达到 100 次授予。</p>
     */
    STAR_FOLLOWER("star_follower");

    /** 根节点（背景）在 advancement 路径里的名字。 */
    public static final String ROOT_ID = "root";

    /** advancement 路径的前缀：{@code guide/<步骤名>}。 */
    public static final String PATH_PREFIX = "guide/";

    /** 步骤名，同时是 advancement 文件名与翻译键中段。 */
    private final String id;

    /**
     * @param id 步骤名（小写，advancement 文件名）
     */
    GuideStep(String id) {
        this.id = id;
    }

    /** @return 步骤名（advancement 文件名、翻译键中段） */
    public String id() {
        return this.id;
    }

    /**
     * 这一步对应的 advancement ID。
     *
     * @return 形如 {@code starwardhearth:guide/altar} 的 ID
     */
    public ResourceLocation advancementId() {
        return new ResourceLocation(StarwardHearth.MOD_ID, PATH_PREFIX + this.id);
    }
}
