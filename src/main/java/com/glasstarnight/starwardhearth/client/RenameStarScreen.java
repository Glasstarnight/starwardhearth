package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.glasstarnight.starwardhearth.network.RenameStarMessage;
import com.glasstarnight.starwardhearth.star.StarEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nonnull;

/**
 * 星星重命名界面（客户端）。
 *
 * <p>打开方式：空手 + 蹲下 + 右键已激活的星核，服务端校验通过后下发
 * {@code OpenStarRenameMessage}，由 {@link #open(BlockPos, Component, boolean, boolean)} 弹出本界面。</p>
 *
 * <p>视觉风格保持原版极简：只依赖
 * {@link Screen#renderBackground} 的半透明遮罩、原版 {@link EditBox}、{@link Checkbox} 与
 * {@link Button}，不额外绘制自制面板贴图或自定配色，保证和原版 / 其它模组的界面观感一致。</p>
 *
 * <p>交互约定：</p>
 * <ul>
 *     <li>输入框预填星星**当前显示名**（自定义名，或“XX的星引”这种默认名），光标停在末尾可直接编辑；</li>
 *     <li>留空、或与当前名字完全一致时提交 = **保持原名**：不发包，也不会把默认名固化成自定义名；</li>
 *     <li>新增“公有”复选框：勾上 = 所有玩家可见可用，取消 = 私有（仅所有者与已记录玩家可见），
 *         与 Waystones 路径点的“全局 / 私有”一致；“星引领域”复选框单独控制这颗星是否撑起领域，
 *         只放一个短标签，不解释用途；</li>
 *     <li>只有“确定”一个按钮（ESC 等同于放弃修改），避免误触“取消”丢掉已输入的内容。</li>
 * </ul>
 *
 * <p>名字的合法性（长度、控制字符）在客户端清洗一次，服务端 {@link RenameStarMessage}
 * 还会再校验一次——客户端提交的内容永远当作不可信输入处理。公有开关同样由服务端按
 * “是否仅所有者可切公有”的配置做权威校验。</p>
 */
public class RenameStarScreen extends Screen {

    /** 输入框的最小宽度（GUI 像素）；实际宽度会在 init 里按“复选框 + 按钮 + 间距”撑开。 */
    private static final int FIELD_WIDTH = 220;

    /** 公有复选框与右侧确定按钮之间的最小间距（GUI 像素）。 */
    private static final int ITEM_GAP = 16;

    /** 输入框高度（GUI 像素）。 */
    private static final int FIELD_HEIGHT = 20;

    /** 确定按钮宽度（GUI 像素）：比原来的 120 窄，给“公有复选框 + 按钮”同一行留出空间。 */
    private static final int BUTTON_WIDTH = 72;

    /** 确定按钮高度（GUI 像素）。 */
    private static final int BUTTON_HEIGHT = 20;

    /** 标题颜色（原版白）。 */
    private static final int TITLE_COLOR = 0xFFFFFF;

    /** 当前名字等主要说明文字颜色（原版灰）。 */
    private static final int LABEL_COLOR = 0xA0A0A0;

    /** 正在重命名的星核坐标。 */
    private final BlockPos corePos;

    /** 当前名字（用于预填输入框、判断“有没有改”）。 */
    private final Component currentName;

    /** 当前公有标志（用于预置“公有”复选框）。 */
    private final boolean currentPublic;

    /** 当前领域开关（用于预置“星引领域”复选框）。 */
    private final boolean currentDomainEnabled;

    /** 名字输入框。 */
    private EditBox nameField;

    /** 本次界面实际的输入框宽度（按语言与控件宽度算出来，render 里的文字裁剪也用它）。 */
    private int fieldWidth = FIELD_WIDTH;

    /** 公有 / 私有开关。 */
    private Checkbox publicCheckbox;

    /** 星引领域开关。 */
    private Checkbox domainCheckbox;

