package com.glasstarnight.starwardhearth.client.config;

import com.glasstarnight.starwardhearth.Config;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;

/**
 * 流星坠落「细化配置」编辑界面（配置界面里“编辑配置”按钮的子屏）。
 *
 * <p>视觉与交互风格沿用 {@code RenameStarScreen} 的原版极简路线：半透明遮罩 +
 * 原版 {@link EditBox} / {@link Button}，不自绘面板。布局为左右两栏——</p>
 * <ul>
 *     <li><b>顶部</b>：居中标题，右侧灰色小字显示当前行数（有未保存修改时变琥珀色）；</li>
 *     <li><b>左栏（约 70%）</b>：地点条目输入框，每行右侧一枚“删除”按钮；</li>
 *     <li><b>右栏（约 30%）</b>：只读参数说明（参数名、范围与覆盖含义），按栏宽自动换行；</li>
 *     <li><b>左下角</b>：“返回”（有未保存修改时先变“返回（未保存）”，再点变“确认放弃？”，
 *         第二次才真的退出）；</li>
 *     <li><b>右下角</b>：“添加”“保存”与“选群系…”（打开群系选择器，把选中的群系追加到当前行；
 *         只在进入世界后显示，窄窗口时也会自动隐藏，避免按钮挤成一团）。</li>
 * </ul>
 *
 * <p>编辑模型非常朴素：地点清单就是一组字符串（每条 {@code 维度ID=群系1,群系2}，
 * 群系可为 {@code *}；行尾可用分号追加 {@code window=起:止} / {@code chance=百分比} /
 * {@code rolls=次数} / {@code cooldown=秒} / {@code radius=格} 按维度覆盖节奏），
 * 本界面把它展开成若干行输入框；“保存”把所有非空行写回配置
 * （{@code Config#setMeteorVenues}，解析失败的行在写回时被跳过并记日志）。</p>
 *
 * <p>为什么不用下拉框选维度 / 群系：维度数量在启动后才知道（其它模组会加维度），
 * 群系数量更多且随数据包变化，而“按行编辑文本”与 toml 文件里的写法一一对应，
 * 玩家从 wiki 抄 ID 过来就能用，也是本项目配置文件一贯的直给风格。</p>
 */
public class MeteorVenuesScreen extends Screen {

    /** 行高：输入框高度 + 行间距。 */
    private static final int ROW_HEIGHT = 24;

    /** 输入框 / 按钮高度（GUI 像素）。 */
    private static final int FIELD_HEIGHT = 20;

    /** 可视区最多显示的行数：由中间区域的可用高度动态决定（见 {@link #visibleRows()}）。 */
    private static final int MIN_VISIBLE_ROWS = 1;

    /** 每行“删除”按钮宽度（GUI 像素）。 */
    private static final int REMOVE_WIDTH = 40;

    /** 左下角“返回”按钮宽度：要放得下“返回（未保存）”与“确认放弃？”。 */
    private static final int BACK_WIDTH = 104;

    /** 右下角“添加”“保存”按钮宽度。 */
    private static final int ACTION_WIDTH = 64;

    /** 翻页按钮宽度。 */
    private static final int PAGING_WIDTH = 20;

    /** 左右两栏之间的间距。 */
    private static final int GAP = 12;

    /** 标题颜色（原版白）。 */
    private static final int TITLE_COLOR = 0xFFFFFF;

    /** 说明文字颜色（原版灰）。 */
    private static final int LABEL_COLOR = 0xA0A0A0;

    /** 有未保存修改时的提示色（琥珀），用在标题右侧的行数与返回按钮状态上。 */
    private static final int DIRTY_COLOR = 0xFFB060;

    /** 打开本界面之前的界面（关闭 / 保存后返回那里）。 */
    private final Screen parent;

    /** 编辑中的行文本（与 {@link #fields} 一一对应；rebuild 之间靠它保住输入内容）。 */
    private final List<String> entries;

    /** 打开界面时（或最近一次保存后）的已保存快照，用于判断“是否有未保存修改”。 */
    private List<String> initialEntries;

    /** 每行的输入框（与 {@link #entries} 一一对应）。 */
    private final List<EditBox> fields = new ArrayList<>();

    /** 每行的删除按钮（与 {@link #fields} 一一对应，仅供布局对齐使用）。 */
    private final List<Button> removeButtons = new ArrayList<>();

    /** 当前可视区首行索引（翻页用）。 */
    private int rowOffset = 0;

    /** 最近一次聚焦的条目行：“选群系…”把 ID 追加到这一行；没有焦点时用最后一行。 */
    private int focusedRow = 0;

