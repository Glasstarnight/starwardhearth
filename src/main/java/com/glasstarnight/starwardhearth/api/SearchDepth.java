package com.glasstarnight.starwardhearth.api;

import javax.annotation.Nullable;

/**
 * 群系模式的**采样高度档位**（只在群系模式生效，结构模式忽略）。
 *
 * <p><b>为什么需要它</b>：原版 {@code findBiomeHorizontal} 只在一个固定 y 上采样，采样高度直接决定了
 * 能看见哪一层世界。1.18+ 的群系由三维气候噪声决定，繁茂洞穴、滴水石洞、深暗之域这类
 * **只在地下出现**的群系，在地表高度上永远取不到。</p>
 *
 * <p><b>两档的机械定义</b>：</p>
 * <ul>
 *     <li>{@link #CURRENT}：采样高度 = 占星仪方块当前所在高度，1 层、零额外成本。
 *         观测设备在哪层就看哪层——把它搬进洞穴，采样的就是洞穴层。
 *         用占星仪坐标而不是玩家坐标，是为了让同一台占星仪的结果稳定，不随玩家跳动变化。</li>
 *     <li>{@link #FULL}：以占星仪所在高度为锚点，向上、向下按 {@code search.biomeVerticalStep}
 *         铺满整个可建筑高度范围（层数自动封顶，见服务端 {@code layersFor}），
 *         因此**任何高度上的群系都在覆盖范围内**，代价是圆心数与耗时为层数倍。</li>
 * </ul>
 *
 * <p>它随搜索请求包走 1 个字节，实际层列表由服务端按档位、维度高度与配置解算，
 * 客户端只发档位、不能自定义层——也就无法借这个字段放大搜索成本。</p>
 */
public enum SearchDepth {

    /** 当前高度：采样高度 = 占星仪所在高度（默认，1 层，零额外成本）。 */
    CURRENT(0, "current"),

    /** 全高度：从海平面向上、向下铺满该维度可建筑高度，覆盖任意深度的群系。 */
    FULL(1, "full");

    /** 网络里用的稳定编号（新增档位只能往后加）。 */
    private final byte id;

    /** 日志与配置里用的可读名字。 */
    private final String key;

    SearchDepth(int id, String key) {
        this.id = (byte) id;
        this.key = key;
    }

    /**
     * 稳定编号（写进网络包）。
     *
     * @return 编号
     */
    public byte id() {
        return id;
    }

    /**
     * 可读名字（日志用）。
     *
     * @return 英文小写单词
     */
    public String key() {
        return key;
    }

    /**
     * 按编号还原档位；认不出的编号一律按「当前高度」处理。
     *
     * @param id 编号
     * @return 对应档位
     */
    public static SearchDepth byId(byte id) {
        return id == FULL.id ? FULL : CURRENT;
    }

    /**
     * 空值安全的还原。
     *
     * @param depth 档位，可为 {@code null}
     * @return 对应档位，{@code null} 时按当前高度处理
     */
    public static SearchDepth orDefault(@Nullable SearchDepth depth) {
        return depth == null ? CURRENT : depth;
    }
}
