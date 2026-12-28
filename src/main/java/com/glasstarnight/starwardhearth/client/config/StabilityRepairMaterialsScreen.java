package com.glasstarnight.starwardhearth.client.config;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.star.StabilityRepairRules;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;

/**
 * 星引稳定度的修复材料编辑子屏（从配置界面「星引稳定度」栏目进入）。
 *
 * <p>沿用 {@link MeteorVenuesScreen} 的极简原版控件与“每行一个文本条目”的编辑模型：
 * 每行写 {@code 物品ID=修复量} 或 {@code #标签ID=修复量}，保存时逐行用
 * {@link StabilityRepairRules#parse(String)} 校验。列表顺序就是匹配优先级，第一条命中的
 * 条目生效，所以界面不在保存时重排顺序，只用提示和行号说明。</p>
 *
 * <p>「取主手物品」只在进入世界后显示：把玩家当前主手物品的注册名和默认修复量补成一行，
 * 省得整合包玩家抄完整物品 ID；已在列表里的同名物品不重复追加，避免第一条规则遮住后一条。
 * 标签只能手写，因为一个物品可能属于很多标签，无法从手里的一件物品确定该选哪一个。</p>
 *
 * <p><b>落盘</b>：保存时调用 {@link Config#setStabilityRepairMaterials(List)} 更新内存与解析表，
 * 并返回主配置界面；与其它子屏一样，由主配置界面关闭时统一写盘。</p>
 */
public class StabilityRepairMaterialsScreen extends Screen {

    /** 每行占用的高度（输入框 + 行间距）。 */
    private static final int ROW_HEIGHT = 24;

    /** 输入框 / 按钮高度（GUI 像素）。 */
    private static final int FIELD_HEIGHT = 20;

    /** 每行“删除”按钮宽度。 */
    private static final int REMOVE_WIDTH = 40;

    /** 右下角“添加一行”“保存”按钮宽度。 */
    private static final int ACTION_WIDTH = 64;

    /** “取主手物品”按钮宽度。 */
    private static final int HAND_WIDTH = 100;

    /** 翻页按钮宽度。 */
    private static final int PAGING_WIDTH = 20;

    /** 取主手物品时填入的默认修复量。 */
    private static final int DEFAULT_REPAIR_AMOUNT = 10;

    /** 面板最大宽度。 */
    private static final int PANEL_MAX_WIDTH = 560;

    /** 面板左右留白。 */
    private static final int SIDE_MARGIN = 24;

    /** 标题颜色（原版白）。 */
    private static final int TITLE_COLOR = 0xFFFFFF;

    /** 说明 / 行数颜色（原版灰）。 */
    private static final int LABEL_COLOR = 0xA0A0A0;

    /** 有未保存修改时的提示色（琥珀）。 */
    private static final int DIRTY_COLOR = 0xFFB060;

    /** 校验失败 / 提示文字颜色（原版红）。 */
    private static final int ERROR_COLOR = 0xFF5555;

    /** 打开本屏之前的界面（保存 / 返回后回到这里）。 */
    private final Screen parent;

    /** 编辑中的原始条目（与输入框一一对应）。 */
    private final List<String> entries;

    /** 打开时或最近一次保存后的快照，用于判断是否有未保存修改。 */
    private List<String> initialEntries;

    /** 当前可视区的输入框。 */
    private final List<EditBox> fields = new ArrayList<>();

    /** 当前可视区的删除按钮。 */
    private final List<Button> removeButtons = new ArrayList<>();

    /** 可视区首行索引（翻页用）。 */
    private int rowOffset = 0;

    /** 返回按钮是否已进入“确认放弃”阶段。 */
    private boolean confirmDiscard = false;

    /** 顶部提示区的临时反馈（格式错误 / 重复材料等）；为空时显示格式说明。 */
    private Component status = null;

    /**
     * 构造修复材料编辑屏。
     *
     * @param parent 打开本屏的配置界面
     */
    public StabilityRepairMaterialsScreen(Screen parent) {
        super(Component.translatable("screen.starwardhearth.stability.repair_materials.title"));
        this.parent = parent;
        List<String> copy = new ArrayList<>();
        for (String entry : Config.stabilityRepairMaterials) {
            copy.add(entry == null ? "" : entry);
        }
        this.entries = copy;
        this.initialEntries = this.cleanedEntries();
    }

