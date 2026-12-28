package com.glasstarnight.starwardhearth.search;

import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.network.AstrolabeSearchResultMessage;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.IntSupplier;

/**
 * 占星仪请求的校验链（纯逻辑，从 {@link AstrolabeSearchService} 拆出）。
 *
 * <p><b>为什么单独拆</b>：三条入口（打开界面 / 开始搜索 / 设为引路星）的拒绝顺序都属「写错不
 * 编译报错、只会静默失效」的类型——开关与距离谁先判、冷却排在目标校验前还是后、半径超限时
 * 经验会不会被扣掉，都只能靠逐行读代码确认。这里把顺序声明成 {@link Stage} 路径、把每个失败
 * 阶段的用户可见结果收进 {@link Reason}，服务端只按返回的原因发消息与结果包；纯逻辑断言即可
 * 锁住顺序、短路与消息 / 状态码对应。</p>
 *
 * <p><b>短路由路径保证</b>：校验事实由 {@link Probe} 惰性提供，只有路径走到某个阶段才会询问它。
 * 因此「距离不通过就不读方块（避免为伪造的远处坐标加载区块）」「冷却中不查目标」这类顺序约束
 * 不依赖调用方自觉，改坏路径会立刻被断言发现。</p>
 */
public final class SearchGate {

    /** 不用于结果包状态码的原因（打开界面 / 设为引路星只回动作栏提示）。 */
    public static final byte NO_STATUS = -1;

    /** 工具类，禁止实例化。 */
    private SearchGate() {
    }

    /**
     * 校验阶段：每个阶段不通过时对应一个拒绝原因。
     *
     * <p>枚举的声明顺序不是优先级——优先级只看各入口的路径常量（同一个开关校验在三条入口里
     * 的相对位置不同）。例：搜索总开关在开始搜索里排第一，在设为引路星里排在引路星总开关之后。</p>
     */
    public enum Stage {

        /** 设为引路星总开关。 */
        GUIDING_ENABLED(Reason.GUIDING_DISABLED),

        /** 占星仪总开关。 */
        SEARCH_ENABLED(Reason.DISABLED),

        /** 玩家与占星仪的距离在允许范围内（先判它，未通过就不读方块）。 */
        RANGE(Reason.TOO_FAR),

        /** 目标位置仍是占星仪方块。 */
        ASTROLABE(Reason.UNAVAILABLE),

        /** 占星仪附近有对玩家可见的已激活星引。 */
        VISIBLE_STAR(Reason.NO_STAR),

        /** 距上次开始搜索已过冷却。 */
        COOLDOWN(Reason.COOLDOWN),

        /** 目标群系在当前维度可搜索。 */
        BIOME_TARGET(Reason.INVALID_TARGET),

        /** 目标结构在当前维度可搜索（属于某个可搜索的结构集合）。 */
        STRUCTURE_TARGET(Reason.INVALID_SET),

        /** 经验等级足够支付搜索收费（通过时即扣；排在半径校验之后，校验失败不扣费）。 */
        TOLL(Reason.NO_EXPERIENCE),

        /** 目标半径没有超过圆心数量上限。 */
        RADIUS(Reason.RADIUS_TOO_LARGE),

        /** 选中的算法能创建本次搜索会话（算法不可用 / create 返回 null / 抛异常）。 */
        ALGORITHM(Reason.ALGORITHM_UNAVAILABLE),

        /** 该坐标真的在这名玩家的已发现列表里。 */
        RECORDED(Reason.NOT_RECORDED);

        /** 本阶段不通过时返回的原因。 */
        private final Reason failure;

        Stage(Reason failure) {
            this.failure = failure;
        }

        /**
         * 本阶段不通过时返回的原因。
         *
         * @return 拒绝原因
         */
        public Reason failure() {
            return failure;
        }
    }

