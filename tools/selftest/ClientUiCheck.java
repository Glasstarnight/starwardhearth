import com.glasstarnight.starwardhearth.client.AstrolabeCatalog;
import com.glasstarnight.starwardhearth.client.AstrolabeLayout;
import com.glasstarnight.starwardhearth.client.StarCoreHoverContent;
import com.glasstarnight.starwardhearth.client.StarCoreHoverLayout;
import com.glasstarnight.starwardhearth.network.OpenAstrolabeMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * 客户端界面纯逻辑断言：占星仪目录排序 / 过滤、列表命中与滚动、悬停框行布局。
 *
 * <p>这些类已与 {@code Screen} / {@code GuiGraphics} / {@code Font} 解耦：悬停框切行通过
 * 注入的 {@link StarCoreHoverLayout.TextWrapper} 模拟，字体度量不会影响断言结果。</p>
 */
final class ClientUiCheck {

    private ClientUiCheck() {
    }

    static void run() {
        catalogSortingAndFiltering();
        astrolabeHitAndScroll();
        hoverSplitRows();
        hoverFitAndPlace();
    }

    /** 用假字体切行：固定返回两段，用来验证首行 / 续行的图标、缩进与行尾提示归属。 */
    private static final StarCoreHoverLayout.TextWrapper WRAP_TWO =
            (text, maxWidth) -> List.of(
                    FormattedCharSequence.forward("a", Style.EMPTY),
                    FormattedCharSequence.forward("b", Style.EMPTY));

    private static void catalogSortingAndFiltering() {
        ResourceLocation mcA = new ResourceLocation("minecraft", "a");
        ResourceLocation mcB = new ResourceLocation("minecraft", "b");
        ResourceLocation modA = new ResourceLocation("moda", "a");
        ResourceLocation modB = new ResourceLocation("modb", "z");

        List<ResourceLocation> ids = List.of(modB, mcB, modA, mcA);
        List<ResourceLocation> sorted = AstrolabeCatalog.sortIdsBySource(ids);
        Check.eq("sortIdsBySource 原版在前并按命名空间 / 路径排",
                sorted, List.of(mcA, mcB, modA, modB));
        Check.eq("sortIdsBySource 不改输入", ids.get(0), modB);
        Check.isTrue("sortIdsBySource 返回新列表", sorted != ids);

        OpenAstrolabeMessage.CatalogEntry mcAEntry =
                new OpenAstrolabeMessage.CatalogEntry(mcA, List.of());
        OpenAstrolabeMessage.CatalogEntry mcBEntry =
                new OpenAstrolabeMessage.CatalogEntry(mcB, List.of());
        OpenAstrolabeMessage.CatalogEntry modAEntry =
                new OpenAstrolabeMessage.CatalogEntry(modA, List.of());
        OpenAstrolabeMessage.CatalogEntry modBEntry =
                new OpenAstrolabeMessage.CatalogEntry(modB, List.of());
        List<OpenAstrolabeMessage.CatalogEntry> entries = List.of(modBEntry, mcBEntry, modAEntry, mcAEntry);
        Check.eq("sortBySource 与 ID 版同一套规则",
                AstrolabeCatalog.sortBySource(entries),
                List.of(mcAEntry, mcBEntry, modAEntry, modBEntry));

        ResourceLocation modTarget = new ResourceLocation("modx", "target");
        ResourceLocation modOther = new ResourceLocation("modx", "other");
        List<ResourceLocation> catalog = List.of(mcA, modTarget, modOther);
        Check.eq("filter 空串全留", AstrolabeCatalog.filter(catalog, "", id -> "x"), catalog);
        Check.eq("filter null 按空串处理", AstrolabeCatalog.filter(catalog, null, id -> "x"), catalog);
        Check.eq("filter 只匹配当前列表", AstrolabeCatalog.filter(catalog, "alpha",
                id -> id.equals(mcA) ? "Alpha" : "Other"), List.of(mcA));
        Check.eq("filter 显示名大小写不敏感", AstrolabeCatalog.filter(catalog, "  TARG ",
                id -> id.equals(modTarget) ? "Target Name" : "Other"), List.of(modTarget));
        Check.eq("filter 命名空间兜底子串", AstrolabeCatalog.filter(catalog, "MODX",
                id -> "Alpha"), List.of(modTarget, modOther));
    }

