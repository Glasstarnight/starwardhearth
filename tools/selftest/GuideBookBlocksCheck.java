import com.glasstarnight.starwardhearth.client.book.GuideBookBlocks;
import com.glasstarnight.starwardhearth.client.book.GuideBookBlocks.Cell;

/**
 * 手记正文块排版几何纯逻辑（{@link GuideBookBlocks}）的断言。
 *
 * <p>这些算式原先内联在 {@code GuideBookRenderer} 的物品格 / 配方材料 / 步骤 / 参数表绘制里：
 * 列数换算漏掉间距、格位行列写反、缩进或右对齐公式写错，都不会编译报错，只会在书上把物品
 * 叠成一列、名称压到图标上或数值越出书页，因此抽出来在裸 JVM 里锁定。</p>
 */
final class GuideBookBlocksCheck {

    private GuideBookBlocksCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        perRow();
        itemRows();
        cellAt();
        widthsAndHeights();
        steps();
        kv();
    }

    private static void perRow() {
        Check.eq("列数：宽 100 / 格 22 = 4 列", GuideBookBlocks.perRow(100, 22), 4);
        Check.eq("列数：宽 100 / 格 48 = 2 列", GuideBookBlocks.perRow(100, 48), 2);
        Check.eq("列数：宽 100 / 格 36 = 2 列", GuideBookBlocks.perRow(100, 36), 2);
        Check.eq("列数：宽 40 / 格 22 刚好 2 列（含间距）", GuideBookBlocks.perRow(40, 22), 2);
        Check.eq("列数：宽 18 / 格 22 = 1 列", GuideBookBlocks.perRow(18, 22), 1);
        Check.eq("列数：宽 0 也至少 1 列（不除零）", GuideBookBlocks.perRow(0, 22), 1);
        Check.eq("列数：宽 62 / 格 22 = 3 列（含间距）", GuideBookBlocks.perRow(62, 22), 3);
    }

    private static void itemRows() {
        Check.eq("行数：0 个也至少 1 行", GuideBookBlocks.itemRows(0, 100, 22), 1);
        Check.eq("行数：1 个 = 1 行", GuideBookBlocks.itemRows(1, 100, 22), 1);
        Check.eq("行数：恰好 4 个 = 1 行", GuideBookBlocks.itemRows(4, 100, 22), 1);
        Check.eq("行数：5 个 = 2 行", GuideBookBlocks.itemRows(5, 100, 22), 2);
        Check.eq("行数：8 个 = 2 行", GuideBookBlocks.itemRows(8, 100, 22), 2);
        Check.eq("行数：9 个 = 3 行", GuideBookBlocks.itemRows(9, 100, 22), 3);
        Check.eq("行数：格 48 / 5 个 = 3 行（每行 2 列）", GuideBookBlocks.itemRows(5, 100, 48), 3);
    }

    private static void cellAt() {
        Check.eq("格位：第 0 个 = 第 0 行第 0 列", GuideBookBlocks.cellAt(0, 100, 22, 18),
                new Cell(0, 0, 0, 0));
        Check.eq("格位：第 3 个 = 第 0 行第 3 列", GuideBookBlocks.cellAt(3, 100, 22, 18),
                new Cell(3, 0, 66, 0));
        Check.eq("格位：第 4 个换到第 1 行第 0 列", GuideBookBlocks.cellAt(4, 100, 22, 18),
                new Cell(0, 1, 0, 18));
        Check.eq("格位：第 5 个 = 第 1 行第 1 列", GuideBookBlocks.cellAt(5, 100, 22, 18),
                new Cell(1, 1, 22, 18));
        Check.eq("格位：第 8 个 = 第 2 行第 0 列", GuideBookBlocks.cellAt(8, 100, 22, 18),
                new Cell(0, 2, 0, 36));
        Check.eq("格位：带名称行高 28 时第 2 个在 y=28", GuideBookBlocks.cellAt(2, 100, 36, 28),
                new Cell(0, 1, 0, 28));
        Check.eq("格位：带名称每行 2 列，第 3 个 = 第 1 行第 1 列", GuideBookBlocks.cellAt(3, 100, 36, 28),
                new Cell(1, 1, 36, 28));
    }

    private static void widthsAndHeights() {
        Check.eq("单格宽度：不带名称 = 22", GuideBookBlocks.itemCellWidth(false), 22);
        Check.eq("单格宽度：带名称 = 36", GuideBookBlocks.itemCellWidth(true), 36);
        Check.eq("物品块高：1 个不带名称 = 18", GuideBookBlocks.itemsHeight(1, false, 100), 18);
        Check.eq("物品块高：4 个不带名称 = 1 行 18", GuideBookBlocks.itemsHeight(4, false, 100), 18);
        Check.eq("物品块高：5 个不带名称 = 2 行 36", GuideBookBlocks.itemsHeight(5, false, 100), 36);
        Check.eq("物品块高：2 个带名称 = 18 + 10", GuideBookBlocks.itemsHeight(2, true, 100), 28);
        Check.eq("物品块高：3 个带名称 = 2 行（36 + 20）", GuideBookBlocks.itemsHeight(3, true, 100), 56);
        Check.eq("物品块高：5 个带名称 = 3 行（54 + 30）", GuideBookBlocks.itemsHeight(5, true, 100), 84);
        Check.eq("配方材料高：2 个 = 1 行 18", GuideBookBlocks.recipeHeight(2, 100), 18);
        Check.eq("配方材料高：3 个 = 2 行 36", GuideBookBlocks.recipeHeight(3, 100), 36);
        Check.eq("配方材料高：窄宽 40 时仍按 1 列算（3 个 = 54）", GuideBookBlocks.recipeHeight(3, 40), 54);
    }

    private static void steps() {
        Check.eq("步骤缩进：无图标 = 12", GuideBookBlocks.stepIndent(false), 12);
        Check.eq("步骤缩进：有图标 = 12 + 18", GuideBookBlocks.stepIndent(true), 30);
        Check.eq("步骤高度：0 行按 1 行算 = 9 + 4", GuideBookBlocks.stepAdvance(0, 9), 13);
        Check.eq("步骤高度：1 行 = 9 + 4", GuideBookBlocks.stepAdvance(1, 9), 13);
        Check.eq("步骤高度：3 行 = 27 + 4", GuideBookBlocks.stepAdvance(3, 9), 31);
    }

    private static void kv() {
        Check.eq("参数表左列宽：宽 200 = 96", GuideBookBlocks.kvLabelWidth(200), 96);
        Check.eq("参数表左列宽：宽 100 = 46", GuideBookBlocks.kvLabelWidth(100), 46);
        Check.eq("参数表左列宽：宽 80 夹到 40", GuideBookBlocks.kvLabelWidth(80), 40);
        Check.eq("参数表左列宽：宽 0 夹到 40", GuideBookBlocks.kvLabelWidth(0), 40);
        Check.eq("参数表右列宽：宽 200 标签 90 = 104", GuideBookBlocks.kvValueWidth(200, 90), 104);
        Check.eq("参数表右列宽：宽 100 标签 70 夹到 40", GuideBookBlocks.kvValueWidth(100, 70), 40);
        Check.eq("参数表右列宽：宽 300 标签 100 = 194", GuideBookBlocks.kvValueWidth(300, 100), 194);
        Check.eq("参数表数值 X：贴右边界（170）", GuideBookBlocks.kvValueX(10, 200, 90, 40), 170);
        Check.eq("参数表数值 X：宽度不够贴标签右侧（104）", GuideBookBlocks.kvValueX(10, 200, 90, 150), 104);
        Check.eq("参数表数值 X：两种算法相等取 54", GuideBookBlocks.kvValueX(0, 100, 50, 46), 54);
    }
}
