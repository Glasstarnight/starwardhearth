import com.glasstarnight.starwardhearth.client.book.GuideBookPlaceholders;

import java.util.ArrayList;
import java.util.List;

/**
 * 手记占位符纯逻辑（{@link GuideBookPlaceholders}）的断言。
 *
 * <p>占位语法、未知键兜底、数字去尾零与时刻换算原先内联在 {@code GuideBookRenderer} 里：
 * 正则漏掉一个字符、替换值没转义、时刻没按「0 刻 = 06:00」平移，都不会编译报错，
 * 只会在书上静默印出原样的 {@code {xxx}} 或错误的数字 / 时刻，因此抽出来在裸 JVM 里锁定。</p>
 */
final class GuideBookPlaceholderCheck {

    private GuideBookPlaceholderCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        plainText();
        knownPlaceholders();
        unknownPlaceholders();
        replacementEscaping();
        numberFormat();
        clockFormat();
    }

    private static void plainText() {
        Check.eq("纯文本原样返回", GuideBookPlaceholders.replace("没有占位", key -> "x", key -> { }),
                "没有占位");
        Check.eq("空串原样返回", GuideBookPlaceholders.replace("", key -> "x", key -> { }), "");
        Check.eq("只有左花括号不匹配占位", GuideBookPlaceholders.replace("左括号 { 而已", key -> "x", key -> { }),
                "左括号 { 而已");
        Check.eq("含空格的写法不是占位（原样保留）",
                GuideBookPlaceholders.replace("这是 {a b} 不是占位", key -> "x", key -> { }),
                "这是 {a b} 不是占位");
        Check.eq("连字符写法不是占位（原样保留）",
                GuideBookPlaceholders.replace("{a-b}", key -> "x", key -> { }), "{a-b}");
        Check.eq("中文键不是占位（原样保留）",
                GuideBookPlaceholders.replace("{雨}", key -> "x", key -> { }), "{雨}");
    }

    private static void knownPlaceholders() {
        List<String> unknown = new ArrayList<>();
        String replaced = GuideBookPlaceholders.replace(
                "落星尘 {dustMin}~{dustMax}，概率 {clusterChance}",
                key -> switch (key) {
                    case "dustMin" -> "1";
                    case "dustMax" -> "3";
                    case "clusterChance" -> "45%";
                    default -> null;
                },
                unknown::add);
        Check.eq("多个已知占位按顺序替换", replaced, "落星尘 1~3，概率 45%");
        Check.eq("已知占位不触发 unknown 回调", unknown.size(), 0);

        List<String> unknownAdjacent = new ArrayList<>();
        Check.eq("相邻占位逐个替换", GuideBookPlaceholders.replace("{a}{b}{a}", key -> key.toUpperCase(),
                unknownAdjacent::add), "ABA");
        Check.eq("相邻已知占位不触发 unknown 回调", unknownAdjacent.size(), 0);
    }

    private static void unknownPlaceholders() {
        List<String> keys = new ArrayList<>();
        String replaced = GuideBookPlaceholders.replace("未知 {nope} 与 {nope}", key -> null, keys::add);
        Check.eq("未知占位渲染为空串且其它文字保留", replaced, "未知  与 ");
        Check.eq("未知占位每出现一次回调一次（去重由调用方管）", keys, List.of("nope", "nope"));

        List<String> mixedKeys = new ArrayList<>();
        String mixed = GuideBookPlaceholders.replace("{known}+{bad}", key -> "known".equals(key) ? "值" : null,
                mixedKeys::add);
        Check.eq("已知与未知混合时只替换已知", mixed, "值+");
        Check.eq("混合时只有未知键回调", mixedKeys, List.of("bad"));
    }

    private static void replacementEscaping() {
        Check.eq("替换值含 $ 与反斜杠不抛异常且原样输出",
                GuideBookPlaceholders.replace("值={v}", key -> "$1\\x", key -> { }), "值=$1\\x");
        Check.eq("未知占位附近的 $ 文本不受影响",
                GuideBookPlaceholders.replace("价格 $5 {x} 结束", key -> "y", key -> { }), "价格 $5 y 结束");
    }

    private static void numberFormat() {
        Check.eq("数字：0 → 0", GuideBookPlaceholders.number(0.0D), "0");
        Check.eq("数字：整数 3 → 3", GuideBookPlaceholders.number(3.0D), "3");
        Check.eq("数字：负整数 -4 → -4", GuideBookPlaceholders.number(-4.0D), "-4");
        Check.eq("数字：2.0 去尾零 → 2", GuideBookPlaceholders.number(2.0D), "2");
        Check.eq("数字：1.5 → 1.5", GuideBookPlaceholders.number(1.5D), "1.5");
        Check.eq("数字：0.5 → 0.5", GuideBookPlaceholders.number(0.5D), "0.5");
        Check.eq("数字：-0.5 → -0.5", GuideBookPlaceholders.number(-0.5D), "-0.5");
        Check.eq("数字：1.20 去尾零 → 1.2", GuideBookPlaceholders.number(1.20D), "1.2");
        Check.eq("数字：1.234 四舍五入到两位 → 1.23", GuideBookPlaceholders.number(1.234D), "1.23");
        Check.eq("数字：1.236 四舍五入到两位 → 1.24", GuideBookPlaceholders.number(1.236D), "1.24");
        Check.eq("数字：1000000 整数 → 1000000", GuideBookPlaceholders.number(1000000.0D), "1000000");
    }

    private static void clockFormat() {
        Check.eq("时刻：0 刻 = 06:00", GuideBookPlaceholders.clock(0), "06:00");
        Check.eq("时刻：1000 刻 = 07:00", GuideBookPlaceholders.clock(1000), "07:00");
        Check.eq("时刻：6000 刻 = 12:00", GuideBookPlaceholders.clock(6000), "12:00");
        Check.eq("时刻：12000 刻 = 18:00", GuideBookPlaceholders.clock(12000), "18:00");
        Check.eq("时刻：13000 刻 = 19:00", GuideBookPlaceholders.clock(13000), "19:00");
        Check.eq("时刻：17999 刻 = 23:59", GuideBookPlaceholders.clock(17999), "23:59");
        Check.eq("时刻：18000 刻 = 00:00", GuideBookPlaceholders.clock(18000), "00:00");
        Check.eq("时刻：23999 刻 = 05:59", GuideBookPlaceholders.clock(23999), "05:59");
        Check.eq("时刻：24000 刻回到 06:00", GuideBookPlaceholders.clock(24000), "06:00");
        Check.eq("时刻：负数按 24000 取模（-1 刻 = 05:59）", GuideBookPlaceholders.clock(-1), "05:59");
    }
}