    /**
     * 构造重命名界面。
     *
     * @param corePos             星核坐标
     * @param currentName         当前名字（自定义名字或默认名字）
     * @param currentPublic       当前公有标志
     * @param currentDomainEnabled 当前领域开关
     */
    public RenameStarScreen(BlockPos corePos, Component currentName, boolean currentPublic,
                            boolean currentDomainEnabled) {
        super(Component.translatable("screen.starwardhearth.rename_star.title"));
        this.corePos = corePos.immutable();
        this.currentName = currentName;
        this.currentPublic = currentPublic;
        this.currentDomainEnabled = currentDomainEnabled;
    }

    /**
     * 打开重命名界面（仅客户端调用，必须在客户端主线程执行）。
     *
     * @param corePos             星核坐标
     * @param currentName         当前名字
     * @param currentPublic       当前公有标志
     * @param currentDomainEnabled 当前领域开关
     */
    public static void open(BlockPos corePos, Component currentName, boolean currentPublic,
                            boolean currentDomainEnabled) {
        Minecraft.getInstance().setScreen(
                new RenameStarScreen(corePos, currentName, currentPublic, currentDomainEnabled));
    }

    /**
     * 构建界面控件：预填当前名字的输入框 + “公有”与“星引领域”两个复选框 + 唯一的“确定”按钮。
     *
     * <p><b>对齐关系</b>：输入框居中；公有复选框左对齐输入框左侧；确定按钮右对齐输入框右侧，
     * 与公有复选框同一行；领域复选框在公有下面一行、同样左对齐。</p>
     *
     * <p><b>输入框宽度是算出来的</b>：至少 {@link #FIELD_WIDTH}，同时要能装下
     * “公有复选框 + 确定按钮 + 间距”——中文文案“公有（所有玩家可见可用）”与英文文案宽度不同，
     * 固定宽度会让较长的那种语言里复选框压到按钮上。</p>
     *
     * <p>纵向排布（以窗口中心为基准）：标题 -62、当前名字 -46、输入框 -30、
     * 公有复选框与确定按钮 -2、领域复选框 +24。</p>
     */
    @Override
    protected void init() {
        int centerY = this.height / 2;

        // 先按当前语言的文案算出两个复选框的实际宽度
        int publicWidth = this.font.width(
                Component.translatable("screen.starwardhearth.rename_star.public").getString()) + 24;
        int domainWidth = this.font.width(
                Component.translatable("screen.starwardhearth.rename_star.domain").getString()) + 24;

        // 输入框宽度：至少 220，同时要能装下“公有复选框 + 确定按钮 + 间距”；
        // 再留 40px 余量，防止极窄窗口下输入框跑出屏幕
        this.fieldWidth = Math.min(this.width - 40,
                Math.max(FIELD_WIDTH, publicWidth + BUTTON_WIDTH + ITEM_GAP));
        int left = (this.width - this.fieldWidth) / 2;

        // 输入框：预填当前显示名（setValue 会把光标移到末尾、清掉高亮）
        this.nameField = new EditBox(this.font, left, centerY - 30,
                this.fieldWidth, FIELD_HEIGHT,
                Component.translatable("screen.starwardhearth.rename_star.field"));
        this.nameField.setMaxLength(StarEntry.MAX_NAME_LENGTH);
        this.nameField.setValue(this.currentName.getString());
        this.addRenderableWidget(this.nameField);
        this.setInitialFocus(this.nameField);

        // “公有”复选框：左对齐输入框左侧，预置当前公有状态
        this.publicCheckbox = new Checkbox(left, centerY - 2, publicWidth, FIELD_HEIGHT,
                Component.translatable("screen.starwardhearth.rename_star.public"),
                this.currentPublic);
        this.addRenderableWidget(this.publicCheckbox);

        // “星引领域”复选框：同样左对齐，在公有复选框下面一行（只放短标签，不解释用途）
        this.domainCheckbox = new Checkbox(left, centerY + 24, domainWidth, FIELD_HEIGHT,
                Component.translatable("screen.starwardhearth.rename_star.domain"),
                this.currentDomainEnabled);
        this.addRenderableWidget(this.domainCheckbox);

        // 唯一的“确定”按钮：右对齐输入框右侧，与公有复选框同一行
        this.addRenderableWidget(Button
                .builder(Component.translatable("screen.starwardhearth.rename_star.confirm"),
                        button -> this.confirm())
                .bounds(left + this.fieldWidth - BUTTON_WIDTH, centerY - 2, BUTTON_WIDTH, BUTTON_HEIGHT)
                .build());
    }

