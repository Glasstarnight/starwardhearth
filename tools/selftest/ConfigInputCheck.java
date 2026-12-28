import com.glasstarnight.starwardhearth.client.config.ConfigGroup;
import com.glasstarnight.starwardhearth.client.config.ConfigOption;
import com.glasstarnight.starwardhearth.client.config.StarwardConfigInput;
import com.glasstarnight.starwardhearth.client.config.StarwardConfigLayout;
import com.glasstarnight.starwardhearth.client.config.StarwardConfigLayout.Row;
import net.minecraft.client.gui.components.AbstractWidget;

import java.util.List;

/**
 * 配置界面鼠标交互与滚动（{@link StarwardConfigInput}）的纯逻辑断言：内容区判定、可视高度、
 * 最大滚动、滚动夹取、滚轮增量、坐标换算、悬停行命中、栏目标题命中与点击分发方案。
 *
 * <p>这些判定原先内联在 {@code StarwardConfigScreen} 里，写错不会编译报错、只会让悬停框
 * 落在别的行或滚动越界。测试不启动 Minecraft，也不创建原版控件。</p>
 */
final class ConfigInputCheck {

    private static final int LEFT = 100;
    private static final int WIDTH = 400;
    private static final int TOP = 54;
    private static final int BOTTOM = 510;

    private static final ConfigGroup GROUP = ConfigGroup.group("g");
    private static final ConfigOption OPTION = new Stub("config.starwardhearth.a");
    private static final List<Row> ROWS = List.of(
            new Row(null, GROUP, 0, 0, 20),
            new Row(OPTION, null, 8, 20, 20),
            new Row(new StarwardConfigLayout.WarningHint("w.key"), null, 8, 40, 14),
            new Row(new StarwardConfigLayout.GroupHeader("g.group"), null, 8, 54, 20),
            new Row(OPTION, null, 8, 74, 20));