    private static void astrolabeHitAndScroll() {
        Check.isTrue("inRect 左上边界包含", AstrolabeLayout.inRect(10, 20, 10, 20, 5, 6));
        Check.isTrue("inRect 右下边界不包含", !AstrolabeLayout.inRect(15, 20, 10, 20, 5, 6));
        Check.isTrue("inRect 下边界不包含", !AstrolabeLayout.inRect(10, 26, 10, 20, 5, 6));
        Check.isTrue("inRect 左侧外不包含", !AstrolabeLayout.inRect(9.9, 20, 10, 20, 5, 6));

        Check.eq("clickedRow 滚动偏移 + 行号", AstrolabeLayout.clickedRow(
                50, 20 + 22 * 2 + 5, 0, 20, 100, 22, 5, 3, 10), 5);
        Check.eq("clickedRow 行边界归下一行", AstrolabeLayout.clickedRow(
                50, 20 + 22, 0, 20, 100, 22, 5, 0, 10), 1);
        Check.eq("clickedRow 列表底部外", AstrolabeLayout.clickedRow(
                50, 20 + 22 * 5, 0, 20, 100, 22, 5, 0, 10), -1);
        Check.eq("clickedRow 列表右侧外", AstrolabeLayout.clickedRow(
                100, 25, 0, 20, 100, 22, 5, 0, 10), -1);
        Check.eq("clickedRow 下标超出总数", AstrolabeLayout.clickedRow(
                50, 20 + 22 * 4, 0, 20, 100, 22, 5, 0, 3), -1);
        Check.eq("clickedRow 负滚动导致下标为负", AstrolabeLayout.clickedRow(
                50, 25, 0, 20, 100, 22, 5, -2, 10), -1);
        Check.eq("clickedRow 空列表", AstrolabeLayout.clickedRow(
                50, 25, 0, 20, 100, 22, 5, 0, 0), -1);

        Check.eq("wheelDirection 向上", AstrolabeLayout.wheelDirection(1.5), -1);
        Check.eq("wheelDirection 向下", AstrolabeLayout.wheelDirection(-1.5), 1);
        Check.eq("wheelDirection 零", AstrolabeLayout.wheelDirection(0), 0);
        Check.eq("clampScroll 上夹 0", AstrolabeLayout.clampScroll(-2, 10, 5), 0);
        Check.eq("clampScroll 下夹 max", AstrolabeLayout.clampScroll(99, 10, 5), 5);
        Check.eq("clampScroll 不溢出", AstrolabeLayout.clampScroll(3, 10, 5), 3);
        Check.eq("clampScroll total 小于一屏", AstrolabeLayout.clampScroll(2, 3, 5), 0);
        Check.eq("clampScroll rows 非正按 1 行算", AstrolabeLayout.clampScroll(9, 5, 0), 4);
    }

    private static void hoverSplitRows() {
        Component text = Component.literal("hello");
        StarCoreHoverContent.Row plain = StarCoreHoverContent.Row.ofText(text, 0xFF112233);
        List<StarCoreHoverLayout.Line> split =
                StarCoreHoverLayout.splitRows(List.of(plain), 100, 20, WRAP_TWO);
        Check.eq("splitRows 无图标两段行数", split.size(), 2);
        Check.eq("splitRows 无图标首行缩进", split.get(0).indent(), 0);
        Check.eq("splitRows 无图标续行缩进", split.get(1).indent(), 0);
        Check.eq("splitRows 颜色透传", split.get(1).color(), 0xFF112233);
        Check.isTrue("splitRows 续行没有图标", split.get(1).icon() == null);

        int[] seenWidth = {-1};
        StarCoreHoverLayout.TextWrapper capture = (t, width) -> {
            seenWidth[0] = width;
            return List.of(FormattedCharSequence.forward("x", Style.EMPTY));
        };
        StarCoreHoverLayout.splitRows(List.of(plain), 100, 20, capture);
        Check.eq("splitRows 无图标行交给字体的宽度", seenWidth[0], 100);
        Check.eq("continuationIndent 图标行缩进",
                StarCoreHoverLayout.continuationIndent(true, 20), 20);
        Check.eq("continuationIndent 纯文本行不缩进",
                StarCoreHoverLayout.continuationIndent(false, 20), 0);

        StarCoreHoverContent.Row tailRow = StarCoreHoverContent.Row.ofText(
                text, 0xFF112233, Component.literal("tail"), 0xFF445566);
        StarCoreHoverLayout.TextWrapper mustNotWrap = (t, width) -> {
            throw new AssertionError("带行尾提示的行不应调用字体切行");
        };
        List<StarCoreHoverLayout.Line> tailLines =
                StarCoreHoverLayout.splitRows(List.of(tailRow), 100, 20, mustNotWrap);
        Check.eq("splitRows 带行尾提示不折行", tailLines.size(), 1);
        Check.isTrue("splitRows 行尾提示保留", tailLines.get(0).tail() != null);
        Check.eq("splitRows 行尾颜色透传", tailLines.get(0).tailColor(), 0xFF445566);

        List<StarCoreHoverLayout.Line> emptySegments = StarCoreHoverLayout.splitRows(
                List.of(plain), 100, 20, (t, width) -> List.of());
        Check.eq("splitRows 空切行仍补一行", emptySegments.size(), 1);
        Check.isTrue("splitRows 空切行不是 null", emptySegments.get(0).text() != null);
    }

