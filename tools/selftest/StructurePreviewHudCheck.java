import com.glasstarnight.starwardhearth.client.StructurePreviewHudRender;
import com.glasstarnight.starwardhearth.network.StructurePreviewMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 结构预览材料 HUD 绘制调度（{@link StructurePreviewHudRender}）的断言：用记录型绘制接口锁住
 * 面板位置 / 背景与边框 / 标题与序号 / 副标题状态 / 进度条 / 截断提示 / 展开行与折叠提示。
 *
 * <p>{@link StructurePreviewHudRender} 不碰 {@code GuiGraphics} / 真实字体：测试用固定行高与
 * 固定文本宽度的记录型 {@code Surface} 代替。带图标的材料行需要 {@code ItemStack}（会触发
 * 注册表初始化），本组只构造无图标行；标题行图标由接口单独记录坐标，不构造物品栈。真实字体
 * 度量、图标像素与最终观感仍需作者在 IDEA {@code runClient} 按 ManualQA 抽查。</p>
 */
final class StructurePreviewHudCheck {

    /** 测试里所有文本组件统一按这个宽度（逻辑像素）计算。 */
    private static final int TEXT_WIDTH = 20;

    /** 测试里的字高。 */
    private static final int TEXT_HEIGHT = 9;

    private static final int BACKGROUND = 0xF0100010;
    private static final int BORDER = 0x505000FF;
    private static final int TITLE = 0xFFFFFFFF;
    private static final int ITEM = 0xFFE0E0E0;
    private static final int MUTED = 0xFFAAAAAA;
    private static final int POSITIVE = 0xFF55FF55;
    private static final int NEGATIVE = 0xFFFF5555;
    private static final int BAR_TRACK = 0x40FFFFFF;
    private static final int BAR_FILL = 0xFFFFD479;

