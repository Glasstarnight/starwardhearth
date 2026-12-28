package com.glasstarnight.starwardhearth.client.config;

import java.util.Locale;

/**
 * 配置界面数值控件（滑条 / 整数输入框）的纯换算与解析逻辑（从 {@link ConfigSlider} 与
 * {@link ConfigTextField} 拆出）。
 *
 * <p>只收「比例 ↔ 数值、步长吸附、取整、显示格式、输入过滤与提交夹取」这些不需要 Minecraft
 * 的判定；原版控件的绘制、事件与焦点仍留在各自类里。这些公式写错不会编译报错，只会让
 * 滑条显示和实际配置对不上、或输入框把非法文本写进配置，因此集中在这里供纯逻辑断言锁定。</p>
 */
public final class StarwardConfigValues {

    /** 整数输入框允许输入的最大位数（1,000,000 共 7 位，留 2 位余量）。 */
    public static final int MAX_DIGITS = 9;

    /** 工具类，禁止实例化。 */
    private StarwardConfigValues() {
    }

    /**
     * 把实际值换算成原版滑条使用的 0~1 比例。
     *
     * @param value 实际值
     * @param min   最小值
     * @param max   最大值
     * @return 0~1 之间的比例；上下限相等或倒置时为 0
     */
    public static double normalize(double value, double min, double max) {
        if (max <= min) {
            return 0.0D;
        }
        return clamp((value - min) / (max - min), 0.0D, 1.0D);
    }

    /**
     * 把滑条比例换算成实际数值：比例 → 原始值 → 按步长吸附 → 可选取整 → 夹到上下限。
     *
     * @param slider  滑条比例（0~1，越界值也会被最后一步夹回）
     * @param min     最小值
     * @param max     最大值
     * @param step    步长（大于 0 才吸附）
     * @param integer 是否只取整数
     * @return 可以直接写进配置的数值
     */
    public static double sliderValue(double slider, double min, double max, double step, boolean integer) {
        double raw = min + (max - min) * slider;
        if (step > 0.0D) {
            raw = Math.round(raw / step) * step;
        }
        if (integer) {
            raw = Math.round(raw);
        }
        return clamp(raw, min, max);
    }

    /**
     * 滑条数值转显示文字。
     *
     * <p>小数位由步长决定（步长 1 只显示整数、0.1 显示一位、更细显示两位），并去掉尾随的 0
     * （{@code 0.90 → 0.9}），避免界面上出现“5.0 层”这种别扭的写法。</p>
     *
     * @param value   数值
     * @param step    步长
     * @param integer 是否只取整数
     * @return 用于显示的字符串
     */
    public static String formatSliderValue(double value, double step, boolean integer) {
        if (integer) {
            return Integer.toString((int) Math.round(value));
        }
        int decimals = step >= 1.0D ? 0 : (step >= 0.1D ? 1 : 2);
        if (decimals == 0) {
            return Integer.toString((int) Math.round(value));
        }
        String text = String.format(Locale.ROOT, "%." + decimals + "f", value);
        while (text.endsWith("0")) {
            text = text.substring(0, text.length() - 1);
        }
        if (text.endsWith(".")) {
            text = text.substring(0, text.length() - 1);
        }
        return text;
    }

