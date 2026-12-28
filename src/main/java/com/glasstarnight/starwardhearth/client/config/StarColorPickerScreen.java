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
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 单个维度的取色屏（从 {@link DimensionColorScreen} 的维度行点进来）。
 *
 * <p>三样东西并排给玩家判断：色块网格（固定亮色板，点击即写入该维度的显式配色）、
 * 自定义十六进制输入框（输入只更新预览，按回车或「应用」才写入）、黑底星空预览
 * （用选中的颜色画几颗星——玩家判断的是「这片夜空里这个颜色好不好看」）。</p>
 *
 * <p>「恢复自动」清除该维度的显式条目，让它回到按模组自动取色（或自动关闭时的兜底色）。
 * 本屏的修改只写进配置内存，落盘由父屏关闭时的 {@code Config.saveToDisk()} 统一负责。</p>
 */
public class StarColorPickerScreen extends Screen
{
    /** 色块网格列数。 */
    private static final int COLUMNS = 6;

    /** 色块按钮高。 */
    private static final int SWATCH_HEIGHT = 20;

    /** 色块按钮间距。 */
    private static final int GAP = 4;

    /** 面板左右留白。 */
    private static final int SIDE_MARGIN = 24;

    /** 面板最大宽度。 */
    private static final int PANEL_MAX_WIDTH = 320;

    /** 自定义输入行右侧「应用」按钮宽度。 */
    private static final int APPLY_WIDTH = 72;

    /** 底部「返回」按钮宽度。 */
    private static final int BACK_WIDTH = 70;

    /** 底部「恢复自动」按钮宽度。 */
    private static final int RESTORE_WIDTH = 96;

    /** 星空预览区高度。 */
    private static final int PREVIEW_HEIGHT = 40;

    /** 「应用」成功后的按钮反馈时长（毫秒）。 */
    private static final long APPLY_FEEDBACK_MILLIS = 1200L;

    /**
     * 维度配色专用的亮色板（24 色）。
     *
     * <p>包含原星星预设的 8 色（红橙黄绿青蓝紫白），其余是在其之间补的亮色。
     * 这张表**独立于** {@code Config.STAR_COLOR_PRESETS}：后者还被引路星颜色等单色循环
     * 按钮共用，直接扩展会把那些按钮的循环次数也一起拉长。</p>
     */
    private static final int[] PALETTE = {
            0xFF4A4A, 0xFF9A3C, 0xFFC24A, 0xFFDB38, 0xB6E34A, 0x55FF8A,
            0x5FFFC0, 0x4CE0E0, 0x5BC8FF, 0x5A8CFF, 0x7B7BFF, 0xB77BFF,
            0xD98CFF, 0xFF7BD5, 0xFFA6C9, 0xFFFFFF, 0xF5D76E, 0xFF6F61,
            0x2EC4B6, 0xB8F2FF, 0xC8B6FF, 0xFF5C8A, 0xFFCBA4, 0xC2D66B
    };

    /** 父屏（维度配色子屏）。 */
    private final DimensionColorScreen parent;

    /** 正在编辑颜色的维度。 */
    private final ResourceLocation dimension;

    /** 24 个色块按钮（与 {@link #PALETTE} 一一对应）。 */
    private final List<Button> paletteButtons = new ArrayList<>();

    /** 自定义十六进制输入框。 */
    private EditBox hexField;

    /** 「应用」与「恢复自动」按钮（后者按是否已有显式条目置灰）。 */
    private Button applyButton;
    private Button restoreButton;

    /** 预览中 / 即将应用的颜色（0xRRGGBB）。 */
    private int previewColor;

    /** 输入框当前文本是否是合法颜色。 */
    private boolean hexValid = true;

    /** 程序正在回写输入框时置位，避免 responder 把回写当成玩家输入再解析一次。 */
    private boolean updatingHex;

    /** 「已应用」反馈到期的时间戳（System.currentTimeMillis；0 = 没有反馈）。 */
    private long appliedUntil;