    /**
     * 拒绝原因：动作栏翻译键 + 开始搜索时回给客户端的结果状态码。
     *
     * <p>翻译键写完整字面量（不靠前缀拼接），这样 {@code check_docs} 能逐个校验键是否存在；
     * 状态码直接引用 {@link AstrolabeSearchResultMessage} 的常量，消息与结果包不会各说各话。</p>
     */
    public enum Reason {

        /** 设为引路星总开关已关闭。 */
        GUIDING_DISABLED("message.starwardhearth.astrolabe.guiding_disabled", NO_STATUS),

        /** 占星仪总开关已关闭。 */
        DISABLED("message.starwardhearth.astrolabe.disabled",
                AstrolabeSearchResultMessage.STATUS_DISABLED),

        /** 离占星仪太远。 */
        TOO_FAR("message.starwardhearth.astrolabe.too_far",
                AstrolabeSearchResultMessage.STATUS_TOO_FAR),

        /** 目标坐标不是占星仪（已被拆掉 / 被替换）。 */
        UNAVAILABLE("message.starwardhearth.astrolabe.unavailable",
                AstrolabeSearchResultMessage.STATUS_UNAVAILABLE),

        /** 附近没有对玩家可见的已激活星引。 */
        NO_STAR("message.starwardhearth.astrolabe.no_star",
                AstrolabeSearchResultMessage.STATUS_NO_STAR),

        /** 星图还在冷却（消息需要剩余秒数参数）。 */
        COOLDOWN("message.starwardhearth.astrolabe.cooldown",
                AstrolabeSearchResultMessage.STATUS_COOLDOWN),

        /** 目标群系不在当前维度的可搜索目录里。 */
        INVALID_TARGET("message.starwardhearth.astrolabe.invalid_target",
                AstrolabeSearchResultMessage.STATUS_INVALID_SET),

        /** 目标结构不在当前维度的可搜索目录里（不属于任何可搜索的结构集合）。 */
        INVALID_SET("message.starwardhearth.astrolabe.invalid_set",
                AstrolabeSearchResultMessage.STATUS_INVALID_SET),

        /** 经验等级不够支付搜索收费（消息需要所需等级参数）。 */
        NO_EXPERIENCE("message.starwardhearth.astrolabe.no_experience",
                AstrolabeSearchResultMessage.STATUS_NO_EXPERIENCE),

        /** 圆心数量超上限（半径过大 / 层数过多）。 */
        RADIUS_TOO_LARGE("message.starwardhearth.astrolabe.radius_too_large",
                AstrolabeSearchResultMessage.STATUS_RADIUS_TOO_LARGE),

        /** 算法无法开始这次搜索（没有可用算法 / create 返回 null 或抛异常）。 */
        ALGORITHM_UNAVAILABLE("message.starwardhearth.astrolabe.algorithm_unavailable",
                AstrolabeSearchResultMessage.STATUS_ERROR),

        /** 要设引路星的坐标不在自己的已发现列表里。 */
        NOT_RECORDED("message.starwardhearth.astrolabe.not_recorded", NO_STATUS);

        /** 动作栏完整翻译键。 */
        private final String messageKey;

        /** 开始搜索时回给客户端的结果状态码；不用于结果包时为 {@link #NO_STATUS}。 */
        private final byte status;

        Reason(String messageKey, byte status) {
            this.messageKey = messageKey;
            this.status = status;
        }

        /**
         * 动作栏完整翻译键。
         *
         * @return 翻译键
         */
        public String messageKey() {
            return this.messageKey;
        }

        /**
         * 开始搜索时回给客户端的结果状态码。
         *
         * @return 状态码；不用于结果包时为 {@link #NO_STATUS}
         */
        public byte status() {
            return this.status;
        }
    }

    /**
     * 阶段事实来源。
     *
     * <p>只有校验路径走到该阶段才会调用 {@link #fails}；实现可在方法内按需读取世界、配置与目录
     * 查询并自行缓存，保证校验与后续建任务用的仍是同一份结果。</p>
     */
    @FunctionalInterface
    public interface Probe {