    /**
     * 把输入框文本解析成整数；空串 / 非法文本返回回退值。
     *
     * @param text     输入文本
     * @param fallback 解析失败时的回退值（通常是当前配置值）
     * @return 解析结果或回退值
     */
    public static int parseInt(String text, int fallback) {
        if (text == null || text.isEmpty()) {
            return fallback;
        }
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    /**
     * 解析文本后夹到合法范围（输入框实时写入与提交两条路径共用）。
     *
     * @param text     输入文本
     * @param fallback 解析失败时的回退值
     * @param min      合法下界
     * @param max      合法上界
     * @return 夹取后的整数
     */
    public static int clampInt(String text, int fallback, int min, int max) {
        return clamp(parseInt(text, fallback), min, max);
    }

    /**
     * 整数输入框的字符过滤：只允许 ASCII 数字，最多 {@link #MAX_DIGITS} 位；空串放行以便玩家清空重敲。
     *
     * @param text 输入文本
     * @return 允许输入返回 {@code true}
     */
    public static boolean acceptsIntInput(String text) {
        if (text == null) {
            return false;
        }
        if (text.length() > MAX_DIGITS) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /**
     * 允许负数的整数输入过滤：除 ASCII 数字外，只额外允许开头一个 {@code -}。
     *
     * <p>给下界为负数的配置项用（例如稳定度下限）：原 {@link #acceptsIntInput} 会挡掉负号，
     * 玩家在配置界面里就没法把 -200 改成别的负数。单独的 {@code -} 作为输入中间态放行，
     * 解析失败时调用方会退回当前值，不会把半截输入写进配置。</p>
     *
     * @param text 输入文本
     * @return 允许输入返回 {@code true}
     */
    public static boolean acceptsSignedIntInput(String text) {
        if (text == null) {
            return false;
        }
        if (text.isEmpty()) {
            return true;
        }
        boolean negative = text.charAt(0) == '-';
        int start = negative ? 1 : 0;
        if (negative && text.length() == 1) {
            return true;
        }
        if (text.length() - start > MAX_DIGITS) {
            return false;
        }
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /**
     * 小数输入框的字符过滤：ASCII 数字、最多一个小数点、可选的单个负号（下界为负才开启）。
     *
     * <p>空串 / 单个负号 / 单个小数点作为输入中间态放行；解析失败时调用方会退回当前值，
     * 所以半截输入不会污染配置。数字位数沿用 {@link #MAX_DIGITS}，避免粘贴超长文本失控。</p>
     *
     * @param text         输入文本
     * @param allowNegative 是否允许前导负号
     * @return 允许输入返回 {@code true}
     */
    public static boolean acceptsDecimalInput(String text, boolean allowNegative) {
        if (text == null) {
            return false;
        }
        if (text.isEmpty()) {
            return true;
        }
        int start = 0;
        if (allowNegative && text.charAt(0) == '-') {
            start = 1;
            if (text.length() == 1) {
                return true;
            }
        }
        boolean dot = false;
        int digits = 0;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '.') {
                if (dot) {
                    return false;
                }
                dot = true;
            } else if (c >= '0' && c <= '9') {
                digits++;
                if (digits > MAX_DIGITS) {
                    return false;
                }
            } else {
                return false;
            }
        }
        return true;
    }

    /**
     * 解析小数输入；空串 / 非法 / 非有限值返回回退值。
     *
     * @param text     输入文本
     * @param fallback 解析失败时的回退值（通常是当前配置值）
     * @return 解析结果或回退值
     */
    public static double parseDecimal(String text, double fallback) {
        if (text == null || text.isEmpty()) {
            return fallback;
        }
        try {
            double value = Double.parseDouble(text);
            return Double.isFinite(value) ? value : fallback;
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    /**
     * 解析小数并夹到合法范围（输入框实时写入与提交两条路径共用）。
     *
     * @param text     输入文本
     * @param fallback 解析失败时的回退值
     * @param min      合法下界
     * @param max      合法上界
     * @return 夹取后的小数
     */
    public static double clampDecimal(String text, double fallback, double min, double max) {
        return clamp(parseDecimal(text, fallback), min, max);
    }

    /**
     * 小数输入框的显示格式：最多四位小数并去掉尾零，整数不显示小数点。
     *
     * @param value 数值
     * @return 用于显示的字符串
     */
    public static String formatDecimal(double value) {
        if (!Double.isFinite(value)) {
            return "0";
        }
        double rounded = Math.rint(value * 10000.0D) / 10000.0D;
        if (Math.abs(rounded) < 1e-9D) {
            rounded = 0.0D;
        }
        if (Math.abs(rounded - Math.rint(rounded)) < 1e-9D) {
            return Long.toString((long) Math.rint(rounded));
        }
        String text = String.format(Locale.ROOT, "%.4f", rounded);
        while (text.endsWith("0")) {
            text = text.substring(0, text.length() - 1);
        }
        if (text.endsWith(".")) {
            text = text.substring(0, text.length() - 1);
        }
        return text;
    }

    /** 与原版 Mth.clamp 同语义的夹取（保持 NaN 原样）。 */
    private static double clamp(double value, double min, double max) {
        return value < min ? min : (value > max ? max : value);
    }

    /** 与原版 Mth.clamp 同语义的夹取（保持倒置区间下的原分支顺序）。 */
    private static int clamp(int value, int min, int max) {
        return value < min ? min : (value > max ? max : value);
    }
}
