package com.glasstarnight.starwardhearth.client.config;

import com.glasstarnight.starwardhearth.client.config.StarwardConfigLayout.Row;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 配置界面的鼠标交互与滚动计算（纯逻辑，从 {@link StarwardConfigScreen} 拆出）。
 *
 * <p>只收「鼠标在不在内容区」「滚轮滚多少、夹到哪」「指针停在哪个行上」「点在哪个栏目标题上」
 * 「这次点击要不要先提交聚焦输入框 / 清焦点 / 折叠栏目 / 继续喂控件」这些不需要 Minecraft
 * 的判定；原版控件命中循环、绘制与落盘仍留在界面里。坐标换算（屏幕 Y → 内容 Y）、行命中与
 * 点击分发顺序写错不会编译报错，只会让悬停框跑到别的行、滚动越界或“输入到一半点栏目”丢值，
 * 因此抽出来供纯逻辑断言锁定。</p>
 */
public final class StarwardConfigInput {

    /** 滚轮每格的滚动像素。 */
    private static final double WHEEL_STEP = 20.0D;

    /** 工具类，禁止实例化。 */
    private StarwardConfigInput() {
    }

    /**
     * 鼠标是否落在内容区（含左右留白与右侧滚动条）。
     *
     * @param mouseX    鼠标 X
     * @param mouseY    鼠标 Y
     * @param listLeft  内容区左边界
     * @param listWidth 内容区宽度
     * @param listTop   内容区上边界
     * @param listBottom 内容区下边界
     * @return 在区域内返回 {@code true}
     */
    public static boolean insideList(int mouseX, int mouseY, int listLeft, int listWidth,
                                     int listTop, int listBottom) {
        return mouseX >= listLeft - 4 && mouseX <= listLeft + listWidth + 8
                && mouseY >= listTop && mouseY <= listBottom;
    }

    /**
     * 内容区可视高度。
     *
     * @param listTop    上边界
     * @param listBottom 下边界
     * @return 像素高度
     */
    public static int listHeight(int listTop, int listBottom) {
        return listBottom - listTop;
    }

    /**
     * 最大滚动量：内容比可视区多出来的部分。
     *
     * @param contentHeight 内容总高
     * @param listHeight    可视高度
     * @return 大于等于 0 的滚动上限
     */
    public static int maxScroll(int contentHeight, int listHeight) {
        return Math.max(0, contentHeight - listHeight);
    }

    /**
     * 把滚动量夹回合法范围（内容不够高或上限为负时恒为 0）。
     *
     * @param scroll    当前滚动量
     * @param maxScroll 最大滚动量
     * @return 合法滚动量
     */
    public static int clampScroll(int scroll, int maxScroll) {
        return Math.max(0, Math.min(scroll, Math.max(0, maxScroll)));
    }

    /**
     * 按滚轮增量算新的滚动量：每格 20 像素，向上滚看更上面（滚动量减小），结果夹到
     * {@code [0, maxScroll]}。
     *
     * @param scroll    当前滚动量
     * @param delta     滚轮增量（正值向上）
     * @param maxScroll 最大滚动量
     * @return 新滚动量
     */
    public static int scrollBy(int scroll, double delta, int maxScroll) {
        return clampScroll(scroll - (int) Math.round(delta * WHEEL_STEP), maxScroll);
    }

    /**
     * 一行 / 一个控件在当前滚动位置下是否与内容区相交（用于跳过屏外的绘制）。
     *
     * <p>上下边界都按闭区间处理：刚好贴着可视区边缘的仍画，避免滚动时边缘闪一下；
     * 与原界面「y + height &lt; scroll 或 y &gt; scroll + listHeight 跳过」逐项等价。</p>
     *
     * @param y          内容坐标中的上边界
     * @param height     高度
     * @param scroll     当前滚动量
     * @param listHeight 内容区可视高度
     * @return 与可视区相交返回 {@code true}
     */
    public static boolean visible(int y, int height, int scroll, int listHeight) {
        return y + height >= scroll && y <= scroll + listHeight;
    }

    /**
     * 屏幕 Y 换算到内容坐标（含小数，供控件命中判断用）。
     *
     * @param mouseY   鼠标屏幕 Y
     * @param scroll   当前滚动量
     * @param listTop  内容区上边界
     * @return 内容坐标 Y
     */
    public static double contentY(double mouseY, int scroll, int listTop) {
        return mouseY + scroll - listTop;
    }

    /**
     * 渲染时给行命中用的内容坐标 Y；指针在内容区外时给一个永远不会命中的值，
     * 避免悬停高亮“粘”在旧行上。
     *
     * @param mouseY   鼠标屏幕 Y
     * @param scroll   当前滚动量
     * @param listTop  内容区上边界
     * @param inside   鼠标是否在内容区内
     * @return 内容坐标 Y（截断为整数）或一个极小值
     */
    public static int contentMouseY(double mouseY, int scroll, int listTop, boolean inside) {
        return inside ? (int) contentY(mouseY, scroll, listTop) : Integer.MIN_VALUE / 4;
    }