    /**
     * 构造取色屏。
     *
     * @param parent    维度配色子屏（关闭后返回）
     * @param dimension 要改色的维度
     */
    public StarColorPickerScreen(DimensionColorScreen parent, ResourceLocation dimension)
    {
        super(Component.translatable("screen.starwardhearth.dimension_colors.picker_title"));
        this.parent = parent;
        this.dimension = dimension;
        this.previewColor = Config.starColor(dimension);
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

    /** 整块内容（含底部按钮，共 234 像素高）在竖直方向居中；极矮的窗口里贴顶。 */
    private int panelTop()
    {
        return Math.max(4, (this.height - 234) / 2);
    }

    /** 星空预览区上边界。 */
    private int previewY()
    {
        return this.panelTop() + 16;
    }

    /** 「当前生效」一行文字的 y。 */
    private int stateY()
    {
        return this.previewY() + PREVIEW_HEIGHT + 8;
    }

    /** 色块网格上边界。 */
    private int gridY()
    {
        return this.stateY() + 12;
    }

    /** 单个色块按钮宽度。 */
    private int swatchWidth()
    {
        return Math.max(1, (this.panelWidth() - GAP * (COLUMNS - 1)) / COLUMNS);
    }

    /** 网格占用的总高度。 */
    private int gridHeight()
    {
        int rows = (PALETTE.length + COLUMNS - 1) / COLUMNS;
        return rows * SWATCH_HEIGHT + (rows - 1) * GAP;
    }

    /** 「自定义颜色」标签的 y。 */
    private int hexLabelY()
    {
        return this.gridY() + this.gridHeight() + 6;
    }

    /** 输入框 / 应用按钮的 y。 */
    private int hexY()
    {
        return this.hexLabelY() + 12;
    }

    /** 底部按钮行的 y。 */
    private int footerY()
    {
        return this.hexY() + 26;
    }

    /**
     * 构建控件：24 个色块按钮、自定义输入框 + 应用、恢复自动、返回。
     */
    @Override
    protected void init()
    {
        this.appliedUntil = 0L;
        int left = this.panelLeft();
        int right = this.panelRight();
        int swatchWidth = this.swatchWidth();

        this.paletteButtons.clear();
        for (int index = 0; index < PALETTE.length; index++)
        {
            int column = index % COLUMNS;
            int row = index / COLUMNS;
            int finalColor = PALETTE[index];
            Button button = Button.builder(Component.empty(), pressed -> this.applyColor(finalColor))
                    .bounds(left + column * (swatchWidth + GAP),
                            this.gridY() + row * (SWATCH_HEIGHT + GAP),
                            swatchWidth, SWATCH_HEIGHT)
                    .build();
            this.addRenderableWidget(button);
            this.paletteButtons.add(button);
        }

        this.hexField = new EditBox(this.font, left, this.hexY(),
                this.panelWidth() - APPLY_WIDTH - 4, SWATCH_HEIGHT,
                Component.translatable("screen.starwardhearth.dimension_colors.hex_label"));
        this.hexField.setMaxLength(9);
        this.hexField.setValue(ConfigQueries.hex(this.previewColor));
        this.hexField.setResponder(this::onHexChanged);
        this.addRenderableWidget(this.hexField);

        this.applyButton = Button.builder(
                        Component.translatable("screen.starwardhearth.dimension_colors.apply"),
                        pressed -> this.applyHex())
                .bounds(right - APPLY_WIDTH, this.hexY(), APPLY_WIDTH, SWATCH_HEIGHT)
                .build();
        this.addRenderableWidget(this.applyButton);

        this.restoreButton = Button.builder(
                        Component.translatable("screen.starwardhearth.dimension_colors.restore_auto"),
                        pressed -> this.restoreAuto())
                .bounds(left, this.footerY(), RESTORE_WIDTH, SWATCH_HEIGHT)
                .build();
        this.addRenderableWidget(this.restoreButton);
        this.updateRestoreButton();

        this.addRenderableWidget(Button.builder(
                        Component.translatable("screen.starwardhearth.dimension_colors.back"),
                        pressed -> this.onClose())
                .bounds(right - BACK_WIDTH, this.footerY(), BACK_WIDTH, SWATCH_HEIGHT)
                .build());
    }

    /**
     * 输入框变化：只更新预览颜色，不立刻写入配置（还没确认的输入不该算数）。
     *
     * @param value 输入框文本
     */
    private void onHexChanged(String value)
    {
        if (this.updatingHex)
        {
            return;
        }
        // 重新输入了颜色，上一次「已应用」的反馈就不再准确，按钮复位
        this.resetApplyFeedback();
        Integer parsed = ConfigQueries.tryParseColor(value);
        this.hexValid = parsed != null;
        if (parsed != null)
        {
            this.previewColor = parsed;
        }
    }

    /**
     * 把当前预览色作为该维度的显式配色写入配置内存，并同步输入框。
     *
     * @param rgb 0xRRGGBB
     */
    private void applyColor(int rgb)
    {
        this.resetApplyFeedback();
        int masked = rgb & 0xFFFFFF;
        Config.setStarColorEntry(this.dimension, masked);
        this.setPreview(masked);
        this.updateRestoreButton();
    }

    /**
     * 「应用」：只有输入框内容能解析成颜色时才写入；不合法就保留原来的颜色的预览。
     */
    private void applyHex()
    {
        Integer parsed = ConfigQueries.tryParseColor(this.hexField.getValue());
        if (parsed == null)
        {
            this.hexValid = false;
            return;
        }
        this.applyColor(parsed);
        this.showAppliedFeedback();
    }

    /**
     * 给「应用」按钮一个短暂的可见反馈：按钮文字变绿显示「已应用」，约 1.2 秒后复原本。
     *
     * <p>输入框里的颜色在打字时就已经实时改变预览，如果点「应用」后什么都看不出变化，
     * 玩家会怀疑按钮没生效。按钮文字变化是最直接的“点到了”信号。</p>
     */
    private void showAppliedFeedback()
    {
        if (this.applyButton == null)
        {
            return;
        }
        this.applyButton.setMessage(
                Component.translatable("screen.starwardhearth.dimension_colors.applied")
                        .withStyle(ChatFormatting.GREEN));
        this.appliedUntil = System.currentTimeMillis() + APPLY_FEEDBACK_MILLIS;
    }

    /**
     * 把「应用」按钮的反馈复位成普通状态（玩家又改了输入 / 选了色块，或反馈已到期）。
     */
    private void resetApplyFeedback()
    {
        this.appliedUntil = 0L;
        if (this.applyButton != null)
        {
            this.applyButton.setMessage(
                    Component.translatable("screen.starwardhearth.dimension_colors.apply"));
        }
    }

    /**
     * 「恢复自动」：清掉该维度的显式条目，预览随之变成此刻实际生效的自动色 / 兜底色。
     */
    private void restoreAuto()
    {
        Config.clearStarColorEntry(this.dimension);
        this.setPreview(Config.starColor(this.dimension));
        this.updateRestoreButton();
    }

    /**
     * 「恢复自动」按钮只有在该维度确实有显式条目时才可点。
     */
    private void updateRestoreButton()
    {
        if (this.restoreButton != null)
        {
            this.restoreButton.active = Config.starColorEntry(this.dimension) != null;
        }
    }

    /**
     * 把预览色同步进输入框与状态（回写时屏蔽 responder，避免回环触发）。
     *
     * @param rgb 0xRRGGBB
     */
    private void setPreview(int rgb)
    {
        this.previewColor = rgb & 0xFFFFFF;
        this.hexValid = true;
        if (this.hexField != null)
        {
            this.updatingHex = true;
            this.hexField.setValue(ConfigQueries.hex(this.previewColor));
            this.updatingHex = false;
        }
    }

    /**
     * 键盘：输入框聚焦时按回车 = 「应用」；ESC 交给父类走 {@link #onClose()}。
     */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers)
    {
        if (this.hexField != null && this.hexField.isFocused()
                && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER))
        {
            this.applyHex();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /**
     * 关闭：通知父屏刷新列表文案，然后返回父屏。
     */
    @Override
    public void onClose()
    {
        this.parent.refreshAfterColorChange();
        if (this.minecraft != null)
        {
            this.minecraft.setScreen(this.parent);
        }
    }

    /**
     * 绘制：标题、星空预览、当前状态、色块（盖在按钮上）、色值提示、输入合法性提示。
     */
    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)
    {
        if (this.appliedUntil > 0L && System.currentTimeMillis() >= this.appliedUntil)
        {
            this.resetApplyFeedback();
        }
        this.renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);