    private StructurePreviewHudCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        standingPanel();
        expandedPanel();
        unresolved();
        completeStates();
        widthClamps();
    }

    /** 站立：两行头部 + 进度条 + 提示「蹲下看材料」，不画材料清单。 */
    private static void standingPanel() {
        StructurePreviewMessage.Header header = new StructurePreviewMessage.Header(1, 3, 2, 3, 5, false);
        StructurePreviewHudRender.Panel panel = new StructurePreviewHudRender.Panel(
                List.of(row("stone", 2), row("dirt", 1)), 0, 0, 5, 2, false, false, header);
        RecordingSurface surface = new RecordingSurface(TEXT_HEIGHT, TEXT_WIDTH);

        StructurePreviewHudRender.draw(surface, panel, 400, 300, false);

        List<String> expected = List.of(
                fill(320, 127, 396, 172, BACKGROUND),
                fill(320, 127, 396, 128, BORDER),
                fill(320, 171, 396, 172, BORDER),
                fill(320, 127, 321, 172, BORDER),
                fill(395, 127, 396, 172, BORDER),
                titleIcon(324, 131),
                text(344, 134, TITLE, true),
                text(372, 134, MUTED, true),
                text(324, 151, MUTED, true),
                text(372, 151, MUTED, true),
                fill(324, 165, 392, 168, BAR_TRACK),
                fill(324, 165, 365, 168, BAR_FILL));
        Check.eq("站立面板调用序列（框 / 标题 / 状态 / 进度条）", surface.events, expected);
        Check.eq("站立时不画材料清单（无折叠提示）", surface.drawn.size(), 4);
        Check.eq("状态文本可用宽度（扣掉提示）", surface.fitWidths, List.of(40));
        Check.eq("副标题状态 key", translatable(surface.drawn.get(2)).getKey(),
                "hud.starwardhearth.preview.status");
        Check.eq("副标题状态参数 0 = 等级", translatable(surface.drawn.get(2)).getArgs()[0], 2);
        Check.eq("副标题状态参数 1 = 还差几格", translatable(surface.drawn.get(2)).getArgs()[1], 2);
        Check.eq("副标题行尾提示 key", translatable(surface.drawn.get(3)).getKey(),
                "hud.starwardhearth.preview.detail_hint");
        Check.isTrue("无图标行 hasIcon 为 false", !row("stone", 1).hasIcon());
    }

    /** 展开：材料清单 + 截断说明 + 折叠提示，且不再画「蹲下看材料」。 */
    private static void expandedPanel() {
        StructurePreviewMessage.Header header = new StructurePreviewMessage.Header(1, 3, 2, 3, 5, true);
        StructurePreviewHudRender.Panel panel = new StructurePreviewHudRender.Panel(
                List.of(row("a", 2), row("b", 1)), 1, 4, 128, 2, true, false, header);
        RecordingSurface surface = new RecordingSurface(TEXT_HEIGHT, TEXT_WIDTH);

        StructurePreviewHudRender.draw(surface, panel, 400, 300, true);

        List<String> expected = List.of(
                fill(320, 93, 396, 206, BACKGROUND),
                fill(320, 93, 396, 94, BORDER),
                fill(320, 205, 396, 206, BORDER),
                fill(320, 93, 321, 206, BORDER),
                fill(395, 93, 396, 206, BORDER),
                titleIcon(324, 97),
                text(344, 100, TITLE, true),
                text(372, 100, MUTED, true),
                text(324, 117, MUTED, true),
                fill(324, 131, 392, 134, BAR_TRACK),
                fill(324, 131, 365, 134, BAR_FILL),
                text(324, 138, MUTED, true),
                text(324, 155, ITEM, true),
                text(324, 172, ITEM, true),
                text(324, 189, MUTED, true));
        Check.eq("展开面板调用序列（截断 + 两行材料 + 折叠提示）", surface.events, expected);
        Check.eq("状态 / 截断 / 两行材料的截断宽度", surface.fitWidths, List.of(68, 68, 68, 68));
        Check.eq("展开时绘制组件数（无蹲下提示）", surface.drawn.size(), 7);
        Check.eq("截断说明 key", translatable(surface.drawn.get(3)).getKey(),
                "hud.starwardhearth.preview.truncated");
        Check.eq("截断说明参数 = 收到条目数", translatable(surface.drawn.get(3)).getArgs()[0], 128);
        Check.eq("折叠提示 key", translatable(surface.drawn.get(6)).getKey(),
                "hud.starwardhearth.preview.more");
        Check.eq("折叠提示参数 0 = 隐藏分组数", translatable(surface.drawn.get(6)).getArgs()[0], 1);
        Check.eq("折叠提示参数 1 = 隐藏格数", translatable(surface.drawn.get(6)).getArgs()[1], 4);
        Check.isTrue("展开时折行高度按实际行数增加（框底 206）", surface.events.get(0)
                .equals(fill(320, 93, 396, 206, BACKGROUND)));
    }

    /** 认不出（服务端发了条目但客户端一个候选都还原不出来）：只画头部两行与标题。 */
    private static void unresolved() {
        StructurePreviewMessage.Header header = new StructurePreviewMessage.Header(0, 0, 0, 0, 0, false);
        StructurePreviewHudRender.Panel panel = new StructurePreviewHudRender.Panel(
                List.of(), 0, 0, 5, 2, false, true, header);
        RecordingSurface surface = new RecordingSurface(TEXT_HEIGHT, TEXT_WIDTH);

        StructurePreviewHudRender.draw(surface, panel, 400, 300, false);

        List<String> expected = List.of(
                fill(348, 129, 396, 170, BACKGROUND),
                fill(348, 129, 396, 130, BORDER),
                fill(348, 169, 396, 170, BORDER),
                fill(348, 129, 349, 170, BORDER),
                fill(395, 129, 396, 170, BORDER),
                titleIcon(352, 133),
                text(372, 136, TITLE, true),
                text(352, 153, NEGATIVE, true));
        Check.eq("认不出面板：无序号 / 无进度条 / 无提示", surface.events, expected);
        Check.eq("认不出文本 key", translatable(surface.drawn.get(1)).getKey(),
                "hud.starwardhearth.preview.unresolved");
        Check.eq("认不出文本带负向色", surface.events.get(7), text(352, 153, NEGATIVE, true));
    }

    /** 完成状态：无进度条（parts=0）与有进度条（parts>0）两种文案分支。 */
    private static void completeStates() {
        StructurePreviewMessage.Header emptyHeader = new StructurePreviewMessage.Header(0, 0, 0, 0, 0, false);
        StructurePreviewHudRender.Panel idle = new StructurePreviewHudRender.Panel(
                List.of(), 0, 0, 0, 0, false, false, emptyHeader);
        RecordingSurface idleSurface = new RecordingSurface(TEXT_HEIGHT, TEXT_WIDTH);
        StructurePreviewHudRender.draw(idleSurface, idle, 400, 300, false);
        Check.eq("完成（无等级 / 无进度条）文案 key",
                translatable(idleSurface.drawn.get(1)).getKey(), "hud.starwardhearth.preview.complete");
        Check.eq("完成（无等级）用正向色", idleSurface.events.get(7), text(352, 153, POSITIVE, true));
        Check.eq("完成时状态文本也走截断接口", idleSurface.fitWidths, List.of(40));

        StructurePreviewMessage.Header doneHeader = new StructurePreviewMessage.Header(1, 3, 2, 5, 5, false);
        StructurePreviewHudRender.Panel done = new StructurePreviewHudRender.Panel(
                List.of(row("stone", 0)), 0, 0, 5, 0, false, false, doneHeader);
        RecordingSurface doneSurface = new RecordingSurface(TEXT_HEIGHT, TEXT_WIDTH);
        StructurePreviewHudRender.draw(doneSurface, done, 400, 300, false);
        Check.eq("完成（有等级 / 满进度条）文案 key",
                translatable(doneSurface.drawn.get(2)).getKey(),
                "hud.starwardhearth.preview.status_complete");
        Check.eq("完成（有等级）状态参数 = 等级",
                translatable(doneSurface.drawn.get(2)).getArgs()[0], 2);
        Check.eq("完成（有等级）用正向色", doneSurface.events.get(8), text(324, 151, POSITIVE, true));
        Check.eq("满进度条填充宽度 = 轨道宽度",
                doneSurface.events.get(11), fill(324, 165, 392, 168, BAR_FILL));
    }

    /** 宽度夹取：面板不超过最大宽度，也不能溢出窄窗口。 */
    private static void widthClamps() {
        StructurePreviewMessage.Header header = new StructurePreviewMessage.Header(1, 3, 2, 3, 5, false);
        StructurePreviewHudRender.Panel panel = new StructurePreviewHudRender.Panel(
                List.of(row("stone", 2), row("dirt", 1)), 0, 0, 5, 2, false, false, header);

        RecordingSurface narrow = new RecordingSurface(TEXT_HEIGHT, TEXT_WIDTH);
        StructurePreviewHudRender.draw(narrow, panel, 80, 100, false);
        List<String> narrowExpected = List.of(
                fill(4, 27, 76, 72, BACKGROUND),
                fill(4, 27, 76, 28, BORDER),
                fill(4, 71, 76, 72, BORDER),
                fill(4, 27, 5, 72, BORDER),
                fill(75, 27, 76, 72, BORDER),
                titleIcon(8, 31),
                text(28, 34, TITLE, true),
                text(52, 34, MUTED, true),
                text(8, 51, MUTED, true),
                text(52, 51, MUTED, true),
                fill(8, 65, 72, 68, BAR_TRACK),
                fill(8, 65, 46, 68, BAR_FILL));
        Check.eq("窄窗口（80x100）面板夹回屏内且进度条随之收缩", narrow.events, narrowExpected);
        Check.eq("窄窗口下状态文本仍扣掉提示宽度", narrow.fitWidths, List.of(36));

        RecordingSurface wide = new RecordingSurface(TEXT_HEIGHT, 500);
        StructurePreviewHudRender.draw(wide, panel, 400, 300, false);
        Check.eq("超宽内容夹到最大宽度 190（x = 206）", wide.events.get(0),
                fill(206, 127, 396, 172, BACKGROUND));
    }

    /**
     * 构造一条无图标材料行（不构造 {@code ItemStack}）。
     *
     * @param label 行标签文本
     * @param count 还差几格
     * @return 材料行
     */
    private static StructurePreviewHudRender.MaterialRow row(String label, int count) {
        return new StructurePreviewHudRender.MaterialRow(null, Component.literal(label), count);
    }

    /**
     * 取组件的翻译内容（供断言 key / 参数）。
     *
     * @param component 组件
     * @return 翻译内容
     */
    private static TranslatableContents translatable(Component component) {
        return (TranslatableContents) component.getContents();
    }

    /** 构造 fill 调用记录。 */
    private static String fill(int x1, int y1, int x2, int y2, int color) {
        return "fill(" + x1 + "," + y1 + "," + x2 + "," + y2 + "," + Integer.toHexString(color) + ")";
    }

    /** 构造文本绘制记录。 */
    private static String text(int x, int y, int color, boolean shadow) {
        return "text(" + x + "," + y + "," + Integer.toHexString(color) + "," + shadow + ")";
    }

    /** 构造标题图标绘制记录。 */
    private static String titleIcon(int x, int y) {
        return "titleIcon(" + x + "," + y + ")";
    }

    /** 记录型绘制接口：固定字高 / 固定文本宽度，只记调用，不碰 GPU / 字体 / 物品栈。 */
    private static final class RecordingSurface implements StructurePreviewHudRender.Surface {

        /** 模拟字高。 */
        private final int textHeight;

        /** 所有文本组件的固定宽度。 */
        private final int textWidth;

        /** 除文本外的调用序列（fill / titleIcon / item）。 */
        private final List<String> events = new ArrayList<>();

        /** 收到 drawText 的组件（含文本占位事件已并入 events）。 */
        private final List<Component> drawn = new ArrayList<>();

        /** 每次 fit 传入的最大宽度。 */
        private final List<Integer> fitWidths = new ArrayList<>();

        RecordingSurface(int textHeight, int textWidth) {
            this.textHeight = textHeight;
            this.textWidth = textWidth;
        }

        @Override
        public int textHeight() {
            return this.textHeight;
        }

        @Override
        public int width(Component text) {
            return this.textWidth;
        }

        @Override
        public Component fit(Component text, int maxWidth) {
            this.fitWidths.add(maxWidth);
            return text;
        }

        @Override
        public void fill(int x1, int y1, int x2, int y2, int color) {
            this.events.add(StructurePreviewHudCheck.fill(x1, y1, x2, y2, color));
        }

        @Override
        public void renderTitleIcon(int x, int y) {
            this.events.add(StructurePreviewHudCheck.titleIcon(x, y));
        }

        @Override
        public void renderItem(ItemStack icon, int x, int y) {
            this.events.add("item(" + x + "," + y + ")");
        }

        @Override
        public void drawText(Component text, int x, int y, int color, boolean shadow) {
            this.drawn.add(text);
            this.events.add(StructurePreviewHudCheck.text(x, y, color, shadow));
        }
    }
}
