package com.glasstarnight.starwardhearth.client.book;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * 星引手记正文的折行纯逻辑（不依赖 Minecraft 字体）。
 *
 * <p><b>为什么不用 {@code Font#split}</b>：原版按半角空格把文本切成「单词」，
 * 连续汉字中间没有空格，整句会被当成一个超长单词。遇到「2 级及以上的星引…」
 * 这类中英 / 数字混排时，空格前的短词留在上一行，后面的整句汉字被先挪行再硬切，
 * 结果第一行只剩一个「2」。手记正文大量使用数字与汉字的半角空格，必须自己折行：
 * 汉字逐字可断，西文单词仍按空格成组、只有单个词比整行还宽才硬切。宽度由调用方
 * 传入（生产里是 {@code Font#width}），这样这段逻辑能在裸 JVM 里断言。</p>
 *
 * <p>换行符 {@code \n} 强制换行，连续两个换行保留一个空行；行首 / 行尾的空格会被丢弃。
 * 合法宽度为 {@code maxWidth > 0}，传入更小的值时分字成行也不会死循环。</p>
 */
public final class GuideBookWrap {

    /** 纯逻辑工具类，禁止实例化。 */
    private GuideBookWrap() {
    }

    /**
     * 把一段文本按像素宽度折行。
     *
     * @param text     替换占位符后的纯文本（可含 {@code \n}）
     * @param maxWidth 每行允许的最大像素宽
     * @param widthOf  量宽函数（生产传 {@code font::width}，测试传按字符模拟的函数）
     * @return 每一行的文本；空文本返回空列表
     */
    public static List<String> wrap(String text, int maxWidth, ToIntFunction<String> widthOf) {
        if (text.isEmpty()) {
            return List.of();
        }
        List<String> lines = new ArrayList<>();
        // limit = -1：保留结尾空段，使文本末尾的 '\n' 也画出一个空行
        for (String paragraph : text.split("\n", -1)) {
            layoutParagraph(paragraph, maxWidth, widthOf, lines);
        }
        return lines;
    }

    /**
     * 排一个段落（不含 {@code \n}；空段落输出一个空行）。
     *
     * <p>为什么按这个顺序分类：先判空格（它是行内分隔、行尾丢弃），再判汉字
     * （每个字都是一个可断点），剩下的非空格非汉字连续串才是西文单词——西文单词
     * 要成组，不能按字随便切断。</p>
     */
    private static void layoutParagraph(String paragraph, int maxWidth, ToIntFunction<String> widthOf,
                                        List<String> out) {
        Line line = new Line();
        if (paragraph.isEmpty()) {
            // 空段落保留为一行，否则「\n\n」的段落间距会丢失
            out.add("");
            return;
        }
        StringBuilder word = new StringBuilder();
        int i = 0;
        while (i < paragraph.length()) {
            int cp = paragraph.codePointAt(i);
            int cpLength = Character.charCount(cp);
            String piece = paragraph.substring(i, i + cpLength);
            i += cpLength;
            if (isBreakSpace(cp)) {
                // 先把正在累积的西文词放出去，空格交给下一个实词决定要不要留在行内
                if (word.length() > 0) {
                    place(line, word.toString(), widthOf.applyAsInt(word.toString()), maxWidth, widthOf, out);
                    word.setLength(0);
                }
                line.pendingSpace.append(piece);
            } else if (isWideChar(cp)) {
                if (word.length() > 0) {
                    place(line, word.toString(), widthOf.applyAsInt(word.toString()), maxWidth, widthOf, out);
                    word.setLength(0);
                }
                // 汉字 / 中文标点：单字成组，任意字之间都可断行
                place(line, piece, widthOf.applyAsInt(piece), maxWidth, widthOf, out);
            } else {
                word.append(piece);
            }
        }
        if (word.length() > 0) {
            place(line, word.toString(), widthOf.applyAsInt(word.toString()), maxWidth, widthOf, out);
        }
        flush(line, out);
    }

    /**
     * 把一个不可再按语义拆分的单元（单个汉字或一个西文单词）放进当前行。
     *
     * @param line      当前行状态
     * @param token     单元文本
     * @param tokenWidth 单元宽度
     * @param maxWidth  每行允许宽
     * @param widthOf   量宽函数（硬切超长词时逐字量）
     * @param out       已完成的输出行
     */
    private static void place(Line line, String token, int tokenWidth, int maxWidth,
                              ToIntFunction<String> widthOf, List<String> out) {
        // 行首不留前导空格；行内空格保留在唯一的词间位置
        if (line.text.length() == 0) {
            line.pendingSpace.setLength(0);
        }
        int spaceWidth = line.pendingSpace.length() == 0 ? 0 : widthOf.applyAsInt(line.pendingSpace.toString());
        if (line.text.length() > 0 && line.width + spaceWidth + tokenWidth > maxWidth) {
            // 放不下整词：先换行；空格不留在行尾，下一行也不继承
            flush(line, out);
        }
        if (line.text.length() > 0) {
            line.text.append(line.pendingSpace);
            line.width += spaceWidth;
        }
        line.pendingSpace.setLength(0);
        if (tokenWidth <= maxWidth) {
            line.text.append(token);
            line.width += tokenWidth;
            return;
        }
        // 单个单元比整行还宽（超长西文单词等）：只能逐字硬切；至少落一个字，宽度再小也不死循环
        int j = 0;
        while (j < token.length()) {
            int cp = token.codePointAt(j);
            int cpLength = Character.charCount(cp);
            String piece = token.substring(j, j + cpLength);
            j += cpLength;
            int pieceWidth = widthOf.applyAsInt(piece);
            if (line.text.length() > 0 && line.width + pieceWidth > maxWidth) {
                flush(line, out);
            }
            line.text.append(piece);
            line.width += pieceWidth;
        }
    }

    /**
     * 收尾当前行并清空行状态（行尾空格不写出）。
     */
    private static void flush(Line line, List<String> out) {
        out.add(line.text.toString());
        line.text.setLength(0);
        line.width = 0;
        line.pendingSpace.setLength(0);
    }

    /**
     * 可断行空格判定：半角空格与各种 Unicode 空白（含全角空格）。
     * 为什么要单独判：空白是词边界而不是正文，行首 / 行尾都不画它。
     */
    private static boolean isBreakSpace(int cp) {
        return cp == ' ' || Character.isWhitespace(cp);
    }

    /**
     * 宽字符判定：汉字 / 假名 / 谚文 / 中文标点与全角形式。
     * 为什么这些要逐字断：它们本身没有空格分词，原版把整串当一个单词才会排队。
     */
    private static boolean isWideChar(int cp) {
        return (cp >= 0x2E80 && cp <= 0x9FFF)   // 汉字、假名、注音、CJK 标点
                || (cp >= 0xAC00 && cp <= 0xD7AF)   // 谚文音节
                || (cp >= 0xF900 && cp <= 0xFAFF)   // 兼容汉字
                || (cp >= 0xFE30 && cp <= 0xFE4F)   // 兼容形式 / 竖排标点
                || (cp >= 0xFF00 && cp <= 0xFFEF)   // 全角 / 半角形式
                || (cp >= 0x20000 && cp <= 0x2FA1F); // 扩展 B 及以后的汉字
    }

    /** 当前正在排的行（内容、宽度与待定的词间空格）。 */
    private static final class Line {
        /** 已确定写进本行的文字（不含待定空格）。 */
        private final StringBuilder text = new StringBuilder();

        /** 已确定写进本行的宽度。 */
        private int width;

        /** 待在下一个实词前决定的空格（行首 / 行尾会丢弃）。 */
        private final StringBuilder pendingSpace = new StringBuilder();
    }
}