    private static void hoverFitAndPlace() {
        Check.eq("fitHeights 空列表",
                StarCoreHoverLayout.fitHeights(new int[0], 1, 9, 100),
                new StarCoreHoverLayout.Fit(0, 0, 0));
        Check.eq("fitHeights 第一行必收",
                StarCoreHoverLayout.fitHeights(new int[]{10}, 1, 9, 5),
                new StarCoreHoverLayout.Fit(1, 0, 10));
        Check.eq("fitHeights 预留一行折叠提示",
                StarCoreHoverLayout.fitHeights(new int[]{10, 10, 10, 10, 10}, 1, 9, 35),
                new StarCoreHoverLayout.Fit(2, 3, 21));
        Check.eq("fitHeights 最后一行免预留",
                StarCoreHoverLayout.fitHeights(new int[]{10, 10, 10}, 1, 9, 32),
                new StarCoreHoverLayout.Fit(3, 0, 32));
        Check.eq("fitHeights 差一像素就截断",
                StarCoreHoverLayout.fitHeights(new int[]{10, 10, 10}, 1, 9, 31),
                new StarCoreHoverLayout.Fit(2, 1, 21));
        Check.eq("fitHeights 图标行更高被计入",
                StarCoreHoverLayout.fitHeights(new int[]{16, 10, 10}, 1, 9, 30),
                new StarCoreHoverLayout.Fit(1, 2, 16));

        Check.eq("innerWidth 夹上限",
                StarCoreHoverLayout.innerWidth(400, 12, 4, 80, 240), 240);
        Check.eq("innerWidth 中间值",
                StarCoreHoverLayout.innerWidth(150, 12, 4, 80, 240), 110);
        Check.eq("innerWidth 夹下限",
                StarCoreHoverLayout.innerWidth(50, 12, 4, 80, 240), 80);
        Check.eq("heightBudget 正常",
                StarCoreHoverLayout.heightBudget(300, 4, 9), 288);
        Check.eq("heightBudget 不小于一行字高",
                StarCoreHoverLayout.heightBudget(10, 4, 9), 9);

        Check.eq("placeBox 默认准星右侧居中",
                StarCoreHoverLayout.placeBox(400, 300, 100, 50, 12),
                new StarCoreHoverLayout.Placed(212, 125));
        Check.eq("placeBox 右侧放不下翻左并夹回屏幕",
                StarCoreHoverLayout.placeBox(300, 300, 200, 50, 12),
                new StarCoreHoverLayout.Placed(2, 125));
        Check.eq("placeBox 框比屏幕还大时夹到 2",
                StarCoreHoverLayout.placeBox(100, 40, 200, 100, 12),
                new StarCoreHoverLayout.Placed(2, 2));
        Check.eq("placeBox 垂直居中",
                StarCoreHoverLayout.placeBox(400, 100, 100, 80, 12),
                new StarCoreHoverLayout.Placed(212, 10));
        Check.eq("placeBox 垂直越界夹回顶部",
                StarCoreHoverLayout.placeBox(400, 100, 100, 200, 12),
                new StarCoreHoverLayout.Placed(212, 2));
    }
}