    /** 返回按钮是否已进入“确认放弃”阶段：第一次点只提示，第二次才真的关闭。 */
    private boolean confirmDiscard = false;

    /**
     * 构造编辑界面。
     *
     * @param parent 打开本界面的界面（通常就是配置界面），关闭后返回
     */
    public MeteorVenuesScreen(Screen parent) {
        super(Component.translatable("screen.starwardhearth.meteor.venues.title"));
        this.parent = parent;
        // 从配置取当前清单的副本（编辑过程中的增删都作用在这份副本上）
        this.entries = new ArrayList<>(Config.meteorVenueEntryList());
        // 已保存快照统一做“去空白行 + trim”，这样只在行尾多敲了空格不会被当成修改
        this.initialEntries = this.cleanedEntries();
    }

    /*
     * ======================== 布局计算 ========================
     * 面板整体居中；左栏占 70% 放条目，右栏占剩余宽度放参数说明。
     * 所有坐标都按当前 GUI 尺寸实时算，窗口缩放后 rebuildWidgets 会重新布局。
     */

    /** 整个面板宽度：留出左右边距，超宽屏上不超过 560。 */
    private int panelWidth() {
        return Math.min(this.width - 24, 560);
    }

    /** 面板左边界。 */
    private int panelLeft() {
        return (this.width - this.panelWidth()) / 2;
    }

    /** 左栏宽度（面板宽度的 70%）。 */
    private int leftWidth() {
        return this.panelWidth() * 70 / 100;
    }

    /** 右栏宽度（剩余 30% 减去栏间距）。 */
    private int rightWidth() {
        return Math.max(1, this.panelWidth() - this.leftWidth() - GAP);
    }

    /** 右栏左边界。 */
    private int rightX() {
        return this.panelLeft() + this.leftWidth() + GAP;
    }

    /** 面板顶部：小窗口里贴顶（12），大窗口里居中偏上。 */
    private int panelTop() {
        return Math.max(12, this.height / 2 - 108);
    }

    /** 左栏格式提示的 y 坐标。 */
    private int hintY() {
        return this.panelTop() + 14;
    }

    /** 条目列表首行的 y 坐标。 */
    private int rowTop() {
        return this.panelTop() + 28;
    }

    /** 条目列表结束后的 y 坐标。 */
    private int listBottom() {
        return this.rowTop() + this.visibleRows() * ROW_HEIGHT;
    }

    /**
     * 中间区域一页能放多少行：由“列表起点到屏幕底部按钮行”的可用高度决定。
     *
     * <p>按钮固定在屏幕最底部，窗口越大中间区域越高、一页行数越多；
     * 这里至少保证 1 行，避免极小窗口算成 0 行。</p>
     *
     * @return 一页行数
     */
    private int visibleRows() {
        int available = this.buttonY() - this.rowTop() - 4;
        return Math.max(MIN_VISIBLE_ROWS, available / ROW_HEIGHT);
    }

    /** 底部按钮行的 y 坐标：固定在屏幕最底部（留 6px 边距）。 */
    private int buttonY() {
        return this.height - 26;
    }

    /** 左栏输入框宽度：占满左栏，右侧留出删除按钮。 */
    private int fieldWidth() {
        return Math.max(60, this.leftWidth() - REMOVE_WIDTH - 4);
    }

    /** 删除按钮的 x 坐标（左栏最右侧）。 */
    private int removeX() {
        return this.panelLeft() + this.leftWidth() - REMOVE_WIDTH;
    }