        /**
         * 当前阶段是否不通过。
         *
         * @param stage 当前阶段
         * @return 不通过返回 {@code true}
         */
        boolean fails(Stage stage);
    }

    /** 打开界面：总开关 → 距离 → 占星仪仍在 → 附近有可见星引。 */
    public static final List<Stage> OPEN_PATH = List.of(
            Stage.SEARCH_ENABLED, Stage.RANGE, Stage.ASTROLABE, Stage.VISIBLE_STAR);

    /** 开始搜索（结构）：公共前置 → 冷却 → 结构目标 → 半径 → 收费。 */
    public static final List<Stage> SEARCH_STRUCTURE_PATH = List.of(
            Stage.SEARCH_ENABLED, Stage.RANGE, Stage.ASTROLABE, Stage.VISIBLE_STAR,
            Stage.COOLDOWN, Stage.STRUCTURE_TARGET, Stage.RADIUS, Stage.ALGORITHM, Stage.TOLL);

    /** 开始搜索（群系）：与结构共用骨架，目标阶段换成群系目标。 */
    public static final List<Stage> SEARCH_BIOME_PATH = List.of(
            Stage.SEARCH_ENABLED, Stage.RANGE, Stage.ASTROLABE, Stage.VISIBLE_STAR,
            Stage.COOLDOWN, Stage.BIOME_TARGET, Stage.RADIUS, Stage.ALGORITHM, Stage.TOLL);

    /** 设为引路星：引路星总开关 → 总开关 → 距离 → 占星仪 → 可见星引 → 记录校验。 */
    public static final List<Stage> GUIDING_PATH = List.of(
            Stage.GUIDING_ENABLED, Stage.SEARCH_ENABLED, Stage.RANGE, Stage.ASTROLABE,
            Stage.VISIBLE_STAR, Stage.RECORDED);

    /**
     * 按目标类型选开始搜索的校验路径（{@code null} 按结构处理，与 {@link SearchKind#orDefault} 一致）。
     *
     * @param kind 搜索目标类型
     * @return 校验阶段路径
     */
    public static List<Stage> searchPath(@Nullable SearchKind kind) {
        return SearchKind.orDefault(kind) == SearchKind.BIOME ? SEARCH_BIOME_PATH : SEARCH_STRUCTURE_PATH;
    }

    /**
     * 按阶段路径依次询问，返回第一个不通过的原因（短路：不通过的阶段之后不再询问）。
     *
     * @param path  入口的校验阶段顺序
     * @param probe 阶段事实来源
     * @return 第一个不通过的原因；全部通过返回 {@code null}
     */
    @Nullable
    public static Reason firstFailure(List<Stage> path, Probe probe) {
        for (Stage stage : path) {
            if (probe.fails(stage)) {
                return stage.failure();
            }
        }
        return null;
    }

    /**
     * 拒绝提示的翻译参数：冷却带剩余秒数、经验不足带所需等级，其余原因为空。
     *
     * <p>参数用 {@link IntSupplier} 传入而不是直接传整数：只有真正用到参数的两种原因才会去读
     * 对应事实，保持校验链的惰性——例如距离不通过时不该为了凑参数去查附近星引，否则短路白做。
     * 单独成函数也让「哪条原因带哪个参数」能被纯逻辑断言锁住。</p>
     *
     * @param reason          拒绝原因
     * @param cooldownSeconds 冷却剩余秒数
     * @param searchToll      搜索收费所需经验等级
     * @return 动作栏消息的翻译参数（没有参数时为空数组）
     */
    public static Object[] failureArgs(Reason reason, IntSupplier cooldownSeconds, IntSupplier searchToll) {
        // 用 switch 表达式：以后新增带参数的原因却没在这里处理时，默认分支会给出无参提示，
        // 由 SearchGateCheck 的「所有原因参数映射」断言兜住
        return switch (reason) {
            case COOLDOWN -> new Object[]{cooldownSeconds.getAsInt()};
            case NO_EXPERIENCE -> new Object[]{searchToll.getAsInt()};
            default -> new Object[0];
        };
    }
}