    /** 面板宽度：留出左右边距，超宽屏上不超过 {@link #PANEL_MAX_WIDTH}。 */
    private int panelWidth() {
        return Math.min(this.width - SIDE_MARGIN * 2, PANEL_MAX_WIDTH);
    }

    /** 面板左边界。 */
    private int panelLeft() {
        return (this.width - this.panelWidth()) / 2;
    }

    /** 面板顶部：小窗口贴顶，大窗口居中偏上。 */
    private int panelTop() {
        return Math.max(12, this.height / 2 - 108);
    }

    /** 提示行（格式说明 / 临时反馈）的 y 坐标。 */
    private int hintY() {
        return this.panelTop() + 14;
    }

    /** 条目列表首行的 y 坐标。 */
    private int rowTop() {
        return this.panelTop() + 28;
    }

    /** 底部按钮行的 y 坐标。 */
    private int buttonY() {
        return this.height - 26;
    }

    /** 当前一页能放下的行数（至少 1，避免极小窗口算成 0 行）。 */
    private int visibleRows() {
        int available = this.buttonY() - this.rowTop() - 4;
        return Math.max(1, available / ROW_HEIGHT);
    }

    /** 每行输入框宽度（面板宽度减掉删除按钮）。 */
    private int fieldWidth() {
        return Math.max(60, this.panelWidth() - REMOVE_WIDTH - 4);
    }

    /** 删除按钮的 x 坐标。 */
    private int removeX() {
        return this.panelLeft() + this.panelWidth() - REMOVE_WIDTH;
    }

    /**
     * 构建控件：每行一个条目输入框 + 删除按钮；底部返回 / 翻页 / 取主手物品 / 添加 / 保存。
     */
    @Override
    protected void init() {
        this.fields.clear();
        this.removeButtons.clear();
        int rowTop = this.rowTop();
        for (int visibleIndex = 0; visibleIndex < this.visibleRows(); visibleIndex++) {
            int entryIndex = this.rowOffset + visibleIndex;
            if (entryIndex >= this.entries.size()) {
                break;
            }
            int y = rowTop + visibleIndex * ROW_HEIGHT;
            EditBox field = new EditBox(this.font, this.panelLeft(), y, this.fieldWidth(), FIELD_HEIGHT,
                    Component.translatable("screen.starwardhearth.stability.repair_materials.field"));
            field.setMaxLength(256);
            field.setValue(this.entries.get(entryIndex));
            // 输入时立刻同步到 entries：翻页 / 增删 / 保存都基于这份列表，重建控件也不丢内容
            field.setResponder(text -> {
                this.entries.set(entryIndex, text);
                this.confirmDiscard = false;
                this.status = null;
            });
            this.addRenderableWidget(field);
            this.fields.add(field);

            Button remove = Button.builder(
                            Component.translatable("screen.starwardhearth.stability.repair_materials.remove"),
                            button -> this.removeRow(entryIndex))
                    .bounds(this.removeX(), y, REMOVE_WIDTH, FIELD_HEIGHT)
                    .build();
            this.addRenderableWidget(remove);
            this.removeButtons.add(remove);
        }

        int backWidth = this.backWidth();
        int pagingX = this.panelLeft() + backWidth + 4;
        this.addRenderableWidget(Button.builder(this.backLabel(), button -> this.onClose())
                .bounds(this.panelLeft(), this.buttonY(), backWidth, FIELD_HEIGHT).build());
        boolean needsPaging = this.entries.size() > this.visibleRows();
        this.addRenderableWidget(Button.builder(Component.literal("<"), button -> this.page(-1))
                .bounds(pagingX, this.buttonY(), PAGING_WIDTH, FIELD_HEIGHT).build()).visible = needsPaging;
        this.addRenderableWidget(Button.builder(Component.literal(">"), button -> this.page(1))
                .bounds(pagingX + PAGING_WIDTH + 2, this.buttonY(), PAGING_WIDTH, FIELD_HEIGHT).build())
                .visible = needsPaging;

        int panelRight = this.panelLeft() + this.panelWidth();
        // “取主手物品”只在进入世界后显示；窄窗口优先保证返回 / 添加 / 保存可用
        if (this.minecraft != null && this.minecraft.player != null) {
            int handX = pagingX + PAGING_WIDTH * 2 + 8;
            if (handX + HAND_WIDTH <= panelRight - ACTION_WIDTH * 2 - 8) {
                Button hand = Button.builder(
                                Component.translatable(
                                        "screen.starwardhearth.stability.repair_materials.pick_hand"),
                                button -> this.addFromHand())
                        .bounds(handX, this.buttonY(), HAND_WIDTH, FIELD_HEIGHT)
                        .build();
                this.addRenderableWidget(hand);
            }
        }
        this.addRenderableWidget(Button.builder(
                        Component.translatable("screen.starwardhearth.stability.repair_materials.add"),
                        button -> this.addRow())
                .bounds(panelRight - ACTION_WIDTH * 2 - 4, this.buttonY(), ACTION_WIDTH, FIELD_HEIGHT).build());
        this.addRenderableWidget(Button.builder(
                        Component.translatable("screen.starwardhearth.stability.repair_materials.save"),
                        button -> this.save())
                .bounds(panelRight - ACTION_WIDTH, this.buttonY(), ACTION_WIDTH, FIELD_HEIGHT).build());
    }