    /**
     * 构建界面控件：行输入框 + 删除按钮 + 返回 / 翻页 / 添加 / 保存按钮。
     */
    @Override
    protected void init() {
        int rowTop = this.rowTop();

        // 可视区从 rowOffset 开始的 N 行；每行一个输入框 + 一枚删除按钮
        this.fields.clear();
        this.removeButtons.clear();
        for (int visibleIndex = 0; visibleIndex < this.visibleRows(); visibleIndex++) {
            int entryIndex = this.rowOffset + visibleIndex;
            if (entryIndex >= this.entries.size()) {
                break;
            }
            int y = rowTop + visibleIndex * ROW_HEIGHT;
            EditBox field = new EditBox(this.font, this.panelLeft(), y, this.fieldWidth(), FIELD_HEIGHT,
                    Component.translatable("screen.starwardhearth.meteor.venues.field"));
            field.setMaxLength(256);
            field.setValue(this.entries.get(entryIndex));
            // 失焦 / 任意输入时把文本同步回 entries，翻页或增删后重建控件不丢内容；
            // 一旦继续编辑就退出“确认放弃”阶段，避免玩家手滑后仍停留在待确认状态
            field.setResponder(text -> {
                this.entries.set(entryIndex, text);
                this.confirmDiscard = false;
            });
            this.addRenderableWidget(field);
            this.fields.add(field);

            Button remove = Button.builder(Component.translatable("screen.starwardhearth.meteor.venues.remove"),
                            button -> this.removeRow(entryIndex))
                    .bounds(this.removeX(), y, REMOVE_WIDTH, FIELD_HEIGHT)
                    .build();
            this.addRenderableWidget(remove);
            this.removeButtons.add(remove);
        }

        // 底部按钮行：左下“返回”，中间翻页 + “选群系…”，右下“添加”“保存”
        int backWidth = this.backWidth();
        int pagingX = this.panelLeft() + backWidth + 4;
        this.addRenderableWidget(Button.builder(this.backLabel(), button -> this.onClose())
                .bounds(this.panelLeft(), this.buttonY(), backWidth, FIELD_HEIGHT).build());

        // 翻页：行数超出可视区时才显示（滚轮也能翻）
        boolean needsPaging = this.entries.size() > this.visibleRows();
        this.addRenderableWidget(Button.builder(Component.literal("<"),
                        button -> this.page(-1))
                .bounds(pagingX, this.buttonY(), PAGING_WIDTH, FIELD_HEIGHT).build())
                .visible = needsPaging;
        this.addRenderableWidget(Button.builder(Component.literal(">"),
                        button -> this.page(1))
                .bounds(pagingX + PAGING_WIDTH + 2, this.buttonY(), PAGING_WIDTH, FIELD_HEIGHT).build())
                .visible = needsPaging;

        int panelRight = this.panelLeft() + this.panelWidth();
        // “选群系…”只在有世界时出现（主菜单没有群系注册表），并且面板要够宽；
        // 窄窗口优先保证返回 / 添加 / 保存都用得上
        boolean hasWorld = this.minecraft != null && this.minecraft.level != null;
        int pickerWidth = 92;
        int pickerX = pagingX + PAGING_WIDTH * 2 + 8;
        if (hasWorld && pickerX + pickerWidth <= panelRight - ACTION_WIDTH * 2 - 8) {
            this.addRenderableWidget(Button.builder(
                            Component.translatable("screen.starwardhearth.meteor.venues.pick_biome"),
                            button -> this.openBiomePicker())
                    .bounds(pickerX, this.buttonY(), pickerWidth, FIELD_HEIGHT).build());
        }

        // 右下角：添加 / 保存
        this.addRenderableWidget(Button.builder(Component.translatable("screen.starwardhearth.meteor.venues.add"),
                        button -> this.addRow())
                .bounds(panelRight - ACTION_WIDTH * 2 - 4, this.buttonY(), ACTION_WIDTH, FIELD_HEIGHT).build());
        this.addRenderableWidget(Button.builder(Component.translatable("screen.starwardhearth.meteor.venues.save"),
                        button -> this.save())
                .bounds(panelRight - ACTION_WIDTH, this.buttonY(), ACTION_WIDTH, FIELD_HEIGHT).build());
    }

    /**
     * 返回按钮文字：正常 / 有未保存修改 / 已进入确认放弃阶段。
     *
     * @return 按钮显示文本
     */
    private Component backLabel() {
        if (this.confirmDiscard) {
            return Component.translatable("screen.starwardhearth.meteor.venues.back_confirm");
        }
        if (this.isDirty()) {
            return Component.translatable("screen.starwardhearth.meteor.venues.back_unsaved");
        }
        return Component.translatable("screen.starwardhearth.meteor.venues.back");
    }

    /**
     * 返回按钮宽度：要同时放得下“返回（未保存）”与“确认放弃？”两种最长的提示。
     *
     * @return 按钮宽度（GUI 像素）
     */
    private int backWidth() {
        int width = BACK_WIDTH;
        width = Math.max(width, this.font.width(
                Component.translatable("screen.starwardhearth.meteor.venues.back_unsaved")) + 12);
        width = Math.max(width, this.font.width(
                Component.translatable("screen.starwardhearth.meteor.venues.back_confirm")) + 12);
        return Math.min(width, 140);
    }

    /**
     * 判断当前编辑内容与已保存内容是否不同（忽略空行与行尾空白）。
     *
     * @return 有未保存修改返回 {@code true}
     */
    private boolean isDirty() {
        return !this.cleanedEntries().equals(this.initialEntries);
    }

