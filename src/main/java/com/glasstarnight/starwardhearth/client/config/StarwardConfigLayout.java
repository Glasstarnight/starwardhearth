package com.glasstarnight.starwardhearth.client.config;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * 配置界面的行布局计算（纯逻辑，从 {@link StarwardConfigScreen} 拆出）。
 *
 * <p>只算「每个栏目 / 配置项摆在哪一行、缩进多少、占多高、内容总高多少」，不创建原版控件——
 * 控件实例仍由界面按 {@link Placement} 逐项 {@code createWidget}。行高、间距、缩进这些常量
 * 写错不会编译报错，只会让内容叠在一起或滚动长度不对，因此集中在这里便于纯逻辑断言。</p>
 *
 * <p>栏目是否展开由调用方通过 {@link Predicate} 传入（界面用本局记忆 + 栏目默认值），
 * 收起的栏目在内容里只留一行标题，与界面「不需要裁剪，滚动长度自然正确」的设计一致。</p>
 */
public final class StarwardConfigLayout {

    /** 每行控件高度（与底部按钮、原版滑条一致）。 */
    public static final int ROW_HEIGHT = 20;

    /** 行与行之间的间距。 */
    public static final int ROW_GAP = 4;

    /** 栏目标题行高度。 */
    public static final int GROUP_HEIGHT = 20;

    /** 栏目与栏目之间的留白。 */
    public static final int GROUP_GAP = 6;

    /** 性能警告行高度。 */
    public static final int WARNING_HEIGHT = 14;

    /** 每一层嵌套的缩进（像素）。 */
    public static final int INDENT = 8;

    /** 右侧控件（滑条 / 开关）宽度。 */
    public static final int CONTROL_WIDTH = 130;

    /** 工具类，禁止实例化。 */
    private StarwardConfigLayout() {
    }

    /**
     * 一行内容：栏目标题（{@code group} 非空）、配置项（{@code option} 非空）或
     * 界面内部的小标题 / 警告行（{@code group} 与 {@code option} 二选一）。
     *
     * @param option 配置项（栏目标题行与纯文字行时为 {@code null} —— 小标题 / 警告行仍用假的 option 表示）
     * @param group  栏目（栏目标题行才有）
     * @param indent 缩进（像素，按嵌套层级累加）
     * @param y      内容坐标中的上边界
     * @param height 行高
     */
    public record Row(@Nullable ConfigOption option, @Nullable ConfigGroup group, int indent, int y, int height) {
    }

    /**
     * 组内小标题：只画一行缩进的灰字，没有控件、不参与悬停说明。
     *
     * <p>维度配色展开后是一串维度名，单独插一行“按维度配色”能立刻说明这串行的含义。
     * 用 {@link ConfigOption} 的最小实现来复用 {@link Row} 的结构，避免再引入一种行类型。</p>
     *
     * @param key 小标题的翻译键
     */
    public record GroupHeader(String key) implements ConfigOption {

        @Override
        public String labelKey() {
            return this.key;
        }

        @Override
        public String descriptionKey() {
            return this.key;
        }

        @Override
        public Component label() {
            // 小标题直接用翻译键，不经过行模型的 labelKey() → 默认实现已经是 translatable，
            // 这里显式写出来是为了让渲染端的 instanceof 分支与语义对得上
            return Component.translatable(this.key);
        }

        @Override
        public AbstractWidget createWidget(int x, int y, int width, int height) {
            // 小标题下不摆控件；界面只渲染 label()，这个控件永远不会被加进去
            return Button.builder(Component.empty(), button -> { })
                    .bounds(x, y, width, height).build();
        }
    }

    /**
     * 性能警告行：带警告的栏目展开时，在内容最上方画一行红字。
     *
     * <p>为什么不做成悬停说明：这类参数（每刻预算、慢调用阈值……）改错的后果是服务器卡顿，
     * 必须**一眼看见**，而不是“玩家碰巧把鼠标停在标题上才读到”。红字占 14 像素，值得。</p>
     *
     * @param key 警告文案的翻译键
     */
    public record WarningHint(String key) implements ConfigOption {

        @Override
        public String labelKey() {
            return this.key;
        }

        @Override
        public String descriptionKey() {
            return this.key;
        }

        @Override
        public Component label() {
            return Component.translatable(this.key);
        }