    /**
     * 找出“指针正停在这一行上”的那一行（栏目标题整行都算，配置项只认左侧文字）。
     *
     * <p>只认左侧标题文字所在的区域：右侧滑条 / 开关一律不算，这样拖着滑条调数值时
     * 不会弹出浮层挡住数值本身；小标题与警告行也不弹说明。</p>
     *
     * @param rows          当前行列表
     * @param mouseX        鼠标 X（屏幕坐标）
     * @param contentMouseY 换算到内容坐标的鼠标 Y
     * @param inside        鼠标是否在内容区内
     * @param listLeft      内容区左边界
     * @param listWidth     内容区宽度
     * @return 命中的行；没有命中返回 {@code null}
     */
    @Nullable
    public static Row hoveredRow(List<Row> rows, int mouseX, int contentMouseY, boolean inside,
                                 int listLeft, int listWidth) {
        if (!inside || mouseX > listLeft + listWidth) {
            return null;
        }
        int controlLeft = listLeft + listWidth - StarwardConfigLayout.CONTROL_WIDTH;
        boolean onLabelArea = mouseX >= listLeft - 4 && mouseX < controlLeft - 4;
        for (Row row : rows) {
            if (contentMouseY < row.y() || contentMouseY >= row.y() + row.height()) {
                continue;
            }
            // 栏目标题行没有控件，整行都可以悬停
            if (row.group() != null) {
                return row;
            }
            if (!onLabelArea) {
                return null;
            }
            // 小标题与警告行不弹说明（前者只是一行提示文字，后者的文字本身就是警告）
            if (row.option() instanceof StarwardConfigLayout.GroupHeader
                    || row.option() instanceof StarwardConfigLayout.WarningHint) {
                return null;
            }
            return row.option() == null ? null : row;
        }
        return null;
    }

    /**
     * 找出指针所在的栏目标题行（点击折叠用）。
     *
     * @param rows      当前行列表
     * @param mouseX    鼠标 X（屏幕坐标）
     * @param contentY  换算到内容坐标的鼠标 Y
     * @param listLeft  内容区左边界
     * @param listWidth 内容区宽度
     * @return 命中的栏目标题行；没有命中返回 {@code null}
     */
    @Nullable
    public static Row groupRowAt(List<Row> rows, int mouseX, double contentY, int listLeft, int listWidth) {
        if (mouseX < listLeft - 4 || mouseX > listLeft + listWidth) {
            return null;
        }
        for (Row row : rows) {
            if (row.group() == null) {
                continue;
            }
            if (contentY >= row.y() && contentY < row.y() + row.height()) {
                return row;
            }
        }
        return null;
    }

    /**
     * 一次鼠标点击的分发方案（从 {@code StarwardConfigScreen#mouseClicked} 拆出）。
     *
     * <p>界面拿到方案后按固定顺序执行：{@code commitFocused}（提交聚焦输入框）→
     * {@code clearFocus}（清界面焦点）→ {@code toggleGroup}（折叠 / 展开栏目）→
     * {@code dispatchWidgets}（倒序把点击喂给原版控件）。字段之间的组合就是原来那些
     * `return` 分支，拆开写只是为了让每种点击的含义能被逐项断言。</p>
     *
     * @param commitFocused   是否先把当前聚焦输入框的值提交（夹取并回写）
     * @param clearFocus      是否清掉界面焦点
     * @param toggleGroup     是否折叠 / 展开栏目标题
     * @param dispatchWidgets 是否继续把点击按倒序交给内容控件
     */
    public record ClickPlan(boolean commitFocused, boolean clearFocus, boolean toggleGroup,
                            boolean dispatchWidgets) {
    }

    /**
     * 决定一次左键点击该走哪些分发步骤（与拆分前 {@code mouseClicked} 的分支顺序逐项一致）。
     *
     * <p>分支顺序是语义的一部分：内容区外 → 提交并清焦点，然后交回原版（标签页 / 底部按钮）；
     * 点在栏目标题上 → 先提交并清焦点，再折叠 / 展开，且不再喂控件；点在内容区 → 点在当前
     * 聚焦输入框内部时不提交、不清焦点（否则会打断光标定位），其余情况先提交并清焦点，
     * 再把点击交给控件链。控件命中循环本身仍留在界面里。</p>
     *
     * @param insideList     鼠标是否在内容区内
     * @param onGroupRow     是否点在某个栏目标题行上
     * @param onFocusedField 点是否落在当前聚焦的输入框内部
     * @return 分发方案
     */
    public static ClickPlan clickPlan(boolean insideList, boolean onGroupRow, boolean onFocusedField) {
        if (!insideList) {
            // 内容区外：提交正在编辑的数字并清焦点，再交回原版处理（标签页 / 底部按钮）
            return new ClickPlan(true, true, false, false);
        }
        if (onGroupRow) {
            // 栏目标题优先于控件：先提交输入框，避免“输入到一半点栏目”丢值
            return new ClickPlan(true, true, true, false);
        }
        if (onFocusedField) {
            // 点在正在编辑的输入框内部：不提交、不清焦点，让光标定位不被“夹取并回写文本”打断
            return new ClickPlan(false, false, false, true);
        }
        return new ClickPlan(true, true, false, true);
    }
}