    /**
     * 取“去掉空行并 trim 后”的行列表，保存与脏检查共用这一份口径。
     *
     * @return 清理后的行列表（新副本，调用方可以随意修改）
     */
    private List<String> cleanedEntries() {
        List<String> cleaned = new ArrayList<>(this.entries.size());
        for (String entry : this.entries) {
            String text = entry == null ? "" : entry.trim();
            if (!text.isEmpty()) {
                cleaned.add(text);
            }
        }
        return cleaned;
    }

    /**
     * 追加一行空条目（保留当前输入后重建控件）。
     *
     * <p>新行默认用玩家当前维度（{@code 维度=*}），在哪个维度打开配置就加哪个维度，
     * 不用先把 ID 抄一遍再改。</p>
     */
    private void addRow() {
        this.entries.add(this.currentDimensionId() + "=*");
        this.confirmDiscard = false;
        // 新行加在清单末尾时自动翻到最后一页，让玩家立刻看到它
        this.clampOffset();
        if (this.entries.size() > this.visibleRows()) {
            this.rowOffset = this.entries.size() - this.visibleRows();
        }
        this.rebuildWidgets();
    }

    /**
     * 删除指定行（保留其余输入后重建控件）。
     *
     * @param index 行索引
     */
    private void removeRow(int index) {
        if (index < 0 || index >= this.entries.size()) {
            return;
        }
        this.entries.remove(index);
        this.confirmDiscard = false;
        this.clampOffset();
        this.rebuildWidgets();
    }

    /**
     * 翻页：{@code direction} 为 +1 向下、-1 向上，越界自动收拢。
     *
     * @param direction 方向
     */
    private void page(int direction) {
        this.rowOffset += direction;
        this.clampOffset();
        this.rebuildWidgets();
    }

    /**
     * 把可视区起点收回到合法范围内（删除 / 翻页后调用）。
     */
    private void clampOffset() {
        int maxOffset = Math.max(0, this.entries.size() - this.visibleRows());
        this.rowOffset = Math.min(Math.max(this.rowOffset, 0), maxOffset);
    }

    /**
     * 打开群系选择器：选中的群系会追加到“当前聚焦行”（没有聚焦时用最后一行）。
     */
    private void openBiomePicker() {
        this.minecraft.setScreen(new BiomePickerScreen(this, biome -> this.appendBiomeToRow(this.focusedRow, biome)));
    }

    /**
     * 把群系 ID 追加到指定行；清单为空时新建一行（维度取玩家当前维度）。
     *
     * <p>只改 {@code =} 后面的群系列表，行尾已有的参数覆盖段（{@code ;window=...} 等）
     * 原样保留；原行是 {@code *}（全群系）时替换成这个具体群系——玩家明确点了某个群系，
     * 显然是想从“全部”收窄到“指定”。</p>
     *
     * @param row   目标行索引
     * @param biome 群系 ID
     */
    private void appendBiomeToRow(int row, ResourceLocation biome) {
        if (this.entries.isEmpty()) {
            this.entries.add(this.currentDimensionId() + "=" + biome);
            this.confirmDiscard = false;
            this.rebuildWidgets();
            return;
        }
        int index = Math.max(0, Math.min(row, this.entries.size() - 1));
        String line = this.entries.get(index);
        int separator = line.indexOf('=');
        String dimension = separator > 0 ? line.substring(0, separator).trim() : this.currentDimensionId();
        String rest = separator > 0 ? line.substring(separator + 1).trim() : "";
        int semicolon = rest.indexOf(';');
        // 拆出群系段与参数段，只改群系段
        String biomePart = semicolon >= 0 ? rest.substring(0, semicolon).trim() : rest;
        String parameters = semicolon >= 0 ? rest.substring(semicolon) : "";
        List<String> biomes = new ArrayList<>();
        if (!biomePart.isEmpty() && !biomePart.equals("*")) {
            for (String part : biomePart.split(",")) {
                String id = part.trim();
                if (!id.isEmpty()) {
                    biomes.add(id);
                }
            }
        }
        String biomeId = biome.toString();
        if (biomes.contains(biomeId)) {
            return;
        }
        biomes.add(biomeId);
        this.entries.set(index, dimension + "=" + String.join(",", biomes) + parameters);
        this.confirmDiscard = false;
        this.rebuildWidgets();
    }

    /**
     * 取玩家当前维度的 ID（新建条目时用作维度段）。
     *
     * @return 维度 ID 字符串；拿不到时退回主世界
     */
    private String currentDimensionId() {
        if (this.minecraft != null && this.minecraft.level != null) {
            return this.minecraft.level.dimension().location().toString();
        }
        return "minecraft:overworld";
    }