        @Override
        public AbstractWidget createWidget(int x, int y, int width, int height) {
            // 警告行不摆控件，界面只渲染它的文字
            return Button.builder(Component.empty(), button -> { })
                    .bounds(x, y, width, height).build();
        }
    }

    /**
     * 一条展开后的、需要创建控件的配置行（控件放在右侧固定列，只有 Y 随行变化）。
     *
     * @param option 配置项
     * @param y      内容坐标中的上边界
     */
    public record Placement(ConfigOption option, int y) {
    }

    /**
     * 一次布局计算的完整结果。
     *
     * @param rows          全部行（栏目标题、配置项、小标题、警告行按显示顺序混排）
     * @param placements    需要创建控件的配置项及其 Y
     * @param contentHeight 内容总高度（最后一个栏目后的留白也计入）
     */
    public record Layout(List<Row> rows, List<Placement> placements, int contentHeight) {
    }

    /**
     * 按己方栏目清单与展开状态算出整份内容布局。
     *
     * @param groups   当前标签页的顶层栏目（顺序即显示顺序）
     * @param expanded 栏目是否展开（界面传入本局记忆 + 默认值的结果）
     * @return 行、控件位置与内容总高
     */
    public static Layout build(List<ConfigGroup> groups, Predicate<ConfigGroup> expanded) {
        List<Row> rows = new ArrayList<>();
        List<Placement> placements = new ArrayList<>();
        int cursorY = 0;
        for (ConfigGroup group : groups) {
            cursorY = layoutGroup(group, 0, cursorY, expanded, rows, placements);
        }
        return new Layout(List.copyOf(rows), List.copyOf(placements), cursorY);
    }

    /**
     * 摆一个栏目（递归处理子栏目）。
     *
     * @param group      栏目
     * @param indent     缩进（顶层为 0，子栏目 +{@link #INDENT}）
     * @param y          内容坐标中的上边界
     * @param expanded   展开判定
     * @param rows       行输出
     * @param placements 控件位置输出
     * @return 本栏目占据到的下一个 Y
     */
    private static int layoutGroup(ConfigGroup group, int indent, int y, Predicate<ConfigGroup> expanded,
                                   List<Row> rows, List<Placement> placements) {
        rows.add(new Row(null, group, indent, y, GROUP_HEIGHT));
        int cursorY = y + GROUP_HEIGHT;

        if (expanded.test(group)) {
            // 带警告的栏目（搜索性能参数）先在顶部占一行红字
            String warningKey = group.warningKey();
            if (warningKey != null) {
                rows.add(new Row(new WarningHint(warningKey), null, indent + INDENT, cursorY, WARNING_HEIGHT));
                cursorY += WARNING_HEIGHT;
            }
            for (ConfigNode child : group.children()) {
                if (child instanceof ConfigGroup childGroup) {
                    cursorY = layoutGroup(childGroup, indent + INDENT, cursorY, expanded, rows, placements);
                } else if (child instanceof ConfigOption option) {
                    cursorY = layoutOption(option, indent + INDENT, cursorY, rows, placements);
                }
            }
        }
        return cursorY + GROUP_GAP;
    }

    /**
     * 摆一条配置项（含它的“展开成多行”与可选小标题）。
     *
     * @param option     配置项
     * @param indent     缩进（像素）
     * @param y          内容坐标中的上边界
     * @param rows       行输出
     * @param placements 控件位置输出
     * @return 本项占据到的下一个 Y
     */
    private static int layoutOption(ConfigOption option, int indent, int y,
                                    List<Row> rows, List<Placement> placements) {
        int cursorY = y;
        // 需要小标题的组（维度配色）先插一行缩进灰字，免得一串维度名看起来像零散选项
        if (option.hasGroupHeader()) {
            rows.add(new Row(new GroupHeader(option.labelKey() + ".group"), null, indent, cursorY, ROW_HEIGHT));
            cursorY += ROW_HEIGHT;
        }
        // 每一项先展开：普通配置项就是它自己，维度配色会按当前已知维度长出 N 行
        for (ConfigOption rowOption : option.expand()) {
            rows.add(new Row(rowOption, null, indent, cursorY, ROW_HEIGHT));
            placements.add(new Placement(rowOption, cursorY));
            cursorY += ROW_HEIGHT + ROW_GAP;
        }
        return cursorY;
    }
}
