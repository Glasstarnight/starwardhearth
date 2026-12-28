package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.item.ModItems;
import com.glasstarnight.starwardhearth.network.FlavorDefinitionsMessage;
import com.glasstarnight.starwardhearth.network.NetFlavorSummary;
import com.glasstarnight.starwardhearth.star.StabilityMath;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 星核悬停框的内容构建（逻辑行）。
 *
 * <p>从 {@link StarCoreHoverHud} 拆出：这里只把方块实体 / 净结果翻成 {@link Row} 列表，
 * 不负责每帧缓存、宽度换行、限高与绘制——那些仍在 HUD 里。净结果的字段表与各行构建
 * 再拆到 {@link StarCoreHoverNet}；这里保留逐条明细、标题行与行类型。拆开后“显示什么”与
 * “怎么画”可以分别审查和修改，行为与原实现逐行一致。</p>
 */
public final class StarCoreHoverContent {
    /** 名字：原版 tooltip 的白色。 */
    private static final int TITLE_COLOR = 0xFFFFFFFF;

    /** 风味名：金色（与物品 tooltip 里的 {@code ChatFormatting.GOLD} 视觉一致）。 */
    private static final int GOLD_COLOR = 0xFFFFAA00;

    /** 状态行 / 列表标题：原版 tooltip 的灰色。 */
    static final int MUTED_COLOR = 0xFFAAAAAA;

    /** 正面效果：原版绿。 */
    static final int POSITIVE_COLOR = 0xFF55FF55;

    /** 负面效果：原版红。 */
    static final int NEGATIVE_COLOR = 0xFFFF5555;

    /** 工具类，禁止实例化。 */
    private StarCoreHoverContent() {
    }

    /**
     * 组装要显示的行。
     *
     * <p>第一行是图标 + 名字（用 {@link Row#icon()} 标记），第二行（有稳定度时）是稳定值行
     * （关闭时行尾右侧追加「领域已坍塌」）；不再单独显示激活状态行。有风味时再加一段——
     * **站立时是净结果，蹲下时是逐条明细**。净结果拿不到
     * （方块实体还没算 / 一条可说的都没有）时回退逐条，不让框空着。</p>
     *
     * @param core      星核方块实体（客户端侧，数据来自原版方块实体同步包）
     * @param activated 星核此刻是否在工作（方块状态兜底）
     * @param language  当前语言
     * @param sneaking  玩家是否蹲下（蹲下 = 看逐条明细）
     * @param disabled  风味玩法是否已停用（决定标题行右侧的红字）
     * @return 行列表；没有可显示内容时为空
     */
    static List<Row> buildRows(StarCoreBlockEntity core, boolean activated,
                                       String language, boolean sneaking, boolean disabled) {
        Component name = core.displayName();
        boolean working = activated;

        List<Row> rows = new ArrayList<>();
        rows.add(Row.ofIcon(new ItemStack(ModItems.STAR_CORE_ITEM.get()), name, TITLE_COLOR));
        // 稳定度占据原来的激活状态行：「稳定值：当前/上限」（≥0 绿）或「当前/下限」（<0 红）。
        // 领域因稳定度关闭时在行尾右侧追加「领域已坍塌」。显示与否 / 分母由服务端随方块实体同步，
        // 联机服上客户端不拿本地配置当服务端规则。
        if (core.showsStability()) {
            double value = core.shownStabilityValue();
            double bound = core.shownStabilityBound();
            Component stability = Component.translatable("hud.starwardhearth.core.stability",
                    StabilityMath.formatValue(value), StabilityMath.formatValue(bound));
            Component closedTail = core.shownStabilityClosed()
                    ? Component.translatable("hud.starwardhearth.core.stability_closed") : null;
            rows.add(Row.ofText(stability, value >= 0.0D ? POSITIVE_COLOR : NEGATIVE_COLOR,
                    closedTail, NEGATIVE_COLOR));
        }

        Map<ResourceLocation, Integer> flavors = core.getFlavors().levels();
        if (flavors.isEmpty()) {
            return rows;
        }
        // 净结果可能来自 /reload 之前的旧快照：版本对不上时只提示刷新，不按旧规则标删除线
        NetFlavorSummary summary = core.displaySummary();
        boolean stale = isStale(summary);
        // 站立时给净结果；拿不到净结果就退回逐条（这时“蹲下看明细”的提示也没意义）
        List<Row> net = !sneaking ? StarCoreHoverNet.netRows(summary) : List.of();
        // 总开关关闭时风味仍挂在星核上、但效果一律不算数：标题行右侧补一句红字，
        // 免得玩家盯着「领域内生命恢复」以为它还在生效。
        Component tail = null;
        int tailColor = MUTED_COLOR;
        if (disabled) {
            tail = Component.translatable("hud.starwardhearth.core.flavors.disabled");
            tailColor = NEGATIVE_COLOR;
        } else if (stale && !net.isEmpty()) {
            // 规则重载后旧净结果不可信，优先提示刷新（比“蹲下查看”重要）
            tail = Component.translatable("hud.starwardhearth.core.net.stale");
            tailColor = NEGATIVE_COLOR;
        } else if (!net.isEmpty()) {
            tail = Component.translatable("hud.starwardhearth.core.detail.hint");
        }
        if (!net.isEmpty()) {
            rows.add(Row.ofText(Component.translatable("hud.starwardhearth.core.net"), MUTED_COLOR,
                    tail, tailColor));
            rows.addAll(net);
            return rows;
        }
        rows.add(Row.ofText(Component.translatable("hud.starwardhearth.core.flavors"), MUTED_COLOR,
                tail, tailColor));
        // 明细里标着「领域内……」的效果，只有在星核真的处在有领域的状态时才执行；没有的时候
        // 净结果的领域段会被整段过滤，于是回退到这里——不说明就会让人以为贴上就生效了。
        // 两种原因必须分开说：等级没到只能去升级；领域被主动关闭，去改名界面重新打开就行。
        // 混成一句话等于没说。（`hasDomain` 已经包含“领域开关被关掉”这一态，
        // 见 StarCoreBlockEntity#computeSummary —— 所以这里不能用等级去判断）
        // 星引未激活时领域必然不生效；激活状态行已移除，这里再补领域提示只会变相把它加回来。
        if (working && !summary.hasDomain() && !core.shownStabilityClosed()) {
            int minLevel = ClientGuideRules.domainMinLevel();
            Component domainHint = core.getStarLevel() < minLevel
                    ? Component.translatable("hud.starwardhearth.core.no_domain", minLevel)
                    : Component.translatable("hud.starwardhearth.core.domain_off");
            rows.add(Row.ofText(domainHint, MUTED_COLOR));
        }
        rows.addAll(detailRows(language, flavors, summary, stale));
        return rows;
    }