    /**
     * 保存：收集所有非空行写回配置（写回前 Config 会解析并缓存成规则表），
     * 同步已保存快照后返回上一个界面。
     */
    private void save() {
        List<String> updated = this.cleanedEntries();
        Config.setMeteorVenues(updated);
        this.initialEntries = List.copyOf(updated);
        this.entries.clear();
        this.entries.addAll(updated);
        this.confirmDiscard = false;
        this.minecraft.setScreen(this.parent);
    }

    /**
     * 返回 / ESC：有未保存修改时第一次只把按钮切到“确认放弃？”，第二次才真的退出。
     *
     * <p>保存操作走 {@link #save()} 并直接切屏，不会经过这里；所以这里只要判断
     * “是否脏”与“是否已进入确认阶段”即可。</p>
     */
    @Override
    public void onClose() {
        if (!this.confirmDiscard && this.isDirty()) {
            this.confirmDiscard = true;
            this.rebuildWidgets();
            return;
        }
        this.minecraft.setScreen(this.parent);
    }

    /**
     * 滚轮翻页：行数超出可视区时滚动清单。
     */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (this.entries.size() > this.visibleRows()) {
            int before = this.rowOffset;
            this.rowOffset += delta > 0 ? -1 : 1;
            this.clampOffset();
            if (this.rowOffset != before) {
                this.rebuildWidgets();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    /**
     * 键盘：回车保存，其余交给父类（ESC 走 {@link #onClose()} 的未保存确认流程）。
     */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            this.save();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /**
     * 绘制：标题 + 行数 + 左栏格式提示 + 右栏参数说明 + 空列表提示。
     */
    @Override
    public void render(@Nonnull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);

        int panelLeft = this.panelLeft();
        int panelTop = this.panelTop();
        int panelRight = panelLeft + this.panelWidth();

        // 顶部标题居中
        graphics.drawCenteredString(this.font, this.title, this.width / 2, panelTop, TITLE_COLOR);

        // 标题右侧：行数（有未保存修改时整条变琥珀色，作为“未保存”的常驻提示）
        if (!this.entries.isEmpty()) {
            Component count = Component.translatable("screen.starwardhearth.meteor.venues.count",
                    this.firstVisible(), this.lastVisible(), this.entries.size());
            graphics.drawString(this.font, count, panelRight - this.font.width(count),
                    panelTop + 2, this.isDirty() ? DIRTY_COLOR : LABEL_COLOR, false);
        }

        // 左栏：条目格式提示
        graphics.drawString(this.font,
                Component.translatable("screen.starwardhearth.meteor.venues.hint"),
                panelLeft, this.hintY(), LABEL_COLOR, false);

        // 空列表提示画在左栏列表区中央
        if (this.entries.isEmpty()) {
            graphics.drawCenteredString(this.font,
                    Component.translatable("screen.starwardhearth.meteor.venues.empty"),
                    panelLeft + this.leftWidth() / 2, this.rowTop() + 24, LABEL_COLOR);
        }

        // 右栏：只读参数说明（自动换行，放到按钮行上沿为止）
        this.renderParameters(graphics);

        // 记录当前聚焦的条目行：“选群系…”把 ID 追加到这一行
        for (int i = 0; i < this.fields.size(); i++) {
            if (this.fields.get(i).isFocused()) {
                this.focusedRow = this.rowOffset + i;
                break;
            }
        }
    }

    /**
     * 绘制右栏的参数说明：按右栏宽度自动换行，竖向空间不够时停止绘制。
     *
     * @param graphics 绘制上下文
     */
    private void renderParameters(GuiGraphics graphics) {
        int rightWidth = this.rightWidth();
        if (rightWidth < 40) {
            // 窗口窄到右栏放不下一行字时干脆不画，避免文字糊成一团
            return;
        }
        int y = this.hintY();
        int bottom = this.buttonY() - 2;
        String raw = Component.translatable("screen.starwardhearth.meteor.venues.parameters").getString();
        for (String line : raw.split("\n")) {
            if (line.isEmpty()) {
                y += 4;
                continue;
            }
            for (FormattedCharSequence wrapped : this.font.split(Component.literal(line), rightWidth)) {
                if (y + 10 > bottom) {
                    return;
                }
                graphics.drawString(this.font, wrapped, this.rightX(), y, LABEL_COLOR, false);
                y += 10;
            }
        }
    }

    /** 当前可视区第一行的序号（从 1 开始；清单为空时返回 1 仅为满足显示口径）。 */
    private int firstVisible() {
        return this.entries.isEmpty() ? 1 : Math.min(this.rowOffset + 1, this.entries.size());
    }

    /** 当前可视区最后一行的序号。 */
    private int lastVisible() {
        return Math.min(this.rowOffset + this.visibleRows(), this.entries.size());
    }
}