        graphics.drawCenteredString(this.font, this.title, this.width / 2, this.panelTop(), 0xFFFFFF);

        this.drawPreview(graphics, this.panelLeft(), this.previewY(), this.panelWidth(), PREVIEW_HEIGHT,
                this.previewColor);

        Component state;
        if (Config.starColorEntry(this.dimension) != null)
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
        graphics.drawString(this.font,
                Component.translatable("screen.starwardhearth.dimension_colors.current_state", state),
                this.panelLeft(), this.stateY(), 0xA0A0A0, false);

        // 先在画布上把每个色块盖到按钮上（按钮只作点击热区与描边底座）
        Integer explicit = Config.starColorEntry(this.dimension);
        for (int index = 0; index < this.paletteButtons.size(); index++)
        {
            Button button = this.paletteButtons.get(index);
            int x = button.getX();
            int y = button.getY();
            int width = button.getWidth();
            int height = button.getHeight();
            graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xFF000000 | PALETTE[index]);
            if (explicit != null && (explicit & 0xFFFFFF) == PALETTE[index])
            {
                // 已应用的色块加白框，玩家一眼知道「现在用的是这个」
                graphics.fill(x, y, x + width, y + 1, 0xFFFFFFFF);
                graphics.fill(x, y + height - 1, x + width, y + height, 0xFFFFFFFF);
                graphics.fill(x, y, x + 1, y + height, 0xFFFFFFFF);
                graphics.fill(x + width - 1, y, x + width, y + height, 0xFFFFFFFF);
            }
        }
        // 鼠标停在色块上时显示精确的十六进制值
        for (int index = 0; index < this.paletteButtons.size(); index++)
        {
            if (this.paletteButtons.get(index).isMouseOver(mouseX, mouseY))
            {
                graphics.renderTooltip(this.font,
                        Component.literal("#" + ConfigQueries.hex(PALETTE[index])), mouseX, mouseY);
                break;
            }
        }

        graphics.drawString(this.font,
                Component.translatable("screen.starwardhearth.dimension_colors.hex_label"),
                this.panelLeft(), this.hexLabelY(), 0xA0A0A0, false);
        if (!this.hexValid)
        {
            Component invalid = Component.translatable("screen.starwardhearth.dimension_colors.hex_invalid");
            graphics.drawString(this.font, invalid,
                    this.panelRight() - this.font.width(invalid), this.hexLabelY(), 0xFF5555, false);
        }
    }

    /**
     * 画黑底星空预览：用当前颜色画几颗大小、位置不一的星，带一点半透明光晕。
     *
     * <p>预览不追求和真实渲染逐像素一致，只让玩家判断这个颜色放在夜空中是否顺眼。</p>
     *
     * @param graphics 绘制入口
     * @param x        预览区左边界
     * @param y        预览区上边界
     * @param width    预览区宽度
     * @param height   预览区高度
     * @param rgb      预览颜色（0xRRGGBB）
     */
    private void drawPreview(GuiGraphics graphics, int x, int y, int width, int height, int rgb)
    {
        graphics.fill(x, y, x + width, y + height, 0xFF05070E);
        int core = 0xFF000000 | (rgb & 0xFFFFFF);
        int glow = 0x40 << 24 | (rgb & 0xFFFFFF);
        // {横向比例, 纵向比例, 星点半径}：位置固定，玩家换颜色时看到的是同一片星
        double[][] stars = {
                {0.16, 0.38, 2.0}, {0.33, 0.20, 1.5}, {0.52, 0.60, 2.5},
                {0.72, 0.30, 1.5}, {0.86, 0.72, 2.0}, {0.26, 0.78, 1.5},
                {0.62, 0.16, 1.0}
        };
        for (double[] star : stars)
        {
            int cx = x + (int) Math.round(width * star[0]);
            int cy = y + (int) Math.round(height * star[1]);
            int radius = (int) Math.round(star[2]);
            graphics.fill(cx - radius * 2, cy - radius * 2, cx + radius * 2, cy + radius * 2, glow);
            graphics.fill(cx - radius, cy - radius, cx + radius, cy + radius, core);
        }
    }
}