    /**
     * 绘制界面：原版遮罩 + 居中标题 / 当前名字 / 操作提示 + 原版控件。
     *
     * @param graphics    绘制入口
     * @param mouseX      鼠标 X
     * @param mouseY      鼠标 Y
     * @param partialTick 帧插值
     */
    @Override
    public void render(@Nonnull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);

        int centerY = this.height / 2;
        graphics.drawCenteredString(this.font, this.title, this.width / 2, centerY - 62, TITLE_COLOR);
        // 名字最长 32 字符，超出输入框宽度时截断加省略号，避免一行文字横穿整个屏幕
        graphics.drawCenteredString(this.font, ellipsize(Component.translatable(
                        "screen.starwardhearth.rename_star.current", this.currentName).getString()),
                this.width / 2, centerY - 46, LABEL_COLOR);
    }

    /**
     * 把一行文字压到输入框宽度内，超出部分用省略号替代。
     *
     * <p>名字最长 32 字符、其它语言的操作提示也可能更长，居中绘制时会横穿屏幕；
     * 这里统一裁剪，保证任何语言、任何名字下界面都不会显得散乱。</p>
     *
     * @param text 原始文字
     * @return 不超宽的文字
     */
    private String ellipsize(String text) {
        if (this.font.width(text) <= this.fieldWidth) {
            return text;
        }
        String ellipsis = "...";
        return this.font.plainSubstrByWidth(text, this.fieldWidth - this.font.width(ellipsis)) + ellipsis;
    }

    /**
     * 键盘输入：回车等价于点“确定”，其余交给父类（ESC 会走 {@link #onClose()}）。
     *
     * @param keyCode   键码
     * @param scanCode  扫描码
     * @param modifiers 修饰键
     * @return 是否已消费
     */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            this.confirm();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /**
     * 提交名字与公有标志。
     *
     * <p>名字三种结果：</p>
     * <ol>
     *     <li>留空 → 保持原名，不发包；</li>
     *     <li>与当前名字完全相同 → 视为没改，不发包（这样默认名不会被固化成自定义名）；</li>
     *     <li>其它情况 → 清洗后发给服务端，由服务端二次校验并广播。</li>
     * </ol>
     *
     * <p>公有标志只要与当前状态不同就会连同名字一起提交（名字没变、只改公有也照常发包）。</p>
     */
    private void confirm() {
        String input = StarEntry.sanitize(this.nameField == null ? "" : this.nameField.getValue());
        boolean newPublic = this.publicCheckbox != null && this.publicCheckbox.selected();
        boolean newDomain = this.domainCheckbox != null && this.domainCheckbox.selected();

        boolean nameUnchanged = input.isEmpty() || input.equals(this.currentName.getString());
        boolean publicUnchanged = newPublic == this.currentPublic;
        boolean domainUnchanged = newDomain == this.currentDomainEnabled;

        if (nameUnchanged && publicUnchanged && domainUnchanged) {
            // 三项都没变：提示一句，避免玩家以为操作失败
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null) {
                player.displayClientMessage(
                        Component.translatable("message.starwardhearth.rename.unchanged"), true);
            }
            this.onClose();
            return;
        }
        // 名字没变时发空串表示“保持原名”，只提交公有标志 / 领域开关——否则默认名（“XX的星引”）会被
        // 服务端误判成“自定义名变了”而固化成自定义名。名字真的变了才把新名字送上去。
        String nameToSend = nameUnchanged ? "" : input;
        ModNetwork.sendToServer(new RenameStarMessage(this.corePos, nameToSend, newPublic, newDomain));
        this.onClose();
    }
}
