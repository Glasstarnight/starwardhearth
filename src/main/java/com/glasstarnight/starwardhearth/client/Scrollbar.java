package com.glasstarnight.starwardhearth.client;

import javax.annotation.Nullable;

/**
 * 可拖动滚动条的纯几何与换算（占星仪两栏列表与配置界面共用）。
 *
 * <p>为什么单独一个类：滚动条画在哪里、滑块多高、鼠标点击哪里算命中、拖动滑块后滚到哪，
 * 必须由同一份公式算出来——各写一套的话，画出来的滑块和能点的位置会对不上。这里只做
 * 纯计算（不碰绘制与界面状态），绘制与输入分别调用它。</p>
 *
 * <p>滚动单位由调用方决定：占星仪按行、配置界面按像素；几何只做线性映射，不关心单位。</p>
 */
public final class Scrollbar {

    /** 滚动条水平热区向两侧扩展的像素：视觉上只有 2~3 像素宽，不扩宽几乎抓不住。 */
    public static final int HIT_PADDING = 4;

    /** 工具类，禁止实例化。 */
    private Scrollbar() {
    }

    /**
     * 一条滚动条的几何：轨道矩形、滑块位置与可滚动范围。
     *
     * @param x           轨道左边界
     * @param width       轨道宽度
     * @param top         轨道上边界
     * @param height      轨道高度
     * @param thumbY      滑块上边界
     * @param thumbHeight 滑块高度
     * @param maxScroll   最大滚动量（与调用方的滚动单位一致）
     */
    public record Track(int x, int width, int top, int height,
                        int thumbY, int thumbHeight, int maxScroll) {

        /**
         * 鼠标是否落在可抓取的滚动条热区上（水平加宽 {@link #HIT_PADDING}，垂直含两端）。
         *
         * @param mouseX 鼠标 X
         * @param mouseY 鼠标 Y
         * @return 命中返回 {@code true}
         */
        public boolean hits(double mouseX, double mouseY) {
            return mouseX >= this.x - HIT_PADDING
                    && mouseX <= this.x + this.width + HIT_PADDING
                    && mouseY >= this.top
                    && mouseY <= this.top + this.height;
        }
    }

    /**
     * 计算滚动条几何；内容放得下（不需要滚动）或几何非法时返回 {@code null}。
     *
     * <p>滑块高度 = 轨道高度 × 可视区 / 内容总量，至少 {@code minThumb} 像素，也不超过轨道本身。</p>
     *
     * @param x        轨道左边界
     * @param width    轨道宽度
     * @param top      轨道上边界
     * @param height   轨道高度
     * @param viewport 可视区大小（行数或像素）
     * @param content  内容总量（行数或像素）
     * @param scroll   当前滚动量
     * @param minThumb 滑块最小高度（像素）
     * @return 几何；不需要滚动时返回 {@code null}
     */
    @Nullable
    public static Track track(int x, int width, int top, int height, int viewport, int content,
                              int scroll, int minThumb) {
        if (viewport <= 0 || content <= viewport || height <= 0) {
            return null;
        }
        int maxScroll = content - viewport;
        int thumbHeight = Math.min(height, Math.max(minThumb, height * viewport / content));
        int clampedScroll = Math.max(0, Math.min(scroll, maxScroll));
        int thumbY = top + (height - thumbHeight) * clampedScroll / maxScroll;
        return new Track(x, width, top, height, thumbY, thumbHeight, maxScroll);
    }

    /**
     * 按鼠标按下位置算「鼠标到滑块顶部的偏移」。
     *
     * <p>按在滑块上保留原有抓取点；按在轨道空白处则让滑块中心对齐指针，
     * 等于点击定位并可以直接继续拖。</p>
     *
     * @param track  滚动条几何
     * @param mouseY 按下时的鼠标 Y
     * @return 抓取偏移（像素）
     */
    public static double grabOffset(Track track, double mouseY) {
        if (mouseY >= track.thumbY() && mouseY < track.thumbY() + track.thumbHeight()) {
            return mouseY - track.thumbY();
        }
        return track.thumbHeight() / 2.0D;
    }

    /**
     * 滑块顶部移到指定 Y 时对应的滚动量（夹在合法范围）。
     *
     * @param track    滚动条几何
     * @param thumbTop 期望的滑块顶部 Y
     * @return 新滚动量
     */
    public static int scrollForThumbTop(Track track, double thumbTop) {
        int range = track.height() - track.thumbHeight();
        if (range <= 0 || track.maxScroll() <= 0) {
            return 0;
        }
        double ratio = (thumbTop - track.top()) / range;
        ratio = Math.max(0.0D, Math.min(1.0D, ratio));
        return (int) Math.round(ratio * track.maxScroll());
    }
}