    /** 返回按钮文字：正常 / 有未保存修改 / 已进入确认放弃阶段。 */
    private Component backLabel() {
        if (this.confirmDiscard) {
            return Component.translatable("screen.starwardhearth.stability.repair_materials.back_confirm");
        }
        if (this.isDirty()) {
            return Component.translatable("screen.starwardhearth.stability.repair_materials.back_unsaved");
        }
        return Component.translatable("screen.starwardhearth.stability.repair_materials.back");
    }

    /** 返回按钮宽度：放下“返回（未保存）”与“确认放弃？”两种最长文案。 */
    private int backWidth() {
        int width = 104;
        width = Math.max(width, this.font.width(Component.translatable(
                "screen.starwardhearth.stability.repair_materials.back_unsaved")) + 12);
        width = Math.max(width, this.font.width(Component.translatable(
                "screen.starwardhearth.stability.repair_materials.back_confirm")) + 12);
        return Math.min(width, 140);
    }

    /** 当前编辑内容与已保存内容不同（忽略空行与行尾空白）。 */
    private boolean isDirty() {
        return !this.cleanedEntries().equals(this.initialEntries);
    }

    /** 去掉空行并 trim 后的条目列表，保存与脏检查共用同一口径。 */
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

    /** 追加一行空条目，并翻到末尾让玩家直接填写。 */
    private void addRow() {
        this.entries.add("");
        this.confirmDiscard = false;
        this.status = null;
        this.clampOffset();
        if (this.entries.size() > this.visibleRows()) {
            this.rowOffset = this.entries.size() - this.visibleRows();
        }
        this.rebuildWidgets();
    }

    /** 删除指定行（保留其余输入后重建控件）。 */
    private void removeRow(int index) {
        if (index < 0 || index >= this.entries.size()) {
            return;
        }
        this.entries.remove(index);
        this.confirmDiscard = false;
        this.status = null;
        this.clampOffset();
        this.rebuildWidgets();
    }

    /** 翻页：direction 为 +1 向下、-1 向上，越界自动收拢。 */
    private void page(int direction) {
        this.rowOffset += direction;
        this.clampOffset();
        this.rebuildWidgets();
    }

    /** 把可视区起点收回到合法范围。 */
    private void clampOffset() {
        int maxOffset = Math.max(0, this.entries.size() - this.visibleRows());
        this.rowOffset = Math.min(Math.max(this.rowOffset, 0), maxOffset);
    }

