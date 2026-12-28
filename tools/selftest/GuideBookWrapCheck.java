import com.glasstarnight.starwardhearth.client.book.GuideBookWrap;

import java.util.List;

/**
 * 手记折行纯逻辑（{@link GuideBookWrap}）的断言。
 *
 * <p>之前手记用原版 {@code Font#split} 折行：原版按半角空格分词，连续汉字被当成
 * 一个长词，「2 级及以上…」会变成第一行只有「2」。这里用固定字宽在裸 JVM 里锁定
 * 「汉字逐字可断、西文按词、超长词硬切、换行符保留空行」这几条，避免退回到原版行为。</p>
 */
final class GuideBookWrapCheck {

    private GuideBookWrapCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        chineseWithNumberSpace();
        englishWordsStayWhole();
        longWordHardCut();
        forcedNewlines();
        leadingSpaceDropped();
        mixedWithoutSpace();
        emptyText();
    }

    /** 模拟字宽：空格 4、宽字符 9、其余 6（只用于锁定折行决策，不追求真实字体像素）。 */
    private static int width(String text) {
        int total = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            total += cp == ' ' ? 4 : isWide(cp) ? 9 : 6;
        }
        return total;
    }

    private static boolean isWide(int cp) {
        return (cp >= 0x2E80 && cp <= 0x9FFF)
                || (cp >= 0xAC00 && cp <= 0xD7AF)
                || (cp >= 0xF900 && cp <= 0xFAFF)
                || (cp >= 0xFE30 && cp <= 0xFE4F)
                || (cp >= 0xFF00 && cp <= 0xFFEF)
                || (cp >= 0x20000 && cp <= 0x2FA1F);
    }

    /** 回归用例：数字后面跟空格再跟长汉字串，不能把数字挤成单独一行。 */
    private static void chineseWithNumberSpace() {
        String text = "2 级及以上的星引，会在星核周围撑起一片「星引领域」。领域之内：";
        List<String> lines = GuideBookWrap.wrap(text, 108, GuideBookWrapCheck::width);
        Check.eq("数字与汉字同行：首行是 2 + 汉字而不是只有 2",
                lines.get(0), "2 级及以上的星引，会在");
        Check.eq("折行不丢字（去掉空格后与原文一致）",
                String.join("", lines).replace(" ", ""), text.replace(" ", ""));
        Check.isTrue("每一行都不超过最大宽度", lines.stream().allMatch(l -> width(l) <= 108));
    }

    /** 西文仍按空格成词，不能把单词拦腰切开。 */
    private static void englishWordsStayWhole() {
        String text = "The quick brown fox jumps over the lazy dog";
        List<String> lines = GuideBookWrap.wrap(text, 60, GuideBookWrapCheck::width);
        Check.eq("英文首行按词折行", lines.get(0), "The quick");
        Check.eq("英文行用空格拼回原文", String.join(" ", lines), text);
    }

    /** 单个词比整行还宽时只能逐字硬切，且要切完、不吞字。 */
    private static void longWordHardCut() {
        Check.eq("超长英文单词逐字硬切",
                GuideBookWrap.wrap("abcdefghijklmnop", 30, GuideBookWrapCheck::width),
                List.of("abcde", "fghij", "klmno", "p"));
    }

    /** 手工换行要保留，连续两个换行保留一个空行。 */
    private static void forcedNewlines() {
        Check.eq("\\n 强制换行、\\n\\n 保留空行",
                GuideBookWrap.wrap("第一段\n\n第二段", 1000, GuideBookWrapCheck::width),
                List.of("第一段", "", "第二段"));
    }

    /** 行首空格丢弃，避免缩进式空格占掉宽度。 */
    private static void leadingSpaceDropped() {
        Check.eq("行首空格不写出",
                GuideBookWrap.wrap("  缩进后", 100, GuideBookWrapCheck::width),
                List.of("缩进后"));
    }

    /** 中英文紧挨着（没有空格）时，汉字依然是可断点。 */
    private static void mixedWithoutSpace() {
        Check.eq("无空格中英混排按字断行",
                GuideBookWrap.wrap("等级2级以上", 30, GuideBookWrapCheck::width),
                List.of("等级2", "级以上"));
    }

    /** 空文本返回空列表，与原先 Font#split 的高度口径一致。 */
    private static void emptyText() {
        Check.eq("空文本返回空列表",
                GuideBookWrap.wrap("", 100, GuideBookWrapCheck::width),
                List.of());
    }
}
