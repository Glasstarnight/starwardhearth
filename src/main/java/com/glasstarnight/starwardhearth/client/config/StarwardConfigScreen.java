package com.glasstarnight.starwardhearth.client.config;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.client.DragScroll;
import com.glasstarnight.starwardhearth.client.Scrollbar;
import com.glasstarnight.starwardhearth.client.config.StarwardConfigLayout.Row;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 星引遥乡的配置界面（纯原版控件，不依赖任何第三方配置库）。
 *
 * <p>为什么自己写：Forge 自带的 Config 界面只能改 COMMON 配置的“服务端语义”部分，且
 * 观感与模组脱节；而 Cloth Config / Configured 这类三方库又不想引入。这里只用
 * {@link Screen} + 原版 {@link AbstractWidget} 与 {@link ConfigSlider}，零额外依赖。</p>
 *
 * <p><b>结构（本界面唯一需要理解的一件事）</b>：</p>
 * <pre>
 * 标题
 * [ 服务端 ] [ 客户端 ]        ← 两个标签页，同一屏只显示一侧
 * 那一侧的说明（“改了谁生效”）
 * ┌ 内容区（自己滚动，纵向裁剪）───────────────┐
 * │ ▼ 星引传送（跨维度）                        │ ← 栏目标题：点一下收起 / 展开
 * │     观星传送                  [开]         │ ← 配置项：名称 + 右侧控件
 * │     ...                                    │
 * │ ▶ 星引权限（命名权 / 破坏权）               │ ← 收起后只占一行
 * └──────────────────────────────────────────┘
 * [恢复默认]                            [完成]
 * </pre>
 *
 * <p><b>“严格区分”落在哪</b>：服务端与客户端是两个**独立标签页**，切换后整份清单被替换，
 * 两侧永远不会同时出现在一屏里——玩家不会把“只影响自己画面”的项当成服规，也不会在
 * 服务端规则里翻到粒子数量。标签页下方还有一行说明，写明“多人游戏里以哪份文件为准”。</p>
 *
 * <p><b>折叠</b>：栏目默认展开（性能类栏目除外，它默认收起并在展开时显示红字警告）。
 * 展开状态在**本局游戏内**被记住（静态 {@link #EXPANDED}）：关掉界面再打开、切标签页再回来，
 * 都还是你上次收起的样子；重启游戏后回到默认。滚动位置则是每次重建时尽量保留。</p>
 *
 * <p><b>滚动</b>：控件按**内容坐标**摆放，渲染时整体上移 {@link #scroll} 并用剪刀裁剪，
 * 鼠标事件再把 Y 坐标换算回内容坐标——这样滑条能正常拖动、也不会点到被裁掉的控件。
 * 内容区还支持按住鼠标拖动滚动：按住文字 / 空白处上下拖动即可滑动列表；拖动中的栏目标题
 * 要等松开且没拖动过才折叠，按在控件上仍交给控件自己处理。</p>
 *
 * <p><b>生效方式</b>：改动即时写入 {@code Config} 的静态字段（各系统读的就是它），
 * 关闭界面时统一调 {@link Config#saveToDisk()} 落盘，避免拖动滑条时反复写文件。</p>
 */
public class StarwardConfigScreen extends Screen
{
    /** 行高 / 间距 / 缩进与布局常量的唯一来源（{@link StarwardConfigLayout}，纯逻辑可测）。 */
    private static final int ROW_HEIGHT = StarwardConfigLayout.ROW_HEIGHT;
    private static final int CONTROL_WIDTH = StarwardConfigLayout.CONTROL_WIDTH;

    /** 内容区左右留白。 */
    private static final int SIDE_MARGIN = 24;

    /** 内容区最大宽度：太宽会让“名称—控件”离得太远，反而不好读。 */
    private static final int MAX_LIST_WIDTH = 400;

    /** 顶部标签页高度。 */
    private static final int TAB_HEIGHT = 20;

    /** 顶部标签页上边界（标题之下）。 */
    private static final int TAB_TOP = 24;

    /** 内容区顶部（标题 + 标签页 + 说明之下）。 */
    private static final int LIST_TOP = 54;

    /** 底部按钮区高度。 */
    private static final int FOOTER_HEIGHT = 30;

    /** 底部按钮宽度。 */
    private static final int FOOTER_BUTTON_WIDTH = 100;

    /**
     * 本局游戏内的栏目展开状态（键 = {@link ConfigGroup#path()}）。
     *
     * <p>为什么是静态的：每次打开配置界面都会新建一个 Screen 实例，实例字段活不过一次
     * “关闭再打开”；而玩家调参时最烦的就是“我刚收起的栏目又全展开了”。放在静态字段里
     * 就能跨界面重建保持，重启游戏自然回到默认（不写进配置文件，避免给 toml 添一堆 UI 噪音）。</p>
     */
    private static final Map<String, Boolean> EXPANDED = new HashMap<>();

    /** 本局游戏内上次停留的标签页（0 = 服务端，1 = 客户端）。 */
    private static int lastSideIndex;

    /** 父界面（Mods 列表等），关闭时返回；{@code null} 表示回到游戏。 */
    private final Screen parent;

    /** 全部行：栏目标题、配置项与小标题混排，供绘制文字与悬停提示使用。 */
    private final List<Row> rows = new ArrayList<>();

    /** 全部控件：按内容坐标摆放，渲染时整体平移、事件时把鼠标 Y 换算回内容坐标。 */
    private final List<AbstractWidget> controls = new ArrayList<>();

    /** 顶部标签页按钮（切换时要做的是“重画文字 + 重建内容”，所以自己留一份引用）。 */
    private final List<Button> tabs = new ArrayList<>();

    /** 当前标签页索引（0 = 服务端，1 = 客户端）。 */
    private int sideIndex = lastSideIndex;

    /** 当前滚动偏移（内容坐标，0 = 顶部）。 */
    private int scroll;

    /** 内容总高度（最后一个节点底部的 Y）。 */
    private int contentHeight;

    /** 内容区左边界（屏幕坐标）。 */
    private int listLeft;

    /** 内容区上边界（屏幕坐标）。 */
    private int listTop;

    /** 内容区宽度。 */
    private int listWidth;

    /** 内容区下边界（屏幕坐标）。 */
    private int listBottom;

    /** 正在拖动的控件：滑条拖动时鼠标可能移出内容区，必须单独记住它。 */
    private AbstractWidget dragging;

    /** 内容区的拖动滚动：按住文字 / 空白处上下滑动列表（与占星仪共用 {@link DragScroll}）。 */
    private final DragScroll dragScroll = new DragScroll();

    /** 按下时命中的栏目标题：松开且没拖动过才折叠（拖动经过栏目行时不应误折叠）。 */
    @Nullable
    private ConfigGroup pendingToggle;

    /** 是否正在拖动右侧滚动条的滑块。 */
    private boolean scrollbarDragging;

    /** 抓取时鼠标到滑块顶部的偏移（像素）：拖动期间不变，滑块才会跟手。 */
    private double scrollbarGrab;

    /**
     * 构造配置界面。
     *
     * @param parent 父界面（关闭时返回），{@code null} 表示直接回到游戏
     */
    public StarwardConfigScreen(Screen parent)
    {
        super(Component.translatable("screen.starwardhearth.config.title"));
        this.parent = parent;
    }

    /**
     * 构建界面：先按窗口尺寸算出内容区矩形与标签页，再按 schema 依次摆放栏目与控件。
     *
     * <p>窗口尺寸变化、切换 GUI 缩放时原版会重新调用本方法，所以这里每次都从零重建，
     * 不保留任何旧控件引用（滚动位置与展开状态是另外记的，不受影响）。</p>
     */
    @Override
    protected void init()
    {
        List<StarwardConfigSchema.Side> sides = StarwardConfigSchema.sides();
        this.sideIndex = Mth.clamp(lastSideIndex, 0, Math.max(0, sides.size() - 1));

        this.listWidth = Math.min(this.width - SIDE_MARGIN * 2, MAX_LIST_WIDTH);
        this.listLeft = (this.width - this.listWidth) / 2;
        this.listTop = LIST_TOP;
        this.listBottom = Math.max(this.listTop + 40, this.height - FOOTER_HEIGHT - 4);

        // 顶部标签页：两侧平分宽度，当前标签页的文字刷成金色（未选中的灰，一眼看得清）
        this.tabs.clear();
        int tabGap = 4;
        int tabWidth = (this.listWidth - tabGap * (sides.size() - 1)) / sides.size();
        for (int index = 0; index < sides.size(); index++) {
            int tabIndex = index;
            Button tab = Button.builder(this.tabText(index), button -> this.switchSide(tabIndex))
                    .bounds(this.listLeft + index * (tabWidth + tabGap), TAB_TOP, tabWidth, TAB_HEIGHT)
                    .build();
            this.tabs.add(tab);
            this.addRenderableWidget(tab);
        }

        this.rebuildLayout();

        int buttonY = this.height - 26;
        // 左：恢复默认（只改内存，关闭界面时统一落盘）
        this.addRenderableWidget(Button.builder(
                        Component.translatable("screen.starwardhearth.config.reset"),
                        button -> this.resetToDefaults())
                .bounds(this.listLeft, buttonY, FOOTER_BUTTON_WIDTH, ROW_HEIGHT)
                .build());
        // 右：完成
        this.addRenderableWidget(Button.builder(
                        Component.translatable("screen.starwardhearth.config.done"),
                        button -> this.onClose())
                .bounds(this.listLeft + this.listWidth - FOOTER_BUTTON_WIDTH, buttonY,
                        FOOTER_BUTTON_WIDTH, ROW_HEIGHT)
                .build());
    }

    /**
     * 按当前标签页与展开状态重建整份内容布局（行 + 控件）。
     *
     * <p>点击栏目标题、切换标签页、窗口缩放都走这里：先清空旧的，再从 schema 依次铺一遍，
     * 只把**已展开**栏目里的节点算进来——收起的栏目在内容里就是“一行标题”，
     * 因此不需要任何裁剪逻辑，滚动长度自然正确。</p>
     */
    private void rebuildLayout()
    {
        this.rows.clear();
        this.controls.clear();
        this.dragging = null;
        // 布局重建后旧的鼠标按下位置已没有意义，丢掉未完成的拖动手势
        this.dragScroll.cancel();
        this.pendingToggle = null;
        this.scrollbarDragging = false;

        int controlX = this.listLeft + this.listWidth - CONTROL_WIDTH;
        StarwardConfigLayout.Layout layout = StarwardConfigLayout.build(
                StarwardConfigSchema.sides().get(this.sideIndex).groups(), this::isExpanded);
        this.rows.addAll(layout.rows());
        // 行只负责排布；原版控件仍由界面按 Placement 逐个创建（纯逻辑层不碰 AbstractWidget）
        for (StarwardConfigLayout.Placement placement : layout.placements()) {
            this.controls.add(placement.option().createWidget(controlX, placement.y(), CONTROL_WIDTH, ROW_HEIGHT));
        }
        this.contentHeight = layout.contentHeight();
        this.clampScroll();
    }

    /**
     * 生成标签页文字：当前页金色、其余灰色。
     *
     * @param index 标签页索引
     * @return 按钮文字
     */
    private Component tabText(int index)
    {
        Component text = Component.translatable(StarwardConfigSchema.sides().get(index).titleKey());
        return index == this.sideIndex
                ? text.copy().withStyle(ChatFormatting.YELLOW)
                : text.copy().withStyle(ChatFormatting.GRAY);
    }

    /**
     * 切换标签页：提交输入框 → 换清单 → 重画标签页文字 → 从头开始看。
     *
     * @param index 目标标签页索引
     */
    private void switchSide(int index)
    {
        if (index == this.sideIndex)
        {
            return;
        }
        this.commitAllFields();
        this.setFocused(null);
        this.sideIndex = index;
        lastSideIndex = index;
        // 换了一整份清单，滚动位置没有可比性，回到顶部
        this.scroll = 0;
        for (int i = 0; i < this.tabs.size(); i++)
        {
            this.tabs.get(i).setMessage(this.tabText(i));
        }
        this.rebuildLayout();
    }

    /**
     * 栏目是否展开：先看本局记忆，没有记忆就用栏目自己的默认值。
     *
     * @param group 栏目
     * @return 展开返回 {@code true}
     */
    private boolean isExpanded(ConfigGroup group)
    {
        return EXPANDED.getOrDefault(group.path(), group.defaultExpanded());
    }

    /**
     * 收起 / 展开一个栏目并重建布局（滚动位置保留，由 {@link #clampScroll()} 兜底）。
     *
     * @param group 栏目
     */
    private void toggleGroup(ConfigGroup group)
    {
        EXPANDED.put(group.path(), !this.isExpanded(group));
        this.rebuildLayout();
    }

    /**
     * 绘制界面：底板 → 标签页与底部按钮（原版控件） → 裁剪后的内容 → 滚动条 → 悬停说明。
     *
     * @param graphics    绘制入口
     * @param mouseX      鼠标 X（屏幕坐标）
     * @param mouseY      鼠标 Y（屏幕坐标）
     * @param partialTick 帧插值
     */
    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)
    {
        this.renderBackground(graphics);
        // 标签页与底部按钮先画：它们不在内容区里，不受裁剪与滚动影响
        super.render(graphics, mouseX, mouseY, partialTick);

        StarwardConfigSchema.Side side = StarwardConfigSchema.sides().get(this.sideIndex);

        StarwardConfigRender.Surface surface = StarwardConfigRender.ofGui(graphics, this.font);
        StarwardConfigRender.Frame frame = new StarwardConfigRender.Frame(this.width, this.height,
                this.listLeft, this.listWidth, this.listTop, this.listBottom,
                TAB_TOP + TAB_HEIGHT + 3, Math.max(0, this.listWidth - FOOTER_BUTTON_WIDTH * 2 - 12));
        // 固定文字与底板画在裁剪之外：它们不随内容滚动；文字翻译仍由界面负责
        StarwardConfigRender.drawChrome(surface, frame, this.title.getString(),
                Component.translatable(side.hintKey()).getString(),
                Component.translatable("screen.starwardhearth.config.hint").getString());

        boolean inside = this.isInsideList(mouseX, mouseY);
        // 鼠标在内容区外时给一个永远不会命中的 Y，避免滑条“粘住”悬停高亮
        int contentMouseY = StarwardConfigInput.contentMouseY(mouseY, this.scroll, this.listTop, inside);
        int offset = this.listTop - this.scroll;

        // 悬停提示只在“指针位于左侧标题文字上”时才有目标：
        // 右侧滑条 / 开关上一律不弹，免得浮层挡住正在调整的数值
        // 拖动中 / 指针在滚动条上不弹悬停说明：列表在跟手滚动或准备拖滑块，浮层会挡住内容
        Scrollbar.Track scrollbar = this.scrollbarTrack();
        boolean onScrollbar = scrollbar != null && scrollbar.hits(mouseX, mouseY);
        Row hoveredRow = this.dragScroll.dragging() || this.scrollbarDragging || onScrollbar ? null
                : StarwardConfigInput.hoveredRow(this.rows, mouseX, contentMouseY, inside,
                        this.listLeft, this.listWidth);

        graphics.enableScissor(this.listLeft, this.listTop, this.listLeft + this.listWidth, this.listBottom);
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, (float) offset, 0.0F);

        // 先画文字（栏目标题 + 名称），再画控件，控件不会盖住左侧文字
        for (Row row : this.rows)
        {
            if (!StarwardConfigInput.visible(row.y(), row.height(), this.scroll, this.listHeight()))
            {
                continue;
            }
            StarwardConfigRender.drawRow(surface, row, row == hoveredRow,
                    row.group() != null && this.isExpanded(row.group()), side.titleColor(),
                    this.listLeft, this.listWidth, this.rowText(row));
        }

        for (AbstractWidget widget : this.controls)
        {
            if (!StarwardConfigInput.visible(widget.getY(), widget.getHeight(), this.scroll, this.listHeight()))
            {
                continue;
            }
            // 传入内容坐标下的鼠标 Y，控件自身的悬停判定才准确
            widget.render(graphics, mouseX, contentMouseY, partialTick);
        }

        graphics.pose().popPose();
        graphics.disableScissor();

        StarwardConfigRender.renderScrollbar(surface, this.listLeft, this.listWidth,
                this.listTop, this.listBottom, this.contentHeight, this.scroll);
        if (hoveredRow != null)
        {
            StarwardConfigRender.drawTooltip(surface, hoveredRow, this.tooltipLabel(hoveredRow),
                    this.tooltipDescription(hoveredRow), mouseX, mouseY);
        }
    }

    /**
     * 一行当前语言的显示文本：栏目标题按标题键翻译，其余按行模型自己的 {@code label()} 翻译
     * （维度配色之类由数据决定的名称已覆盖 {@code label()}，不再走键）。
     *
     * @param row 要取文本的行
     * @return 显示文本
     */
    private String rowText(Row row)
    {
        if (row.group() != null)
        {
            return Component.translatable(row.group().titleKey()).getString();
        }
        ConfigOption option = row.option();
        return option == null ? "" : option.label().getString();
    }

    /**
     * 悬停说明的标题（当前语言）：栏目标题键或行模型自己的名称。
     *
     * @param row 悬停的行（栏目标题行或配置项行）
     * @return 标题组件
     */
    private Component tooltipLabel(Row row)
    {
        return row.group() != null
                ? Component.translatable(row.group().titleKey())
                : row.option().label();
    }

    /**
     * 悬停说明的详情（当前语言）：栏目标题的说明键或行模型自己的说明。
     *
     * @param row 悬停的行（栏目标题行或配置项行）
     * @return 说明组件
     */
    private Component tooltipDescription(Row row)
    {
        return row.group() != null
                ? Component.translatable(row.group().hintKey())
                : row.option().description();
    }

    /**
     * 左键：先判栏目标题（折叠），再把坐标换算到内容空间交给控件。
     *
     * <p>按在控件上照旧立即交给控件（滑条自己会拖）；按在文字 / 空白处则先记下起点，
     * 按下后返回 true 让原版继续派发拖动事件，移动超过阈值才开始滚动列表。栏目标题同理：
     * 按在栏目行上先记下，松开且没拖动过才折叠，拖动经过栏目行时不误折叠。</p>
     *
     * @param mouseX 鼠标 X
     * @param mouseY 鼠标 Y
     * @param button 按键
     * @return 是否已消费
     */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button)
    {
        // 新一次按下开启新手势：先丢掉可能残留的上一次列表拖动状态
        this.dragScroll.cancel();
        this.pendingToggle = null;
        this.scrollbarDragging = false;

        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT)
        {
            Scrollbar.Track scrollbar = this.scrollbarTrack();
            if (scrollbar != null && scrollbar.hits(mouseX, mouseY))
            {
                // 点是滚动条：先提交正在编辑的输入框，再按点击位置定位滑块并进入拖动
                this.commitFocusedField();
                this.setFocused(null);
                this.scrollbarDragging = true;
                this.scrollbarGrab = Scrollbar.grabOffset(scrollbar, mouseY);
                this.applyScrollbarDrag(mouseY);
                return true;
            }
        }

        boolean insideList = this.isInsideList((int) mouseX, (int) mouseY);
        double contentY = StarwardConfigInput.contentY(mouseY, this.scroll, this.listTop);
        // ① 栏目标题命中只在内容区内判定（区外点击不碰列表）
        Row groupRow = insideList
                ? StarwardConfigInput.groupRowAt(this.rows, (int) mouseX, contentY, this.listLeft, this.listWidth)
                : null;
        boolean onGroupRow = groupRow != null && groupRow.group() != null;
        // ② 点是否落在正在编辑的输入框内部：只在内容区且不是栏目标题点击时才算
        boolean onFocusedField = insideList && !onGroupRow
                && ((this.getFocused() instanceof ConfigTextField focused
                        && focused.isMouseOver(mouseX, contentY))
                    || (this.getFocused() instanceof ConfigDecimalField focusedDecimal
                        && focusedDecimal.isMouseOver(mouseX, contentY)));
        StarwardConfigInput.ClickPlan plan = StarwardConfigInput.clickPlan(insideList, onGroupRow, onFocusedField);
        if (plan.commitFocused())
        {
            this.commitFocusedField();
        }
        if (plan.clearFocus())
        {
            this.setFocused(null);
        }
        if (plan.toggleGroup())
        {
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT)
            {
                // 左键先记下栏目行，松开且没拖动过才折叠：按住栏目行拖动应该滚列表
                this.pendingToggle = groupRow.group();
                this.dragScroll.begin(mouseY, this.scroll);
            }
            else
            {
                // 非左键保持原来的立即折叠行为
                this.toggleGroup(groupRow.group());
            }
            return true;
        }
        if (plan.dispatchWidgets())
        {
            for (int i = this.controls.size() - 1; i >= 0; i--)
            {
                AbstractWidget widget = this.controls.get(i);
                if (widget.mouseClicked(mouseX, contentY, button))
                {
                    this.dragging = widget;
                    if (widget instanceof ConfigTextField field)
                    {
                        // 输入框不在 Screen 的 children 里（内容控件由本类手动渲染），
                        // 必须显式把焦点交给它，键盘 / 字符事件才会转发过去
                        this.setFocused(field);
                    }
                    else if (widget instanceof ConfigDecimalField field)
                    {
                        // 小数输入框同样不在 Screen 的 children 里，点击时要显式交焦点
                        this.setFocused(field);
                    }
                    return true;
                }
            }
            // 没点到控件：文字 / 空白处开始拖动候选；必须返回 true，原版才会继续派发拖动事件
            if (insideList && button == GLFW.GLFW_MOUSE_BUTTON_LEFT)
            {
                this.dragScroll.begin(mouseY, this.scroll);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /**
     * 拖动：交给按下时记住的控件；否则按拖动滚动列表。
     *
     * <p>控件拖动不检查鼠标是否还在内容区内——滑条拖出边界也要继续跟随。列表拖动同样允许
     * 鼠标移出内容区，滚动量始终从按下时的位置算起，回到原处不会漂移。</p>
     *
     * @param mouseX 鼠标 X
     * @param mouseY 鼠标 Y
     * @param button 按键
     * @param dragX  水平拖动量
     * @param dragY  垂直拖动量
     * @return 是否已消费
     */
    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY)
    {
        if (this.scrollbarDragging && button == GLFW.GLFW_MOUSE_BUTTON_LEFT)
        {
            this.applyScrollbarDrag(mouseY);
            return true;
        }
        if (this.dragging != null)
        {
            double contentY = mouseY + this.scroll - this.listTop;
            if (this.dragging.mouseDragged(mouseX, contentY, button, dragX, dragY))
            {
                return true;
            }
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && this.dragScroll.pressed())
        {
            if (this.dragScroll.moved(mouseY))
            {
                // 已经进入拖动：按下时记下的栏目折叠作废，内容跟手滚动
                this.pendingToggle = null;
                this.scroll = this.dragScroll.pixelScroll(mouseY, this.maxScroll());
            }
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    /**
     * 松开鼠标：结束拖动状态；列表手势没拖动过的话，补上按下时记下的栏目折叠。
     *
     * @param mouseX 鼠标 X
     * @param mouseY 鼠标 Y
     * @param button 按键
     * @return 是否已消费
     */
    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button)
    {
        if (this.scrollbarDragging)
        {
            this.scrollbarDragging = false;
            return true;
        }
        if (this.dragging != null)
        {
            this.dragging.mouseReleased(mouseX, mouseY + this.scroll - this.listTop, button);
            this.dragging = null;
            return true;
        }
        if (this.dragScroll.pressed())
        {
            boolean dragged = this.dragScroll.release();
            ConfigGroup toggle = this.pendingToggle;
            this.pendingToggle = null;
            if (!dragged && toggle != null)
            {
                // 只是点了一下栏目标题（位移没超过阈值）→ 正常折叠 / 展开
                this.toggleGroup(toggle);
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    /**
     * 滚轮：在内容区内滚动列表（每格 20 像素），并夹在合法范围内。
     *
     * @param mouseX 鼠标 X
     * @param mouseY 鼠标 Y
     * @param delta  滚动量（正值向上）
     * @return 是否已消费
     */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta)
    {
        if (this.isInsideList((int) mouseX, (int) mouseY) && this.maxScroll() > 0)
        {
            this.scroll = StarwardConfigInput.scrollBy(this.scroll, delta, this.maxScroll());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    /**
     * 关闭界面：先把改动写进配置文件，再返回父界面。
     *
     * <p>ESC 与“完成”都会走这里，所以不存在“改了没保存”的路径。</p>
     */
    @Override
    public void onClose()
    {
        // 输入框可能还没失焦：先把所有数字框的文本夹取并提交，再统一落盘
        this.commitAllFields();
        Config.saveToDisk();
        if (this.minecraft != null)
        {
            this.minecraft.setScreen(this.parent);
        }
    }

    /**
     * 提交当前聚焦的输入框（若有）。
     *
     * <p>点击其它控件 / 空白、关闭界面时调用，把“输入了但还没按回车”的数字写进配置。</p>
     */
    private void commitFocusedField()
    {
        if (this.getFocused() instanceof ConfigTextField field)
        {
            field.commit();
        }
        else if (this.getFocused() instanceof ConfigDecimalField field)
        {
            field.commit();
        }
    }

    /**
     * 提交全部输入框。
     *
     * <p>关闭界面、切换标签页时用：哪怕焦点在别处（例如刚点过开关），所有数字框也都要落定。</p>
     */
    private void commitAllFields()
    {
        for (AbstractWidget widget : this.controls)
        {
            if (widget instanceof ConfigTextField field)
            {
                field.commit();
            }
            else if (widget instanceof ConfigDecimalField field)
            {
                field.commit();
            }
        }
    }

    /**
     * 单人游戏里暂停世界：改配置时不会被怪物偷袭，也不用担心观星状态被 tick 打断。
     *
     * @return 恒为 {@code true}
     */
    @Override
    public boolean isPauseScreen()
    {
        return true;
    }

    /**
     * 恢复默认值：写回默认值后**重建整个界面**。
     *
     * <p>不逐个刷新控件的原因：滑条 / 开关的显示状态是构造时从配置读一次的，逐个刷新要额外
     * 维护“控件 ↔ 配置项”的反向索引；直接重开一个同类型界面最省事，而且不会出现两套状态。
     * 展开状态与当前标签页都在静态字段里，所以重建后界面“长得跟刚才一样”，只是值都归位了。</p>
     */
    private void resetToDefaults()
    {
        Config.resetToDefaults();
        if (this.minecraft != null)
        {
            this.minecraft.setScreen(new StarwardConfigScreen(this.parent));
        }
    }

    /**
     * 鼠标是否落在内容区（含右侧滚动条）。
     *
     * @param mouseX 鼠标 X
     * @param mouseY 鼠标 Y
     * @return 在区域内返回 {@code true}
     */
    private boolean isInsideList(int mouseX, int mouseY)
    {
        return StarwardConfigInput.insideList(mouseX, mouseY, this.listLeft, this.listWidth,
                this.listTop, this.listBottom);
    }

    /**
     * 内容区可视高度。
     *
     * @return 像素高度
     */
    private int listHeight()
    {
        return StarwardConfigInput.listHeight(this.listTop, this.listBottom);
    }

    /**
     * 最大滚动量：内容比可视区多出来的部分。
     *
     * @return 大于等于 0 的滚动上限
     */
    private int maxScroll()
    {
        return StarwardConfigInput.maxScroll(this.contentHeight, this.listHeight());
    }

    /** 把滚动量夹回合法范围（内容不够高时恒为 0）。 */
    private void clampScroll()
    {
        this.scroll = StarwardConfigInput.clampScroll(this.scroll, this.maxScroll());
    }

    /**
     * 右侧滚动条的几何：与 {@link StarwardConfigRender#renderScrollbar} 用的是同一份公式，
     * 画在哪就能在哪抓；内容放得下时为 {@code null}（不绘制也不可拖）。
     *
     * @return 几何；内容不足一屏时为 {@code null}
     */
    @Nullable
    private Scrollbar.Track scrollbarTrack()
    {
        int listHeight = this.listHeight();
        return Scrollbar.track(this.listLeft + this.listWidth + 4, 3, this.listTop, listHeight,
                listHeight, this.contentHeight, this.scroll, 16);
    }

    /**
     * 按当前鼠标 Y 更新滚动量：滑块顶部 = 鼠标 Y - 抓取偏移。
     *
     * @param mouseY 当前鼠标 Y
     */
    private void applyScrollbarDrag(double mouseY)
    {
        Scrollbar.Track scrollbar = this.scrollbarTrack();
        if (scrollbar == null)
        {
            return;
        }
        this.scroll = Scrollbar.scrollForThumbTop(scrollbar, mouseY - this.scrollbarGrab);
    }

}
