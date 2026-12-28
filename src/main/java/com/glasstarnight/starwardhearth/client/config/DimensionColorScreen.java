package com.glasstarnight.starwardhearth.client.config;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.config.ConfigQueries;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 维度配色子屏：左侧选模组命名空间，右侧看该命名空间下的维度并逐个改色。
 *
 * <p><b>为什么分成左右两栏</b>：维度数量随整合包变化（几十个很常见），在配置主界面里
 * 平铺每个维度一行会把整页撑成滚动地狱。这里左栏只列命名空间（来自
 * {@link DimensionColors#knownDimensions()} 的全部维度按前缀分组），玩家点中某个命名空间后，
 * 右栏才展开属于它的维度；两栏各自可以翻页。</p>
 *
 * <p><b>搜索</b>：搜索框按维度名或 ID 过滤。左栏只留下含匹配维度的命名空间（括号里是匹配数），
 * 右栏只显示当前选中命名空间里匹配的维度；当前选中的命名空间没有匹配时自动切到第一个
 * 有匹配的命名空间。</p>
 *
 * <p><b>提醒</b>：不在任何存档 / 服务器里时（{@code minecraft.level == null}，例如从主菜单进配置），
 * 其它模组的维度要等服务端登录后下发清单才会出现，因此摘要下方画一行灰字提醒。</p>
 *
 * <p><b>改色的落盘</b>：点击右栏维度行打开 {@link StarColorPickerScreen}；那里的选择立即写进
 * 配置内存；本屏关闭时统一 {@link Config#saveToDisk()}，与主配置界面一致。</p>
 */
public class DimensionColorScreen extends Screen
{
    /** 行高：按钮高 + 行间距。 */
    private static final int ROW_HEIGHT = 24;

    /** 按钮 / 输入框高度（GUI 像素）。 */
    private static final int BUTTON_HEIGHT = 20;

    /** 面板左右留白。 */
    private static final int SIDE_MARGIN = 24;

    /** 面板最大宽度：两栏布局比单栏需要更宽。 */
    private static final int PANEL_MAX_WIDTH = 640;

    /** 左右两栏之间的间距。 */
    private static final int COLUMN_GAP = 10;

    /** 行内色块的边长（GUI 像素）。 */
    private static final int SWATCH_SIZE = 10;

    /** 标题的 y 坐标。 */
    private static final int TITLE_Y = 12;

    /** 搜索框的 y 坐标。 */
    private static final int SEARCH_Y = 28;

    /** 摘要文字的 y 坐标。 */
    private static final int SUMMARY_Y = 52;

    /** 两栏内容区的 y 坐标（不显示进存档提醒时）。 */
    private static final int CONTENT_TOP = 64;

    /** 显示进存档提醒时两栏内容区的 y 坐标（给提醒让出一行）。 */
    private static final int CONTENT_TOP_WITH_HINT = 78;

    /** 底部「完成」按钮宽度。 */
    private static final int DONE_WIDTH = 70;

    /** 翻页按钮宽度。 */
    private static final int PAGING_WIDTH = 20;

    /** 打开本界面的父界面（关闭后返回）。 */
    private final Screen parent;

    /** 打开界面时快照的「全部已知维度」（配置 / 注册表变化后需要重新打开本屏）。 */
    private final List<ResourceLocation> allDimensions;

    /** 命名空间 → 该命名空间下的全部维度（按已知维度的顺序，构造时一次性分组）。 */
    private final Map<String, List<ResourceLocation>> dimensionsByNamespace = new LinkedHashMap<>();

    /** 搜索框。 */
    private EditBox search;

    /** 搜索框当前文本（窗口缩放重建控件时用来恢复）。 */
    private String searchValue = "";

    /** 是否在第一次布局时把焦点交给搜索框。 */
    private boolean focusSearch = true;

    /** 左栏当前选中的命名空间；一个维度都没有时为 null。 */
    @Nullable
    private String selectedNamespace;

    /** 左栏当前显示的行（命名空间 + 数量；搜索时只列有匹配的）。 */
    private List<NamespaceEntry> namespaceRows = List.of();

    /** 右栏当前显示的行（选中命名空间下、匹配搜索的维度）。 */
    private List<ResourceLocation> dimensionRows = List.of();

    /** 左栏 / 右栏各自的当前页（从 0 开始）。 */
    private int namespacePage;
    private int dimensionPage;

    /** 当前一页能放下的行数（左右两栏共用高度）。 */
    private int visibleRowCount = 1;

    /** 左栏命名空间按钮（固定数量，内容变化只改文字 / 可见性）。 */
    private final List<Button> namespaceButtons = new ArrayList<>();

    /** 右栏维度按钮（固定数量，内容变化只改文字 / 可见性）。 */
    private final List<Button> dimensionButtons = new ArrayList<>();

    /** 左栏 / 右栏的上一页、下一页按钮。 */
    private Button namespacePrev;
    private Button namespaceNext;
    private Button dimensionPrev;
    private Button dimensionNext;

    /**
     * 构造维度配色子屏。
     *
     * @param parent 打开本界面的父界面（通常是主配置界面）
     */
    public DimensionColorScreen(Screen parent)
    {
        super(Component.translatable("screen.starwardhearth.dimension_colors.title"));
        this.parent = parent;
        this.allDimensions = DimensionColors.knownDimensions();
        for (ResourceLocation dimension : this.allDimensions)
        {
            this.dimensionsByNamespace.computeIfAbsent(dimension.getNamespace(), key -> new ArrayList<>())
                    .add(dimension);
        }
        // 打开时默认选中第一个命名空间（通常是 minecraft），右栏立刻有内容可看
        this.selectedNamespace = this.dimensionsByNamespace.isEmpty()
                ? null
                : this.dimensionsByNamespace.keySet().iterator().next();
    }

    /*
     * ======================== 布局计算 ========================
     */

    /** 面板宽度：留边距，超宽屏上不超过 {@link #PANEL_MAX_WIDTH}。 */
    private int panelWidth()
    {
        return Math.min(this.width - SIDE_MARGIN * 2, PANEL_MAX_WIDTH);
    }

    /** 面板左边界。 */
    private int panelLeft()
    {
        return (this.width - this.panelWidth()) / 2;
    }

    /** 面板右边界。 */
    private int panelRight()
    {
        return this.panelLeft() + this.panelWidth();
    }

    /** 左右两栏可用的总宽度（去掉栏间距）。 */
    private int columnsWidth()
    {
        return Math.max(1, this.panelWidth() - COLUMN_GAP);
    }

    /** 左栏宽度：两栏总宽度的 40%。 */
    private int leftWidth()
    {
        return Math.max(1, this.columnsWidth() * 40 / 100);
    }

    /** 右栏左边界。 */
    private int rightLeft()
    {
        return this.panelLeft() + this.leftWidth() + COLUMN_GAP;
    }

    /** 右栏宽度：剩下的 60%。 */
    private int rightWidth()
    {
        return Math.max(1, this.panelRight() - this.rightLeft());
    }

    /** 底部按钮行的 y 坐标。 */
    private int footerY()
    {
        return this.height - 26;
    }

    /**
     * 是否显示“进入存档后才会列出其它模组维度”的小字提醒。
     *
     * <p>只有不在任何存档 / 服务器里时（例如从主菜单进配置）维度清单才拿不到其它模组的维度；
     * 进入存档后清单已经由服务端下发，再提醒就只是噪音。</p>
     *
     * @return 显示提醒返回 {@code true}
     */
    private boolean showWorldHint()
    {
        return this.minecraft == null || this.minecraft.level == null;
    }

    /** 两栏内容区的起始 y：有进存档提醒时下移，避免盖住小字。 */
    private int contentTop()
    {
        return this.showWorldHint() ? CONTENT_TOP_WITH_HINT : CONTENT_TOP;
    }

    /** 当前屏幕高度下一页能放多少行（至少 1 行）。 */
    private int visibleRows()
    {
        int available = this.footerY() - this.contentTop() - 6;
        return Math.max(1, available / ROW_HEIGHT);
    }

    /**
     * 构建控件：搜索框、左栏命名空间按钮、右栏维度按钮、两栏的翻页按钮、完成按钮。
     */
    @Override
    protected void init()
    {
        int left = this.panelLeft();
        int right = this.rightLeft();

        this.search = new EditBox(this.font, left, SEARCH_Y, this.panelWidth(), BUTTON_HEIGHT,
                Component.translatable("screen.starwardhearth.dimension_colors.search"));
        this.search.setMaxLength(80);
        this.search.setValue(this.searchValue);
        this.search.setResponder(this::onSearchChanged);
        this.addRenderableWidget(this.search);
        // 只在第一次打开时自动聚焦搜索框；改完颜色返回时不要抢走焦点
        if (this.focusSearch)
        {
            this.setFocused(this.search);
            this.search.setCursorPosition(this.searchValue.length());
            this.focusSearch = false;
        }

        this.namespaceButtons.clear();
        this.dimensionButtons.clear();
        this.visibleRowCount = this.visibleRows();
        for (int index = 0; index < this.visibleRowCount; index++)
        {
            final int slot = index;
            int y = this.contentTop() + index * ROW_HEIGHT;
            Button namespaceButton = Button.builder(Component.empty(), pressed -> this.clickNamespace(slot))
                    .bounds(left, y, this.leftWidth(), BUTTON_HEIGHT)
                    .build();
            this.addRenderableWidget(namespaceButton);
            this.namespaceButtons.add(namespaceButton);

            Button dimensionButton = Button.builder(Component.empty(), pressed -> this.clickDimension(slot))
                    .bounds(right, y, this.rightWidth(), BUTTON_HEIGHT)
                    .build();
            this.addRenderableWidget(dimensionButton);
            this.dimensionButtons.add(dimensionButton);
        }

        this.namespacePrev = Button.builder(Component.literal("<"), pressed -> this.changeNamespacePage(-1))
                .bounds(left, this.footerY(), PAGING_WIDTH, BUTTON_HEIGHT).build();
        this.addRenderableWidget(this.namespacePrev);
        this.namespaceNext = Button.builder(Component.literal(">"), pressed -> this.changeNamespacePage(1))
                .bounds(left + PAGING_WIDTH + 4, this.footerY(), PAGING_WIDTH, BUTTON_HEIGHT).build();
        this.addRenderableWidget(this.namespaceNext);

        this.dimensionPrev = Button.builder(Component.literal("<"), pressed -> this.changeDimensionPage(-1))
                .bounds(right, this.footerY(), PAGING_WIDTH, BUTTON_HEIGHT).build();
        this.addRenderableWidget(this.dimensionPrev);
        this.dimensionNext = Button.builder(Component.literal(">"), pressed -> this.changeDimensionPage(1))
                .bounds(right + PAGING_WIDTH + 4, this.footerY(), PAGING_WIDTH, BUTTON_HEIGHT).build();
        this.addRenderableWidget(this.dimensionNext);

        this.addRenderableWidget(Button.builder(
                        Component.translatable("screen.starwardhearth.config.done"),
                        pressed -> this.onClose())
                .bounds(this.panelRight() - DONE_WIDTH, this.footerY(), DONE_WIDTH, BUTTON_HEIGHT)
                .build());

        this.updateRows();
    }

    /**
     * 搜索框内容变化：重新过滤、选中第一个有匹配的命名空间、两栏都回到第一页（不重建控件，焦点不丢）。
     *
     * @param value 新文本
     */
    private void onSearchChanged(String value)
    {
        this.searchValue = value;
        this.namespacePage = 0;
        this.dimensionPage = 0;
        this.updateRows();
    }

    /**
     * 按当前搜索词重新计算左右两栏要显示的行，并刷新按钮文字、可见性与翻页按钮状态。
     *
     * <p>选中命名空间仍然存在时保持不变；搜索把当前选中项过滤掉时自动切到第一个有匹配的
     * 命名空间。右栏维度列表跟着选中项与搜索词重建。</p>
     */
    private void updateRows()
    {
        String query = this.searchValue.trim().toLowerCase(Locale.ROOT);
        boolean filtering = !query.isEmpty();

        // 左栏：搜索时只留下有匹配的命名空间，括号内用匹配数；平时用总数
        List<NamespaceEntry> namespaces = new ArrayList<>();
        for (Map.Entry<String, List<ResourceLocation>> entry : this.dimensionsByNamespace.entrySet())
        {
            List<ResourceLocation> dimensions = entry.getValue();
            if (!filtering)
            {
                namespaces.add(new NamespaceEntry(entry.getKey(), dimensions.size()));
                continue;
            }
            int matched = 0;
            for (ResourceLocation dimension : dimensions)
            {
                if (this.matchesSearch(dimension, query))
                {
                    matched++;
                }
            }
            if (matched > 0)
            {
                namespaces.add(new NamespaceEntry(entry.getKey(), matched));
            }
        }
        this.namespaceRows = namespaces;

        // 选中项被搜索过滤掉时，自动切到第一个仍然可见的命名空间
        boolean selectionPresent = false;
        if (this.selectedNamespace != null)
        {
            for (NamespaceEntry entry : namespaces)
            {
                if (entry.namespace().equals(this.selectedNamespace))
                {
                    selectionPresent = true;
                    break;
                }
            }
        }
        if (!selectionPresent)
        {
            this.selectedNamespace = namespaces.isEmpty() ? null : namespaces.get(0).namespace();
            this.dimensionPage = 0;
        }

        // 右栏：选中命名空间下、匹配搜索的维度
        List<ResourceLocation> visibleDimensions = new ArrayList<>();
        if (this.selectedNamespace != null)
        {
            List<ResourceLocation> source = this.dimensionsByNamespace.get(this.selectedNamespace);
            if (source != null)
            {
                for (ResourceLocation dimension : source)
                {
                    if (!filtering || this.matchesSearch(dimension, query))
                    {
                        visibleDimensions.add(dimension);
                    }
                }
            }
        }
        this.dimensionRows = visibleDimensions;

        // 两栏分别夹取页码（搜索 / 切换命名空间 / 窗口高度变化后都不会停在空页）
        this.namespacePage = Math.min(this.namespacePage,
                Math.max(0, this.totalNamespacePages() - 1));
        this.dimensionPage = Math.min(this.dimensionPage,
                Math.max(0, this.totalDimensionPages() - 1));

        int namespaceStart = this.namespacePage * this.visibleRowCount;
        for (int index = 0; index < this.namespaceButtons.size(); index++)
        {
            Button button = this.namespaceButtons.get(index);
            int rowIndex = namespaceStart + index;
            boolean visible = rowIndex < this.namespaceRows.size();
            button.visible = visible;
            if (visible)
            {
                NamespaceEntry entry = this.namespaceRows.get(rowIndex);
                boolean selected = entry.namespace().equals(this.selectedNamespace);
                String text = (selected ? "▸ " : "  ") + entry.namespace() + " (" + entry.count() + ")";
                Component message = Component.literal(this.fitText(text, this.leftWidth() - 8));
                if (selected)
                {
                    // 选中的命名空间用黄色 + 前缀箭头标出，和右栏当前显示的维度对应
                    message = message.copy().withStyle(ChatFormatting.YELLOW);
                }
                button.setMessage(message);
            }
        }

        int dimensionStart = this.dimensionPage * this.visibleRowCount;
        for (int index = 0; index < this.dimensionButtons.size(); index++)
        {
            Button button = this.dimensionButtons.get(index);
            int rowIndex = dimensionStart + index;
            boolean visible = rowIndex < this.dimensionRows.size();
            button.visible = visible;
            if (visible)
            {
                button.setMessage(this.dimensionText(this.dimensionRows.get(rowIndex)));
            }
        }

        boolean namespacePaging = this.totalNamespacePages() > 1;
        this.namespacePrev.visible = namespacePaging;
        this.namespaceNext.visible = namespacePaging;
        this.namespacePrev.active = this.namespacePage > 0;
        this.namespaceNext.active = this.namespacePage < this.totalNamespacePages() - 1;

        boolean dimensionPaging = this.totalDimensionPages() > 1;
        this.dimensionPrev.visible = dimensionPaging;
        this.dimensionNext.visible = dimensionPaging;
        this.dimensionPrev.active = this.dimensionPage > 0;
        this.dimensionNext.active = this.dimensionPage < this.totalDimensionPages() - 1;
    }

    /**
     * 判断维度是否命中搜索词：维度 ID 或显示名任一包含即命中（大小写不敏感）。
     *
     * @param dimension 维度
     * @param query     已转小写的搜索词
     * @return 命中返回 {@code true}
     */
    private boolean matchesSearch(ResourceLocation dimension, String query)
    {
        if (dimension.toString().toLowerCase(Locale.ROOT).contains(query))
        {
            return true;
        }
        return DimensionColors.displayName(dimension).getString().toLowerCase(Locale.ROOT).contains(query);
    }

    /**
     * 右栏一行按钮的文字：维度名、当前状态（已配置 / 自动 / 兜底）与色值。
     *
     * @param dimension 维度
     * @return 按钮文字
     */
    private Component dimensionText(ResourceLocation dimension)
    {
        Component state;
        if (Config.starColorEntry(dimension) != null)
        {
            state = Component.translatable("screen.starwardhearth.dimension_colors.state_custom");
        }
        else if (Config.starColorAutoByNamespace)
        {
            state = Component.translatable("screen.starwardhearth.dimension_colors.state_auto");
        }
        else
        {
            state = Component.translatable("screen.starwardhearth.dimension_colors.state_default");
        }
        String hex = ConfigQueries.hex(Config.starColor(dimension));
        String text = DimensionColors.displayName(dimension).getString() + "  "
                + state.getString() + "  #" + hex;
        // 行左侧留出色块 + 白边的位置（居中文字两侧都要留），长维度名截断加省略号
        return Component.literal(this.fitText(text, this.rightWidth() - SWATCH_SIZE - 30));
    }

    /**
     * 把一段文字截到指定像素宽以内（超长时末尾改成省略号）。
     *
     * @param text     原文
     * @param maxWidth 可用宽度（GUI 像素）
     * @return 不超宽的文字
     */
    private String fitText(String text, int maxWidth)
    {
        if (this.font.width(text) <= maxWidth)
        {
            return text;
        }
        String ellipsis = "…";
        int end = text.length();
        while (end > 0 && this.font.width(text.substring(0, end) + ellipsis) > maxWidth)
        {
            end--;
        }
        return text.substring(0, end) + ellipsis;
    }

    /** 左栏总页数（至少 1）。 */
    private int totalNamespacePages()
    {
        return Math.max(1, (this.namespaceRows.size() + this.visibleRowCount - 1) / this.visibleRowCount);
    }

    /** 右栏总页数（至少 1）。 */
    private int totalDimensionPages()
    {
        return Math.max(1, (this.dimensionRows.size() + this.visibleRowCount - 1) / this.visibleRowCount);
    }

    /**
     * 点击左栏第 {@code slot} 行：切换选中的命名空间，右栏跟着换成该命名空间的维度。
     *
     * @param slot 当前页内的行号（0 起）
     */
    private void clickNamespace(int slot)
    {
        int rowIndex = this.namespacePage * this.visibleRowCount + slot;
        if (rowIndex < 0 || rowIndex >= this.namespaceRows.size())
        {
            return;
        }
        String namespace = this.namespaceRows.get(rowIndex).namespace();
        if (!namespace.equals(this.selectedNamespace))
        {
            this.selectedNamespace = namespace;
            this.dimensionPage = 0;
            this.updateRows();
        }
    }

    /**
     * 点击右栏第 {@code slot} 行：打开这个维度的取色屏。
     *
     * @param slot 当前页内的行号（0 起）
     */
    private void clickDimension(int slot)
    {
        int rowIndex = this.dimensionPage * this.visibleRowCount + slot;
        if (rowIndex < 0 || rowIndex >= this.dimensionRows.size())
        {
            return;
        }
        this.minecraft.setScreen(new StarColorPickerScreen(this, this.dimensionRows.get(rowIndex)));
    }

    /**
     * 左栏翻页：越界自动夹取。
     *
     * @param delta -1 上一页 / +1 下一页
     */
    private void changeNamespacePage(int delta)
    {
        int target = Math.max(0, Math.min(this.namespacePage + delta, this.totalNamespacePages() - 1));
        if (target != this.namespacePage)
        {
            this.namespacePage = target;
            this.updateRows();
        }
    }

    /**
     * 右栏翻页：越界自动夹取。
     *
     * @param delta -1 上一页 / +1 下一页
     */
    private void changeDimensionPage(int delta)
    {
        int target = Math.max(0, Math.min(this.dimensionPage + delta, this.totalDimensionPages() - 1));
        if (target != this.dimensionPage)
        {
            this.dimensionPage = target;
            this.updateRows();
        }
    }

    /**
     * 取色屏关闭后回调：重新计算列表（行内色块与状态文字下次绘制时会读最新配置，这里刷新文案）。
     */
    public void refreshAfterColorChange()
    {
        this.updateRows();
    }

    /**
     * 滚轮翻页：指针在左栏就翻命名空间，在右栏就翻维度；不在任何一栏时不拦截。
     */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta)
    {
        if (mouseX >= this.panelLeft() && mouseX < this.panelLeft() + this.leftWidth())
        {
            if (this.totalNamespacePages() > 1)
            {
                this.changeNamespacePage(delta > 0 ? -1 : 1);
                return true;
            }
        }
        else if (mouseX >= this.rightLeft() && mouseX <= this.panelRight())
        {
            if (this.totalDimensionPages() > 1)
            {
                this.changeDimensionPage(delta > 0 ? -1 : 1);
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    /**
     * 关闭：先把内存里的配色写回磁盘，再返回父界面。
     */
    @Override
    public void onClose()
    {
        Config.saveToDisk();
        if (this.minecraft != null)
        {
            this.minecraft.setScreen(this.parent);
        }
    }

    /**
     * 绘制：标题、搜索占位提示、摘要、进存档提醒、两栏内容、行内色块、空结果提示与两栏页码。
     */
    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)
    {
        this.renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);

        graphics.drawCenteredString(this.font, this.title, this.width / 2, TITLE_Y, 0xFFFFFF);

        // 原版 EditBox 不显示占位文字：空且未聚焦时自己画一行灰字，告诉玩家这里能搜什么
        if (this.search != null && this.search.getValue().isEmpty() && !this.search.isFocused())
        {
            graphics.drawString(this.font,
                    Component.translatable("screen.starwardhearth.dimension_colors.search"),
                    this.panelLeft() + 6, SEARCH_Y + 6, 0x808080, false);
        }

        int configured = 0;
        for (ResourceLocation dimension : this.allDimensions)
        {
            if (Config.starColorEntry(dimension) != null)
            {
                configured++;
            }
        }
        graphics.drawString(this.font,
                Component.translatable("screen.starwardhearth.dimension_colors.summary",
                        this.allDimensions.size(), configured),
                this.panelLeft(), SUMMARY_Y, 0xA0A0A0, false);

        if (this.showWorldHint())
        {
            // 维度清单要进入存档后才有服务端下发的完整列表，这行小字只在这种时机出现
            Component worldHint = Component.translatable("screen.starwardhearth.dimension_colors.world_required");
            graphics.drawString(this.font,
                    this.fitText(worldHint.getString(), this.panelWidth() - 12),
                    this.panelLeft(), CONTENT_TOP, 0x808080, false);
        }

        // 右栏维度行的按钮上补画小色块：不用读 hex 也能看出这行现在是什么颜色
        int start = this.dimensionPage * this.visibleRowCount;
        for (int index = 0; index < this.dimensionButtons.size(); index++)
        {
            int rowIndex = start + index;
            if (rowIndex >= this.dimensionRows.size())
            {
                break;
            }
            Button button = this.dimensionButtons.get(index);
            if (!button.visible)
            {
                continue;
            }
            int x = button.getX() + 6;
            int y = button.getY() + (button.getHeight() - SWATCH_SIZE) / 2;
            // 先画白边再画颜色，避免深色在按钮灰底上看不清
            graphics.fill(x - 1, y - 1, x + SWATCH_SIZE + 1, y + SWATCH_SIZE + 1, 0xFFFFFFFF);
            graphics.fill(x, y, x + SWATCH_SIZE, y + SWATCH_SIZE,
                    0xFF000000 | (Config.starColor(this.dimensionRows.get(rowIndex)) & 0xFFFFFF));
        }

        if (this.namespaceRows.isEmpty())
        {
            graphics.drawCenteredString(this.font,
                    Component.translatable("screen.starwardhearth.dimension_colors.empty"),
                    this.width / 2, this.contentTop() + 30, 0xA0A0A0);
        }
        else if (this.dimensionRows.isEmpty())
        {
            graphics.drawCenteredString(this.font,
                    Component.translatable("screen.starwardhearth.dimension_colors.empty"),
                    this.rightLeft() + this.rightWidth() / 2, this.contentTop() + 30, 0xA0A0A0);
        }

        int namespacePages = this.totalNamespacePages();
        if (namespacePages > 1)
        {
            Component pageText = Component.translatable("screen.starwardhearth.dimension_colors.page",
                    this.namespacePage + 1, namespacePages);
            graphics.drawCenteredString(this.font, pageText,
                    this.panelLeft() + this.leftWidth() / 2, this.footerY() + 6, 0xA0A0A0);
        }
        int dimensionPages = this.totalDimensionPages();
        if (dimensionPages > 1)
        {
            Component pageText = Component.translatable("screen.starwardhearth.dimension_colors.page",
                    this.dimensionPage + 1, dimensionPages);
            graphics.drawCenteredString(this.font, pageText,
                    this.rightLeft() + this.rightWidth() / 2, this.footerY() + 6, 0xA0A0A0);
        }
    }

    /**
     * 左栏的一行：命名空间与它的维度数量（搜索时是匹配数）。
     *
     * @param namespace 命名空间（模组 ID）
     * @param count     该命名空间在本屏显示的数量
     */
    private record NamespaceEntry(String namespace, int count)
    {
    }
}