    private ConfigInputCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        insideList();
        scrollMath();
        visibility();
        coordinates();
        hoveredRow();
        groupRowAt();
        clickPlan();
    }

    private static void insideList() {
        Check.isTrue("左留白 4 像素仍算在内",
                StarwardConfigInput.insideList(LEFT - 4, 100, LEFT, WIDTH, TOP, BOTTOM));
        Check.isTrue("左留白 5 像素不算",
                !StarwardConfigInput.insideList(LEFT - 5, 100, LEFT, WIDTH, TOP, BOTTOM));
        Check.isTrue("右侧滚动条区包含（listLeft + listWidth + 8）",
                StarwardConfigInput.insideList(LEFT + WIDTH + 8, 100, LEFT, WIDTH, TOP, BOTTOM));
        Check.isTrue("滚动条区再过去一像素不算",
                !StarwardConfigInput.insideList(LEFT + WIDTH + 9, 100, LEFT, WIDTH, TOP, BOTTOM));
        Check.isTrue("上边界包含",
                StarwardConfigInput.insideList(200, TOP, LEFT, WIDTH, TOP, BOTTOM));
        Check.isTrue("上边界上一像素不算",
                !StarwardConfigInput.insideList(200, TOP - 1, LEFT, WIDTH, TOP, BOTTOM));
        Check.isTrue("下边界包含",
                StarwardConfigInput.insideList(200, BOTTOM, LEFT, WIDTH, TOP, BOTTOM));
        Check.isTrue("下边界下一像素不算",
                !StarwardConfigInput.insideList(200, BOTTOM + 1, LEFT, WIDTH, TOP, BOTTOM));
    }

    private static void scrollMath() {
        Check.eq("可视高度 = bottom - top", StarwardConfigInput.listHeight(TOP, BOTTOM), 456);
        Check.eq("内容比可视区高 44 → 上限 44", StarwardConfigInput.maxScroll(500, 456), 44);
        Check.eq("内容恰好一屏 → 上限 0", StarwardConfigInput.maxScroll(456, 456), 0);
        Check.eq("内容不足一屏 → 上限 0", StarwardConfigInput.maxScroll(300, 456), 0);
        Check.eq("滚动量夹到上限", StarwardConfigInput.clampScroll(100, 44), 44);
        Check.eq("负滚动量夹到 0", StarwardConfigInput.clampScroll(-5, 44), 0);
        Check.eq("合法滚动量保持不变", StarwardConfigInput.clampScroll(20, 44), 20);
        Check.eq("上限为负时夹到 0", StarwardConfigInput.clampScroll(20, -1), 0);
        Check.eq("向上滚一格减 20", StarwardConfigInput.scrollBy(100, 1, 200), 80);
        Check.eq("向下滚一格加 20", StarwardConfigInput.scrollBy(100, -1, 200), 120);
        Check.eq("滚过量夹到 0", StarwardConfigInput.scrollBy(10, 5, 200), 0);
        Check.eq("滚过量夹到上限", StarwardConfigInput.scrollBy(190, -5, 200), 200);
        Check.eq("半格按四舍五入 10 像素", StarwardConfigInput.scrollBy(100, -0.5, 200), 110);
        Check.eq("无滚动量不变", StarwardConfigInput.scrollBy(100, 0, 200), 100);
    }

    private static void visibility() {
        Check.isTrue("整行在可视区内 → 画",
                StarwardConfigInput.visible(10, 20, 0, 100));
        Check.isTrue("行底边刚好等于滚动量（闭区间）→ 仍画",
                StarwardConfigInput.visible(0, 20, 20, 100));
        Check.isTrue("行底边在滚动量上方 1 像素 → 不画",
                !StarwardConfigInput.visible(0, 19, 20, 100));
        Check.isTrue("行顶边刚好等于可视区底部（闭区间）→ 仍画",
                StarwardConfigInput.visible(100, 20, 0, 100));
        Check.isTrue("行顶边在可视区底部下方 1 像素 → 不画",
                !StarwardConfigInput.visible(101, 20, 0, 100));
    }

    private static void coordinates() {
        Check.eq("内容 Y = 鼠标 Y + 滚动量 - listTop",
                StarwardConfigInput.contentY(100, 40, TOP), 86.0D);
        Check.eq("滚动回顶时内容 Y = 鼠标 Y - listTop",
                StarwardConfigInput.contentY(100, 0, TOP), 46.0D);
        Check.eq("内容区外的渲染 Y 用极小值",
                StarwardConfigInput.contentMouseY(100, 40, TOP, false), Integer.MIN_VALUE / 4);
        Check.eq("内容区内渲染 Y 截断为整数",
                StarwardConfigInput.contentMouseY(100.9D, 40, TOP, true), 86);
    }

    private static void hoveredRow() {
        Check.isTrue("内容区外不悬停",
                StarwardConfigInput.hoveredRow(ROWS, 200, 10, false, LEFT, WIDTH) == null);
        Check.isTrue("内容区右边界外不悬停",
                StarwardConfigInput.hoveredRow(ROWS, LEFT + WIDTH + 1, 5, true, LEFT, WIDTH) == null);
        Check.isTrue("栏目标题整行可悬停（即使落在控件区）",
                StarwardConfigInput.hoveredRow(ROWS, LEFT + WIDTH - 10, 5, true, LEFT, WIDTH) == ROWS.get(0));
        Check.isTrue("配置项左侧文字区可悬停",
                StarwardConfigInput.hoveredRow(ROWS, LEFT + 20, 25, true, LEFT, WIDTH) == ROWS.get(1));
        Check.isTrue("配置项控件区不悬停",
                StarwardConfigInput.hoveredRow(ROWS, LEFT + WIDTH - StarwardConfigLayout.CONTROL_WIDTH, 25,
                        true, LEFT, WIDTH) == null);
        Check.isTrue("左侧文字区右边界前一像素可悬停",
                StarwardConfigInput.hoveredRow(ROWS,
                        LEFT + WIDTH - StarwardConfigLayout.CONTROL_WIDTH - 5, 25, true, LEFT, WIDTH) == ROWS.get(1));
        Check.isTrue("警告行不弹说明",
                StarwardConfigInput.hoveredRow(ROWS, LEFT + 20, 45, true, LEFT, WIDTH) == null);
        Check.isTrue("分组小标题不弹说明",
                StarwardConfigInput.hoveredRow(ROWS, LEFT + 20, 60, true, LEFT, WIDTH) == null);
        Check.isTrue("后面的配置项仍可悬停",
                StarwardConfigInput.hoveredRow(ROWS, LEFT + 20, 80, true, LEFT, WIDTH) == ROWS.get(4));
        Check.isTrue("行上边界包含（20 属于下一行）",
                StarwardConfigInput.hoveredRow(ROWS, LEFT + 20, 20, true, LEFT, WIDTH) == ROWS.get(1));
        Check.isTrue("空白无行 → null",
                StarwardConfigInput.hoveredRow(ROWS, LEFT + 20, 200, true, LEFT, WIDTH) == null);
    }

    private static void groupRowAt() {
        Check.isTrue("栏目标题命中（x 在左留白内）",
                StarwardConfigInput.groupRowAt(ROWS, LEFT - 4, 5.0D, LEFT, WIDTH) == ROWS.get(0));
        Check.isTrue("栏目标题命中（x 在右边界）",
                StarwardConfigInput.groupRowAt(ROWS, LEFT + WIDTH, 5.0D, LEFT, WIDTH) == ROWS.get(0));
        Check.isTrue("栏目标题左边界外不命中",
                StarwardConfigInput.groupRowAt(ROWS, LEFT - 5, 5.0D, LEFT, WIDTH) == null);
        Check.isTrue("栏目标题右边界外不命中",
                StarwardConfigInput.groupRowAt(ROWS, LEFT + WIDTH + 1, 5.0D, LEFT, WIDTH) == null);
        Check.isTrue("标题行下边界不包含（20 属于配置项）",
                StarwardConfigInput.groupRowAt(ROWS, LEFT + 20, 20.0D, LEFT, WIDTH) == null);
        Check.isTrue("标题行内小数 Y 命中",
                StarwardConfigInput.groupRowAt(ROWS, LEFT + 20, 19.999D, LEFT, WIDTH) == ROWS.get(0));
        Check.isTrue("只有组内行不含标题 → null",
                StarwardConfigInput.groupRowAt(ROWS.subList(1, 5), LEFT + 20, 5.0D, LEFT, WIDTH) == null);
    }

    private static void clickPlan() {
        StarwardConfigInput.ClickPlan outside = StarwardConfigInput.clickPlan(false, false, false);
        Check.eq("点击分发·内容区外 = 提交 + 清焦点（不折叠、不喂控件）", outside,
                new StarwardConfigInput.ClickPlan(true, true, false, false));
        Check.eq("点击分发·内容区外忽略标题 / 聚焦标志",
                StarwardConfigInput.clickPlan(false, true, true), outside);

        StarwardConfigInput.ClickPlan group = StarwardConfigInput.clickPlan(true, true, false);
        Check.eq("点击分发·栏目标题 = 提交 + 清焦点 + 折叠（不喂控件）", group,
                new StarwardConfigInput.ClickPlan(true, true, true, false));
        Check.eq("点击分发·栏目标题优先于聚焦框",
                StarwardConfigInput.clickPlan(true, true, true), group);

        Check.eq("点击分发·聚焦框内部 = 不提交不清焦点，继续喂控件",
                StarwardConfigInput.clickPlan(true, false, true),
                new StarwardConfigInput.ClickPlan(false, false, false, true));
        Check.eq("点击分发·内容区其它位置 = 提交 + 清焦点 + 喂控件",
                StarwardConfigInput.clickPlan(true, false, false),
                new StarwardConfigInput.ClickPlan(true, true, false, true));
    }

    /** 只提供翻译键的最小配置项桩，避免纯逻辑测试触发原版控件创建。 */
    private record Stub(String key) implements ConfigOption {

        @Override
        public String labelKey() {
            return this.key;
        }

        @Override
        public String descriptionKey() {
            return this.key + ".tooltip";
        }

        @Override
        public AbstractWidget createWidget(int x, int y, int width, int height) {
            return null;
        }
    }
}
