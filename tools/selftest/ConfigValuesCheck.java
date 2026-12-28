import com.glasstarnight.starwardhearth.client.config.StarwardConfigValues;

/**
 * 配置界面数值控件纯逻辑（{@link StarwardConfigValues}）的断言：滑条比例 / 吸附 / 取整 / 夹取 /
 * 文案格式，以及整数 / 小数输入框的过滤、解析与提交夹取。
 *
 * <p>这些公式原先内联在 {@code ConfigSlider} / {@code ConfigTextField} 里，写错不会编译报错，
 * 只会让滑条显示与实际配置不一致或把非法文本写进配置。测试不启动 Minecraft，也不创建原版控件。</p>
 */
final class ConfigValuesCheck {

    private ConfigValuesCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        sliderNormalize();
        sliderValue();
        sliderFormat();
        textParse();
        textFilter();
        decimalInput();
    }

    private static void sliderNormalize() {
        Check.eq("滑条比例：中间值", StarwardConfigValues.normalize(5.0D, 0.0D, 10.0D), 0.5D);
        Check.isTrue("滑条比例：低于下限夹到 0",
                StarwardConfigValues.normalize(-5.0D, 0.0D, 10.0D) == 0.0D);
        Check.isTrue("滑条比例：高于上限夹到 1",
                StarwardConfigValues.normalize(15.0D, 0.0D, 10.0D) == 1.0D);
        Check.eq("滑条比例：上下限相等返回 0",
                StarwardConfigValues.normalize(5.0D, 5.0D, 5.0D), 0.0D);
        Check.eq("滑条比例：上限小于下限返回 0",
                StarwardConfigValues.normalize(5.0D, 10.0D, 0.0D), 0.0D);
        Check.eq("滑条比例：负区间", StarwardConfigValues.normalize(-5.0D, -10.0D, 10.0D), 0.25D);
    }

    private static void sliderValue() {
        Check.eq("滑条最小值", StarwardConfigValues.sliderValue(0.0D, 0.0D, 10.0D, 1.0D, false), 0.0D);
        Check.eq("滑条最大值", StarwardConfigValues.sliderValue(1.0D, 0.0D, 10.0D, 1.0D, false), 10.0D);
        Check.eq("滑条中间值", StarwardConfigValues.sliderValue(0.5D, 0.0D, 10.0D, 1.0D, false), 5.0D);
        Check.eq("滑条步长 1 四舍五入（2.6 → 3）",
                StarwardConfigValues.sliderValue(0.26D, 0.0D, 10.0D, 1.0D, false), 3.0D);
        Check.eq("滑条步长 1 向下舍（2.4 → 2）",
                StarwardConfigValues.sliderValue(0.24D, 0.0D, 10.0D, 1.0D, false), 2.0D);
        Check.isTrue("滑条步长 0.1 吸附到 0.3",
                Math.abs(StarwardConfigValues.sliderValue(0.26D, 0.0D, 1.0D, 0.1D, false) - 0.3D) < 1e-9);
        Check.eq("滑条步长 0.25 吸附（2.4 → 2.5）",
                StarwardConfigValues.sliderValue(0.6D, 0.0D, 4.0D, 0.25D, false), 2.5D);
        Check.eq("滑条整数标记：步长吸附后再取整",
                StarwardConfigValues.sliderValue(0.26D, 0.0D, 10.0D, 0.1D, true), 3.0D);
        Check.eq("滑条整数标记：2.4 取整到 2",
                StarwardConfigValues.sliderValue(0.24D, 0.0D, 10.0D, 0.1D, true), 2.0D);
        Check.isTrue("滑条比例越上限夹到最大值",
                StarwardConfigValues.sliderValue(1.5D, 0.0D, 10.0D, 1.0D, false) == 10.0D);
        Check.isTrue("滑条比例越下限夹到最小值",
                StarwardConfigValues.sliderValue(-0.5D, 0.0D, 10.0D, 1.0D, false) == 0.0D);
        Check.eq("滑条负区间", StarwardConfigValues.sliderValue(0.25D, -10.0D, 10.0D, 1.0D, false), -5.0D);
        Check.eq("滑条步长 0 不吸附", StarwardConfigValues.sliderValue(0.5D, 0.0D, 10.0D, 0.0D, false), 5.0D);
        Check.eq("滑条步长 0 仍按整数取整",
                StarwardConfigValues.sliderValue(0.26D, 0.0D, 10.0D, 0.0D, true), 3.0D);
        Check.eq("滑条吸附后越上限仍夹取",
                StarwardConfigValues.sliderValue(0.999D, 0.0D, 1.0D, 0.25D, false), 1.0D);
    }

    private static void sliderFormat() {
        Check.eq("整数标记：2.6 → 3", StarwardConfigValues.formatSliderValue(2.6D, 1.0D, true), "3");
        Check.eq("整数标记：2.4 → 2", StarwardConfigValues.formatSliderValue(2.4D, 0.1D, true), "2");
        Check.eq("步长 1 只显示整数：2.6 → 3",
                StarwardConfigValues.formatSliderValue(2.6D, 1.0D, false), "3");
        Check.eq("步长 0.1 显示一位：2.5 → 2.5",
                StarwardConfigValues.formatSliderValue(2.5D, 0.1D, false), "2.5");
        Check.eq("步长 0.1 去尾零：2.0 → 2",
                StarwardConfigValues.formatSliderValue(2.0D, 0.1D, false), "2");
        Check.eq("步长 0.1 零值：0 → 0",
                StarwardConfigValues.formatSliderValue(0.0D, 0.1D, false), "0");
        Check.eq("步长 0.1 四舍五入：2.26 → 2.3",
                StarwardConfigValues.formatSliderValue(2.26D, 0.1D, false), "2.3");
        Check.eq("步长 0.1 四舍五入：2.24 → 2.2",
                StarwardConfigValues.formatSliderValue(2.24D, 0.1D, false), "2.2");
        Check.eq("步长 0.01 显示两位：2.456 → 2.46",
                StarwardConfigValues.formatSliderValue(2.456D, 0.01D, false), "2.46");
        Check.eq("步长 0.01 去尾零：2.4 → 2.4",
                StarwardConfigValues.formatSliderValue(2.4D, 0.01D, false), "2.4");
        Check.eq("步长 0.01 整数去点：2.0 → 2",
                StarwardConfigValues.formatSliderValue(2.0D, 0.01D, false), "2");
        Check.eq("步长 0.001 最多两位：1.234 → 1.23",
                StarwardConfigValues.formatSliderValue(1.234D, 0.001D, false), "1.23");
        Check.eq("步长 0 按两位显示：0.5 → 0.5",
                StarwardConfigValues.formatSliderValue(0.5D, 0.0D, false), "0.5");
        Check.eq("负数保留负号：-1.5 → -1.5",
                StarwardConfigValues.formatSliderValue(-1.5D, 0.1D, false), "-1.5");
        Check.eq("负小数去点：-2.0 → -2",
                StarwardConfigValues.formatSliderValue(-2.0D, 0.01D, false), "-2");
    }

    private static void textParse() {
        Check.eq("解析正常整数", StarwardConfigValues.parseInt("42", 7), 42);
        Check.eq("空串回退", StarwardConfigValues.parseInt("", 7), 7);
        Check.eq("null 回退", StarwardConfigValues.parseInt(null, 7), 7);
        Check.eq("非数字回退", StarwardConfigValues.parseInt("abc", 7), 7);
        Check.eq("带空格不解析（回退）", StarwardConfigValues.parseInt(" 42", 7), 7);
        Check.eq("带正号可解析", StarwardConfigValues.parseInt("+42", 7), 42);
        Check.eq("负号可解析", StarwardConfigValues.parseInt("-7", 0), -7);
        Check.eq("整数溢出回退", StarwardConfigValues.parseInt("2147483648", 7), 7);
        Check.eq("最大整数可解析", StarwardConfigValues.parseInt("2147483647", 0), 2147483647);
        Check.eq("提交夹到上限", StarwardConfigValues.clampInt("150", 0, 0, 100), 100);
        Check.eq("提交夹到下限", StarwardConfigValues.clampInt("-5", 0, 0, 100), 0);
        Check.eq("提交范围内保持", StarwardConfigValues.clampInt("50", 0, 0, 100), 50);
        Check.eq("提交空文本回退后再夹", StarwardConfigValues.clampInt("", 42, 0, 100), 42);
        Check.eq("提交非法文本回退后再夹", StarwardConfigValues.clampInt("abc", 42, 0, 100), 42);
        Check.eq("提交回退值越界也夹取", StarwardConfigValues.clampInt("", 200, 0, 100), 100);
        Check.eq("提交溢出文本回退后再夹",
                StarwardConfigValues.clampInt("9999999999", 42, 0, 100), 42);
        Check.eq("提交超上限文本夹到上限",
                StarwardConfigValues.clampInt("999999999", 0, 0, 1000000), 1000000);
    }

    private static void textFilter() {
        Check.eq("输入框最大位数", StarwardConfigValues.MAX_DIGITS, 9);
        Check.isTrue("空串允许输入", StarwardConfigValues.acceptsIntInput(""));
        Check.isTrue("一位数允许输入", StarwardConfigValues.acceptsIntInput("0"));
        Check.isTrue("九位数允许输入", StarwardConfigValues.acceptsIntInput("999999999"));
        Check.isTrue("十位数拒绝输入", !StarwardConfigValues.acceptsIntInput("1000000000"));
        Check.isTrue("字母拒绝输入", !StarwardConfigValues.acceptsIntInput("12a"));
        Check.isTrue("负号拒绝输入", !StarwardConfigValues.acceptsIntInput("-1"));
        Check.isTrue("正号拒绝输入", !StarwardConfigValues.acceptsIntInput("+1"));
        Check.isTrue("空格拒绝输入", !StarwardConfigValues.acceptsIntInput(" 1"));
        Check.isTrue("全角数字拒绝输入", !StarwardConfigValues.acceptsIntInput("１２３"));
        Check.isTrue("null 拒绝输入", !StarwardConfigValues.acceptsIntInput(null));
        Check.isTrue("负数范围：空串允许", StarwardConfigValues.acceptsSignedIntInput(""));
        Check.isTrue("负数范围：单个负号是输入中间态",
                StarwardConfigValues.acceptsSignedIntInput("-"));
        Check.isTrue("负数范围：允许负数", StarwardConfigValues.acceptsSignedIntInput("-200"));
        Check.isTrue("负数范围：允许九位数字加负号",
                StarwardConfigValues.acceptsSignedIntInput("-999999999"));
        Check.isTrue("负数范围：十位数字拒绝",
                !StarwardConfigValues.acceptsSignedIntInput("-1000000000"));
        Check.isTrue("负数范围：双负号拒绝", !StarwardConfigValues.acceptsSignedIntInput("--1"));
        Check.isTrue("负数范围：负号居中拒绝", !StarwardConfigValues.acceptsSignedIntInput("1-"));
        Check.isTrue("负数范围：正号仍拒绝", !StarwardConfigValues.acceptsSignedIntInput("+1"));
        Check.isTrue("负数范围：字母拒绝", !StarwardConfigValues.acceptsSignedIntInput("-1a"));
        Check.isTrue("负数范围：null 拒绝", !StarwardConfigValues.acceptsSignedIntInput(null));
    }

    private static void decimalInput() {
        Check.eq("小数解析正常", StarwardConfigValues.parseDecimal("0.25", 1.0D), 0.25D);
        Check.eq("小数解析整数", StarwardConfigValues.parseDecimal("12", 1.0D), 12.0D);
        Check.eq("小数解析空串回退", StarwardConfigValues.parseDecimal("", 1.0D), 1.0D);
        Check.eq("小数解析非法回退", StarwardConfigValues.parseDecimal("abc", 1.0D), 1.0D);
        Check.eq("小数解析单点回退", StarwardConfigValues.parseDecimal(".", 1.0D), 1.0D);
        Check.eq("小数解析 NaN 回退", StarwardConfigValues.parseDecimal("NaN", 1.0D), 1.0D);
        Check.eq("小数解析 Infinity 回退",
                StarwardConfigValues.parseDecimal("Infinity", 1.0D), 1.0D);
        Check.eq("小数提交夹到上限",
                StarwardConfigValues.clampDecimal("999", 1.0D, 0.0D, 100.0D), 100.0D);
        Check.eq("小数提交夹到下限",
                StarwardConfigValues.clampDecimal("-5", 1.0D, 0.0D, 100.0D), 0.0D);
        Check.eq("小数负数范围保留负数",
                StarwardConfigValues.clampDecimal("-200", 1.0D, -500.0D, 100.0D), -200.0D);
        Check.isTrue("小数过滤：空串允许",
                StarwardConfigValues.acceptsDecimalInput("", false));
        Check.isTrue("小数过滤：允许小数点",
                StarwardConfigValues.acceptsDecimalInput("0.25", false));
        Check.isTrue("小数过滤：允许单个小数点结尾",
                StarwardConfigValues.acceptsDecimalInput("12.", false));
        Check.isTrue("小数过滤：允许前导小数点",
                StarwardConfigValues.acceptsDecimalInput(".5", false));
        Check.isTrue("小数过滤：双小数点拒绝",
                !StarwardConfigValues.acceptsDecimalInput("1.2.3", false));
        Check.isTrue("小数过滤：不允许负号时拒绝",
                !StarwardConfigValues.acceptsDecimalInput("-1", false));
        Check.isTrue("小数过滤：允许负号时接受负数",
                StarwardConfigValues.acceptsDecimalInput("-1.5", true));
        Check.isTrue("小数过滤：允许负号时单个负号是中间态",
                StarwardConfigValues.acceptsDecimalInput("-", true));
        Check.isTrue("小数过滤：字母拒绝",
                !StarwardConfigValues.acceptsDecimalInput("1.2a", true));
        Check.eq("小数显示：整数去点", StarwardConfigValues.formatDecimal(2.0D), "2");
        Check.eq("小数显示：最多四位", StarwardConfigValues.formatDecimal(1.23456D), "1.2346");
        Check.eq("小数显示：去尾零", StarwardConfigValues.formatDecimal(0.25D), "0.25");
        Check.eq("小数显示：负零归一", StarwardConfigValues.formatDecimal(-0.00001D), "0");
    }
}