    /**
     * 判断净结果是否已经过期（`/reload` 后方块实体还没重新同步）。
     *
     * <p>两边版本号都是**服务端**维护的：下发定义包时带一个，方块实体净结果里带一个。
     * 任一侧为 {@code -1}（还没收到 / 旧存档没有该字段）都不判过期——登录瞬间误报
     * “规则已重载”比不提示更糟。</p>
     *
     * @param summary 星核当前净结果
     * @return 过期返回 {@code true}
     */
    private static boolean isStale(NetFlavorSummary summary) {
        int summaryRevision = summary.definitionRevision();
        int definitionRevision = ClientFlavorDefinitions.serverRevision();
        return summaryRevision >= 0 && definitionRevision >= 0
                && summaryRevision != definitionRevision;
    }

    /**
     * 逐条明细：每种风味先一行金色名字 + 等级，下面跟它的效果行（正面在前、负面在后）。
     *
     * <p>同一风味内按文本去重；不同风味给出同一条效果时各显示一次（归属不同）。
     * 等级用 {@code Lv.N}，不再用 {@code +}——{@code +}/{@code -} 在物品 tooltip 里表示
     * 正负面，同一个符号背两个意思会让人把“两级”读成“正面”。</p>
     *
     * <p><b>被覆盖的行加删除线</b>：同一台星核上两条相反的领域规则按“先到先得”只认第一条，
     * 但逐条列表会把两条都列出来。判定交给 {@link #isSuperseded}——拿这一行自己声明的值与
     * 服务端算好的净结果比，不相等就是被覆盖。</p>
     *
     * @param language 当前语言
     * @param flavors  风味 ID → 等级（顺序由上游保持：附加顺序）
     * @param summary  服务端算好的净结果（判断覆盖关系用）
     * @param stale    净结果是否是 `/reload` 之前的旧快照（是则完全不标删除线）
     * @return 明细行
     */
    private static List<Row> detailRows(String language, Map<ResourceLocation, Integer> flavors,
                                        NetFlavorSummary summary, boolean stale) {
        List<Row> detailRows = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Integer> entry : flavors.entrySet()) {
            FlavorDefinitionsMessage.Display display = ClientFlavorDefinitions.byId(entry.getKey());
            if (display == null) {
                // 服务端还没下发（登录瞬间）或这种风味已被数据包删除：退化成显示 ID，不让框空着
                detailRows.add(Row.ofText(Component.literal(entry.getKey().getPath() + " ")
                        .append(levelLabel(entry.getValue())), MUTED_COLOR));
                continue;
            }
            String flavorName = display.name().resolve(language);
            if (flavorName.isEmpty()) {
                flavorName = entry.getKey().getPath();
            }
            detailRows.add(Row.ofText(Component.literal(flavorName + " ")
                    .append(levelLabel(entry.getValue())), GOLD_COLOR));
            List<Row> positive = new ArrayList<>();
            List<Row> negative = new ArrayList<>();
            // 同一风味内按文本去重（不同风味给出同一条效果时各显示一次，归属不同）
            Set<String> seen = new HashSet<>();
            for (FlavorDefinitionsMessage.Line line : display.lines()) {
                String text = line.text().resolve(language);
                if (text.isEmpty() || !seen.add(text)) {
                    continue;
                }
                // 被先附加的风味覆盖的那一条：加删除线，让“谁赢了”在框里看得见。
                // 颜色仍由 Row 的颜色参数决定，删除线只是组件样式，两者不冲突。
                // withStyle 在 MutableComponent 上（Component 接口没有这个方法），所以必须
                // 在 literal(...) 的返回值上直接链式调用，不能先赋给 Component 再调。
                Component component = isSuperseded(line, summary, stale)
                        ? Component.literal(text).withStyle(ChatFormatting.STRIKETHROUGH)
                        : Component.literal(text);
                Row row = Row.ofText(component,
                        line.positive() ? POSITIVE_COLOR : NEGATIVE_COLOR);
                (line.positive() ? positive : negative).add(row);
            }
            detailRows.addAll(positive);
            detailRows.addAll(negative);
        }
        return detailRows;
    }

    /**
     * 判断一条效果行是否已经被先附加的风味覆盖。
     *
     * <p><b>为什么客户端能自己判</b>：服务端的合并是「先到先得」，同一台星核上第一条给出
     * 该规则的风味说了算；而 {@code NetFlavorSummary} 里带的是合并后的**最终值**。
     * 因此只要这一行声明的值与最终值相反，它就一定是被覆盖的那一条——不需要在客户端
     * 复现顺序逻辑，也就不会与执行链路算出两个结果。</p>
     *
     * <p>净结果里对应字段为 {@code null}（风味总开关关闭 / 星核没有该规则）时一律不标：
     * 那时不是“被覆盖”，而是“压根没生效”，由标题行的红字停用提示负责说明。</p>
     *
     * <p>其它原语（几何 / 玩家状态 / 搜索 / 传送 / 破坏）没有覆盖语义，{@code rule} 为
     * {@code null}，直接返回 {@code false}。</p>
     *
     * @param line    效果行
     * @param summary 服务端算好的净结果
     * @param stale   净结果是否已过期（过期时一律不标，宁可少标不可标错）
     * @return 被覆盖返回 {@code true}
     */
    private static boolean isSuperseded(FlavorDefinitionsMessage.Line line, NetFlavorSummary summary,
                                        boolean stale) {
        if (stale || line.rule() == null || line.value() == null) {
            return false;
        }
        Boolean effective = switch (line.rule()) {
            case "domain_fall_damage" -> summary.fallDamage();
            case "domain_spawn" -> summary.spawn();
            case "domain_explosion" -> summary.explosion();
            case "domain_sleep" -> summary.sleep();
            default -> null;
        };
        return effective != null && !effective.equals(line.value());
    }

    /**
     * 风味名的等级标签（如 {@code Lv.2}）。
     *
     * <p>旧版用 {@code +}/{@code ++}/{@code +5} 表示等级，但物品 tooltip 里同一个 {@code +}
     * 表示“正面效果”；换成一个不会被误读的写法。</p>
     *
     * @param level 等级（至少 1）
     * @return 等级标签组件
     */
    private static Component levelLabel(int level) {
        return Component.translatable("hud.starwardhearth.core.level", Math.max(1, level));
    }

    /**
     * 框内的一行（逻辑行，尚未按宽度拆分）。
     *
     * @param icon      行首图标；{@code null} 表示纯文本行
     * @param text      文本
     * @param color     文本颜色（ARGB）
     * @param tail      行尾提示（靠右对齐到框内右边界）；{@code null} 表示没有
     * @param tailColor 行尾提示颜色（ARGB）
     */
    public record Row(@Nullable ItemStack icon, Component text, int color,
                       @Nullable Component tail, int tailColor) {

        /**
         * 构造一条纯文本行。
         *
         * @param text  文本
         * @param color 颜色
         * @return 行
         */
        public static Row ofText(Component text, int color) {
            return new Row(null, text, color, null, 0);
        }

        /**
         * 构造一条带行尾提示的纯文本行。
         *
         * @param text      文本
         * @param color     文本颜色
         * @param tail      行尾提示；{@code null} 表示没有
         * @param tailColor 行尾提示颜色
         * @return 行
         */
        public static Row ofText(Component text, int color, @Nullable Component tail, int tailColor) {
            return new Row(null, text, color, tail, tailColor);
        }

        /**
         * 构造一条带图标的行。
         *
         * @param icon  图标
         * @param text  文本
         * @param color 颜色
         * @return 行
         */
        public static Row ofIcon(ItemStack icon, Component text, int color) {
            return new Row(icon, text, color, null, 0);
        }
    }
}
