package com.glasstarnight.starwardhearth.client.book;

/**
 * 手记正文各内容块的排版几何纯逻辑（从 {@link GuideBookRenderer} 拆出）。
 *
 * <p>只收「一格多宽、宽里能放几列、第 i 个物品落在哪、步骤缩进多少、参数表两列怎么分宽」
 * 这些不需要 Minecraft 字体 / 物品栈的算术；折行（依赖 {@code Font#split}）、物品图标渲染
 * 与配方解析仍在 {@link GuideBookRenderer}。这些算式写错不会编译报错，只会让物品叠成一列、
 * 名称压到图标上或参数表越出右边界，因此抽出来供纯逻辑断言锁定。</p>
 */
public final class GuideBookBlocks {

    /** 物品图标边长（像素）。 */
    public static final int ICON_SIZE = 18;

    /** 物品块单格宽度：只有图标。 */
    public static final int ICON_CELL_WIDTH = 22;

    /** 物品块单格宽度：图标 + 下方名称。 */
    public static final int LABEL_CELL_WIDTH = 36;

    /** 配方材料单格宽度：图标 + ×数量。 */
    public static final int INGREDIENT_CELL_WIDTH = 48;

    /** 物品格之间的间距（像素，参与列数换算）。 */
    public static final int ITEM_GAP = 4;

    /** 带名称物品格在图标下方多占的高度（像素）。 */
    public static final int LABEL_ROW_EXTRA = 10;

    /** 步骤文字的基础左缩进（像素）。 */
    public static final int STEP_INDENT = 12;

    /** 步骤之间的间隔（像素）。 */
    public static final int STEP_GAP = 4;

    /** 参数表（kv）每行高度（像素）。 */
    public static final int KV_ROW_HEIGHT = 11;

    /** 工具类，禁止实例化。 */
    private GuideBookBlocks() {
    }

    /**
     * 一个物品格在块内的相对位置（像素）。
     *
     * @param column 列号（0 起）
     * @param row    行号（0 起）
     * @param x      相对块左边界的 X
     * @param y      相对块上边界的 Y
     */
    public record Cell(int column, int row, int x, int y) {
    }

    /**
     * 给定宽度与单格宽度，一行能放几格（至少 1 格，宽度不够时不至于除零）。
     *
     * @param width 可用宽度
     * @param cell  单格宽度
     * @return 每行格数
     */
    public static int perRow(int width, int cell) {
        return Math.max(1, (width + ITEM_GAP) / cell);
    }

    /**
     * 计算总共需要几行（至少 1 行）。
     *
     * @param count 物品数
     * @param width 可用宽度
     * @param cell  单格宽度
     * @return 行数
     */
    public static int itemRows(int count, int width, int cell) {
        int perRow = perRow(width, cell);
        return Math.max(1, (count + perRow - 1) / perRow);
    }

    /**
     * 计算第 {@code index} 个物品格的相对位置。
     *
     * @param index     物品下标（0 起）
     * @param width     可用宽度
     * @param cell      单格宽度
     * @param rowHeight 单行高度
     * @return 格位置
     */
    public static Cell cellAt(int index, int width, int cell, int rowHeight) {
        int perRow = perRow(width, cell);
        int column = index % perRow;
        int row = index / perRow;
        return new Cell(column, row, column * cell, row * rowHeight);
    }

    /**
     * 物品块单格宽度：带名称时更宽，给下方缩小文字留位置。
     *
     * @param labels 是否写物品名
     * @return 单格宽度
     */
    public static int itemCellWidth(boolean labels) {
        return labels ? LABEL_CELL_WIDTH : ICON_CELL_WIDTH;
    }

    /**
     * 计算物品块总高（图标行 + 带名称时的名称行）。
     *
     * <p>调用方在物品列表为空时自行返回 0；这里按非空列表计算。</p>
     *
     * @param count  物品数
     * @param labels 是否写物品名
     * @param width  可用宽度
     * @return 高度（像素）
     */
    public static int itemsHeight(int count, boolean labels, int width) {
        int rows = itemRows(count, width, itemCellWidth(labels));
        return rows * ICON_SIZE + (labels ? rows * LABEL_ROW_EXTRA : 0);
    }

    /**
     * 计算配方材料块总高（每行图标高，数量文字不另占行）。
     *
     * @param count 材料数
     * @param width 可用宽度
     * @return 高度（像素）
     */
    public static int recipeHeight(int count, int width) {
        return itemRows(count, width, INGREDIENT_CELL_WIDTH) * ICON_SIZE;
    }

    /**
     * 步骤文字左缩进：带图标时在基础缩进上再让出图标宽度。
     *
     * @param hasIcon 该步是否有图标
     * @return 缩进（像素）
     */
    public static int stepIndent(boolean hasIcon) {
        return hasIcon ? STEP_INDENT + ICON_SIZE : STEP_INDENT;
    }

    /**
     * 一步（可能折成多行）占用的高度：文字行数 × 行高 + 步间距，行数至少按 1 行算。
     *
     * @param lines      折行后的行数
     * @param lineHeight 字体行高（{@link GuideBookRenderer#LINE_HEIGHT}）
     * @return 高度（像素）
     */
    public static int stepAdvance(int lines, int lineHeight) {
        return Math.max(1, lines) * lineHeight + STEP_GAP;
    }

    /**
     * 参数表左列标签的最大可用宽度（至少 40 像素）。
     *
     * @param width 可用宽度
     * @return 左列宽度上限
     */
    public static int kvLabelWidth(int width) {
        return Math.max(40, width / 2 - 4);
    }

    /**
     * 参数表右列数值的最大可用宽度（至少 40 像素）。
     *
     * @param width      可用宽度
     * @param labelWidth 左列标签实际宽度
     * @return 右列宽度上限
     */
    public static int kvValueWidth(int width, int labelWidth) {
        return Math.max(40, width - labelWidth - 6);
    }

    /**
     * 参数表右列数值的左边界：优先贴右边界，宽度不够时贴着标签右侧。
     *
     * @param x          块左边界
     * @param width      可用宽度
     * @param labelWidth 左列标签实际宽度
     * @param valueWidth 右列数值实际宽度
     * @return 数值绘制左边界
     */
    public static int kvValueX(int x, int width, int labelWidth, int valueWidth) {
        return Math.max(x + labelWidth + 4, x + width - valueWidth);
    }
}
