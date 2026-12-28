import com.glasstarnight.starwardhearth.client.DragScroll;

/**
 * 按住列表拖动滚动（{@link DragScroll}）的纯逻辑断言：按下 / 阈值判定、像素与行滚动方向、
 * 两端夹取、松开与取消。
 *
 * <p>这些判定是占星仪两栏列表与配置界面共用的手势核心：写错不会编译报错，只会让
 * 点击变成微小滚动、拖动方向反过来、或拖到两端后吃进多余位移。界面接入
 * （mouseClicked / mouseDragged / mouseReleased）仍只能在 runClient 里手测。</p>
 */
final class DragScrollCheck {

    private DragScrollCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        thresholdAndClick();
        pixelScroll();
        rowScroll();
        cancel();
    }

    private static void thresholdAndClick() {
        DragScroll drag = new DragScroll();
        Check.isTrue("初始未按下", !drag.pressed());
        Check.isTrue("初始不在拖动中", !drag.dragging());
        Check.isTrue("未按下时 moved 为 false", !drag.moved(50.0D));

        drag.begin(100.0D, 5);
        Check.isTrue("按下后标记进行中", drag.pressed());
        Check.isTrue("位移 3.9 像素未达阈值，不算拖动", !drag.moved(103.9D) && !drag.dragging());
        Check.isTrue("位移 4.0 像素达到阈值，进入拖动", drag.moved(104.0D) && drag.dragging());
        Check.isTrue("进入拖动后移回原点仍算拖动", drag.moved(100.0D) && drag.dragging());
        Check.isTrue("松开报告本次拖动过", drag.release());
        Check.isTrue("松开后清掉按下 / 拖动状态", !drag.pressed() && !drag.dragging());

        drag.begin(100.0D, 5);
        Check.isTrue("小位移松开不算拖动（按点击处理）",
                !drag.moved(101.0D) && !drag.release());
        Check.isTrue("小位移松开后也不再处于按下", !drag.pressed());
    }

    private static void pixelScroll() {
        DragScroll drag = new DragScroll();
        drag.begin(100.0D, 50);
        Check.eq("向上拖 20 像素 → 滚动量 +20", drag.pixelScroll(80.0D, 200), 70);
        Check.eq("向下拖 20 像素 → 滚动量 -20", drag.pixelScroll(120.0D, 200), 30);
        Check.eq("滚到顶部夹到 0", drag.pixelScroll(300.0D, 200), 0);
        Check.eq("滚到底部夹到上限", drag.pixelScroll(-300.0D, 200), 200);
        Check.eq("上限为负按 0 处理", drag.pixelScroll(100.0D, -10), 0);
        Check.eq("位移四舍五入（0.6 像素 → 1）", drag.pixelScroll(99.4D, 200), 51);
    }

    private static void rowScroll() {
        DragScroll drag = new DragScroll();
        drag.begin(100.0D, 2);
        Check.eq("向上拖一个行高 → 滚动 1 行", drag.rowScroll(78.0D, 30, 10, 22), 3);
        Check.eq("向上拖不足半行 → 仍是原偏移", drag.rowScroll(90.0D, 30, 10, 22), 2);
        Check.eq("向下拖两个行高 → 滚动 -2 行", drag.rowScroll(144.0D, 30, 10, 22), 0);
        Check.eq("向下拖过顶部夹到 0", drag.rowScroll(400.0D, 30, 10, 22), 0);
        Check.eq("向上拖过底部夹到最大行偏移", drag.rowScroll(-1000.0D, 30, 10, 22), 20);
        Check.eq("行高为 0 时按 1 像素处理（不除零）", drag.rowScroll(98.0D, 30, 10, 0), 4);
    }

    private static void cancel() {
        DragScroll drag = new DragScroll();
        drag.begin(100.0D, 5);
        drag.moved(90.0D);
        drag.cancel();
        Check.isTrue("拖动中取消 → 不再按下、不在拖动",
                !drag.pressed() && !drag.dragging());
        Check.isTrue("取消后松开不报告拖动", !drag.release());
        Check.isTrue("取消后 moved 不会再进入拖动", !drag.moved(50.0D));
    }
}
