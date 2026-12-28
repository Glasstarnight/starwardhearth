package com.glasstarnight.starwardhearth.flavor;

import java.util.List;

/**
 * 领域边界颜色的混合：一颗星核贴多种风味时，把它们的 {@code color} 合成一个颜色。
 *
 * <p><b>为什么在服务端算</b>：颜色走的是星空快照里每颗星的一个 {@code int} 字段。在这一侧合成，
 * 协议就完全不用动——客户端仍然只收到一个 0xRRGGBB，旧客户端、旧存档、数据包格式全都不受影响。
 * 反过来（下发多个颜色让客户端自己混）要改协议编码并升版本号。</p>
 *
 * <p><b>为什么按等级加权</b>：风味升级本身是「投入更多材料」，让升得高的那种在领地颜色里占更大
 * 比重，颜色才会随养成慢慢偏向它；等权平均会让 1 级与 5 级贡献一样多。</p>
 *
 * <p><b>为什么做 gamma 校正</b>：直接在 sRGB 上平均会把深色算暗、亮暗混合发灰——
 * 红 #C0392B 与蓝 #2E6F9E 直接平均是 #775464（偏脏的暗紫灰），在 linear 空间平均再转回来
 * 接近 #8A5470，饱和度保得住。代价是每颗星几次 {@code Math.pow}，只在发快照时算一次
 * （附加 / 激活 / 登录），不在 tick 里。</p>
 */
public final class FlavorColors {

    private FlavorColors() {
    }

    /**
     * 按权重混合若干颜色。
     *
     * <p>跳过的项：{@code color < 0}（风味没写颜色）与 {@code weight <= 0}。
     * 只有一个有效项时**直接返回它**——不做 gamma 往返，避免「只贴一种风味，颜色却变了一点」
     * 这种最容易被当成 bug 的现象。</p>
     *
     * @param colors  0xRRGGBB 列表；负数表示这个风味没有颜色
     * @param weights 与 {@code colors} 一一对应的权重（用风味等级）
     * @return 混合后的 0xRRGGBB；没有任何有效颜色时返回 -1（客户端用默认暖金）
     */
    public static int blend(List<Integer> colors, List<Integer> weights) {
        int count = Math.min(colors.size(), weights.size());
        double totalWeight = 0.0D;
        double red = 0.0D;
        double green = 0.0D;
        double blue = 0.0D;
        int first = -1;
        int valid = 0;
        for (int i = 0; i < count; i++) {
            int color = colors.get(i);
            int weight = weights.get(i);
            if (color < 0 || weight <= 0) {
                continue;
            }
            if (first < 0) {
                first = color;
            }
            valid++;
            double w = weight;
            totalWeight += w;
            red += toLinear((color >> 16) & 0xFF) * w;
            green += toLinear((color >> 8) & 0xFF) * w;
            blue += toLinear(color & 0xFF) * w;
        }
        if (first < 0) {
            return -1;
        }
        if (valid == 1 || totalWeight <= 0.0D) {
            return first;
        }
        return (toSrgb(red / totalWeight) << 16)
                | (toSrgb(green / totalWeight) << 8)
                | toSrgb(blue / totalWeight);
    }

    /**
     * sRGB 单通道 → linear（0~1）。
     *
     * <p>0.04045 以下是线性段，直接除 12.92；以上是 2.4 次幂段。这不是“可选的精细做法”，
     * 而是 sRGB 本身的分段定义——漏掉一段会让暗色通道偏亮。</p>
     *
     * @param channel 0~255
     * @return 0~1 的 linear 值
     */
    private static double toLinear(int channel) {
        double c = channel / 255.0D;
        return c <= 0.04045D ? c / 12.92D : Math.pow((c + 0.055D) / 1.055D, 2.4D);
    }

    /**
     * linear 单通道 → sRGB（0~255）。
     *
     * <p>四舍五入后夹到 0~255：加权平均理论上不会越界，但浮点误差 + 极端权重下
     * 0.9999 会四舍五入成 256，直接拼进 int 会污染相邻通道。</p>
     *
     * @param linear 0~1 的 linear 值
     * @return 0~255
     */
    private static int toSrgb(double linear) {
        double c = linear <= 0.0031308D
                ? linear * 12.92D
                : 1.055D * Math.pow(linear, 1.0D / 2.4D) - 0.055D;
        long rounded = Math.round(c * 255.0D);
        return (int) Math.max(0L, Math.min(255L, rounded));
    }
}
