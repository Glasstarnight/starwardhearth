package com.glasstarnight.starwardhearth.client;

/**
 * 按住鼠标拖动列表滚动的纯状态机（占星仪两栏列表与配置界面共用）。
 *
 * <p>为什么单独一个类：两处界面的滚动单位不同（占星仪按行、配置界面按像素），但
 * 「按下 → 移动过阈值才算拖动 → 松开时区分点击与拖动」这条判定不能各写一套。
 * 按住后没怎么动就松开仍然是一次点击；超过 {@link #THRESHOLD} 像素才进入拖动，
 * 免得手抖把点击变成一次微小滚动。</p>
 *
 * <p>滚动量始终从「按下时的滚动量 + 整段总位移」计算，不逐帧累加：拖到两端再拖回来
 * 不会积累多余位移，夹到两端也不会把越过的部分记下来。</p>
 */
public final class DragScroll {

    /** 按下到拖动的最小垂直位移（像素）：小于它的抖动仍按点击处理。 */
    public static final double THRESHOLD = 4.0D;

    /** 本次按下是否还在进行（按下 → 松开 / 取消之间）。 */
    private boolean pressed;

    /** 鼠标是否已经移过阈值、进入拖动态。 */
    private boolean dragging;

    /** 按下时的鼠标 Y（屏幕坐标）。 */
    private double startY;

    /** 按下时的滚动量（单位由调用方决定：行或像素）。 */
    private int startScroll;

    /**
     * 记录一次按下。
     *
     * @param mouseY 按下时的鼠标 Y
     * @param scroll 按下时的滚动量
     */
    public void begin(double mouseY, int scroll) {
        this.pressed = true;
        this.dragging = false;
        this.startY = mouseY;
        this.startScroll = scroll;
    }

    /**
     * 本次按下是否还在进行（还没松开 / 取消）。
     *
     * @return 按下进行中返回 {@code true}
     */
    public boolean pressed() {
        return this.pressed;
    }

    /**
     * 本次按下是否已经进入拖动（正在滚动列表）。
     *
     * @return 已进入拖动返回 {@code true}
     */
    public boolean dragging() {
        return this.dragging;
    }

    /**
     * 按当前鼠标 Y 刷新拖动判定：位移第一次达到阈值时进入拖动态。
     *
     * @param mouseY 当前鼠标 Y
     * @return 已进入拖动返回 {@code true}
     */
    public boolean moved(double mouseY) {
        if (!this.pressed) {
            return false;
        }
        if (!this.dragging && Math.abs(mouseY - this.startY) >= THRESHOLD) {
            this.dragging = true;
        }
        return this.dragging;
    }

    /**
     * 按像素算拖动后的滚动量。
     *
     * <p>方向按「抓住内容拖」来定：鼠标往下拖（Y 变大）时内容跟着下移、看到更上面的部分，
     * 所以滚动量减小；往上拖则滚动量增大。</p>
     *
     * @param mouseY    当前鼠标 Y
     * @param maxScroll 最大滚动量（小于 0 时按 0 处理）
     * @return 夹在 {@code [0, maxScroll]} 内的新滚动量
     */
    public int pixelScroll(double mouseY, int maxScroll) {
        long delta = roundedDelta(this.startY - mouseY);
        long value = (long) this.startScroll + delta;
        return (int) Math.max(0L, Math.min(value, Math.max(0, maxScroll)));
    }

    /**
     * 按行算拖动后的滚动量：每移动一个行高滚一行。
     *
     * @param mouseY    当前鼠标 Y
     * @param total     条目总数
     * @param rows      一屏可见行数
     * @param rowHeight 行高（像素，小于 1 时按 1 处理）
     * @return 夹到合法范围的新行偏移
     */
    public int rowScroll(double mouseY, int total, int rows, int rowHeight) {
        long delta = roundedDelta((this.startY - mouseY) / Math.max(1, rowHeight));
        long value = (long) this.startScroll + delta;
        long clamped = Math.max(Integer.MIN_VALUE, Math.min(value, Integer.MAX_VALUE));
        return AstrolabeLayout.clampScroll((int) clamped, total, rows);
    }

    /**
     * 松开鼠标，结束本次手势。
     *
     * @return 本次是否真的拖动过（{@code true} 表示已滚动，调用方不要把它当点击）
     */
    public boolean release() {
        boolean wasDragging = this.dragging;
        this.pressed = false;
        this.dragging = false;
        return wasDragging;
    }

    /**
     * 取消本次按下（重建布局 / 切换页签时用），之后松开不会当点击处理。
     */
    public void cancel() {
        this.pressed = false;
        this.dragging = false;
    }

    /**
     * 四舍五入到整数并夹在 int 范围内：极端位移下不让溢出把拖动方向反过来。
     *
     * @param value 待取整的位移（像素，或已经除过行高的行数）
     * @return 夹在 int 范围内的整数位移
     */
    private static long roundedDelta(double value) {
        long rounded = Math.round(value);
        return Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, rounded));
    }
}
