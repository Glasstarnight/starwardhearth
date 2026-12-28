package com.glasstarnight.starwardhearth.client.book;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 手记正文占位符替换与显示格式化的纯逻辑（从 {@link GuideBookRenderer} 拆出）。
 *
 * <p>只负责「找占位、替换、未知键回调、数字 / 时钟格式」；每个键该显示什么仍由
 * {@link GuideBookRenderer} 读 {@code ClientGuideRules} 与本机 {@code Config} 提供，
 * 日志与「每个未知键只 warn 一次」的去重集合也留在渲染入口。这样占位语法与两种显示
 * 格式都能用纯逻辑断言锁住——这些地方写错不会编译报错，只会在书上静默印出原样的
 * {@code {xxx}} 或错误的数字 / 时刻。</p>
 */
public final class GuideBookPlaceholders {

    /**
     * 占位符语法：花括号包住 ASCII 字母 / 数字 / 下划线。
     *
     * <p>其它写法（空格、连字符、中文）一律当普通文字保留，不在这里兜底成空串——
     * 那些本来就不是占位，误吞掉会丢正文。</p>
     */
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-zA-Z0-9_]+)}");

    /** 工具类，禁止实例化。 */
    private GuideBookPlaceholders() {
    }

    /**
     * 替换正文里的全部占位符。
     *
     * @param text    原始文字（含 {@code {dustMin}} 这类占位）
     * @param valueOf 按占位键取显示值；返回 {@code null} 表示未知键
     * @param unknown 遇到未知键时的回调（每出现一次调用一次，去重由调用方决定）
     * @return 替换后的文字
     */
    public static String replace(String text, Function<String, String> valueOf, Consumer<String> unknown) {
        if (text.isEmpty() || text.indexOf('{') < 0) {
            return text;
        }
        Matcher matcher = PLACEHOLDER.matcher(text);
        StringBuilder builder = new StringBuilder();
        while (matcher.find()) {
            String key = matcher.group(1);
            String value = valueOf.apply(key);
            if (value == null) {
                // 未识别：渲染为空串，不把 {xxx} 原样印在书上；由调用方决定是否 warn
                unknown.accept(key);
                value = "";
            }
            // 替换值里可能出现 $ 或反斜杠（配置文本不可控），必须 quoteReplacement 否则会抛异常
            matcher.appendReplacement(builder, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(builder);
        return builder.toString();
    }

    /**
     * 数字去尾零（整数就显示整数，小数最多两位）。
     *
     * @param value 数值
     * @return 显示文本
     */
    public static String number(double value) {
        if (value == Math.rint(value)) {
            return Long.toString((long) value);
        }
        String formatted = String.format(Locale.ROOT, "%.2f", value);
        while (formatted.endsWith("0")) {
            formatted = formatted.substring(0, formatted.length() - 1);
        }
        if (formatted.endsWith(".")) {
            formatted = formatted.substring(0, formatted.length() - 1);
        }
        return formatted;
    }

    /**
     * 把 {@code dayTime} 换算成 "HH:mm"（原版一天的 0 刻 = 06:00）。
     *
     * @param dayTime 当天时刻（0~23999，超出自动取模）
     * @return 形如 {@code 19:00} 的时刻
     */
    public static String clock(int dayTime) {
        // 原版一天的 0 刻是 06:00：先把 0 刻平移到「午夜起算」，再拆成时 / 分
        int total = Math.floorMod(dayTime, 24000) + 6000;
        int hours = (total / 1000) % 24;
        int minutes = (total % 1000) * 60 / 1000;
        return String.format(Locale.ROOT, "%02d:%02d", hours, minutes);
    }
}
