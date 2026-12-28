import com.glasstarnight.starwardhearth.client.config.ConfigGroup;
import com.glasstarnight.starwardhearth.client.config.ConfigOption;
import com.glasstarnight.starwardhearth.client.config.StarwardConfigLayout;
import net.minecraft.client.gui.components.AbstractWidget;

import java.util.ArrayList;
import java.util.List;

/**
 * 配置界面行布局（{@link StarwardConfigLayout}）的纯逻辑断言：行高 / 间距 / 缩进常量、
 * 展开与收起、警告行、嵌套子栏目、分组小标题、动态展开项、控件位置与内容总高。
 *
 * <p>这些判定原先内联在 {@code StarwardConfigScreen#rebuildLayout} 里，与控件创建混在一起，
 * 写错不会编译报错、只会让内容叠在一起或滚动长度不对。测试用只带翻译键的桩配置项，
 * 不构造原版控件，也不启动 Minecraft。</p>
 */
final class ConfigLayoutCheck {

    private ConfigLayoutCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        constants();
        expandedAndCollapsed();
        warningGroup();
        nestedGroups();
        groupHeader();
        dynamicRows();
        emptyGroups();
    }

    private static void constants() {
        Check.eq("行高", StarwardConfigLayout.ROW_HEIGHT, 20);
        Check.eq("行距", StarwardConfigLayout.ROW_GAP, 4);
        Check.eq("栏目标题行高", StarwardConfigLayout.GROUP_HEIGHT, 20);
        Check.eq("栏目间距", StarwardConfigLayout.GROUP_GAP, 6);
        Check.eq("警告行高", StarwardConfigLayout.WARNING_HEIGHT, 14);
        Check.eq("每层缩进", StarwardConfigLayout.INDENT, 8);
        Check.eq("控件宽度", StarwardConfigLayout.CONTROL_WIDTH, 130);
    }

    private static void expandedAndCollapsed() {
        ConfigOption option = new Stub("config.starwardhearth.a", false, null);
        ConfigGroup group = ConfigGroup.group("g", option);

        StarwardConfigLayout.Layout open = StarwardConfigLayout.build(List.of(group), g -> true);
        Check.eq("展开：两行（标题 + 配置项）", open.rows().size(), 2);
        Check.eq("展开：标题在 y=0", open.rows().get(0).y(), 0);
        Check.isTrue("展开：第一行是栏目标题", open.rows().get(0).group() == group && open.rows().get(0).option() == null);
        Check.eq("展开：配置项缩进 8", open.rows().get(1).indent(), 8);
        Check.eq("展开：配置项在 y=20", open.rows().get(1).y(), 20);
        Check.eq("展开：配置项行高 20", open.rows().get(1).height(), 20);
        Check.isTrue("展开：第二行是配置项", open.rows().get(1).option() == option);
        Check.eq("展开：一个控件位置", open.placements().size(), 1);
        Check.eq("展开：控件在 y=20", open.placements().get(0).y(), 20);
        Check.eq("展开：内容总高 = 20 + (20 + 4) + 6", open.contentHeight(), 50);

        List<ConfigGroup> asked = new ArrayList<>();
        StarwardConfigLayout.Layout closed = StarwardConfigLayout.build(List.of(group), g -> {
            asked.add(g);
            return false;
        });
        Check.eq("收起：只剩标题一行", closed.rows().size(), 1);
        Check.eq("收起：没有控件位置", closed.placements().size(), 0);
        Check.eq("收起：内容总高 = 20 + 6", closed.contentHeight(), 26);
        Check.isTrue("展开判定只收到栏目本身", asked.size() == 1 && asked.get(0) == group);
    }

    private static void warningGroup() {
        ConfigOption option = new Stub("config.starwardhearth.b", false, null);
        ConfigGroup group = ConfigGroup.warningGroup("w", option);

        StarwardConfigLayout.Layout closed = StarwardConfigLayout.build(List.of(group), ConfigGroup::defaultExpanded);
        Check.eq("警告栏目默认收起：一行", closed.rows().size(), 1);
        Check.eq("警告栏目默认收起：总高 26", closed.contentHeight(), 26);

        StarwardConfigLayout.Layout open = StarwardConfigLayout.build(List.of(group), g -> true);
        Check.eq("警告栏目展开：标题 + 警告 + 配置项", open.rows().size(), 3);
        Check.isTrue("第二行是警告行",
                open.rows().get(1).option() instanceof StarwardConfigLayout.WarningHint);
        Check.eq("警告行翻译键", ((StarwardConfigLayout.WarningHint) open.rows().get(1).option()).key(),
                "screen.starwardhearth.config.group.w.warning");
        Check.eq("警告行缩进 8", open.rows().get(1).indent(), 8);
        Check.eq("警告行在 y=20", open.rows().get(1).y(), 20);
        Check.eq("警告行高 14", open.rows().get(1).height(), 14);
        Check.eq("警告行后的配置项在 y=34", open.rows().get(2).y(), 34);
        Check.eq("警告栏目展开：控件在 y=34", open.placements().get(0).y(), 34);
        Check.eq("警告栏目展开：总高 34 + 24 + 6", open.contentHeight(), 64);
    }

    private static void nestedGroups() {
        ConfigOption innerOption = new Stub("config.starwardhearth.inner", false, null);
        ConfigOption outerOption = new Stub("config.starwardhearth.outer", false, null);
        ConfigGroup inner = ConfigGroup.group("inner", innerOption);
        ConfigGroup outer = ConfigGroup.group("outer", inner, outerOption);

        List<String> asked = new ArrayList<>();
        StarwardConfigLayout.Layout layout = StarwardConfigLayout.build(List.of(outer), g -> {
            asked.add(g.path());
            return true;
        });
        Check.eq("嵌套：四行", layout.rows().size(), 4);
        Check.eq("子栏目命令：外层在内层前", asked, List.of("outer", "inner"));
        Check.eq("子栏目标题缩进 8", layout.rows().get(1).indent(), 8);
        Check.eq("子栏目标题在 y=20", layout.rows().get(1).y(), 20);
        Check.eq("内层配置项缩进 16", layout.rows().get(2).indent(), 16);
        Check.eq("内层配置项在 y=40", layout.rows().get(2).y(), 40);
        Check.eq("外层配置项缩进 8", layout.rows().get(3).indent(), 8);
        Check.eq("外层配置项在子栏目留白后（y=70）", layout.rows().get(3).y(), 70);
        Check.eq("嵌套：两个控件位置", layout.placements().size(), 2);
        Check.eq("第一个控件在 y=40", layout.placements().get(0).y(), 40);
        Check.eq("第二个控件在 y=70", layout.placements().get(1).y(), 70);
        Check.eq("嵌套总高 = 94 + 6", layout.contentHeight(), 100);
    }

    private static void groupHeader() {
        ConfigOption option = new Stub("config.starwardhearth.dim", true, null);
        ConfigGroup group = ConfigGroup.group("g", option);

        StarwardConfigLayout.Layout layout = StarwardConfigLayout.build(List.of(group), g -> true);
        Check.eq("分组小标题：三行", layout.rows().size(), 3);
        Check.isTrue("第二行是分组小标题",
                layout.rows().get(1).option() instanceof StarwardConfigLayout.GroupHeader);
        Check.eq("分组小标题翻译键 = labelKey + .group",
                ((StarwardConfigLayout.GroupHeader) layout.rows().get(1).option()).key(),
                "config.starwardhearth.dim.group");
        Check.eq("分组小标题在 y=20", layout.rows().get(1).y(), 20);
        Check.eq("分组小标题行高 20", layout.rows().get(1).height(), 20);
        Check.eq("小标题后的配置项在 y=40", layout.rows().get(2).y(), 40);
        Check.eq("小标题本身不占控件位置", layout.placements().size(), 1);
        Check.eq("控件在 y=40", layout.placements().get(0).y(), 40);
        Check.eq("分组小标题：总高 64 + 6", layout.contentHeight(), 70);
    }

    private static void dynamicRows() {
        Stub first = new Stub("config.starwardhearth.dim.overworld", false, null);
        Stub second = new Stub("config.starwardhearth.dim.nether", false, null);
        It it = new It(first, second);
        ConfigGroup group = ConfigGroup.group("g", it);

        StarwardConfigLayout.Layout layout = StarwardConfigLayout.build(List.of(group), g -> true);
        Check.eq("动态展开：标题 + 两行", layout.rows().size(), 3);
        Check.eq("动态展开：第一行 y=20", layout.rows().get(1).y(), 20);
        Check.eq("动态展开：第二行 y=44（含行距 4）", layout.rows().get(2).y(), 44);
        Check.eq("动态展开：两个控件位置", layout.placements().size(), 2);
        Check.eq("第一个控件 y=20", layout.placements().get(0).y(), 20);
        Check.eq("第二个控件 y=44", layout.placements().get(1).y(), 44);
        Check.eq("动态展开总高 68 + 6", layout.contentHeight(), 74);
    }

    private static void emptyGroups() {
        StarwardConfigLayout.Layout layout = StarwardConfigLayout.build(List.of(), g -> true);
        Check.eq("无栏目：没有行", layout.rows().size(), 0);
        Check.eq("无栏目：没有控件位置", layout.placements().size(), 0);
        Check.eq("无栏目：总高 0", layout.contentHeight(), 0);
    }

    /** 只提供翻译键的最小配置项桩；{@code expanded} 为 null 时按默认的“就自己一行”。 */
    private record Stub(String key, boolean header, List<ConfigOption> expanded) implements ConfigOption {

        @Override
        public String labelKey() {
            return this.key;
        }

        @Override
        public String descriptionKey() {
            return this.key + ".tooltip";
        }

        @Override
        public List<ConfigOption> expand() {
            return this.expanded == null ? List.of(this) : this.expanded;
        }

        @Override
        public boolean hasGroupHeader() {
            return this.header;
        }

        @Override
        public AbstractWidget createWidget(int x, int y, int width, int height) {
            // 布局纯逻辑测试不需要创建原版控件；界面才会调用它
            return null;
        }
    }

    /** 会被展开成多行的配置项桩（模拟维度配色那种生成器）。 */
    private record It(List<ConfigOption> rows) implements ConfigOption {

        It(ConfigOption... rows) {
            this(List.of(rows));
        }

        @Override
        public String labelKey() {
            return "config.starwardhearth.generator";
        }

        @Override
        public String descriptionKey() {
            return this.labelKey() + ".tooltip";
        }

        @Override
        public List<ConfigOption> expand() {
            return this.rows;
        }

        @Override
        public AbstractWidget createWidget(int x, int y, int width, int height) {
            return null;
        }
    }
}
