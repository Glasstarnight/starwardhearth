package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.glasstarnight.starwardhearth.network.SetStarAnchorConfigMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * 星锚设置界面：右键星锚打开，改**这一台**的启停与加载范围。
 *
 * <p><b>为什么不再用全局配置</b>：不同星锚的用途不一样（有的只要自身区块，有的需要 3×3），
 * 一份全局半径只能给统一值；配置界面里的 {@code radiusChunks=0/1} 对玩家也不直观。
 * 现在每台设置存在方块实体 NBT 里，这里用两个按钮直白地展示当前值。</p>
 *
 * <p>每次点击只发一条 {@link SetStarAnchorConfigMessage}，<b>不先在本地改</b>字段与
 * 按钮文本：服务端采纳后会回发 {@code OpenStarAnchorMessage} 刷新界面；若请求被拒
 * （方块已拆、距离超过 8 格）服务端不回包，界面保持原样，不会出现「按钮显示改了、
 * 服务端没收」的假象。界面不做任何本地持久化。</p>
 */
public class StarAnchorScreen extends Screen {

    /** 按钮宽度（像素）。 */
    private static final int BUTTON_WIDTH = 200;

    /** 星锚坐标。 */
    private final BlockPos pos;

    /** 这台星锚是否启用（服务端权威值的本地显示）。 */
    private boolean enabled;

    /** 这台星锚的加载半径（区块）。 */
    private int radiusChunks;

    /** 服主总开关是否开启。 */
    private boolean serverEnabled;

    /** 启停按钮。 */
    private Button enabledButton;

    /** 范围按钮。 */
    private Button rangeButton;

    /**
     * 构造星锚设置界面。
     *
     * @param pos           星锚坐标
     * @param enabled       这台星锚是否启用
     * @param radiusChunks  这台星锚的加载半径（区块）
     * @param serverEnabled 服主总开关是否开启
     */
    public StarAnchorScreen(BlockPos pos, boolean enabled, int radiusChunks, boolean serverEnabled) {
        super(Component.translatable("screen.starwardhearth.star_anchor.title"));
        this.pos = pos.immutable();
        this.enabled = enabled;
        this.radiusChunks = radiusChunks;
        this.serverEnabled = serverEnabled;
    }

    /**
     * 打开界面；已经打开同一台星锚时只刷新数据，不重建界面。
     *
     * <p>服务端每采纳一次保存都会回发打开包；若每次都新建 Screen，玩家每点一下按钮界面
     * 都会闪一下。</p>
     *
     * @param pos           星锚坐标
     * @param enabled       这台星锚是否启用
     * @param radiusChunks  这台星锚的加载半径（区块）
     * @param serverEnabled 服主总开关是否开启
     */
    public static void open(BlockPos pos, boolean enabled, int radiusChunks, boolean serverEnabled) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof StarAnchorScreen screen && screen.pos.equals(pos)) {
            screen.applyServerState(enabled, radiusChunks, serverEnabled);
            return;
        }
        minecraft.setScreen(new StarAnchorScreen(pos, enabled, radiusChunks, serverEnabled));
    }

    /**
     * 按服务端回发的权威值刷新本地字段与按钮文本。
     *
     * @param enabled       是否启用
     * @param radiusChunks  加载半径
     * @param serverEnabled 服主总开关
     */
    private void applyServerState(boolean enabled, int radiusChunks, boolean serverEnabled) {
        this.enabled = enabled;
        this.radiusChunks = radiusChunks;
        this.serverEnabled = serverEnabled;
        if (this.enabledButton != null) {
            this.enabledButton.setMessage(enabledText());
        }
        if (this.rangeButton != null) {
            this.rangeButton.setMessage(rangeText());
        }
    }

    /**
     * 创建三个按钮：启停、范围、关闭。
     */
    @Override
    protected void init() {
        int centerX = this.width / 2;
        int y = this.height / 4;
        this.enabledButton = Button.builder(enabledText(), button -> toggleEnabled())
                .bounds(centerX - BUTTON_WIDTH / 2, y, BUTTON_WIDTH, 20)
                .build();
        this.addRenderableWidget(this.enabledButton);
        this.rangeButton = Button.builder(rangeText(), button -> toggleRange())
                .bounds(centerX - BUTTON_WIDTH / 2, y + 24, BUTTON_WIDTH, 20)
                .build();
        this.addRenderableWidget(this.rangeButton);
        Button close = Button.builder(Component.translatable("screen.starwardhearth.star_anchor.close"),
                        button -> this.onClose())
                .bounds(centerX - BUTTON_WIDTH / 2, y + 48, BUTTON_WIDTH, 20)
                .build();
        this.addRenderableWidget(close);
    }

    /**
     * 请求切换这台星锚的启停。
     *
     * <p>只发请求、不先改本地字段：等服务端回发 {@code OpenStarAnchorMessage} 再刷新按钮文字。
     * 先乐观翻转的话，请求被服务端静默拒绝时按钮会一直显示未采纳的值。</p>
     */
    private void toggleEnabled() {
        ModNetwork.sendToServer(new SetStarAnchorConfigMessage(this.pos, !this.enabled, this.radiusChunks));
    }

    /**
     * 请求在「仅自身区块」与「3×3」之间切换范围。
     *
     * <p>同 {@link #toggleEnabled()}：只发目标值，等回发包刷新，不在本地先改。</p>
     */
    private void toggleRange() {
        int nextRadiusChunks = this.radiusChunks >= 1 ? 0 : 1;
        ModNetwork.sendToServer(new SetStarAnchorConfigMessage(this.pos, this.enabled, nextRadiusChunks));
    }

    /**
     * 启停按钮当前应显示的文字。
     *
     * @return 按钮文字
     */
    private Component enabledText() {
        return Component.translatable(this.enabled
                ? "screen.starwardhearth.star_anchor.enabled_on"
                : "screen.starwardhearth.star_anchor.enabled_off");
    }

    /**
     * 范围按钮当前应显示的文字。
     *
     * @return 按钮文字
     */
    private Component rangeText() {
        return Component.translatable(this.radiusChunks >= 1
                ? "screen.starwardhearth.star_anchor.range_3x3"
                : "screen.starwardhearth.star_anchor.range_self");
    }

    /**
     * 绘制标题、简短说明与总开关关闭提示。
     *
     * @param graphics   绘制上下文
     * @param mouseX     鼠标 X
     * @param mouseY     鼠标 Y
     * @param partialTick 帧间隔
     */
    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // 先让父类画背景与按钮，再把文字盖上去
        super.render(graphics, mouseX, mouseY, partialTick);
        int centerX = this.width / 2;
        graphics.drawCenteredString(this.font, this.title, centerX, 20, 0xFFFFFF);
        graphics.drawCenteredString(this.font,
                Component.translatable("screen.starwardhearth.star_anchor.hint"),
                centerX, this.height / 4 - 20, 0xA0A0A0);
        if (!this.serverEnabled) {
            graphics.drawCenteredString(this.font,
                    Component.translatable("screen.starwardhearth.star_anchor.server_disabled"),
                    centerX, this.height / 4 + 80, 0xFF5555);
        }
    }

    /**
     * 不暂停单人游戏：改设置时世界继续跑（常加载区块本身就是在无玩家时运行）。
     *
     * @return {@code false}
     */
    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