    /**
     * 从玩家主手取物品，追加为一行 {@code 物品ID=10}。
     *
     * <p>同名物品已经在列表中时只提示不追加：修复材料按顺序取第一条匹配，追加在后面永远
     * 不会生效；标签条目在这里无法推断，留给文本输入处理。</p>
     */
    private void addFromHand() {
        if (this.minecraft == null || this.minecraft.player == null) {
            return;
        }
        ItemStack stack = this.minecraft.player.getMainHandItem();
        if (stack.isEmpty()) {
            this.status = Component.translatable(
                    "screen.starwardhearth.stability.repair_materials.hand_empty");
            this.confirmDiscard = false;
            this.rebuildWidgets();
            return;
        }
        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (itemId == null) {
            this.status = Component.translatable(
                    "screen.starwardhearth.stability.repair_materials.hand_unknown");
            this.confirmDiscard = false;
            this.rebuildWidgets();
            return;
        }
        String material = itemId.toString();
        for (String entry : this.entries) {
            StabilityRepairRules.Rule rule = StabilityRepairRules.parse(entry);
            if (rule != null && !rule.tag() && rule.id().toString().equals(material)) {
                this.status = Component.translatable(
                        "screen.starwardhearth.stability.repair_materials.duplicate");
                this.confirmDiscard = false;
                this.rebuildWidgets();
                return;
            }
        }
        this.entries.add(material + "=" + DEFAULT_REPAIR_AMOUNT);
        this.status = null;
        this.confirmDiscard = false;
        this.clampOffset();
        if (this.entries.size() > this.visibleRows()) {
            this.rowOffset = this.entries.size() - this.visibleRows();
        }
        this.rebuildWidgets();
    }

    /**
     * 保存：逐行校验（格式 / ID / 修复量），全部合法再写回配置并返回父界面。
     *
     * <p>校验复用 {@link StabilityRepairRules#parse(String)}，与运行期解析保持同一口径；
     * 只要有一行不合法就留在本屏并标出行号，避免把半截编辑写盘。</p>
     */
    private void save() {
        List<String> updated = new ArrayList<>();
        for (int i = 0; i < this.entries.size(); i++) {
            String text = this.entries.get(i) == null ? "" : this.entries.get(i).trim();
            if (text.isEmpty()) {
                continue;
            }
            if (StabilityRepairRules.parse(text) == null) {
                this.status = Component.translatable(
                        "screen.starwardhearth.stability.repair_materials.invalid", i + 1);
                this.confirmDiscard = false;
                this.rebuildWidgets();
                return;
            }
            updated.add(text);
        }
        Config.setStabilityRepairMaterials(updated);
        this.initialEntries = List.copyOf(updated);
        this.entries.clear();
        this.entries.addAll(updated);
        this.confirmDiscard = false;
        this.status = null;
        this.minecraft.setScreen(this.parent);
    }

    /**
     * 返回 / ESC：有未保存修改时第一次只把按钮切到“确认放弃？”，第二次才真的退出。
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

    /** 滚轮翻页：行数超出可视区时滚动清单。 */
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

    /** 键盘：回车保存，其余交给父类（ESC 走 {@link #onClose()} 的未保存确认流程）。 */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            this.save();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /**
     * 绘制：标题、行数、格式说明 / 临时反馈与空列表提示。
     */
    @Override
    public void render(@Nonnull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);

        int panelLeft = this.panelLeft();
        int panelTop = this.panelTop();
        int panelRight = panelLeft + this.panelWidth();
        graphics.drawCenteredString(this.font, this.title, this.width / 2, panelTop, TITLE_COLOR);

        if (!this.entries.isEmpty()) {
            Component count = Component.translatable(
                    "screen.starwardhearth.stability.repair_materials.count",
                    this.firstVisible(), this.lastVisible(), this.entries.size());
            graphics.drawString(this.font, count, panelRight - this.font.width(count),
                    panelTop + 2, this.isDirty() ? DIRTY_COLOR : LABEL_COLOR, false);
        }
        if (this.status != null) {
            graphics.drawString(this.font, this.status, panelLeft, this.hintY(), ERROR_COLOR, false);
        } else {
            graphics.drawString(this.font,
                    Component.translatable("screen.starwardhearth.stability.repair_materials.hint"),
                    panelLeft, this.hintY(), LABEL_COLOR, false);
        }
        if (this.entries.isEmpty()) {
            graphics.drawCenteredString(this.font,
                    Component.translatable("screen.starwardhearth.stability.repair_materials.empty"),
                    panelLeft + this.panelWidth() / 2, this.rowTop() + 24, LABEL_COLOR);
        }
    }

    /** 当前可视区第一行的序号（从 1 开始；空列表按 1 显示）。 */
    private int firstVisible() {
        return this.entries.isEmpty() ? 1 : Math.min(this.rowOffset + 1, this.entries.size());
    }

    /** 当前可视区最后一行的序号。 */
    private int lastVisible() {
        return this.entries.isEmpty() ? 1 : Math.min(this.rowOffset + this.visibleRows(), this.entries.size());
    }
}
